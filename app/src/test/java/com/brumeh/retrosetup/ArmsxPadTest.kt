package com.brumeh.retrosetup

import com.brumeh.retrosetup.emulators.ArmsxPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArmsxPadTest {
    // A pad whose right button sends BUTTON_A (Nintendo layout), D-pad on a hat, L2 on an axis.
    private val autoconfig = """
        input_b_btn = "97"
        input_a_btn = "96"
        input_y_btn = "100"
        input_x_btn = "99"
        input_l_btn = "102"
        input_r_btn = "103"
        input_l2_axis = "+8"
        input_r2_btn = "105"
        input_select_btn = "109"
        input_start_btn = "108"
        input_up_btn = "h0up"
    """.trimIndent()

    @Test fun buttonsFollowPositions() {
        val b = ArmsxPad.buttons(autoconfig)
        assertEquals(97, b["pad.map.cross"])
        assertEquals(96, b["pad.map.circle"])
        assertEquals(99, b["pad.map.triangle"])
        // Hat and axis binds keep ARMSX's defaults.
        assertFalse("pad.map.dpad_up" in b)
        assertFalse("pad.map.l2" in b)
    }

    @Test fun hotkeysAreCombosWithSelect() {
        val h = ArmsxPad.hotkeys(autoconfig, null)
        assertEquals(99, h["pad.menu.keycode"])
        assertEquals(109, h["pad.menu.keycode.mod"])
        assertEquals(108, h["pad.quitapp.keycode"])
        assertEquals(103, h["pad.savestate.keycode"])
        assertEquals(105, h["pad.fastforwardtoggle.keycode"])
        assertFalse("pad.rewind.keycode" in h)
    }

    @Test fun chosenHotkeyButtonIsTheModifier() {
        val h = ArmsxPad.hotkeys(autoconfig, 110)
        assertEquals(110, h["pad.savestate.keycode.mod"])
    }

    @Test fun prefsAndProfile() {
        val xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <int name=\"pad.map.cross\" value=\"96\" />\n</map>\n"
        val out = ArmsxPad.apply(xml, autoconfig, null)
        assertTrue("<int name=\"pad.map.cross\" value=\"97\" />" in out)
        assertTrue("<int name=\"pad.menu.keycode.mod\" value=\"109\" />" in out)
        val json = ArmsxPad.profile("Bolts", autoconfig)
        assertTrue(json.startsWith("{\"name\":\"Bolts\",\"values\":{"))
        assertTrue("\"pad.map.cross\":97" in json)
    }

    @Test fun armsx1AnalogToggleIsHotkeyPlusY() {
        val h = ArmsxPad.hotkeys(autoconfig, null, analogToggle = true)
        assertEquals(100, h["pad.map.analog"])
        assertEquals(109, h["pad.map.analog.mod"])
        // Y is no other hotkey's button.
        assertEquals(1, h.filterKeys { !it.endsWith(".mod") }.values.count { it == 100 })
        assertFalse("pad.map.analog" in ArmsxPad.hotkeys(autoconfig, null))
        val out = ArmsxPad.apply("<map>\n</map>\n", autoconfig, 110, analogToggle = true)
        assertTrue("<int name=\"pad.map.analog\" value=\"100\" />" in out)
        assertTrue("<int name=\"pad.map.analog.mod\" value=\"110\" />" in out)
    }
}
