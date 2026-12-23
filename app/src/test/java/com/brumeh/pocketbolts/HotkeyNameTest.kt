package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.Hotkeys
import com.brumeh.pocketbolts.controls.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HotkeyNameTest {
    @Test fun beforeAnyMappingOnlyASureKeycodeIsNamed() {
        // Nothing captured yet: Start's keycode names it, not "button 108".
        assertEquals(Role.START, Hotkeys.hotkeyRole(Bind.key(108), emptyMap()))
        assertEquals(Role.SELECT, Hotkeys.hotkeyRole(Bind.key(109), emptyMap()))
        assertEquals(Role.R3, Hotkeys.hotkeyRole(Bind.key(107), emptyMap()))
        // A face button's keycode says nothing sure about where it sits on this pad; an axis neither.
        assertNull(Hotkeys.hotkeyRole(Bind.key(96), emptyMap()))
        assertNull(Hotkeys.hotkeyRole(Bind.axis(9), emptyMap()))
    }

    @Test fun theCapturedMappingWins() {
        // This pad sends 108 from the button the person mapped as Select.
        assertEquals(Role.SELECT, Hotkeys.hotkeyRole(Bind.key(108), mapOf(Role.SELECT to Bind.key(108))))
        assertEquals(Role.SOUTH, Hotkeys.hotkeyRole(Bind.key(96), mapOf(Role.SOUTH to Bind.key(96))))
    }
}
