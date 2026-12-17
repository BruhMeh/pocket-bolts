package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.EdenFirmwareWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EdenFirmwareWatchTest {
    private val watch = EdenFirmwareWatch()
    private fun progress() = watch.look(dialog = true, ok = false)
    private fun nothing() = watch.look(dialog = false, ok = false)

    @Test fun endsSoonAfterTheProgressDialogCloses() {
        repeat(3) { assertNull("not shown yet", nothing()) }
        repeat(400) { assertNull("installing", progress()) }
        repeat(3) { assertNull(nothing()) }
        assertEquals(true, nothing())
    }

    @Test fun aRefusalOpensJustAfterTheProgressCloses() {
        progress()
        assertNull("the gap between the two dialogs is not the end", nothing())
        assertEquals(false, watch.look(dialog = true, ok = true))
    }

    @Test fun anInstallTooFastToSeeEndsToo() {
        repeat(19) { assertNull(nothing()) }
        assertEquals(true, nothing())
    }
}
