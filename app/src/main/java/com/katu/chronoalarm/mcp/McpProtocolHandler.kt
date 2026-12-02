package com.katu.chronoalarm.mcp

import com.katu.chronoalarm.data.AlarmEntity
import com.katu.chronoalarm.data.AlarmStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class McpProtocolHandler(
    private val store: AlarmStore,
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Handles a single MCP JSON-RPC 2.0 payload string.
     * Returns null for JSON-RPC notifications (no "id" field) which should yield HTTP 202.
     */
    suspend fun handleJsonRpc(rawBody: String): String? {
        val root = try {
            json.parseToJsonElement(rawBody).jsonObject
        } catch (e: Exception) {
            return errorResponse(JsonNull, -32700, "Parse error: ${e.message}").toString()
        }

        val id = root["id"]
        val method = root["method"]?.jsonPrimitive?.contentOrNull
            ?: return errorResponse(id ?: JsonNull, -32600, "Invalid Request: missing method").toString()

        // JSON-RPC Notification (no id)
        if (id == null) {
            return null
        }

        val params = root["params"]?.let { if (it is JsonObject) it else null } ?: JsonObject(emptyMap())

        val responseObj = when (method) {
            "initialize" -> okResponse(id, buildInitializeResult())
            "ping" -> okResponse(id, buildJsonObject {})
            "tools/list" -> okResponse(id, buildToolsListResult())
            "tools/call" -> handleToolCall(id, params)
            else -> errorResponse(id, -32601, "Method not found: $method")
        }
        return responseObj.toString()
    }

    private fun buildInitializeResult(): JsonObject = buildJsonObject {
        put("protocolVersion", "2025-03-26")
        putJsonObject("capabilities") {
            putJsonObject("tools") {
                put("listChanged", false)
            }
        }
        putJsonObject("serverInfo") {
            put("name", "chrono-mcp-alarm")
            put("version", "1.0.0")
        }
        put(
            "instructions",
            "Date-based Android alarm manager. All alarms are bound to specific YYYY-MM-DD dates and HH:mm times rather than recurring weekdays."
        )
    }

    private fun buildToolsListResult(): JsonObject = buildJsonObject {
        putJsonArray("tools") {
            add(
                toolSchema(
                    name = "list_alarms",
                    description = "List date-based alarms in a date range (defaults to today through +14 days).",
                    properties = buildJsonObject {
                        putJsonObject("start_date") {
                            put("type", "string")
                            put("description", "Start date in YYYY-MM-DD format (inclusive).")
                        }
                        putJsonObject("end_date") {
                            put("type", "string")
                            put("description", "End date in YYYY-MM-DD format (inclusive).")
                        }
                    },
                    required = emptyList()
                )
            )
            add(
                toolSchema(
                    name = "set_alarm",
                    description = "Create a new alarm on a specific calendar date (YYYY-MM-DD) and time (HH:mm).",
                    properties = buildJsonObject {
                        putJsonObject("date") {
                            put("type", "string")
                            put("description", "Target date in YYYY-MM-DD format.")
                        }
                        putJsonObject("time") {
                            put("type", "string")
                            put("description", "Target time in 24-hour HH:mm format.")
                        }
                        putJsonObject("label") {
                            put("type", "string")
                            put("description", "Optional label (e.g. '早番', '出社').")
                        }
                        putJsonObject("enabled") {
                            put("type", "boolean")
                            put("description", "Whether the alarm is enabled (default true).")
                        }
                        putJsonObject("snooze_minutes") {
                            put("type", "integer")
                            put("description", "Snooze duration in minutes (1-60, default 5).")
                        }
                    },
                    required = listOf("date", "time")
                )
            )
            add(
                toolSchema(
                    name = "batch_set_alarms",
                    description = "Create multiple date-based alarms in a single call (ideal for weekly schedules or shift patterns).",
                    properties = buildJsonObject {
                        putJsonObject("alarms") {
                            put("type", "array")
                            put("description", "List of alarm definitions.")
                            putJsonObject("items") {
                                put("type", "object")
                                putJsonObject("properties") {
                                    putJsonObject("date") { put("type", "string") }
                                    putJsonObject("time") { put("type", "string") }
                                    putJsonObject("label") { put("type", "string") }
                                    putJsonObject("enabled") { put("type", "boolean") }
                                    putJsonObject("snooze_minutes") { put("type", "integer") }
                                }
                                putJsonArray("required") {
                                    add(JsonPrimitive("date"))
                                    add(JsonPrimitive("time"))
                                }
                            }
                        }
                    },
                    required = listOf("alarms")
                )
            )
            add(
                toolSchema(
                    name = "update_alarm",
                    description = "Update an existing alarm's date, time, label, or enabled state by ID.",
                    properties = buildJsonObject {
                        putJsonObject("id") {
                            put("type", "integer")
                            put("description", "Alarm ID.")
                        }
                        putJsonObject("date") { put("type", "string") }
                        putJsonObject("time") { put("type", "string") }
                        putJsonObject("label") { put("type", "string") }
                        putJsonObject("enabled") { put("type", "boolean") }
                        putJsonObject("snooze_minutes") { put("type", "integer") }
                    },
                    required = listOf("id")
                )
            )
            add(
                toolSchema(
                    name = "delete_alarm",
                    description = "Delete a single alarm by ID.",
                    properties = buildJsonObject {
                        putJsonObject("id") {
                            put("type", "integer")
                            put("description", "Alarm ID to delete.")
                        }
                    },
                    required = listOf("id")
                )
            )
            add(
                toolSchema(
                    name = "clear_date_alarms",
                    description = "Delete all alarms scheduled on a specific date (YYYY-MM-DD), e.g. for a day off.",
                    properties = buildJsonObject {
                        putJsonObject("date") {
                            put("type", "string")
                            put("description", "Date in YYYY-MM-DD format.")
                        }
                    },
                    required = listOf("date")
                )
            )
        }
    }

    private suspend fun handleToolCall(id: JsonElement, params: JsonObject): JsonObject {
        val name = params["name"]?.jsonPrimitive?.contentOrNull
            ?: return errorResponse(id, -32602, "Missing tool name")
        val args = params["arguments"]?.let { if (it is JsonObject) it else null } ?: JsonObject(emptyMap())

        return try {
            val resultJson = when (name) {
                "list_alarms" -> execListAlarms(args)
                "set_alarm" -> execSetAlarm(args)
                "batch_set_alarms" -> execBatchSetAlarms(args)
                "update_alarm" -> execUpdateAlarm(args)
                "delete_alarm" -> execDeleteAlarm(args)
                "clear_date_alarms" -> execClearDateAlarms(args)
                else -> return okResponse(id, toolError("Unknown tool: $name"))
            }
            okResponse(id, toolSuccess(resultJson))
        } catch (e: IllegalArgumentException) {
            store.recordAgentLog(name, "エラー: ${e.message}", success = false)
            okResponse(id, toolError(e.message ?: "Invalid arguments"))
        } catch (e: Exception) {
            store.recordAgentLog(name, "実行失敗: ${e.message}", success = false)
            okResponse(id, toolError("Internal error: ${e.message}"))
        }
    }

    private suspend fun execListAlarms(args: JsonObject): JsonObject {
        val today = todayProvider()
        val start = args["start_date"]?.jsonPrimitive?.contentOrNull?.let { parseDate(it) } ?: today
        val end = args["end_date"]?.jsonPrimitive?.contentOrNull?.let { parseDate(it) } ?: start.plusDays(14)
        require(!end.isBefore(start)) { "end_date must not be before start_date" }

        val alarms = store.listAlarms(start, end)
        store.recordAgentLog("list_alarms", "${start}〜${end} のアラーム一覧取得 (${alarms.size}件)", true)

        return buildJsonObject {
            put("start_date", start.format(DateTimeFormatter.ISO_LOCAL_DATE))
            put("end_date", end.format(DateTimeFormatter.ISO_LOCAL_DATE))
            put("count", alarms.size)
            putJsonArray("alarms") {
                alarms.forEach { add(it.toJson()) }
            }
        }
    }

    private suspend fun execSetAlarm(args: JsonObject): JsonObject {
        val dateStr = args["date"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("date is required (YYYY-MM-DD)")
        val timeStr = args["time"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("time is required (HH:mm)")

        val date = parseDate(dateStr)
        val time = parseTime(timeStr)
        val label = args["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
        val snooze = args["snooze_minutes"]?.jsonPrimitive?.intOrNull ?: 5

        val created = store.createAlarm(
            date = date,
            hour = time.hour,
            minute = time.minute,
            label = label,
            enabled = enabled,
            snoozeMinutes = snooze,
            source = AlarmEntity.SOURCE_MCP_AGENT
        )
        val summary = "${created.formattedDate} ${created.formattedTime}" +
            if (created.label.isNotBlank()) " 「${created.label}」" else ""
        store.recordAgentLog("set_alarm", "$summary を設定", true)

        return buildJsonObject {
            put("status", "created")
            put("alarm", created.toJson())
        }
    }

    private suspend fun execBatchSetAlarms(args: JsonObject): JsonObject {
        val array = args["alarms"] as? JsonArray
            ?: throw IllegalArgumentException("alarms array is required")
        require(array.isNotEmpty()) { "alarms array must not be empty" }

        val createdList = mutableListOf<AlarmEntity>()
        for (item in array) {
            val obj = item.jsonObject
            val date = parseDate(
                obj["date"]?.jsonPrimitive?.contentOrNull
                    ?: throw IllegalArgumentException("Each alarm requires date (YYYY-MM-DD)")
            )
            val time = parseTime(
                obj["time"]?.jsonPrimitive?.contentOrNull
                    ?: throw IllegalArgumentException("Each alarm requires time (HH:mm)")
            )
            val label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
            val snooze = obj["snooze_minutes"]?.jsonPrimitive?.intOrNull ?: 5

            createdList += store.createAlarm(
                date = date,
                hour = time.hour,
                minute = time.minute,
                label = label,
                enabled = enabled,
                snoozeMinutes = snooze,
                source = AlarmEntity.SOURCE_MCP_AGENT
            )
        }
        store.recordAgentLog("batch_set_alarms", "${createdList.size}件のアラームを一括設定", true)

        return buildJsonObject {
            put("status", "created")
            put("count", createdList.size)
            putJsonArray("alarms") {
                createdList.forEach { add(it.toJson()) }
            }
        }
    }

    private suspend fun execUpdateAlarm(args: JsonObject): JsonObject {
        val id = args["id"]?.jsonPrimitive?.longOrNull
            ?: throw IllegalArgumentException("id is required")
        val date = args["date"]?.jsonPrimitive?.contentOrNull?.let { parseDate(it) }
        val time = args["time"]?.jsonPrimitive?.contentOrNull?.let { parseTime(it) }
        val label = args["label"]?.jsonPrimitive?.contentOrNull
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull
        val snooze = args["snooze_minutes"]?.jsonPrimitive?.intOrNull

        val updated = store.updateAlarm(
            id = id,
            date = date,
            hour = time?.hour,
            minute = time?.minute,
            label = label,
            enabled = enabled,
            snoozeMinutes = snooze
        ) ?: throw IllegalArgumentException("Alarm not found: id=$id")

        store.recordAgentLog(
            "update_alarm",
            "ID:$id を ${updated.formattedDate} ${updated.formattedTime} (有効=${updated.enabled}) に更新",
            true
        )

        return buildJsonObject {
            put("status", "updated")
            put("alarm", updated.toJson())
        }
    }

    private suspend fun execDeleteAlarm(args: JsonObject): JsonObject {
        val id = args["id"]?.jsonPrimitive?.longOrNull
            ?: throw IllegalArgumentException("id is required")
        val deleted = store.deleteAlarm(id)
        if (!deleted) {
            throw IllegalArgumentException("Alarm not found: id=$id")
        }
        store.recordAgentLog("delete_alarm", "ID:$id のアラームを削除", true)
        return buildJsonObject {
            put("status", "deleted")
            put("id", id)
        }
    }

    private suspend fun execClearDateAlarms(args: JsonObject): JsonObject {
        val dateStr = args["date"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("date is required (YYYY-MM-DD)")
        val date = parseDate(dateStr)
        val count = store.clearDateAlarms(date)
        store.recordAgentLog("clear_date_alarms", "$dateStr のアラームを全削除 (${count}件)", true)
        return buildJsonObject {
            put("status", "cleared")
            put("date", dateStr)
            put("deleted_count", count)
        }
    }

    private fun parseDate(value: String): LocalDate = try {
        LocalDate.parse(value.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
    } catch (e: Exception) {
        throw IllegalArgumentException("Invalid date format '$value'. Expected YYYY-MM-DD.")
    }

    private fun parseTime(value: String): LocalTime {
        val parts = value.trim().split(":")
        if (parts.size != 2) {
            throw IllegalArgumentException("Invalid time format '$value'. Expected HH:mm.")
        }
        val h = parts[0].toIntOrNull()
        val m = parts[1].toIntOrNull()
        if (h == null || m == null || h !in 0..23 || m !in 0..59) {
            throw IllegalArgumentException("Invalid time value '$value'. Expected 00:00..23:59.")
        }
        return LocalTime.of(h, m)
    }

    private fun AlarmEntity.toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("date", formattedDate)
        put("time", formattedTime)
        put("label", label)
        put("enabled", enabled)
        put("snooze_minutes", snoozeMinutes)
        put("source", source)
    }

    private fun toolSchema(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        putJsonObject("inputSchema") {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) {
                putJsonArray("required") {
                    required.forEach { add(JsonPrimitive(it)) }
                }
            }
        }
    }

    private fun toolSuccess(payload: JsonObject): JsonObject = buildJsonObject {
        put("isError", false)
        putJsonArray("content") {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", payload.toString())
                }
            )
        }
    }

    private fun toolError(message: String): JsonObject = buildJsonObject {
        put("isError", true)
        putJsonArray("content") {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", message)
                }
            )
        }
    }

    private fun okResponse(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun errorResponse(id: JsonElement, code: Int, message: String): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }
}
