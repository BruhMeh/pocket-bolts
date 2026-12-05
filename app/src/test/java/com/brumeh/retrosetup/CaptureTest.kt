package com.brumeh.retrosetup

import com.brumeh.retrosetup.controls.Bind
import com.brumeh.retrosetup.controls.Capture
import com.brumeh.retrosetup.controls.CaptureResult
import com.brumeh.retrosetup.controls.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    @Test fun hatKeysAndTriggerAxesAreRecordedInOrder() {
        val c = Capture(listOf(Role.UP, Role.SOUTH, Role.L2, Role.R2))
        assertEquals(CaptureResult.RECORDED, c.onHat(0f, -1f))
        assertEquals(CaptureResult.RECORDED, c.onKey(96))
        assertEquals(CaptureResult.RECORDED, c.onAxis(23, 1f))   // BRAKE
        // Still held: no new press until it comes back.
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 0.9f))
        assertEquals(CaptureResult.RECORDED, c.onAxis(22, 1f))   // GAS
        assertTrue(c.done)
        assertEquals(Bind("h0up"), c.binds[Role.UP])
        assertEquals(Bind("+8"), c.binds[Role.L2])
        assertEquals(Bind("+9"), c.binds[Role.R2])
    }

    @Test fun sticksAndTriggersOutsideTriggerStepsAreIgnored() {
        val c = Capture(listOf(Role.SOUTH, Role.L2))
        assertEquals(CaptureResult.IGNORED, c.onAxis(0, 1f))     // stick X
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 1f))    // trigger on a face step
        assertEquals(Role.SOUTH, c.current)
    }

    @Test fun duplicatePressIsRejectedAndBackUndoes() {
        val c = Capture(listOf(Role.SOUTH, Role.EAST))
        c.onKey(96)
        assertEquals(CaptureResult.DUPLICATE, c.onKey(96))
        assertEquals(Role.EAST, c.current)
        c.back()
        assertEquals(Role.SOUTH, c.current)
        assertFalse(Role.SOUTH in c.binds)
    }

    @Test fun stickClicksOnlyWithSticks() {
        assertFalse(Role.L3 in Capture.rolesFor(leftStick = false, rightStick = false))
        assertTrue(Role.R3 in Capture.rolesFor(leftStick = true, rightStick = true))
    }
}
