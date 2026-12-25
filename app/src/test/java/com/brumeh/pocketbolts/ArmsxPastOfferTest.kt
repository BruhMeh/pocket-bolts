package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.ArmsxGuide
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ArmsxPastOfferTest {
    /** The driver offer's answers in order (true: it was up and was closed), then never up again. */
    private fun offer(vararg up: Boolean): () -> Boolean { val left = ArrayDeque(up.toList()); return { left.removeFirstOrNull() ?: false } }

    @Test fun aStepTheOfferCoveredRunsAgain() = runBlocking {
        // Not up before the first try, up after it (its tap was lost, it found nothing), closed: the second try finds it.
        var tries = 0
        val found = ArmsxGuide.pastOffer(offer(false, true)) { tries++; if (tries == 2) "row" else null }
        assertEquals("row" to 2, found to tries)
    }

    @Test fun nothingFoundWithNoOfferIsTheAnswerAtOnce() = runBlocking {
        var tries = 0
        assertEquals(null, ArmsxGuide.pastOffer(offer()) { tries++; null })
        assertEquals(1, tries)
    }

    @Test fun aFoundStepIsKeptEvenIfTheOfferComesAfter() = runBlocking {
        var tries = 0
        assertEquals("row", ArmsxGuide.pastOffer(offer(false, true)) { tries++; "row" })
        assertEquals(1, tries)
    }

    @Test fun anOfferThatKeepsComingStopsAfterThreeTries() = runBlocking {
        var tries = 0
        assertEquals(null, ArmsxGuide.pastOffer({ true }) { tries++; null })
        assertEquals(3, tries)
    }
}
