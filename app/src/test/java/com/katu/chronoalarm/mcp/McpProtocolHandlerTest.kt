package com.katu.chronoalarm.mcp

import com.katu.chronoalarm.data.AlarmEntity
import com.katu.chronoalarm.data.AlarmStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FakeAlarmStore : AlarmStore {
    private var nextId = 1L
    private val items = mutableListOf<AlarmEntity>()
    val logs = mutableListOf<Triple<String, String, Boolean>>()

    override suspend fun listAlarms(startDate: LocalDate, endDate: LocalDate): List<AlarmEntity> {
        val s = startDate.toEpochDay()
        val e = endDate.toEpochDay()
        return items.filter { it.dateEpochDay in s..e }
            .sortedWith(compareBy({ it.dateEpochDay }, { it.hour }, { it.minute }))
    }

    override suspend fun getAlarm(id: Long): AlarmEntity? = items.find { it.id == id }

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
            id = nextId++,
            dateEpochDay = date.toEpochDay(),
            hour = hour,
            minute = minute,
            label = label,
            enabled = enabled,
            snoozeMinutes = snoozeMinutes,
            source = source
        )
        items += entity
        return entity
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
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val cur = items[idx]
        val updated = cur.copy(
            dateEpochDay = date?.toEpochDay() ?: cur.dateEpochDay,
            hour = hour ?: cur.hour,
            minute = minute ?: cur.minute,
            label = label ?: cur.label,
            enabled = enabled ?: cur.enabled,
            snoozeMinutes = snoozeMinutes ?: cur.snoozeMinutes
        )
        items[idx] = updated
        return updated
    }

    override suspend fun deleteAlarm(id: Long): Boolean = items.removeIf { it.id == id }

    override suspend fun clearDateAlarms(date: LocalDate): Int {
        val before = items.size
        items.removeIf { it.dateEpochDay == date.toEpochDay() }
        return before - items.size
    }

    override suspend fun recordAgentLog(toolName: String, summary: String, success: Boolean) {
        logs += Triple(toolName, summary, success)
    }
}

class McpProtocolHandlerTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `initialize and tools list return expected protocol metadata`() = runTest {
        val handler = McpProtocolHandler(FakeAlarmStore()) { LocalDate.of(2026, 12, 2) }

        val initRes = handler.handleJsonRpc("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")!!
        val initObj = json.parseToJsonElement(initRes).jsonObject
        assertEquals("chrono-mcp-alarm", initObj["result"]!!.jsonObject["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)

        val notifRes = handler.handleJsonRpc("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertNull(notifRes)

        val listRes = handler.handleJsonRpc("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")!!
        val tools = json.parseToJsonElement(listRes).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
        val toolNames = tools.map { it.jsonObject["name"]!!.jsonPrimitive.content }.toSet()
        assertEquals(
            setOf("list_alarms", "set_alarm", "batch_set_alarms", "update_alarm", "delete_alarm", "clear_date_alarms"),
            toolNames
        )
    }

    @Test
    fun `set, batch_set, list, update, delete, and clear_date_alarms work end-to-end`() = runTest {
        val store = FakeAlarmStore()
        val handler = McpProtocolHandler(store) { LocalDate.of(2026, 12, 2) }

        // 1. set_alarm
        val setRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"set_alarm","arguments":{"date":"2026-12-03","time":"06:30","label":"早番"}}}"""
        )!!
        val setResultObj = json.parseToJsonElement(setRes).jsonObject["result"]!!.jsonObject
        assertFalse(setResultObj["isError"]!!.jsonPrimitive.boolean)

        // 2. batch_set_alarms
        val batchRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"batch_set_alarms","arguments":{"alarms":[{"date":"2026-12-04","time":"07:15","label":"出社"},{"date":"2026-12-04","time":"07:30","label":"予備"}]}}}"""
        )!!
        val batchPayload = json.parseToJsonElement(
            json.parseToJsonElement(batchRes).jsonObject["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject
        assertEquals(2, batchPayload["count"]!!.jsonPrimitive.int)

        // 3. list_alarms
        val listRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_alarms","arguments":{"start_date":"2026-12-02","end_date":"2026-12-05"}}}"""
        )!!
        val listPayload = json.parseToJsonElement(
            json.parseToJsonElement(listRes).jsonObject["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject
        assertEquals(3, listPayload["count"]!!.jsonPrimitive.int)

        // 4. update_alarm
        val updateRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"update_alarm","arguments":{"id":1,"time":"06:00","enabled":false}}}"""
        )!!
        val updatePayload = json.parseToJsonElement(
            json.parseToJsonElement(updateRes).jsonObject["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject
        assertEquals("06:00", updatePayload["alarm"]!!.jsonObject["time"]!!.jsonPrimitive.content)
        assertFalse(updatePayload["alarm"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)

        // 5. clear_date_alarms
        val clearRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"clear_date_alarms","arguments":{"date":"2026-12-04"}}}"""
        )!!
        val clearPayload = json.parseToJsonElement(
            json.parseToJsonElement(clearRes).jsonObject["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject
        assertEquals(2, clearPayload["deleted_count"]!!.jsonPrimitive.int)

        // 6. delete_alarm
        val delRes = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"delete_alarm","arguments":{"id":1}}}"""
        )!!
        assertFalse(json.parseToJsonElement(delRes).jsonObject["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
        assertEquals(0, store.listAlarms(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).size)
    }

    @Test
    fun `invalid date or time returns tool error without crashing`() = runTest {
        val handler = McpProtocolHandler(FakeAlarmStore()) { LocalDate.of(2026, 12, 2) }

        val badDate = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":10,"method":"tools/call","params":{"name":"set_alarm","arguments":{"date":"2026/99/99","time":"07:00"}}}"""
        )!!
        assertTrue(json.parseToJsonElement(badDate).jsonObject["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)

        val badTime = handler.handleJsonRpc(
            """{"jsonrpc":"2.0","id":11,"method":"tools/call","params":{"name":"set_alarm","arguments":{"date":"2026-12-03","time":"25:99"}}}"""
        )!!
        assertTrue(json.parseToJsonElement(badTime).jsonObject["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
    }
}
