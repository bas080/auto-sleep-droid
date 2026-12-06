package com.bas080.autosleepdroid

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationUtilsTest {

    @Test
    fun testFormatDurationString() {
        assertEquals("15m", DurationUtils.formatDurationString(15))
        assertEquals("1h", DurationUtils.formatDurationString(60))
        assertEquals("1h 15m", DurationUtils.formatDurationString(75))
        assertEquals("7h 30m", DurationUtils.formatDurationString(450))
    }

    @Test
    fun testParseDurationMinutesDefaultPlainNumbersAsMinutes() {
        assertEquals(30, DurationUtils.parseDurationMinutes("30"))
        assertEquals(60, DurationUtils.parseDurationMinutes("1h"))
        assertEquals(120, DurationUtils.parseDurationMinutes("2H"))
        assertEquals(135, DurationUtils.parseDurationMinutes("2h15m"))
        assertEquals(450, DurationUtils.parseDurationMinutes("7h30m"))
        assertEquals(450, DurationUtils.parseDurationMinutes("7h 30m"))
        assertEquals(75, DurationUtils.parseDurationMinutes("1 h 15 m"))
        assertEquals(130, DurationUtils.parseDurationMinutes("2h10m5s"))
        assertEquals(15, DurationUtils.parseDurationMinutes("15m30s"))
        assertEquals(60, DurationUtils.parseDurationMinutes("1h30s"))
        assertEquals(1, DurationUtils.parseDurationMinutes("0.5m"))
        assertEquals(1, DurationUtils.parseDurationMinutes("0,5m"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("-5"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0h"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0m"))
        assertEquals(18, DurationUtils.parseDurationMinutes("0.3h"))
        assertEquals(18, DurationUtils.parseDurationMinutes("0,3h"))
        assertEquals(90, DurationUtils.parseDurationMinutes("1.5h"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("1h 20x"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("10x10h4m"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("10m10"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("10h20h"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("abc"))
        assertEquals(-1, DurationUtils.parseDurationMinutes(null))
        assertEquals(-1, DurationUtils.parseDurationMinutes("  "))
    }

    @Test
    fun testParseDurationMinutesWithHoursDefaultUnit() {
        assertEquals(420, DurationUtils.parseDurationMinutes("7", DurationUtils.DefaultUnit.HOURS))
        assertEquals(60, DurationUtils.parseDurationMinutes("1", DurationUtils.DefaultUnit.HOURS))

        assertEquals(30, DurationUtils.parseDurationMinutes("0.5", DurationUtils.DefaultUnit.HOURS))
        assertEquals(30, DurationUtils.parseDurationMinutes("0,5", DurationUtils.DefaultUnit.HOURS))
        assertEquals(450, DurationUtils.parseDurationMinutes("7.5", DurationUtils.DefaultUnit.HOURS))
        assertEquals(450, DurationUtils.parseDurationMinutes("7,5", DurationUtils.DefaultUnit.HOURS))

        assertEquals(18, DurationUtils.parseDurationMinutes("0.3h", DurationUtils.DefaultUnit.HOURS))
        assertEquals(18, DurationUtils.parseDurationMinutes("0,3h", DurationUtils.DefaultUnit.HOURS))
        assertEquals(90, DurationUtils.parseDurationMinutes("1.5h", DurationUtils.DefaultUnit.HOURS))

        assertEquals(30, DurationUtils.parseDurationMinutes("30m", DurationUtils.DefaultUnit.HOURS))
        assertEquals(450, DurationUtils.parseDurationMinutes("450m", DurationUtils.DefaultUnit.HOURS))
        assertEquals(420, DurationUtils.parseDurationMinutes("7h", DurationUtils.DefaultUnit.HOURS))
        assertEquals(450, DurationUtils.parseDurationMinutes("7h 30m", DurationUtils.DefaultUnit.HOURS))
        assertEquals(450, DurationUtils.parseDurationMinutes("7h30m", DurationUtils.DefaultUnit.HOURS))

        assertEquals(-1, DurationUtils.parseDurationMinutes("abc", DurationUtils.DefaultUnit.HOURS))
        assertEquals(-1, DurationUtils.parseDurationMinutes(null, DurationUtils.DefaultUnit.HOURS))
        assertEquals(-1, DurationUtils.parseDurationMinutes("  ", DurationUtils.DefaultUnit.HOURS))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0", DurationUtils.DefaultUnit.HOURS))
    }

    @Test
    fun testParseDurationMinutesBoundaryValues() {
        // Fractions that round down to zero minutes are rejected
        assertEquals(-1, DurationUtils.parseDurationMinutes("0.4"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0,4"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0.4m"))

        // Zero components are rejected in compound patterns
        assertEquals(-1, DurationUtils.parseDurationMinutes("0h0m"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0m30s"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0h30s"))
        assertEquals(-1, DurationUtils.parseDurationMinutes("0h0m30s"))

        // The largest representable minute value is still accepted
        assertEquals(Int.MAX_VALUE, DurationUtils.parseDurationMinutes("2147483647"))
        assertEquals(Int.MAX_VALUE, DurationUtils.parseDurationMinutes("35791394h7m"))
        assertEquals(Int.MAX_VALUE, DurationUtils.parseDurationMinutes("2147483647m59s"))

        assertEquals("59m", DurationUtils.formatDurationString(59))
        assertEquals("0m", DurationUtils.formatDurationString(0))
    }
}
