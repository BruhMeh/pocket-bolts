package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.wholeInView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalTest {
    @Test fun onlyAControlWholeInViewKeepsThePageStill() {
        // A 72 px button in a 600 px list (the list ends above the hint bar).
        assertTrue("whole", wholeInView(400f, 72f, 600f))
        assertTrue("touching the bottom edge", wholeInView(528f, 72f, 600f))
        assertFalse("one pixel cut at the bottom", wholeInView(529f, 72f, 600f))
        assertFalse("half shows", wholeInView(564f, 72f, 600f))
        assertFalse("wholly below", wholeInView(700f, 72f, 600f))
        assertFalse("cut at the top", wholeInView(-1f, 72f, 600f))
        // Taller than the list: never whole, so it scrolls as today.
        assertFalse(wholeInView(0f, 900f, 600f))
    }

    @Test fun wholeCountsTheRingDrawnOutsideTheControl() {
        // A ring reaching 10 px past the control: at the bottom edge the control fits but its ring would be cut.
        assertFalse(wholeInView(528f, 72f, 600f, reach = 10f))
        assertTrue(wholeInView(518f, 72f, 600f, reach = 10f))
        assertFalse("ring cut at the top", wholeInView(5f, 72f, 600f, reach = 10f))
        assertTrue(wholeInView(10f, 72f, 600f, reach = 10f))
    }
}
