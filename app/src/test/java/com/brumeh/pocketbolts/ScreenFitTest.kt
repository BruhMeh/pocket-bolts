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
     */
    @Test fun nesWithTheCropOffTestsTheDrawnFrame() {
        val off = ScreenFit.placement("nes", Aspect.FIT, 1240, 1080, crop = false)!!
        assertEquals(1240.0 / (4.0 / 3) / 1080, off.height, 1e-9)
        assertEquals(1.0, off.width, 1e-9)
        val on = ScreenFit.placement("nes", Aspect.FIT, 1240, 1080, crop = true)!!
        assertEquals(896.0 / 1080, on.height, 1e-9)
        assertTrue(off.height > on.height)
        assertFalse(ScreenFit.files(Aspect.FIT, 1240, 1080, crop = false).containsKey("Mesen/nes.cfg"))
        assertTrue(ScreenFit.files(Aspect.FIT, 1240, 1080, crop = true).containsKey("Mesen/nes.cfg"))
    }
}
