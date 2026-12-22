package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.ControlsUi
import com.brumeh.pocketbolts.controls.HotkeyStore
import com.brumeh.pocketbolts.controls.HotkeyAction
import com.brumeh.pocketbolts.controls.HotkeyAction.FAST_FORWARD
import com.brumeh.pocketbolts.controls.HotkeyAction.LOAD_STATE
import com.brumeh.pocketbolts.controls.HotkeyAction.MENU
import com.brumeh.pocketbolts.controls.HotkeyAction.QUIT
import com.brumeh.pocketbolts.controls.HotkeyAction.SAVE_STATE
import com.brumeh.pocketbolts.controls.HotkeyAction.SCREENSHOT
import com.brumeh.pocketbolts.controls.Hotkeys
import com.brumeh.pocketbolts.controls.PadMapping
import com.brumeh.pocketbolts.controls.Role
import com.brumeh.pocketbolts.emulators.ArmsxPad
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.controls.keyCell
import com.brumeh.pocketbolts.controls.keyColumns

class HotkeysTest {
    private val d = Hotkeys.DEFAULTS
    private val select = Role.SELECT

    @Test fun aTakenButtonSwaps() {
        val r = Hotkeys.assign(d, SAVE_STATE, Role.R2, select)!!
        assertEquals(Role.R2, r.combos[SAVE_STATE])
        assertEquals("fast-forward gets save state's old button", Role.R1, r.combos[FAST_FORWARD])
        assertEquals(FAST_FORWARD to Role.R1, r.other to r.otherGot)
        // Pressing again swaps back.
        assertEquals(d, Hotkeys.assign(r.combos, SAVE_STATE, Role.R1, select)!!.combos)
    }

    @Test fun freeOwnAndHotkeyButtons() {
        val r = Hotkeys.assign(d, SCREENSHOT, Role.R3, select)!!
        assertEquals(Role.R3, r.combos[SCREENSHOT])
        assertNull("a free button moves nothing else", r.other)
        assertNull("its own button does nothing", Hotkeys.assign(d, SAVE_STATE, Role.R1, select))
        assertNull("the hotkey button takes no press", Hotkeys.assign(d, SCREENSHOT, Role.SELECT, select))
        // An action with none swapping into a taken button leaves the owner with none.
        val s = Hotkeys.assign(d, SCREENSHOT, Role.L1, select)!!
        assertEquals(LOAD_STATE to null, s.other to s.otherGot)
        assertNull(s.combos[LOAD_STATE])
    }

    @Test fun menuNeverHasNone() {
        assertNull(Hotkeys.assign(d, MENU, null, select))
        assertFalse(Hotkeys.canPick(d, MENU, null, select))
        // An action with none can't take Menu's button: Menu would be left with none.
        assertNull(Hotkeys.assign(d, SCREENSHOT, Role.NORTH, select))
        assertFalse(Hotkeys.canPick(d, SCREENSHOT, Role.NORTH, select))
        // One with a button can: Menu gets that button.
        assertEquals(Role.R1, Hotkeys.assign(d, SAVE_STATE, Role.NORTH, select)!!.combos[MENU])
        // Quit can be none: the menu still quits.
        assertNull(Hotkeys.assign(d, QUIT, null, select)!!.combos[QUIT])
    }

    @Test fun movingTheHotkeyButtonFreesItsCombos() {
        val (c, lost) = Hotkeys.hotkeyMoved(d, Role.SELECT, Role.R1)
        assertNull(c[SAVE_STATE])
        assertEquals(listOf(SAVE_STATE), lost)
        // Menu is the exception: it takes the old hotkey button, now free.
        val (m, lostM) = Hotkeys.hotkeyMoved(d, Role.SELECT, Role.NORTH)
        assertEquals(Role.SELECT, m[MENU])
        assertTrue(lostM.isEmpty())
        assertEquals("no move, nothing changes", d, Hotkeys.hotkeyMoved(d, Role.SELECT, Role.SELECT).first)
    }

    private val binds = mapOf(
        Role.UP to Bind("h0up"), Role.NORTH to Bind("100"), Role.START to Bind("108"), Role.SELECT to Bind("109"),
        Role.L1 to Bind("102"), Role.R1 to Bind("103"), Role.L2 to Bind("104"), Role.R2 to Bind("+9"), Role.R3 to Bind("107"),
    )

    @Test fun retroArchKeysRoundTrip() {
        val combos = Hotkeys.assign(Hotkeys.assign(d, SCREENSHOT, Role.R3, select)!!.combos, QUIT, null, select)!!.combos
        val cfg = Hotkeys.cfg(binds, binds[Role.SELECT], combos)
        assertEquals("107", cfg["input_screenshot_btn"])
        assertEquals("nul", cfg["input_exit_emulator_btn"])
        assertEquals("nul", cfg["input_exit_emulator_axis"])
        assertEquals("a trigger read as an axis", "+9", cfg["input_toggle_fast_forward_axis"])
        assertEquals("nul", cfg["input_toggle_fast_forward_btn"])
        assertEquals(HotkeyAction.entries.size * 2 + 2, cfg.size)
        assertEquals(combos, Hotkeys.fromCfg(cfg, binds))
        // A retroarch.cfg from before these keys were written reads as Bolts' defaults.
        assertEquals(d, Hotkeys.fromCfg(mapOf("input_driver" to "android"), binds))
        assertEquals(binds, Hotkeys.binds(PadMapping("Pad", 1, 2, binds, false, false).autoconfig()))
    }

    @Test fun padMappingWritesTheCombos() {
        val m = PadMapping("Pad", 1, 2, binds, false, false, combos = Hotkeys.assign(d, SAVE_STATE, Role.R3, select)!!.combos)
        val h = m.hotkeys()
        assertEquals("107", h["input_save_state_btn"])
        assertEquals("109", h["input_enable_hotkey_btn"])
        assertEquals("nul", h["input_pause_toggle_btn"])
        assertEquals("true", h["menu_swap_ok_cancel_buttons"])
    }

    private val autoconfig = PadMapping("Pad", 1, 2, binds, false, false).autoconfig()

    @Test fun controlsShowsAndKeepsTheSavedHotkeyAndConfirm() {
        val saved = HotkeyStore.parse(autoconfig, mapOf("input_enable_hotkey_btn" to "110", "menu_swap_ok_cancel_buttons" to "false"))
        val ui = ControlsUi().withSaved(saved)
        assertEquals(Bind("110") to false, ui.hotkey to ui.bottomConfirms)
        // Map again, then Save: the page's values go into the profile.
        val mapped = ui.copy(binds = binds)
        val h = PadMapping("Pad", 1, 2, mapped.binds, false, false, mapped.hotkey, mapped.bottomConfirms, combos = mapped.combos).hotkeys()
        assertEquals("110" to "false", h["input_enable_hotkey_btn"] to h["menu_swap_ok_cancel_buttons"])
        // No keys in retroarch.cfg: today's defaults (Select, bottom confirms).
        val defaults = HotkeyStore.parse(autoconfig, emptyMap())
        val none = ControlsUi().withSaved(defaults)
        assertEquals(null to true, none.hotkey to none.bottomConfirms)
        // A change made on the page and not saved, or a capture, is never overwritten.
        assertEquals(false, ControlsUi(bottomConfirms = false, edited = true).withSaved(defaults).bottomConfirms)
        assertEquals(Bind("110"), ControlsUi(asking = Role.UP, hotkey = Bind("110")).withSaved(defaults).hotkey)
        assertEquals(Bind("110"), ControlsUi(askingHotkey = true, hotkey = Bind("110")).withSaved(defaults).hotkey)
    }

    @Test fun armsxGetsTheMostUsedOnes() {
        val moved = Hotkeys.assign(Hotkeys.assign(d, SAVE_STATE, Role.R3, select)!!.combos, LOAD_STATE, null, select)!!.combos
        val h = ArmsxPad.hotkeys(autoconfig, null, moved)
        assertEquals(107, h["pad.savestate.keycode"])
        assertEquals(109, h["pad.savestate.keycode.mod"])
        assertFalse("none: not set", "pad.loadstate.keycode" in h)
        assertFalse("on an axis: ARMSX keeps its own", "pad.fastforwardtoggle.keycode" in h)
        assertFalse("on a hat: ARMSX keeps its own", "pad.toggleosd.keycode" in h)
        assertTrue(h.keys.all { k -> HotkeyAction.entries.any { it.armsx != null && k.startsWith("pad.${it.armsx}.") } })
        val xml = "<map>\n    <int name=\"pad.loadstate.keycode\" value=\"102\" />\n    <int name=\"pad.loadstate.keycode.mod\" value=\"109\" />\n</map>\n"
        val out = ArmsxPad.apply(xml, autoconfig, null, moved)
        assertFalse("an action set to none loses its keys", "pad.loadstate" in out)
        assertTrue("<int name=\"pad.savestate.keycode\" value=\"107\" />" in out)
        assertEquals("the defaults as before", 100, ArmsxPad.hotkeys(autoconfig, null)["pad.menu.keycode"])
        assertEquals(RetroArchCfg.parse(autoconfig)["input_r3_btn"], "107")
    }

    @Test fun keyTilesKeepTheirMinimumWidthWithTheGap() {
        for (w in listOf(200, 231, 232, 300, 347, 348, 420, 464, 600)) {
            val n = keyColumns(w.dp)
            assertTrue("$w", n == 2 || keyCell(w.dp, n) >= 100.dp)
        }
        // Three fit from 3 * 100 + 2 * 16 = 332 dp, four from 448 dp.
        assertEquals(2, keyColumns(331.dp))
        assertEquals(3, keyColumns(332.dp))
        assertEquals(4, keyColumns(448.dp))
        // The lone tile is one grid cell: four cells and three gaps fill the row.
        assertEquals(448f, (keyCell(448.dp, 4) * 4 + 16.dp * 3).value, 1e-3f)
    }
}
