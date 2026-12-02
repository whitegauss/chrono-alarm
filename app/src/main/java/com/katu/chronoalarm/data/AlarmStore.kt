package com.katu.chronoalarm.data

import java.time.LocalDate

/**
 * Abstraction for alarm storage operations so the MCP protocol handler
 * can be unit-tested cleanly on the JVM without Android dependencies.
 */
interface AlarmStore {
    suspend fun listAlarms(startDate: LocalDate, endDate: LocalDate): List<AlarmEntity>
    suspend fun getAlarm(id: Long): AlarmEntity?
    suspend fun createAlarm(
        date: LocalDate,
        hour: Int,
        minute: Int,
        label: String = "",
        enabled: Boolean = true,
        snoozeMinutes: Int = 5,
        source: String = AlarmEntity.SOURCE_USER
    ): AlarmEntity

    suspend fun updateAlarm(
        id: Long,
        date: LocalDate? = null,
        hour: Int? = null,
        minute: Int? = null,
        label: String? = null,
        enabled: Boolean? = null,
        snoozeMinutes: Int? = null
    ): AlarmEntity?

    suspend fun deleteAlarm(id: Long): Boolean
    suspend fun clearDateAlarms(date: LocalDate): Int
    suspend fun recordAgentLog(toolName: String, summary: String, success: Boolean = true)
}
