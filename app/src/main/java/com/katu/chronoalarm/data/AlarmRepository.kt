package com.katu.chronoalarm.data

import com.katu.chronoalarm.alarm.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class AlarmRepository(
    private val dao: AlarmDao,
    private val scheduler: AlarmScheduler,
    private val onAgentNotification: ((String, String) -> Unit)? = null
) : AlarmStore {

    fun observeAlarmsInRange(startDate: LocalDate, endDate: LocalDate): Flow<List<AlarmEntity>> =
        dao.observeAlarmsInRange(startDate.toEpochDay(), endDate.toEpochDay())

    fun observeRecentLogs(limit: Int = 50): Flow<List<AgentLogEntity>> =
        dao.observeRecentLogs(limit)

    suspend fun getAllAlarmsIncludingDeleted(): List<AlarmEntity> =
        dao.getAllAlarmsIncludingDeleted()

    override suspend fun listAlarms(startDate: LocalDate, endDate: LocalDate): List<AlarmEntity> =
        dao.getAlarmsInRange(startDate.toEpochDay(), endDate.toEpochDay())

    override suspend fun getAlarm(id: Long): AlarmEntity? = dao.getById(id)

    override suspend fun createAlarm(
        date: LocalDate,
        hour: Int,
        minute: Int,
        label: String,
        enabled: Boolean,
        snoozeMinutes: Int,
        source: String
    ): AlarmEntity {
        val entity = AlarmEntity(
            dateEpochDay = date.toEpochDay(),
            hour = hour,
            minute = minute,
            label = label.trim(),
            enabled = enabled,
            snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
            source = source,
            updatedAtMillis = System.currentTimeMillis(),
            deleted = false
        )
        val id = dao.insert(entity)
        val saved = entity.copy(id = id)
        scheduler.schedule(saved)
        return saved
    }

    override suspend fun updateAlarm(
        id: Long,
        date: LocalDate?,
        hour: Int?,
        minute: Int?,
        label: String?,
        enabled: Boolean?,
        snoozeMinutes: Int?
    ): AlarmEntity? {
        val existing = dao.getById(id) ?: return null
        val updated = existing.copy(
            dateEpochDay = date?.toEpochDay() ?: existing.dateEpochDay,
            hour = hour ?: existing.hour,
            minute = minute ?: existing.minute,
            label = label?.trim() ?: existing.label,
            enabled = enabled ?: existing.enabled,
            snoozeMinutes = snoozeMinutes?.coerceIn(1, 60) ?: existing.snoozeMinutes,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.update(updated)
        scheduler.schedule(updated)
        return updated
    }

    override suspend fun deleteAlarm(id: Long): Boolean {
        val deleted = dao.markDeletedById(id, System.currentTimeMillis()) > 0
        if (deleted) {
            scheduler.cancel(id)
        }
        return deleted
    }

    override suspend fun clearDateAlarms(date: LocalDate): Int {
        val existing = dao.getAlarmsForDate(date.toEpochDay())
        existing.forEach { scheduler.cancel(it.id) }
        return dao.markDeletedByDate(date.toEpochDay(), System.currentTimeMillis())
    }

    /**
     * Merges remote alarms from Cloudflare Worker using Last-Write-Wins on [AlarmEntity.syncId].
     * Returns the count of newly inserted or updated alarms from the cloud.
     */
    suspend fun mergeCloudAlarms(remoteAlarms: List<AlarmEntity>): Int {
        var appliedCount = 0
        for (remote in remoteAlarms) {
            val local = dao.getBySyncId(remote.syncId)
            if (local == null) {
                if (!remote.deleted) {
                    val insertedId = dao.insert(remote.copy(id = 0))
                    val saved = remote.copy(id = insertedId)
                    scheduler.schedule(saved)
                    appliedCount++
                }
            } else if (remote.updatedAtMillis > local.updatedAtMillis) {
                val merged = remote.copy(id = local.id)
                dao.update(merged)
                if (merged.deleted || !merged.enabled) {
                    scheduler.cancel(merged.id)
                } else {
                    scheduler.schedule(merged)
                }
                appliedCount++
            }
        }
        return appliedCount
    }

    suspend fun rescheduleAllUpcoming() {
        val todayEpoch = LocalDate.now().toEpochDay()
        val alarms = dao.getEnabledAlarmsFrom(todayEpoch)
        alarms.forEach { scheduler.schedule(it) }
    }

    override suspend fun recordAgentLog(toolName: String, summary: String, success: Boolean) {
        dao.insertLog(
            AgentLogEntity(
                toolName = toolName,
                summary = summary,
                success = success
            )
        )
        if (success && toolName != "list_alarms") {
            onAgentNotification?.invoke("AIがアラームを操作しました", summary)
        }
    }

    suspend fun clearLogs() {
        dao.clearLogs()
    }
}
