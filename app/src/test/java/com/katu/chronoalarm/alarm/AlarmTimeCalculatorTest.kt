package com.katu.chronoalarm.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmTimeCalculatorTest {

    private val tokyoZone = ZoneId.of("Asia/Tokyo")

    @Test
    fun `future date and time returns positive epoch millis`() {
        val nowMillis = LocalDateTime.of(2026, 12, 2, 10, 0)
            .atZone(tokyoZone).toInstant().toEpochMilli()

        val trigger = AlarmTimeCalculator.computeFutureTriggerMillis(
            date = LocalDate.of(2026, 12, 3),
            hour = 6,
            minute = 30,
            nowMillis = nowMillis,
            zoneId = tokyoZone
        )

        val expected = LocalDateTime.of(2026, 12, 3, 6, 30)
            .atZone(tokyoZone).toInstant().toEpochMilli()
        assertNotNull(trigger)
        assertEquals(expected, trigger)
    }

    @Test
    fun `past date and time returns null`() {
        val nowMillis = LocalDateTime.of(2026, 12, 2, 10, 0)
            .atZone(tokyoZone).toInstant().toEpochMilli()

        val trigger = AlarmTimeCalculator.computeFutureTriggerMillis(
            date = LocalDate.of(2026, 12, 2),
            hour = 9,
            minute = 59,
            nowMillis = nowMillis,
            zoneId = tokyoZone
        )
        assertNull(trigger)
    }

    @Test
    fun `resolveNextDateForTime picks today when time is ahead and tomorrow when passed`() {
        val now = LocalDateTime.of(2026, 12, 2, 10, 0)

        assertEquals(
            LocalDate.of(2026, 12, 2),
            AlarmTimeCalculator.resolveNextDateForTime(14, 30, now)
        )
        assertEquals(
            LocalDate.of(2026, 12, 3),
            AlarmTimeCalculator.resolveNextDateForTime(7, 0, now)
        )
    }
}
