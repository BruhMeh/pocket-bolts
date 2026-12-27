package com.brumeh.pocketbolts

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestOnlyTest {
    @Test fun theLaterRefreshWinsOverAnEarlierSlowOne() = runBlocking {
        val reads = LatestOnly()
        val shown = mutableListOf<String>()
        val slow = async { reads.run({ delay(200); "before the setup" }) { shown += it } }
        delay(20)
        val fast = async { reads.run({ delay(10); "after the setup" }) { shown += it } }
        slow.await(); fast.await()
        assertEquals(listOf("after the setup"), shown)
        // Alone, a read is shown.
        reads.run({ "again" }) { shown += it }
        assertEquals(listOf("after the setup", "again"), shown)
    }
}
