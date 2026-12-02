package com.katu.chronoalarm.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

@Entity(
    tableName = "alarms",
    indices = [
        Index(value = ["dateEpochDay", "hour", "minute"]),
        Index(value = ["syncId"], unique = true)
    ]
)
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncId: String = UUID.randomUUID().toString(),
    val dateEpochDay: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val enabled: Boolean = true,
    val snoozeMinutes: Int = 5,
    val source: String = SOURCE_USER,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val deleted: Boolean = false
) {
    val localDate: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)
    val localTime: LocalTime get() = LocalTime.of(hour, minute)
    val formattedDate: String get() = localDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
    val formattedTime: String get() = String.format("%02d:%02d", hour, minute)
    val isAiCreated: Boolean get() = source == SOURCE_MCP_AGENT || source == SOURCE_INTENT

    companion object {
        const val SOURCE_USER = "USER"
        const val SOURCE_MCP_AGENT = "MCP_AGENT"
        const val SOURCE_INTENT = "INTENT"
    }
}
