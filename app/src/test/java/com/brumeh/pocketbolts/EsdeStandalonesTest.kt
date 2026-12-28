package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.EsdeStandalones
import com.brumeh.pocketbolts.retroarch.FrontendCores
import com.brumeh.pocketbolts.ui.changedSince
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** When ES-DE may open the standalone Bolts set up, instead of its default. */
class EsdeStandalonesTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { dir.deleteRecursively() }

    private val none = { _: String -> false }

    @Test fun eachStandaloneHasEsDesOwnLabel() {
        assertEquals("ARMSX2 (Standalone)", EsdeStandalones.label("ps2", "ARMSX2"))
        assertEquals("Dolphin (Standalone)", EsdeStandalones.label("gc", "DOLPHIN"))
        assertEquals("Dolphin (Standalone)", EsdeStandalones.label("wii", "DOLPHIN"))
        assertEquals("Azahar (Standalone)", EsdeStandalones.label("n3ds", "AZAHAR"))
        assertEquals("WatermelonDS (Standalone)", EsdeStandalones.label("nds", "WATERMELONDS"))
        assertEquals("PPSSPP (Standalone)", EsdeStandalones.label("psp", "PPSSPP"))
        assertEquals("ARMSX1 (Standalone)", EsdeStandalones.label("psx", "ARMSX1"))
        assertEquals("hakuX (Standalone)", EsdeStandalones.label("xbox", "HAKUX"))
        // No label ES-DE doesn't have, nor one Bolts can't be sure of.
        assertNull(EsdeStandalones.label("ps3", "ARMSX3"))
        assertNull(EsdeStandalones.label("n3ds", "AZAHAR_RF"))
        assertNull(EsdeStandalones.label("ps2", "RETROARCH"))
    }

    @Test fun aDefaultCoreNotInstalledOrWithoutSavesSwitches() {
        assertTrue("not installed", EsdeStandalones.mayOpen("ps2", false, { false }, emptySet()) { true })
        assertTrue("installed, no saves (a core that saves only in the folders)", EsdeStandalones.mayOpen("psx", false, { false }, setOf("mednafen_psx_libretro_android.so")) { false })
        assertFalse("installed, a core that may save elsewhere", EsdeStandalones.mayOpen("ps2", false, { false }, setOf("pcee2_libretro_android.so")) { false })
    }

    @Test fun nothingOfThePersonsGoesOutOfSight() {
        assertFalse("installed with saves", EsdeStandalones.mayOpen("psx", false, { false }, setOf("mednafen_psx_libretro_android.so")) { true })
        assertFalse("saves can't be told", EsdeStandalones.mayOpen("psx", false, { false }, setOf("mednafen_psx_libretro_android.so")) { null })
        assertFalse("cores can't be listed (no root)", EsdeStandalones.mayOpen("ps2", false, { false }, null) { false })
        assertFalse("a custom system", EsdeStandalones.mayOpen("ps2", true, { false }, emptySet()) { false })
        assertFalse("ES-DE's default app installed", EsdeStandalones.mayOpen("xbox", false, { true }, null) { null })
        assertFalse("can't tell whether it is", EsdeStandalones.mayOpen("xbox", false, { null }, null) { null })
        assertTrue("its default app not installed", EsdeStandalones.mayOpen("xbox", false, { false }, null) { null })
        assertFalse("a system not in the table", EsdeStandalones.mayOpen("ps3", false, { false }, emptySet()) { false })
    }

    @Test fun aCustomSystemsFileDefiningItCounts() {
        val esde = File(dir, "ES-DE").apply { File(this, "custom_systems").mkdirs() }
        // The shape of a third-party pack: several systems, each with its own commands.
        File(esde, "custom_systems/es_systems.xml").writeText("<?xml version=\"1.0\"?>\n<systemList>\n" +
            listOf("ps2", "psx", "gc").joinToString("") { "  <system>\n    <name>$it</name>\n    <command label=\"X (Standalone)\">%EMULATOR_X%</command>\n  </system>\n" } + "</systemList>\n")
        assertTrue(EsdeStandalones.custom(esde, "ps2"))
        assertFalse(EsdeStandalones.custom(esde, "n3ds"))
        assertFalse(EsdeStandalones.custom(File(dir, "none"), "ps2"))
    }

    @Test fun savesOfTheSystemAreFoundOrCantBeTold() {
        val saves = File(dir, "Saves").apply { mkdirs() }
        val states = File(dir, "States").apply { mkdirs() }
        val known = setOf("ps2", "snes", "psx")
        assertEquals("empty", false, EsdeStandalones.saves("ps2", listOf(saves.path, states.path), known))
        File(saves, "snes").mkdirs(); File(saves, "snes/Game.srm").writeText("s")
        assertEquals("another system's folder", false, EsdeStandalones.saves("ps2", listOf(saves.path, states.path), known))
        File(states, "ps2").mkdirs(); File(states, "ps2/Game.state").writeText("s")
        assertEquals("by the system's folder", true, EsdeStandalones.saves("ps2", listOf(saves.path, states.path), known))
        File(states, "ps2/Game.state").delete()
        File(saves, "PCEE2").mkdirs(); File(saves, "PCEE2/Game.ps2").writeText("s")
        assertNull("a core's folder can't be told apart", EsdeStandalones.saves("ps2", listOf(saves.path, states.path), known))
        File(saves, "PCEE2").deleteRecursively()
        File(saves, "Game.srm").writeText("s")
        assertNull("a file right in the folder", EsdeStandalones.saves("ps2", listOf(saves.path, states.path), known))
        assertNull("beside the games", EsdeStandalones.saves("ps2", listOf("default", states.path), known))
        assertNull("unset", EsdeStandalones.saves("ps2", listOf(null), known))
        assertEquals("a folder not made yet", false, EsdeStandalones.saves("ps2", listOf(File(dir, "none").path), known))
    }

    @Test fun onlyAPressForThatSystemCounts() {
        val old = "LOW|ps2:ARMSX2,true|psx:RETROARCH,true,swanstation|nds:WATERMELONDS,true,melondsds"
        assertEquals(emptySet<String>(), changedSince(null, old))
        assertEquals(emptySet<String>(), changedSince(old, old))
        assertEquals(setOf("psx"), changedSince(old, old.replace("psx:RETROARCH", "psx:ARMSX1")))
    }

    @Test fun aChoiceMadeInEsDeStaysAndBackToRetroArchBringsTheEarlierOne() {
        val armsx2 = "ARMSX2 (Standalone)"
        // Nothing chosen: written, with "" as what was before.
        assertEquals(FrontendCores.EsdeChoice(armsx2, armsx2, ""), FrontendCores.esdeChoice(null, null, null, armsx2, false, false))
        // Chosen in ES-DE: stays, also on the person's press for the standalone in Bolts.
        assertEquals(FrontendCores.EsdeChoice(null, null, null), FrontendCores.esdeChoice("AetherSX2 (Standalone)", null, null, armsx2, false, false))
        // Ours, then back to RetroArch's default core: the block that was not there goes again.
        assertEquals(FrontendCores.EsdeChoice("", null, null), FrontendCores.esdeChoice(armsx2, armsx2, "", "PPSSPP", true, true))
    }
}
