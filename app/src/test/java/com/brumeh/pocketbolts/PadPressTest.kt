package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.PadPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PadPressTest {
    private val dump = """
Event Hub State:
  BuiltInKeyboardId: -2
  Devices:
    1: AYANEO Controller aya_haptic
      Classes: VIBRATOR
      Path: /dev/input/event9
      KeyLayoutFile: 
    2: AYANEO Controller
      Classes: KEYBOARD | GAMEPAD | JOYSTICK | EXTERNAL
      Path: /dev/input/event8
      KeyLayoutFile: /system/usr/keylayout/Generic.kl
    3: gpio-keys
      Classes: KEYBOARD
      Path: /dev/input/event2
      KeyLayoutFile: /system/usr/keylayout/gpio-keys.kl
Input Reader State:
"""

    @Test fun findsTheGamepadNode() {
        assertEquals(listOf(PadPress.Pad("/dev/input/event8", "/system/usr/keylayout/Generic.kl")), PadPress.pads(dump))
    }

    @Test fun scanCodeFromKeyLayout() {
        val kl = "key 304   BUTTON_A\nkey 305   BUTTON_B\nkey 3051  BUTTON_BX\n"
        assertEquals(305, PadPress.scanCode(kl, "BUTTON_B"))
        assertNull(PadPress.scanCode(kl, "BUTTON_X"))
    }
}
