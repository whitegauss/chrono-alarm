package com.katu.chronoalarm.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.katu.chronoalarm.data.AlarmEntity
import com.katu.chronoalarm.data.AlarmRepository
import com.katu.chronoalarm.data.McpPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class SyncResult(
    val success: Boolean,
    val appliedCount: Int = 0,
    val message: String
)

class CloudSyncManager(
    private val context: Context,
    private val repository: AlarmRepository,
    private val preferences: McpPreferences
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun schedulePeriodicSync() {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!preferences.cloudSyncEnabled || preferences.cloudSyncUrl.isBlank()) {
            scheduler.cancel(JOB_ID_PERIODIC_SYNC)
            return
        }
        val component = ComponentName(context, CloudSyncJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID_PERIODIC_SYNC, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(15 * 60 * 1000L) // 15 minutes (Android minimum)
            .setPersisted(true)
            .build()
        scheduler.schedule(jobInfo)
    }

    fun cancelPeriodicSync() {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID_PERIODIC_SYNC)
    }

    suspend fun syncNow(): SyncResult = withContext(Dispatchers.IO) {
        val baseUrl = preferences.cloudSyncUrl.trim().trimEnd('/')
        val token = preferences.cloudSyncToken.trim()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext SyncResult(false, 0, "URLとSync Tokenを入力してください")
        }

        try {
            val localAlarms = repository.getAllAlarmsIncludingDeleted()
            val payload = buildJsonObject {
                put(
                    "alarms",
                    buildJsonArray {
                        localAlarms.forEach { a ->
                            add(
                                buildJsonObject {
                                    put("id", a.syncId)
                                    put("date", a.formattedDate)
                                    put("hour", a.hour)
                                    put("minute", a.minute)
                                    put("label", a.label)
                                    put("enabled", a.enabled)
                                    put("snooze_minutes", a.snoozeMinutes)
                                    put("source", a.source)
                                    put("updated_at_millis", a.updatedAtMillis)
                                    put("deleted", a.deleted)
                                }
                            )
                        }
                    }
                )
            }.toString()

            val conn = (URL("$baseUrl/api/v1/sync").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $token")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }

            val statusCode = conn.responseCode
            val responseText = (if (statusCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            conn.disconnect()

            if (statusCode !in 200..299) {
                val errMsg = "同期エラー (HTTP $statusCode)"
                preferences.lastSyncStatus = errMsg
                return@withContext SyncResult(false, 0, errMsg)
            }

            val root = json.parseToJsonElement(responseText).jsonObject
            val remoteList = root["alarms"]?.jsonArray?.mapNotNull { el ->
                val obj = el.jsonObject
                val syncId = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val dateStr = obj["date"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val date = runCatching {
                    LocalDate.parse(dateStr, DateTimeFormatter.ISO_LOCAL_DATE)
                }.getOrNull() ?: return@mapNotNull null
                val hour = obj["hour"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val minute = obj["minute"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null

                AlarmEntity(
                    syncId = syncId,
                    dateEpochDay = date.toEpochDay(),
                    hour = hour.coerceIn(0, 23),
                    minute = minute.coerceIn(0, 59),
                    label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                    snoozeMinutes = obj["snooze_minutes"]?.jsonPrimitive?.intOrNull ?: 5,
                    source = obj["source"]?.jsonPrimitive?.contentOrNull ?: AlarmEntity.SOURCE_MCP_AGENT,
                    updatedAtMillis = obj["updated_at_millis"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
                    deleted = obj["deleted"]?.jsonPrimitive?.booleanOrNull ?: false
                )
            }.orEmpty()

            val applied = repository.mergeCloudAlarms(remoteList)
            preferences.lastSyncMillis = System.currentTimeMillis()
            val msg = if (applied > 0) "同期完了（クラウドから${applied}件反映）" else "同期完了（最新）"
            preferences.lastSyncStatus = msg

            if (applied > 0) {
                repository.recordAgentLog("cloud_sync", "クラウドから${applied}件のアラーム変更を反映", true)
            }

            SyncResult(true, applied, msg)
        } catch (e: Exception) {
            val errMsg = "通信失敗: ${e.message ?: "不明なエラー"}"
            preferences.lastSyncStatus = errMsg
            SyncResult(false, 0, errMsg)
        }
    }

    companion object {
        const val JOB_ID_PERIODIC_SYNC = 4001
    }
}
