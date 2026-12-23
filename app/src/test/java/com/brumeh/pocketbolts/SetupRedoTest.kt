package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.GbPalette
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.looks.ScreenFit
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.ui.ExtrasUi
import com.brumeh.pocketbolts.ui.looksOverwritten
import com.brumeh.pocketbolts.ui.savedLooks
import com.brumeh.pocketbolts.ui.stepsToRedo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupRedoTest {
    @Test fun tuningOnlyChangeRewritesTheProfileAndLooks() {
        // An update that only moves a core's tuning (PC Engine run-ahead off): the profile runs again,
        // and Looks after it with the saved choices.
        assertEquals(setOf("profile_applied", "looks_applied"), stepsToRedo(changed = true, powerChanged = false))
    }

    @Test fun powerChangeAlsoRedoesFilters() {
        assertEquals(setOf("profile_applied", "shaders_applied", "looks_applied"), stepsToRedo(true, powerChanged = true))
    }

    @Test fun nothingChangedKeepsEveryDoneStep() {
        assertEquals(emptySet<String>(), stepsToRedo(changed = false, powerChanged = true))
    }

    @Test fun profileLeavesLooksKeysAlone() {
        // A key in both would be overwritten by the profile at every redo (integer scale on with Fit).
        val looks = Aspect.entries.flatMap { it.cfg().keys } + MenuDriver.entries.flatMap { it.cfg(it.firstTheme).keys } + ScreenFit.KEY
        assertEquals(emptySet<String>(), BaseProfile.settings.keys intersect looks.toSet())
    }

    @Test fun redoAfterNewPicksKeepsTheSavedLooks() {
        // On screen: edits never applied. Saved: what Looks last wrote.
        val onScreen = ExtrasUi(aspect = Aspect.STRETCHED, crop = true, palette = GbPalette.DMG, menu = MenuDriver.OZONE, menuTheme = 1)
        val saved = mapOf("aspect" to "FIT", "crop_overscan" to false, "gb_palette" to "GBC", "menu_driver" to "XMB", "menu_theme" to 5)
        val u = savedLooks(onScreen, saved)
        assertEquals(listOf(Aspect.FIT, false, GbPalette.GBC, MenuDriver.XMB, 5), listOf(u.aspect, u.crop, u.palette, u.menu, u.menuTheme))
        // The redo's order: profile, then Looks. retroarch.cfg ends with the saved values.
        val cfg = RetroArchCfg.parse(RetroArchCfg.merge(RetroArchCfg.merge("", BaseProfile.forTier(Tier.MID)), u.aspect.cfg() + u.menu.cfg(u.menuTheme)))
        assertEquals(listOf("22", "false", "xmb", "5"), listOf(cfg["aspect_ratio_index"], cfg["video_scale_integer"], cfg["menu_driver"], cfg["xmb_menu_color_theme"]))
        // The frame is saved with the rest; none saved is Off, with the US SNES look.
        val framed = savedLooks(onScreen, saved + mapOf("frame_style" to "CONSOLE", "frame_snes_look" to "sfc", "frame_kept" to 2))
        assertEquals(listOf(com.brumeh.pocketbolts.looks.Frames.Style.CONSOLE, "sfc", 2), listOf(framed.frame, framed.snesLook, framed.framesKept))
        assertEquals(listOf(null, "us", 0), listOf(u.frame, u.snesLook, u.framesKept))
        // Nothing saved yet: Looks' defaults.
        assertEquals(ExtrasUi().let { listOf(it.aspect, it.crop, it.palette, it.menu, it.menuTheme) },
            savedLooks(onScreen, emptyMap<String, Any>()).let { listOf(it.aspect, it.crop, it.palette, it.menu, it.menuTheme) })
    }

    @Test fun profileLeavesControlsAlone() {
        // Hotkeys, the confirm button and the autoconfig folder are Controls'; pad binds live in the autoconfig file.
        assertEquals(emptySet<String>(), BaseProfile.settings.keys intersect Backup.CONTROL_KEYS)
        assertTrue("menu_swap_ok_cancel_buttons" in Backup.CONTROL_KEYS)
        // Its only input key is the overlay, off, as Controls writes it.
        assertEquals(mapOf("input_overlay_enable" to "false"), BaseProfile.settings.filterKeys { it.startsWith("input_") })
    }

    @Test fun startCheckFindsLooksAnOlderProfileOverwrote() {
        assertTrue(looksOverwritten(mapOf("video_scale_integer" to "true"), "FIT", null))
        assertTrue(looksOverwritten(mapOf("video_scale_integer" to "true"), "STRETCHED", "OZONE"))
        assertTrue(looksOverwritten(mapOf("video_scale_integer" to "true"), "ORIGINAL", null))
        assertTrue(looksOverwritten(mapOf("menu_driver" to "ozone"), "SHARP", "RGUI"))
        assertFalse(looksOverwritten(mapOf("video_scale_integer" to "true", "menu_driver" to "ozone"), "SHARP", "OZONE"))
        assertFalse(looksOverwritten(mapOf("video_scale_integer" to "false", "menu_driver" to "xmb"), "FIT", "XMB"))
        assertFalse(looksOverwritten(emptyMap(), "FIT", "XMB"))
    }
}
