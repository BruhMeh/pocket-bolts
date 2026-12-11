package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.retap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RetapTest {
    @Test fun tapsAgainUntilTheUiTakesIt() = runBlocking {
        // PPSSPP's welcome screen ignores the first two taps (its UI is not built yet), takes the third.
        var taps = 0
        val ok = retap(7, 50, { taps++ }, { true }) { taps >= 3 }
        assertEquals(true, ok)
        assertEquals(3, taps)
    }

    @Test fun givesUpAfterItsTries() = runBlocking {
        var taps = 0
        assertEquals(false, retap(4, 10, { taps++ }, { true }) { false })
        assertEquals(4, taps)
    }

    @Test fun neverTapsAgainOnceTheScreenMovedOn() = runBlocking {
        // A tap that worked but whose effect is not seen yet: the next screen is up, so no second tap there.
        var taps = 0
        assertEquals(false, retap(5, 10, { taps++ }, { false }) { false })
        assertEquals(1, taps)
    }

    @Test fun anEffectThatShowsLateInTheSettleTimeCounts() = runBlocking {
        // The ini PPSSPP saves after the memory stick OK can take a moment: no repeat tap meanwhile.
        var taps = 0
        val start = System.currentTimeMillis()
        assertEquals(true, retap(3, 2_000, { taps++ }, { true }) { System.currentTimeMillis() - start > 600 })
        assertEquals(1, taps)
    }
}
