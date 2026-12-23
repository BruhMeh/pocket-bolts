package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.shaders.ShaderPlan
import com.brumeh.pocketbolts.shaders.ShaderStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderPlanTest {
    private fun sys(id: String) = Catalog.systems.first { it.id == id }

    @Test fun retroCrisisFolderFollowsTheScreen() {
        assertEquals("1440p Flat", ShaderPlan.rcFolder(1440))      // Pocket S
        assertEquals("1080p Flat", ShaderPlan.rcFolder(1080))
        assertEquals("720p Steam Deck", ShaderPlan.rcFolder(640))  // Konkr Pocket Advance
        assertEquals("4K Curved", ShaderPlan.rcFolder(2160, curved = true))
    }

    @Test fun bestOnAStrongChip() {
        val snes = ShaderPlan.pick(ShaderStyle.BEST, sys("snes"), Tier.HIGH, 1440)
        assertEquals("shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - SNES - Clean.slangp", snes.preset)
        assertEquals(ShaderPlan.GB_PRESET, ShaderPlan.pick(ShaderStyle.BEST, sys("gb"), Tier.HIGH, 1440).preset)
        assertNull(ShaderPlan.pick(ShaderStyle.BEST, sys("psp"), Tier.HIGH, 1440).preset)
    }

    @Test fun dosAndScummvmGetNoFilterInAnyLook() {
        for (id in listOf("dos", "scummvm")) {
            assertEquals(listOf(ShaderPlan.OFF), ShaderPlan.options(sys(id), 1440, Tier.MAX))
            for (style in ShaderStyle.entries) for (tier in Tier.entries) assertNull(ShaderPlan.pick(style, sys(id), tier, 1440).preset)
        }
        val choice = Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, 1440) }
        val files = ShaderPlan.files(choice, Tier.HIGH)
        for (f in listOf("DOSBox-pure/DOSBox-pure.slangp", "DOSBox-pure/dos.slangp", "ScummVM/ScummVM.slangp", "ScummVM/scummvm.slangp")) {
            assertTrue(f, f in files)
            assertNull(f, files[f])
        }
    }

    @Test fun bestFallsBackToLightOnWeakChips() {
        assertEquals("shaders_slang/crt/zfast-crt.slangp", ShaderPlan.pick(ShaderStyle.BEST, sys("snes"), Tier.LOW, 640).preset)
    }

    @Test fun handheldsGetTheirLcdLookOnEveryTierAndStyle() {
        val gba = "shaders_slang/presets/handheld-plus-color-mod/lcd-grid-v2-sp101-color.slangp"
        val grid = "shaders_slang/handheld/lcd-grid-v2.slangp"
        val expected = mapOf(
            "gb" to ShaderPlan.GB_PRESET, "gbc" to ShaderPlan.GBC_PRESET, "gba" to gba,
            "gamegear" to grid, "ngp" to grid, "wonderswan" to grid, "atarilynx" to grid,
        )
        for (tier in Tier.entries) for (style in listOf(ShaderStyle.LIGHT, ShaderStyle.BEST)) for ((id, preset) in expected) {
            assertEquals("$id $tier $style", preset, ShaderPlan.pick(style, sys(id), tier, 640).preset)
        }
    }

    @Test fun motionBlurIsAnOptionNeverTheDefault() {
        val blur = mapOf("gb" to ShaderPlan.GRID_BLUR, "gbc" to ShaderPlan.GBC_BLUR, "gba" to ShaderPlan.GBA_BLUR, "ngp" to ShaderPlan.GRID_BLUR)
        for ((id, preset) in blur) {
            assertEquals(preset, ShaderPlan.options(sys(id), 640, Tier.LOW).single { it.id == "blur" }.preset)
            for (tier in Tier.entries) for (style in ShaderStyle.entries) assertTrue(ShaderPlan.pick(style, sys(id), tier, 640).id != "blur")
        }
        assertTrue(ShaderPlan.options(sys("snes"), 640, Tier.MAX).none { it.id == "blur" })
    }

    /** shaderN lines of a preset, in order. */
    private fun passes(preset: String) = Regex("""^shader(\d+) = (.+)$""", RegexOption.MULTILINE).findAll(preset)
        .map { it.groupValues[1].toInt() to it.groupValues[2] }.toList()

    @Test fun ownPresetsAreWholeChainsInTheMeasuredOrder() {
        for ((path, text) in ShaderPlan.ownPresets()) {
            assertTrue(path, ShaderPlan.MARK in text)
            val p = passes(text)
            if (p.isEmpty()) continue // the Game Boy preset only references the pack's own
            assertEquals(path, "shaders = ${p.size}", text.lines().first { it.startsWith("shaders =") })
            assertEquals(path, p.indices.toList(), p.map { it.first })
            // Paths are relative to pocketbolts/ and stay inside the pack.
            com.brumeh.pocketbolts.shaders.SlangFiles.refs(text, "slangp").forEach { assertTrue("$path $it", it.startsWith("../shaders_slang/")) }
        }
        val presets = ShaderPlan.ownPresets()
        // Blur first (it reads the core's last frames), colour, then the grid last at screen size.
        val gba = passes(presets.getValue(ShaderPlan.GBA_BLUR)).map { it.second.substringAfterLast('/') }
        assertEquals(listOf("response-time.slang", "multiLUT.slang", "sp101-color.slang", "lcd-grid-v2.slang"), gba)
        assertTrue("BGR = \"1\"" in presets.getValue(ShaderPlan.GBA_BLUR))
        val grid = passes(presets.getValue(ShaderPlan.GRID_BLUR)).map { it.second.substringAfterLast('/') }
        assertEquals(listOf("response-time.slang", "lcd-grid-v2.slang"), grid)
        // Pixel transparency reads the core's frame: GBC colour comes after it, on the finished image.
        val gbc = passes(presets.getValue(ShaderPlan.GBC_PRESET)).map { it.second.substringAfterLast('/') }
        assertEquals(listOf("pixel_transparency.slang", "GBC-LUT.slang", "gbc-color.slang"), gbc.takeLast(3))
        assertTrue("alias3 = LCDInput" in presets.getValue(ShaderPlan.GBC_PRESET))
        assertTrue("PT_PALETTE = \"2.000000\"" in presets.getValue(ShaderPlan.GBC_PRESET))
    }

    @Test fun sharedCoreGetsDirectoryPresetsAndNoLeak() {
        val choice = Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, 1080) }
            .toMutableMap().apply { put("gamegear", ShaderPlan.OFF) }
        val files = ShaderPlan.files(choice, Tier.HIGH)
        // Genesis Plus GX: core preset from Mega Drive, its own preset for Game Gear without a filter.
        assertTrue(files["Genesis Plus GX/Genesis Plus GX.slangp"]!!.contains("Mega Drive"))
        assertEquals("shaders_slang/nearest.slangp", files["Genesis Plus GX/gamegear.slangp"])
        assertTrue(files["Genesis Plus GX/mastersystem.slangp"]!!.contains("Master System"))
        // Every installed PS1 core gets a PS1 filter, whichever a frontend launches.
        for (dir in listOf("Beetle PSX HW", "PCSX-ReARMed", "Beetle PSX", "SwanStation")) assertTrue(files["$dir/psx.slangp"] != null)
    }

    @Test fun gpuRenderedCoresNeverGetRetroCrisis() {
        val choice = Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, 1440) }
        val files = ShaderPlan.files(choice, Tier.HIGH)
        // Pocket S, PS1: Beetle PSX HW with the 1440p GDV preset asked for 9.4 GB; software cores keep it.
        val easymode = "shaders_slang/crt/crt-easymode.slangp"
        assertEquals(easymode, files["Beetle PSX HW/Beetle PSX HW.slangp"])
        assertEquals(easymode, files["Beetle PSX HW/psx.slangp"])
        assertEquals(easymode, files["SwanStation/psx.slangp"])
        assertEquals("shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - PlayStation - Clean.slangp", files["PCSX-ReARMed/psx.slangp"])
        // N64 and Dreamcast cores render on the GPU too.
        for (dir in listOf("Mupen64Plus-Next", "ParaLLEl N64", "Flycast")) {
            files.filterKeys { it.startsWith("$dir/") }.values.forEach { assertTrue("$dir $it", it == null || "retro crisis" !in it) }
        }
        // A light filter stays as chosen.
        assertEquals("shaders_slang/crt/crt-geom.slangp", ShaderPlan.forCore("mednafen_psx_hw", "shaders_slang/crt/crt-geom.slangp", Tier.HIGH))
    }

    @Test fun flycastsOldGlslPresetsAreRemoved() {
        val files = ShaderPlan.files(Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, 1440) }, Tier.HIGH)
        // null: our file there is removed; Flycast reads its .slangp on Vulkan again.
        assertTrue(files.containsKey("Flycast/Flycast.glslp") && files["Flycast/Flycast.glslp"] == null)
        assertTrue(files.containsKey("Flycast/dreamcast.glslp") && files["Flycast/dreamcast.glslp"] == null)
        assertEquals("shaders_slang/crt/crt-easymode.slangp", files["Flycast/dreamcast.slangp"])
        // GLSL presets only for the cores on the "gl" driver (and Flycast's removals).
        val glDirs = listOf("Flycast/", "Mupen64Plus-Next/", "ParaLLEl N64/")
        assertTrue(files.keys.filter { it.endsWith(".glslp") }.all { k -> glDirs.any { k.startsWith(it) } })
    }

    @Test fun glCoresGetTheGlslCounterpartOfTheirPick() {
        fun files(tier: Tier) = ShaderPlan.files(Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, tier, 1440) }, tier)
        val high = files(Tier.HIGH)
        // The slang preset stays for Vulkan; the GL driver Mupen's GLES3 build runs on reads the .glslp.
        assertEquals("shaders_slang/crt/crt-easymode.slangp", high["Mupen64Plus-Next/n64.slangp"])
        assertEquals("shaders_glsl/crt/crt-easymode.glslp", high["Mupen64Plus-Next/n64.glslp"])
        assertEquals("shaders_glsl/crt/crt-easymode.glslp", high["Mupen64Plus-Next/Mupen64Plus-Next.glslp"])
        assertEquals("shaders_glsl/crt/crt-easymode.glslp", high["ParaLLEl N64/n64.glslp"])
        val mid = files(Tier.MID)
        assertEquals("shaders_glsl/crt/zfast-crt.glslp", mid["Mupen64Plus-Next/n64.glslp"])
        // Cores on Vulkan get none.
        assertTrue(high.keys.none { it.startsWith("Snes9x/") && it.endsWith(".glslp") })
        // Every GLSL preset written has its files fetched.
        val needed = high.values.filterNotNull().filter { it.startsWith("shaders_glsl/") }.map { it.removePrefix("shaders_glsl/") }
        assertTrue(ShaderPlan.GLSL_FILES.containsAll(needed))
        assertEquals(null, ShaderPlan.glslFor("shaders_slang/handheld/lcd3x.slangp"))
    }

    @Test fun retroCrisisOnlyOnStrongChips() {
        val snes = sys("snes")
        // MICRO 2 (medium, 720p) ran its 720p Retro Crisis presets at 1.5-6 fps: zfast below high.
        for (tier in listOf(Tier.LOW, Tier.MID)) {
            assertEquals("shaders_slang/crt/zfast-crt.slangp", ShaderPlan.pick(ShaderStyle.BEST, snes, tier, 720).preset)
            assertTrue(ShaderPlan.options(snes, 720, tier).none { it.preset?.contains("retro crisis") == true })
        }
        assertEquals("shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - SNES - Clean.slangp", ShaderPlan.pick(ShaderStyle.BEST, snes, Tier.HIGH, 1440).preset)
        // Handheld LCD filters are not Retro Crisis: medium keeps them.
        assertEquals(ShaderPlan.GB_PRESET, ShaderPlan.pick(ShaderStyle.BEST, sys("gb"), Tier.MID, 720).preset)
    }

    @Test fun gpuCoreCrtFollowsTheTier() {
        val rc = "shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - PlayStation - Clean.slangp"
        val expected = mapOf(
            Tier.LOW to ShaderPlan.LIGHT_CRT, Tier.MID to ShaderPlan.LIGHT_CRT,
            Tier.HIGH to "shaders_slang/crt/crt-easymode.slangp", Tier.MAX to "shaders_slang/crt/crt-easymode.slangp",
        )
        for ((tier, crt) in expected) for (lib in listOf("mednafen_psx_hw", "swanstation", "mupen64plus_next_gles3", "flycast")) {
            assertEquals("$lib $tier", crt, ShaderPlan.forCore(lib, rc, tier))
        }
        // Software cores keep Retro Crisis on high and max only (a choice from an older plan included).
        for (tier in Tier.entries) assertEquals(if (tier >= Tier.HIGH) rc else ShaderPlan.LIGHT_CRT, ShaderPlan.forCore("pcsx_rearmed", rc, tier))
        // Never with the PS1 GPU cores (3.7-5.8 GB on the Pocket S); fine on N64.
        for (heavy in ShaderPlan.NEVER_ON_PSX_HW) {
            assertEquals("shaders_slang/crt/crt-easymode.slangp", ShaderPlan.forCore("mednafen_psx_hw", heavy, Tier.HIGH))
            assertEquals(ShaderPlan.LIGHT_CRT, ShaderPlan.forCore("swanstation", heavy, Tier.MID))
            assertEquals(heavy, ShaderPlan.forCore("mupen64plus_next_gles3", heavy, Tier.HIGH))
        }
    }

    @Test fun referencePresetIsMarked() {
        val p = ShaderPlan.referencePreset("shaders_slang/crt/zfast-crt.slangp")
        assertTrue(p.startsWith("#reference \"/storage/emulated/0/RetroArch/shaders/shaders_slang/crt/zfast-crt.slangp\""))
        assertTrue(ShaderPlan.MARK in p)
    }

    @Test fun theOldOwnShaderFolderGoesOnlyWhenAllOurs() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val old = java.io.File(root, "retrosetup")
        // Ours under the old name: removed.
        old.mkdirs()
        java.io.File(old, "gb-lcd-transparency.slangp").writeText("# Made by RetroSetup")
        ShaderPlan.removeOldOwnFolder(root)
        assertTrue(!old.exists())
        // A file of the user's in it: the folder stays.
        old.mkdirs()
        java.io.File(old, "gb-lcd-transparency.slangp").writeText("# Made by RetroSetup")
        java.io.File(old, "mine.slangp").writeText("shaders = 1")
        ShaderPlan.removeOldOwnFolder(root)
        assertTrue(java.io.File(old, "mine.slangp").exists())
        root.deleteRecursively()
    }

    @Test fun applyingAfterAPowerChangeUsesTheNewPowersPicks() {
        val h = 1080
        val low = com.brumeh.pocketbolts.ui.stylePicks(ShaderStyle.BEST, emptyMap(), Tier.LOW, h)
        val high = com.brumeh.pocketbolts.ui.stylePicks(ShaderStyle.BEST, low, Tier.HIGH, h)
        assertEquals(Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, h) }, high)
        assertTrue("the powers pick differently somewhere", low != high)
        // Custom picks are the user's: a power change leaves them.
        assertEquals(low, com.brumeh.pocketbolts.ui.stylePicks(ShaderStyle.CUSTOM, low, Tier.HIGH, h))
    }
}
