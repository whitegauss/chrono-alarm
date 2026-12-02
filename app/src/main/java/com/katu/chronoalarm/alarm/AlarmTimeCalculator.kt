package com.katu.chronoalarm.alarm

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object AlarmTimeCalculator {

    /**
     * Converts a date and hour/minute into epoch millis in the given [zoneId].
     * Returns null if the resulting instant is in the past relative to [nowMillis].
     */
    fun computeFutureTriggerMillis(
        date: LocalDate,
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val triggerMillis = LocalDateTime.of(date, LocalTime.of(hour, minute))
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
        return if (triggerMillis > nowMillis) triggerMillis else null
    }

    /**
     * Resolves the next occurrence of [hour]:[minute] from [now] (today if still ahead, otherwise tomorrow).
     * Used for headless standard Android AlarmClock.ACTION_SET_ALARM intents that don't specify a date.
     */
    fun resolveNextDateForTime(
        hour: Int,
        minute: Int,
        now: LocalDateTime = LocalDateTime.now()
    ): LocalDate {
        val candidate = LocalDateTime.of(now.toLocalDate(), LocalTime.of(hour, minute))
        return if (candidate.isAfter(now)) {
            now.toLocalDate()
        } else {
            now.toLocalDate().plusDays(1)
        }
    }
}
