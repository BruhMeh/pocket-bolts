package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.ScreenFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFitTest {
    private val systems = listOf("nes", "snes", "megadrive", "mastersystem", "gb", "gba", "psx")

    /** Fit's factor per system (null = full height), crop on, in the order of [systems]. */
    private fun fit(w: Int, h: Int) = systems.map { ScreenFit.integer(it, w, h, crop = true) }

    @Test fun fitOnTheTestPanels() {
        // MICRO 2 and Micro Classic 960×640: ×2 would be 70 % for the 4:3 consoles, so full height.
        assertEquals(listOf(null, null, null, 3, 4, 4, null), fit(960, 640))
        // PAM 1280×960 (4:3).
        assertEquals(listOf(4, 4, 4, 5, 6, 5, null), fit(1280, 960))
        // DMG 1240×1080 (near square): Master System ×4 is 83 %, so full height.
        assertEquals(listOf(4, 4, 4, null, 7, 5, null), fit(1240, 1080))
        // Pocket S and S2 Pro 2560×1440.
        assertEquals(listOf(6, 6, 6, 7, 10, 9, null), fit(2560, 1440))
        // A 1920×1080 panel: the 4:3 consoles at ×4 are 83 %.
        assertEquals(listOf(null, null, null, 5, 7, 6, null), fit(1920, 1080))
    }

    @Test fun nesUsesTheCroppedHeightOnlyWhenCropping() {
        assertEquals(4, ScreenFit.integer("nes", 1240, 1080, crop = true))
        // 240 lines fit only ×3 on the DMG (77 %).
        assertEquals(null, ScreenFit.integer("nes", 1240, 1080, crop = false))
    }

    @Test fun placementPerChoice() {
        assertEquals(ScreenFit.Placement(1.0, 1.0), ScreenFit.placement("snes", Aspect.STRETCHED, 960, 640, true))
        // Fit on the MICRO 2: SNES at full height, 4:3.
        val fit = ScreenFit.placement("snes", Aspect.FIT, 960, 640, true)!!
        assertEquals(1.0, fit.height, 1e-9)
        assertEquals(640 * 4.0 / 3 / 960, fit.width, 1e-9)
        // Sharp pixels: ×2, 70 % of the height.
        assertEquals(0.7, ScreenFit.placement("snes", Aspect.SHARP, 960, 640, true)!!.height, 1e-9)
        // PlayStation is never whole-pixel.
        assertEquals(1.0, ScreenFit.placement("psx", Aspect.SHARP, 960, 640, true)?.height ?: 1.0, 1e-9)
    }

    @Test fun notesFollowThePanel() {
        assertTrue(ScreenFit.nearTv(1280, 960))
        assertFalse(ScreenFit.nearTv(960, 640))
        assertFalse(ScreenFit.nearTv(1240, 1080))
        assertTrue(ScreenFit.sharpLeavesBorders(960, 640, true))
    }

    @Test fun overrideFilesPerChoice() {
        val fit = ScreenFit.files(Aspect.FIT, 1280, 960, true)
        assertTrue(fit.getValue("Snes9x/snes.cfg").contains("video_scale_integer = \"true\""))
        assertFalse(fit.keys.any { it.endsWith("/psx.cfg") })
        // MICRO 2: SNES is full height under Fit, so no override turns whole pixels on.
        assertFalse(ScreenFit.files(Aspect.FIT, 960, 640, true).containsKey("Snes9x/snes.cfg"))
        val sharp = ScreenFit.files(Aspect.SHARP, 960, 640, true)
        assertTrue(sharp.getValue("PCSX-ReARMed/psx.cfg").contains("video_scale_integer = \"false\""))
        assertFalse(sharp.containsKey("Snes9x/snes.cfg"))
        assertEquals(emptyMap<String, String>(), ScreenFit.files(Aspect.STRETCHED, 960, 640, true))
        assertTrue(ScreenFit.allPaths().containsAll(fit.keys + sharp.keys))
    }

    @Test fun cropOnAndOff() {
        assertEquals("8px", ScreenFit.cropOptions("mesen", true)["mesen_overscan_up"])
        assertEquals("None", ScreenFit.cropOptions("mesen", false)["mesen_overscan_up"])
        assertEquals("disabled", ScreenFit.cropOptions("mednafen_psx_hw", false)["beetle_psx_hw_crop_overscan"])
        assertEquals(emptyMap<String, String>(), ScreenFit.cropOptions("mgba", true))
    }

    /**
     * With the crop off Fit tests the 240 lines actually drawn: on the DMG ×4 needs 1280 px of
     * width, so NES goes full height (930 px), a little taller than ×4 with the crop (896 px).
     * Testing 224 lines would write ×4, which RetroArch drops to ×3 (720 px): smaller, not bigger.
     * That is the 4:3 frame; the override files test each core's own shape.
     */
    @Test fun nesWithTheCropOffTestsTheDrawnFrame() {
        val off = ScreenFit.placement("nes", Aspect.FIT, 1240, 1080, crop = false)!!
        assertEquals(1240.0 / (4.0 / 3) / 1080, off.height, 1e-9)
        assertEquals(1.0, off.width, 1e-9)
        val on = ScreenFit.placement("nes", Aspect.FIT, 1240, 1080, crop = true)!!
        assertEquals(896.0 / 1080, on.height, 1e-9)
        assertTrue(off.height > on.height)
        // What the NES cores really draw is narrower (8:7 pixels, 1.219 at 240 lines): x4 needs 1170 px, so their files take x4.
        assertTrue(ScreenFit.files(Aspect.FIT, 1240, 1080, crop = false).containsKey("Mesen/nes.cfg"))
        assertTrue(ScreenFit.files(Aspect.FIT, 1240, 1080, crop = true).containsKey("Mesen/nes.cfg"))
    }

    @Test fun oneSystemCoresGetTheLineAtCoreLevelToo() {
        val one = ScreenFit.singleSystemCores
        // Shared cores keep only the per-folder files.
        for (shared in listOf("Genesis Plus GX", "Gambatte", "SameBoy", "mGBA")) assertFalse(shared, shared in one)
        assertEquals("snes", one["Snes9x"])
        assertEquals("psx", one["SwanStation"])
        val fit = ScreenFit.coreLevel(Aspect.FIT, 1280, 960, true)
        assertEquals(true, fit["Snes9x/Snes9x.cfg"])
        assertEquals(null, fit["SwanStation/SwanStation.cfg"]) // PS1 stays full height
        // Same values as the per-folder files, wherever both exist.
        val folder = ScreenFit.files(Aspect.FIT, 1280, 960, true)
        for ((dir, system) in one) assertEquals(dir, folder["$dir/$system.cfg"]?.let { "true" in it }, fit["$dir/$dir.cfg"])
        assertEquals(false, ScreenFit.coreLevel(Aspect.SHARP, 960, 640, true)["SwanStation/SwanStation.cfg"])
        assertTrue(ScreenFit.coreLevel(Aspect.STRETCHED, 960, 640, true).values.all { it == null })
        // Restore removes every core file the profile writes: the core-level lines are among them.
        val tuned = com.brumeh.pocketbolts.retroarch.CoreTuning.files(
            com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.distinctBy { it.lib },
            com.brumeh.pocketbolts.retroarch.Tier.MID,
        ).keys
        assertTrue(tuned.containsAll(fit.keys))
    }

    @Test fun screenLineIsMergedIntoTheTuningFileAndSurvivesIt() {
        val mark = com.brumeh.pocketbolts.retroarch.RetroArch.OWN_MARK
        val tuning = "$mark\nrun_ahead_enabled = \"true\"\nrewind_enable = \"false\"\n"
        val withLine = ScreenFit.withScreen(tuning, true)!!
        assertTrue(withLine.startsWith(tuning.trimEnd()))
        assertTrue("video_scale_integer = \"true\"" in withLine)
        // Taken out again: the tuning stays; a file with only our line goes.
        assertEquals(tuning.trimEnd(), ScreenFit.withScreen(withLine, null)!!.trimEnd())
        assertEquals(null, ScreenFit.withScreen(ScreenFit.withScreen(null, false), null))
        assertEquals("$mark\nvideo_scale_integer = \"false\"\n", ScreenFit.withScreen(null, false))
        // The profile rewrites the tuning with new values and keeps the screen line.
        val newTuning = "$mark\nrun_ahead_enabled = \"false\"\nrewind_enable = \"false\"\n"
        val kept = ScreenFit.keepScreen(withLine, newTuning)
        assertTrue("run_ahead_enabled = \"false\"" in kept && "video_scale_integer = \"true\"" in kept)
        assertEquals(newTuning, ScreenFit.keepScreen(tuning, newTuning))
        assertEquals(newTuning, ScreenFit.keepScreen(null, newTuning))
    }
}
