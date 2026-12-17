package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.AwayCount
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwayCountTest {
    private val away = AwayCount()

    @Test fun onlyAFewSecondsInARowCount() {
        repeat(19) { assertFalse("the file picker closing", away.look(on = false)) }
        assertFalse("back: starts again", away.look(on = true))
        repeat(19) { assertFalse(away.look(on = false)) }
        assertTrue("closed", away.look(on = false))
    }
}
