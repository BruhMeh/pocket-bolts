package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.HotkeyAction
import com.brumeh.pocketbolts.controls.Hotkeys
import com.brumeh.pocketbolts.controls.Role
import com.brumeh.pocketbolts.emulators.Azahar
import com.brumeh.pocketbolts.emulators.Ini
import com.brumeh.pocketbolts.emulators.Ppsspp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandaloneHotkeysTest {
    // L1 102, R1 103, Select 109, Start 108, L2 on an axis.
    private val autoconfig = """
        input_b_btn = "97"
        input_a_btn = "96"
        input_l_btn = "102"
        input_r_btn = "103"
        input_l2_axis = "+8"
        input_select_btn = "109"
        input_start_btn = "108"
    """.trimIndent()

    private val controls = "\uFEFF[ControlMapping]\nUp = 10-19\nSave State = 1-131\n"

    @Test fun ppssppGetsChordsHotkeyButtonFirst() {
        val values = Ppsspp.hotkeys(controls, autoconfig, null, Hotkeys.DEFAULTS)!!
        assertEquals(
            mapOf("Save State" to "10-109:10-103", "Load State" to "10-109:10-102", "Exit App" to "10-109:10-108"),
            values.getValue("ControlMapping"),
        )
        // The user's other lines stay; ours replace the old Save State.
        val out = Ini.merge(controls, values)
        assertEquals("10-19", Ini.section(out, "ControlMapping")["Up"])
        assertEquals("10-109:10-103", Ini.section(out, "ControlMapping")["Save State"])
    }

    @Test fun ppssppIsLeftAloneUntilItWroteItsOwnMapping() {
        // A [ControlMapping] of ours alone would drop PPSSPP's default for every other button.
        assertNull(Ppsspp.hotkeys("", autoconfig, null, Hotkeys.DEFAULTS))
        assertNull(Ppsspp.hotkeys("[General]\nx = 1\n", autoconfig, null, Hotkeys.DEFAULTS))
    }

    @Test fun azaharGetsAnEnableButtonAndOnePerAction() {
        val c = Azahar.hotkeys(autoconfig, 110, Hotkeys.DEFAULTS)!!.getValue("Controls")
        assertEquals("engine:gamepad,code:110", c["hotkey_enable"])
        assertEquals("engine:gamepad,code:103", c["hotkey_quicksave"])
        assertEquals("engine:gamepad,code:102", c["hotkey_quickload"])
        assertEquals("engine:gamepad,code:108", c["hotkey_close"])
    }

    @Test fun noButtonClearsAnAxisButtonLeavesTheEmulatorsOwn() {
        val combos = Hotkeys.DEFAULTS + mapOf(HotkeyAction.QUIT to null, HotkeyAction.SAVE_STATE to Role.L2)
        val c = Azahar.hotkeys(autoconfig, null, combos)!!.getValue("Controls")
        assertEquals("", c["hotkey_close"])
        assertEquals(false, "hotkey_quicksave" in c)
        assertEquals("engine:gamepad,code:102", c["hotkey_quickload"])
        val p = Ppsspp.hotkeys(controls, autoconfig, null, combos)!!.getValue("ControlMapping")
        assertEquals("", p["Exit App"])
        assertEquals(false, "Save State" in p)
    }

    @Test fun noHotkeyButtonByKeycodeWritesNothing() {
        assertNull(Azahar.hotkeys("input_l_btn = \"102\"", null, Hotkeys.DEFAULTS))
    }
}
