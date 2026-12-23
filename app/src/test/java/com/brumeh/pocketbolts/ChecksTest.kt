package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecksTest {
    private val hour = 3_600_000L
    private val now = 1_700_000_000_000L

    @Test fun onlyAnAnsweredCheckCountsAsChecked() {
        // Answered half an hour ago: the hourly check waits.
        assertFalse(Checks.mayAsk(now, checkedAt = now - hour / 2, maxAge = hour, retryAt = 0))
        // A failed check sets no checked time: once its short retry is past, it asks again, not an hour later.
        val retry = Checks.retryAt(now, java.io.IOException("offline"))
        assertEquals(now + Checks.RETRY_MS, retry)
        assertFalse(Checks.mayAsk(now + 60_000, checkedAt = 0, maxAge = hour, retryAt = retry))
        assertTrue(Checks.mayAsk(now + Checks.RETRY_MS, checkedAt = 0, maxAge = hour, retryAt = retry))
    }

    @Test fun githubsLimitWaitsForItsReset() {
        val reset = now / 1000 + 40 * 60
        assertEquals(reset * 1000, Checks.retryAt(now, GithubLimit(reset)))
        // Wrapped in another failure too.
        assertEquals(reset * 1000, Checks.retryAt(now, IllegalStateException("check", GithubLimit(reset))))
        assertFalse(Checks.mayAsk(now + 30 * 60_000, checkedAt = 0, maxAge = hour, retryAt = reset * 1000))
        // A reset already past: no wait beyond now.
        assertEquals(now, Checks.retryAt(now, GithubLimit(now / 1000 - 10)))
    }
}
