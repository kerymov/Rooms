package com.kerymov.ui_room.utils

import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class TimeFormattingTest {

    @Test
    fun `formatTimeFromMills is independent of device timezone for durations over 1 hour`() {
        val originalTz = TimeZone.getDefault()
        try {
            val oneHourTwoMinThreeSec = 3_600_000L + 120_000L + 3_450L

            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val utcFormatted = oneHourTwoMinThreeSec.formatTimeFromMills()

            TimeZone.setDefault(TimeZone.getTimeZone("GMT+05:00"))
            val plusFiveFormatted = oneHourTwoMinThreeSec.formatTimeFromMills()

            TimeZone.setDefault(TimeZone.getTimeZone("GMT-08:00"))
            val minusEightFormatted = oneHourTwoMinThreeSec.formatTimeFromMills()

            assertEquals("1:02:03.45", utcFormatted)
            assertEquals("1:02:03.45", plusFiveFormatted)
            assertEquals("1:02:03.45", minusEightFormatted)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `formatRawStringTimeToMills parses typing input accurately`() {
        assertEquals(0L, "".formatRawStringTimeToMills())
        assertEquals(50L, "5".formatRawStringTimeToMills())
        assertEquals(1_230L, "123".formatRawStringTimeToMills())
        assertEquals(10_500L, "1050".formatRawStringTimeToMills())
        assertEquals(72_340L, "11234".formatRawStringTimeToMills())
    }

    @Test
    fun `resultInWcaNotation formats NO_PENALTY, PLUS_TWO, and DNF`() {
        assertEquals("9.83", resultInWcaNotation(9_830L, PenaltyUi.NO_PENALTY))
        assertEquals("11.83+", resultInWcaNotation(11_830L, PenaltyUi.PLUS_TWO))
        assertEquals("DNF(9.83)", resultInWcaNotation(9_830L, PenaltyUi.DNF))
    }
}
