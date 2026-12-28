package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.ScreenFit
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fit on what each core really draws, one test per core row of the computed table; QA's measured pictures check the shapes. */
class ScreenFitCoresTest {
    private val panels = listOf(960 to 640, 1240 to 1080, 2560 to 1440)

    /** Fit's factor on 960×640, 1240×1080 and 2560×1440 for [system] in each of [libs] (null = full height). */
    private fun row(system: String, libs: List<String>, crop: Boolean, vararg want: Int?) = libs.forEach { lib ->
        assertEquals("$system $lib crop $crop", want.toList(), panels.map { (w, h) -> ScreenFit.integer(system, w, h, crop, lib) })
    }

    private val nesCores = listOf("fceumm", "mesen", "nestopia")

    @Test fun nesCropOn() = row("nes", nesCores, true, null, 4, 6)
    @Test fun nesCropOffGainsX4OnTheDmg() = row("nes", nesCores, false, null, 4, 6)
    @Test fun snes9xCropOn() = row("snes", listOf("snes9x"), true, null, 4, 6)
    @Test fun snes9xCropOffLosesX4OnTheDmg() = row("snes", listOf("snes9x"), false, null, null, 6)
    // bsnes draws 8:7 pixels like the NES cores: 224 lines, or 240 with its overscan shown (crop off).
    @Test fun bsnesCutsLinesFromTheTopAndBottom() {
        // The core has no show/hide switch: it takes the lines to cut at each end, 240 - 2 x 8 = 224 or 240.
        assertEquals(mapOf("bsnes_ppu_overscan_v" to "8"), ScreenFit.cropOptions("bsnes", true))
        assertEquals(mapOf("bsnes_ppu_overscan_v" to "0"), ScreenFit.cropOptions("bsnes", false))
    }

    @Test fun bsnesCropOnAndOff() = row("snes", listOf("bsnes"), true, null, 4, 6).also { row("snes", listOf("bsnes"), false, null, 4, 6) }
    @Test fun genesisPlusGxMegaDriveCropOn() = row("megadrive", listOf("genesis_plus_gx"), true, null, 4, 6).also { row("segacd", listOf("genesis_plus_gx"), true, null, 4, 6) }
    @Test fun genesisPlusGxMegaDriveCropOffLosesX4OnTheDmg() = row("megadrive", listOf("genesis_plus_gx"), false, null, null, 6).also { row("segacd", listOf("genesis_plus_gx"), false, null, null, 6) }
    // 320 or 256 wide by game in the same folder: today's 4:3 frame stays.
    @Test fun picoDriveMegaDriveKeepsTodaysShape() = row("megadrive", listOf("picodrive"), true, null, 4, 6).also { row("segacd", listOf("picodrive"), false, null, 4, 6) }
    @Test fun picoDrive32xLosesX4OnTheDmg() = row("sega32x", listOf("picodrive"), true, null, null, 6)
    @Test fun genesisPlusGxMasterSystemCropOnGainsX4OnTheDmg() = row("mastersystem", listOf("genesis_plus_gx"), true, 3, 4, 7)
    @Test fun genesisPlusGxMasterSystemCropOff() = row("mastersystem", listOf("genesis_plus_gx"), false, null, null, 6)
    @Test fun picoDriveMasterSystem() = row("mastersystem", listOf("picodrive"), true, 3, null, 7)
    @Test fun genesisPlusGxGameGearCropOn() = row("gamegear", listOf("genesis_plus_gx"), true, 4, 6, 10)
    @Test fun genesisPlusGxGameGearCropOff() = row("gamegear", listOf("genesis_plus_gx"), false, null, null, 6)
    @Test fun picoDriveGameGear() = row("gamegear", listOf("picodrive"), true, 4, 7, 10)
    @Test fun beetlePceFast() = row("pcengine", listOf("mednafen_pce_fast"), true, null, 4, 6)
    @Test fun beetlePce() = row("pcengine", listOf("mednafen_pce"), false, null, 4, 6)

    @Test fun coresNotReadKeepTodaysFrame() {
        for ((system, lib) in listOf("snes" to "snes9x2010", "gba" to "mgba", "gb" to "sameboy")) for (crop in listOf(true, false))
            assertEquals("$system $lib", ScreenFit.frame(system, crop), ScreenFit.frame(system, crop, lib))
    }

    private fun shape(system: String, lib: String, crop: Boolean) = ScreenFit.frame(system, crop, lib)!!.aspect

    @Test fun shapesMatchQaMeasuredPictures() {
        // DMG 1240×1080: Mesen 240 lines at full height, FCEUmm and Genesis Plus GX cropped ×4, Master System full height, PC Engine ×4.
        assertEquals(1240.0 / 1017, shape("nes", "mesen", false), 0.005)
        assertEquals(1172.0 / 896, shape("nes", "fceumm", true), 0.005)
        assertEquals(1172.0 / 896, shape("megadrive", "genesis_plus_gx", true), 0.005)
        assertEquals(1240.0 / 814, shape("mastersystem", "genesis_plus_gx", true), 0.005)
        assertEquals(1168.0 / 960, shape("pcengine", "mednafen_pce_fast", true), 0.005)
        assertEquals(960, ScreenFit.frame("pcengine", true, "mednafen_pce_fast")!!.height * 4)
        // MICRO 2 960×640: Mega Drive and SNES at full height.
        assertEquals(836.0 / 640, shape("megadrive", "genesis_plus_gx", true), 0.005)
        assertEquals(853.0 / 640, ScreenFit.frame("snes", true, "snes9x")!!.aspect, 0.005)
    }

    @Test fun masterSystemOnTheMicro2IsX3InItsOwnShape() {
        // QA saw 879×576 there; the old 4:3 frame said 768×576.
        val p = ScreenFit.placement("mastersystem", Aspect.FIT, 960, 640, true, "genesis_plus_gx")!!
        assertEquals(576.0, p.height * 640, 1e-6)
        assertEquals(879.0, p.width * 960, 879 * 0.005)
    }

    @Test fun overrideFilesFollowEachCore() {
        // DMG, crop on: Master System x4 in Genesis Plus GX now, still full height in PicoDrive.
        val files = ScreenFit.files(Aspect.FIT, 1240, 1080, crop = true)
        assertEquals(true, "Genesis Plus GX/mastersystem.cfg" in files)
        assertEquals(false, "PicoDrive/mastersystem.cfg" in files)
    }
}
