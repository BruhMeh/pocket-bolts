package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.PageGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGuardTest {
    @Test fun aClickWaitsForFocusToSettleOnTheNewPage() {
        // Focus lands 120 ms after the change: a click waits 350 ms from then.
        assertTrue(PageGuard.tooEarly(now = 1_100, changedAt = 1_000, placedAt = 1_120))
        assertTrue(PageGuard.tooEarly(now = 1_469, changedAt = 1_000, placedAt = 1_120))
        assertFalse(PageGuard.tooEarly(now = 1_470, changedAt = 1_000, placedAt = 1_120))
        // Before focus lands, and on a page that places none: the cap, never a dead A.
        assertTrue(PageGuard.tooEarly(now = 1_050, changedAt = 1_000, placedAt = null))
        assertFalse(PageGuard.tooEarly(now = 1_500, changedAt = 1_000, placedAt = null))
        // Focus placed for the page before (older than the change) does not count.
        assertFalse(PageGuard.tooEarly(now = 1_500, changedAt = 1_000, placedAt = 900))
        // Long after any change: nothing waits.
        assertFalse(PageGuard.tooEarly(now = 60_000, changedAt = 1_000, placedAt = 1_120))
    }

    @Test fun onlyFocusPlacedWhileTheChangeIsFreshCounts() {
        PageGuard.changed(now = 10_000)
        PageGuard.placed(now = 10_120)
        assertTrue(PageGuard.tooEarly(10_400))
        assertFalse(PageGuard.tooEarly(10_470))
        // A focus move well after the change (the person moving on the page) starts no new wait.
        PageGuard.placed(now = 20_000)
        assertFalse(PageGuard.tooEarly(20_100))
    }

    @Test fun aDpadMoveAfterFocusLandedEndsTheWait() {
        PageGuard.changed(now = 30_000)
        // Before focus lands a move changes nothing: the page has not been seen.
        PageGuard.moved()
        assertTrue(PageGuard.tooEarly(30_100))
        PageGuard.placed(now = 30_120)
        assertTrue(PageGuard.tooEarly(30_200))
        // Down, then A at once: the A counts, and the focus the move placed starts no new wait.
        PageGuard.moved()
        PageGuard.placed(now = 30_210)
        assertFalse(PageGuard.tooEarly(30_220))
        assertTrue(PageGuard.seen(changedAt = 1_000, placedAt = 1_120))
        assertFalse(PageGuard.seen(changedAt = 1_000, placedAt = 900))
        assertFalse(PageGuard.seen(changedAt = 1_000, placedAt = null))
    }

    @Test fun aReleaseIsJudgedByWhenItsPressBegan() {
        // The second A pressed on the rail 100 ms after the first: focus lands in the page at 1 120, the release comes at 1 180.
        // Judged by its down time it is too early, so it is used up and does not press the page's first control.
        assertTrue(PageGuard.tooEarly(now = 1_100, changedAt = 1_000, placedAt = 1_120))
        // A press that began after the wait clicks on its release.
        assertFalse(PageGuard.tooEarly(now = 1_480, changedAt = 1_000, placedAt = 1_120))
    }
}
