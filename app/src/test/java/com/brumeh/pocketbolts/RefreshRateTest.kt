package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.RefreshRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefreshRateTest {
    /** [n] vsync timestamps [periodNs] apart, with a little jitter and the listed frames missed. */
    private fun vsyncs(periodNs: Long, n: Int = 91, missed: Set<Int> = emptySet()): List<Long> {
        var t = 1_000_000_000L
        return (0 until n).map { i ->
            t += periodNs * (if (i in missed) 2 else 1)
            t + if (i % 2 == 0) 40_000 else -40_000
        }
    }

    @Test fun microClassicPanelGetsItsRealRate() {
        // 16.485 ms vsync while Android reports 60.0
        assertEquals("60.661", RefreshRate.configValue(vsyncs(16_485_000), 60f))
    }

    @Test fun missedFramesDoNotSkewTheRate() {
        assertEquals("60.661", RefreshRate.configValue(vsyncs(16_485_000, missed = setOf(10, 40, 70)), 60f))
    }

    @Test fun closeToTheReportedRateLeavesRetroArchAlone() {
        assertNull(RefreshRate.configValue(vsyncs(16_706_000), 60f)) // 59.858 Hz
        assertNull(RefreshRate.configValue(vsyncs(16_667_000), 60f))
    }

    @Test fun highRefreshModesAreLeftAlone() {
        assertNull(RefreshRate.configValue(vsyncs(8_250_000), 120f))
    }

    @Test fun aMeasurementFromAnotherModeIsIgnored() {
        // Bolts' window at 90 Hz while the panel reports 60
        assertNull(RefreshRate.configValue(vsyncs(11_111_000), 60f))
    }

    @Test fun tooFewOrIrregularFramesGiveNothing() {
        assertNull(RefreshRate.configValue(vsyncs(16_485_000, n = 10), 60f))
        val irregular = (0 until 90).runningFold(0L) { t, i -> t + listOf(16_000_000L, 25_000_000L, 33_000_000L)[i % 3] }
        assertNull(RefreshRate.configValue(irregular, 60f))
    }
}
