package com.brumeh.retrosetup

import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.retroarch.Tier
import com.brumeh.retrosetup.shaders.ShaderPlan
import com.brumeh.retrosetup.shaders.ShaderStyle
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

    @Test fun bestFallsBackToLightOnWeakChips() {
        assertEquals("shaders_slang/crt/zfast-crt.slangp", ShaderPlan.pick(ShaderStyle.BEST, sys("snes"), Tier.LOW, 640).preset)
        assertEquals("shaders_slang/handheld/lcd3x.slangp", ShaderPlan.pick(ShaderStyle.BEST, sys("gba"), Tier.LOW, 640).preset)
    }

    @Test fun sharedCoreGetsDirectoryPresetsAndNoLeak() {
        val choice = Catalog.systems.associate { it.id to ShaderPlan.pick(ShaderStyle.BEST, it, Tier.HIGH, 1080) }
            .toMutableMap().apply { put("gamegear", ShaderPlan.OFF) }
        val files = ShaderPlan.files(choice, Tier.HIGH)
        // Genesis Plus GX: core preset from Mega Drive, its own preset for Game Gear without a filter.
        assertTrue(files["Genesis Plus GX/Genesis Plus GX.slangp"]!!.contains("Mega Drive"))
        assertEquals("shaders_slang/nearest.slangp", files["Genesis Plus GX/gamegear.slangp"])
        assertTrue(files["Genesis Plus GX/mastersystem.slangp"]!!.contains("Master System"))
        // Every installed PS1 core gets the PS1 filter, whichever a frontend launches.
        for (dir in listOf("Beetle PSX HW", "PCSX-ReARMed", "Beetle PSX", "SwanStation")) assertEquals(files["Beetle PSX HW/psx.slangp"], files["$dir/psx.slangp"])
    }

    @Test fun referencePresetIsMarked() {
        val p = ShaderPlan.referencePreset("shaders_slang/crt/zfast-crt.slangp")
        assertTrue(p.startsWith("#reference \"/storage/emulated/0/RetroArch/shaders/shaders_slang/crt/zfast-crt.slangp\""))
        assertTrue(ShaderPlan.MARK in p)
    }
}
