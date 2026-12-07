package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.Capture
import com.brumeh.pocketbolts.controls.CaptureResult
import com.brumeh.pocketbolts.controls.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    private fun Capture.tap(key: Int) = onKeyDown(key).also { onKeyUp(key) }

    @Test fun hatKeysAndTriggerAxesAreRecordedInOrder() {
        val c = Capture(listOf(Role.UP, Role.SOUTH, Role.L2, Role.R2))
        assertEquals(CaptureResult.RECORDED, c.onHat(0f, -1f))
        c.onHat(0f, 0f)
        assertEquals(CaptureResult.RECORDED, c.tap(96))
        assertEquals(CaptureResult.RECORDED, c.onAxis(23, 1f))   // BRAKE
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 0.9f))  // still held
        c.onAxis(23, 0f)
        assertEquals(CaptureResult.RECORDED, c.onAxis(22, 1f))   // GAS
        assertTrue(c.done)
        assertEquals(Bind("h0up"), c.binds[Role.UP])
        assertEquals(Bind("+8"), c.binds[Role.L2])
        assertEquals(Bind("+9"), c.binds[Role.R2])
    }

    // AYANEO L2 sends BRAKE, the LTRIGGER copy Android adds and BUTTON_L2 in one press.
    @Test fun oneTriggerPressFillsOneStep() {
        val c = Capture(listOf(Role.L2, Role.R2, Role.L3))
        assertEquals(CaptureResult.RECORDED, c.onAxis(17, 1f))   // LTRIGGER first in our loop
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 1f))    // BRAKE, same press
        assertEquals(CaptureResult.IGNORED, c.onKeyDown(104))    // BUTTON_L2, same press
        assertEquals(Role.R2, c.current)
        c.onKeyUp(104); c.onAxis(17, 0f); c.onAxis(23, 0f)
        assertEquals(CaptureResult.RECORDED, c.onAxis(22, 1f))   // R2 after release
        assertEquals(Role.L3, c.current)
    }

    @Test fun stickDirectionsUseTheirSign() {
        val c = Capture(listOf(Role.LS_UP, Role.LS_RIGHT, Role.RS_DOWN))
        assertEquals(CaptureResult.RECORDED, c.onAxis(1, -1f))   // Y up
        c.onAxis(1, 0f)
        assertEquals(CaptureResult.RECORDED, c.onAxis(0, 1f))    // X right
        c.onAxis(0, 0f)
        assertEquals(CaptureResult.RECORDED, c.onAxis(14, 1f))   // RZ down
        assertEquals(Bind("-1"), c.binds[Role.LS_UP])
        assertEquals(Bind("+0"), c.binds[Role.LS_RIGHT])
        assertEquals(Bind("+3"), c.binds[Role.RS_DOWN])
    }

    @Test fun sticksAndTriggersOutsideTheirStepsAreIgnored() {
        val c = Capture(listOf(Role.SOUTH, Role.L2))
        assertEquals(CaptureResult.IGNORED, c.onAxis(0, 1f))     // stick on a face step
        c.onAxis(0, 0f)
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 1f))    // trigger on a face step
        assertEquals(Role.SOUTH, c.current)
    }

    @Test fun duplicatePressIsRejectedAndBackUndoes() {
        val c = Capture(listOf(Role.SOUTH, Role.EAST))
        c.tap(96)
        assertEquals(CaptureResult.DUPLICATE, c.tap(96))
        assertEquals(Role.EAST, c.current)
        c.back()
        assertEquals(Role.SOUTH, c.current)
        assertFalse(Role.SOUTH in c.binds)
    }

    @Test fun stickStepsOnlyWithSticks() {
        val none = Capture.rolesFor(leftStick = false, rightStick = false)
        assertFalse(Role.L3 in none || Role.LS_UP in none || Role.RS_LEFT in none)
        val both = Capture.rolesFor(leftStick = true, rightStick = true)
        assertTrue(Role.R3 in both && Role.LS_DOWN in both)
    }

    @Test fun noLeftStickDropsItsStepsWhereTheUserIs() {
        val c = Capture(listOf(Role.START, Role.LS_UP, Role.LS_DOWN, Role.L3, Role.RS_UP))
        c.tap(108)
        assertEquals(Role.LS_UP, c.current)
        c.dropSide('l')
        assertEquals(Role.RS_UP, c.current)
        assertEquals(listOf(Role.START, Role.RS_UP), c.roles)
        assertEquals(Bind.key(108), c.binds[Role.START])
    }

    // AYANEO order: BUTTON_L2 arrives first, then BRAKE and its LTRIGGER copy, in one press.
    @Test fun triggerAxisFirstStillKeepsTheKey() {
        val c = Capture(listOf(Role.L2, Role.R2))
        c.tap(104)
        assertEquals(CaptureResult.RECORDED, c.onAxis(22, 1f))
        assertEquals(CaptureResult.IGNORED, c.onKeyDown(105))
        c.onKeyUp(105); c.onAxis(22, 0f)
        assertEquals(Bind("105"), c.binds[Role.R2])
        assertEquals(Bind("+9"), c.analog[Role.R2])
    }

    @Test fun triggerKeyKeepsTheAxisOfTheSamePress() {
        val c = Capture(listOf(Role.L2, Role.R2, Role.SOUTH))
        assertEquals(CaptureResult.RECORDED, c.onKeyDown(104))
        assertEquals(CaptureResult.IGNORED, c.onAxis(23, 1f))
        assertEquals(CaptureResult.IGNORED, c.onAxis(17, 1f))
        c.onKeyUp(104); c.onAxis(23, 0f); c.onAxis(17, 0f)
        assertEquals(Bind("104"), c.binds[Role.L2])
        assertEquals(Bind("+8"), c.analog[Role.L2])
        // A pad whose R2 is only a key gets no axis, and a later stray axis does not attach to it.
        assertEquals(CaptureResult.RECORDED, c.tap(105))
        c.onAxis(23, 1f); c.onAxis(23, 0f)
        assertEquals(null, c.analog[Role.R2])
        c.back()
        assertEquals(Role.R2, c.current)
        c.back()
        assertEquals(null, c.analog[Role.L2])
    }
}
