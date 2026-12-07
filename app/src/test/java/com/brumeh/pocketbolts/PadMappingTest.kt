package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.PadMapping
import com.brumeh.pocketbolts.controls.Role
import com.brumeh.pocketbolts.controls.sameDevice
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadMappingTest {
    // AYANEO Controller: hat D-pad, analog triggers on BRAKE/GAS, two sticks.
    private val aya = PadMapping(
        deviceName = "AYANEO Controller", vendorId = 0x4001, productId = 0x0428,
        binds = linkedMapOf(
            Role.UP to Bind.hat("up"), Role.SOUTH to Bind.key(96), Role.EAST to Bind.key(97),
            Role.NORTH to Bind.key(100), Role.L1 to Bind.key(102), Role.R1 to Bind.key(103),
            Role.L2 to Bind.axis(8), Role.R2 to Bind.axis(9), Role.SELECT to Bind.key(109), Role.START to Bind.key(108),
        ),
        leftStick = true, rightStick = true,
    )

    @Test fun autoconfigUsesRetroPadNamesAndAxisSuffix() {
        val v = RetroArchCfg.parse(aya.autoconfig())
        assertEquals("16385", v["input_vendor_id"])
        assertEquals("96", v["input_b_btn"])       // bottom = RetroPad B
        assertEquals("97", v["input_a_btn"])       // right = RetroPad A
        assertEquals("+9", v["input_r2_axis"])
        assertEquals("h0up", v["input_up_btn"])
        assertEquals("-3", v["input_r_y_minus_axis"])
    }

    @Test fun mappedStickDirectionsReplaceTheDefaults() {
        val m = aya.copy(binds = aya.binds + mapOf(Role.LS_UP to Bind.axis(1, positive = false), Role.LS_DOWN to Bind.axis(1)))
        val text = m.autoconfig()
        val v = RetroArchCfg.parse(text)
        assertEquals("-1", v["input_l_y_minus_axis"])
        assertEquals("+1", v["input_l_y_plus_axis"])
        assertEquals(1, Regex("input_l_y_minus_axis").findAll(text).count())
        assertEquals("+2", v["input_r_x_plus_axis"])   // right stick not mapped: defaults
    }

    @Test fun hotkeysUseAxisKeysForAnalogTriggers() {
        val h = aya.hotkeys()
        assertEquals("109", h["input_enable_hotkey_btn"])
        assertEquals("100", h["input_menu_toggle_btn"])
        assertEquals("nul", h["input_toggle_fast_forward_btn"])
        assertEquals("+9", h["input_toggle_fast_forward_axis"])
        assertEquals("h0up", h["input_fps_toggle_btn"])
        assertEquals("true", h["menu_swap_ok_cancel_buttons"])
    }

    @Test fun customHotkeyButtonReplacesSelect() {
        assertEquals("3", aya.copy(hotkey = Bind.key(3)).hotkeys()["input_enable_hotkey_btn"])
    }

    @Test fun androidAxesMapToRetroArchIndices() {
        assertEquals(9, Bind.raAxis(22))  // GAS
        assertEquals(8, Bind.raAxis(23))  // BRAKE
        assertEquals(2, Bind.raAxis(11))  // Z
        assertEquals(null, Bind.raAxis(15)) // HAT_X is read as the hat, not an axis
    }

    @Test fun officialProfileOfTheSamePadIsDetected() {
        assertTrue(sameDevice("input_device = \"Other\"\ninput_vendor_id = \"16385\"\ninput_product_id = \"1064\"\n", aya))
        assertTrue(sameDevice("input_device = \"AYANEO Controller\"\n", aya))
        assertFalse(sameDevice("input_device = \"Xbox\"\ninput_vendor_id = \"1118\"\ninput_product_id = \"654\"\n", aya))
    }

    @Test fun fileNameIsSafe() {
        assertEquals("PocketBolts_Microsoft_X_box_360_pad.cfg", aya.copy(deviceName = "Microsoft X-box 360 pad").fileName())
    }

    @Test fun triggerAxisIsWrittenNextToItsKey() {
        val m = PadMapping("Pad", 1, 2, mapOf(Role.L2 to Bind("104"), Role.R2 to Bind("+9")), false, false,
            analog = mapOf(Role.L2 to Bind("+8"), Role.R2 to Bind("+7")))
        val v = RetroArchCfg.parse(m.autoconfig())
        assertEquals("104", v["input_l2_btn"])
        assertEquals("+8", v["input_l2_axis"])
        assertEquals("+9", v["input_r2_axis"]) // already an axis: the extra one is not written
    }
}
