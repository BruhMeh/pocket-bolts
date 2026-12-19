package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.RETROARCH
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.systems.PickStore
import com.brumeh.pocketbolts.systems.Picks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PicksTest {
    private class MapStore : PickStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }

    private fun sys(id: String) = Catalog.systems.first { it.id == id }

    @Test fun onlyWhatDiffersFromOurPickIsStored() {
        val store = MapStore()
        val p = Picks(Tier.HIGH, store)
        assertEquals("bsnes", p.core(sys("snes")).lib) // high: the heavy core
        p.setCore(sys("snes"), "snes9x")
        assertEquals(mapOf("core_snes" to "snes9x"), store.map)
        assertTrue(p.changed("snes"))
        p.setCore(sys("snes"), "bsnes")
        assertEquals(emptyMap<String, String>(), store.map)
        assertFalse(p.changed("snes"))
        assertEquals(0, p.changedCount())
    }

    @Test fun skippedSystemsInstallNothingButSharedCoresStay() {
        val p = Picks(Tier.MID, MapStore())
        p.setEnabled("megadrive", false)
        val libs = p.cores().map { it.lib }
        assertTrue("genesis_plus_gx" in libs) // still Master System's
        p.setEnabled("psx", false)
        assertFalse("pcsx_rearmed" in p.cores().map { it.lib })
        assertTrue(p.changed("psx"))
        p.reset("psx")
        assertFalse(p.changed("psx"))
    }

    @Test fun anInstalledEmulatorIsTheUsersPickUntilTheyPickOurs() {
        val store = MapStore()
        val p = Picks(Tier.HIGH, store) { it == Standalone.DUCKSTATION }
        assertEquals("ARMSX1", p.ourEmulator("psx"))
        assertEquals("DUCKSTATION", p.emulator("psx"))
        assertTrue(p.changed("psx"))
        p.reset("psx")
        assertEquals("ARMSX1", p.emulator("psx"))
        assertFalse(p.changed("psx"))
        p.setEmulator("psx", RETROARCH)
        assertEquals(RETROARCH, p.emulator("psx"))
        assertEquals(listOf(Standalone.ARMSX2), Picks(Tier.HIGH, MapStore()).standalones().filter { it == Standalone.ARMSX2 })
    }

    @Test fun aChosenPowerChangesOurPicksAndNeverTakesASystemAway() {
        val store = MapStore()
        val low = Picks(Tier.LOW, store)
        assertFalse("switch" in low.systems())
        assertTrue("switch" in low.tooHeavy() && "wiiu" in low.tooHeavy())
        low.choosePower(Tier.MAX)
        assertEquals(Tier.MAX, low.power)
        assertTrue("switch" in low.systems())
        assertEquals("EDEN", low.emulator("switch"))
        assertEquals("bsnes", low.core(sys("snes")).lib)
        // Back down: the max chip keeps Switch, with the chip's pick where low has none.
        val max = Picks(Tier.MAX, MapStore()).apply { choosePower(Tier.LOW) }
        assertTrue("switch" in max.systems())
        assertEquals("EDEN", max.emulator("switch"))
        assertEquals("SEEDLESSDS", max.ourEmulator("nds"))
        // The chip's own power is never stored.
        low.choosePower(Tier.LOW)
        assertEquals(null, store.map["power"])
    }

    @Test fun curationChangesListOnlyUntouchedSystems() {
        val old = mapOf("snes" to "RETROARCH|snes9x|t1", "psx" to "ARMSX1|pcsx_rearmed|t2", "n64" to "RETROARCH|mupen64plus_next_gles3|t3", "gba" to "RETROARCH|mgba|t4")
        val new = mapOf("snes" to "RETROARCH|bsnes|t1", "psx" to "DUCKSTATION|pcsx_rearmed|t2", "n64" to "RETROARCH|mupen64plus_next_gles3|t9", "gba" to "RETROARCH|mgba|t4", "nes" to "RETROARCH|mesen|t5")
        val changes = Picks.curationChanges(old, new) { it == "psx" }
        // A system the kept curation lacks (NES here) is new in this version.
        assertEquals(listOf("snes", "n64", "nes"), changes.map { it.system })
        assertEquals("snes9x" to "bsnes", changes[0].was to changes[0].now)
        assertTrue(changes[1].settingsOnly)
        assertTrue(changes[2].added && !changes[2].settingsOnly)
        assertFalse(changes[0].added)
        // Turned off before it was ever set up: the user chose, nothing to tell.
        assertEquals(listOf("snes", "n64"), Picks.curationChanges(old, new) { it == "psx" || it == "nes" }.map { it.system })
        // Same picks, same curation: nothing to tell.
        assertEquals(emptyList<Any>(), Picks.curationChanges(new, new) { false })
        assertEquals(Picks(Tier.HIGH, MapStore()).curation(), Picks(Tier.HIGH, MapStore()).curation())
    }

    @Test fun offSystemsGetNoCoresOrDataFromAnyPath() {
        val p = Picks(Tier.MID, MapStore().apply { set("skip_nes", "1") })
        // ES-DE set to open a core: installed only for a system that is on.
        val esde = listOf("nes" to "fceumm", "scummvm" to "scummvm", "snes" to "bsnes", "snes" to "bsnes")
        val libs = p.cores(esde).map { it.lib }
        assertFalse("fceumm" in libs || "scummvm" in libs)
        assertEquals(1, libs.count { it == "bsnes" })
        assertTrue(p.cores().map { it.lib }.all { it in libs })
        // ScummVM's engine data only while ScummVM is on.
        assertEquals(emptyMap<String, Any>(), p.systemFiles())
        p.setEnabled("scummvm", true)
        assertEquals(setOf("scummvm"), p.systemFiles().keys)
        assertTrue("scummvm" in p.cores(esde).map { it.lib })
    }

    @Test fun dosAndScummvmAreRetroArchSystemsWithOneCore() {
        val p = Picks(Tier.MID, MapStore())
        assertEquals(listOf("dosbox_pure"), sys("dos").cores(Tier.MID).map { it.lib })
        assertEquals("DOSBox-pure", sys("dos").core.configDir)
        assertEquals("ScummVM", sys("scummvm").core.configDir)
        assertEquals(listOf("scummvm"), sys("scummvm").cores(Tier.MAX).map { it.lib })
        // DOS on by default; ScummVM (about 120 MB with its data) off until turned on.
        assertTrue(p.enabled("dos"))
        assertFalse(p.enabled("scummvm") || p.changed("scummvm"))
        assertTrue("dosbox_pure" in p.cores().map { it.lib })
        assertFalse("scummvm" in p.cores().map { it.lib })
        val store = MapStore()
        val on = Picks(Tier.MID, store).apply { setEnabled("scummvm", true) }
        assertTrue(on.enabled("scummvm") && on.changed("scummvm") && "scummvm" in on.cores().map { it.lib })
        on.setEnabled("scummvm", false)
        assertFalse(on.enabled("scummvm") || on.changed("scummvm"))
        on.setEnabled("scummvm", true); on.reset("scummvm")
        assertFalse(on.enabled("scummvm"))
        // Systems on by default keep storing only "off".
        on.setEnabled("dos", false)
        assertFalse(on.enabled("dos")); assertTrue(on.changed("dos"))
        on.setEnabled("dos", true)
        assertTrue(on.enabled("dos") && !on.changed("dos"))
        // Auto mouse mode: the D-pad and a real mouse or touchpad.
        assertEquals("true", com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions.getValue("dosbox_pure")["dosbox_pure_mouse_input"])
        assertEquals(null, com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions["scummvm"])
        // ScummVM's engine data, as RetroArch's Core System Files Downloader installs it.
        assertEquals("ScummVM.zip" to "scummvm", Catalog.systemFiles.getValue("scummvm"))
        assertEquals("https://buildbot.libretro.com/assets/system/ScummVM.zip", Catalog.systemFilesUrl("ScummVM.zip"))
        assertTrue(Catalog.systemFiles.keys.all { lib -> Catalog.systems.any { s -> s.core.lib == lib } })
    }

    @Test fun signedInUsersGetCoresRetroAchievementsSupports() {
        val off = Picks(Tier.MID, MapStore())
        val on = Picks(Tier.MID, MapStore(), achievements = true)
        // SwanStation is our PS1 core below high, signed in or not.
        assertEquals("swanstation", off.core(sys("psx")).lib)
        assertEquals("swanstation", on.core(sys("psx")).lib)
        assertEquals("gambatte", on.core(sys("gb")).lib)
        // Strong chips already pick a supported PS1 core.
        assertEquals("mednafen_psx_hw", Picks(Tier.HIGH, MapStore(), achievements = true).core(sys("psx")).lib)
        // The user's own pick stays, supported or not.
        on.setCore(sys("psx"), "pcsx_rearmed")
        assertEquals("pcsx_rearmed", on.core(sys("psx")).lib)
    }

    @Test fun ps1MovesToSwanStationBelowHighUnlessTheUserChose() {
        for (tier in listOf(Tier.LOW, Tier.MID)) assertEquals("swanstation", Picks(tier, MapStore()).core(sys("psx")).lib)
        for (tier in listOf(Tier.HIGH, Tier.MAX)) assertEquals("mednafen_psx_hw", Picks(tier, MapStore()).core(sys("psx")).lib)
        // PCSX ReARMed is still installed and choosable.
        assertTrue("pcsx_rearmed" in sys("psx").cores(Tier.MID).map { it.lib })
        // Set up on our pick: the next Apply moves it. A core the user picked stays.
        val ours = Picks(Tier.MID, MapStore())
        assertFalse(ours.changed("psx"))
        val chosen = Picks(Tier.MID, MapStore()).apply { setCore(sys("psx"), "pcsx_rearmed") }
        assertEquals("pcsx_rearmed", chosen.core(sys("psx")).lib)
        assertTrue(chosen.changed("psx"))
        // The curation line for PS1 changes, so a setup made with PCSX hears of it (for systems left on our picks).
        val old = Picks(Tier.MID, MapStore()).curation().getValue("psx").replace("swanstation", "pcsx_rearmed")
        assertEquals(1, Picks.curationChanges(mapOf("psx" to old), mapOf("psx" to ours.curation().getValue("psx"))) { false }.size)
    }

    /** Our PS1 cores (SwanStation, Beetle PSX HW) need a real BIOS: the BIOS step asks for it. */
    @Test fun ps1BiosIsNeededForOurCores() {
        assertFalse(com.brumeh.pocketbolts.bios.Bios.needs.first { it.system == "psx" }.optional)
    }

    @Test fun ps1PlaysInRetroArchBelowHigh() {
        for (tier in listOf(Tier.LOW, Tier.MID)) {
            val p = Picks(tier, MapStore())
            assertEquals(com.brumeh.pocketbolts.emulators.RETROARCH, p.emulator("psx"))
            // ARMSX1 and DuckStation stay offered.
            assertTrue(p.emulators("psx").map { it.name }.containsAll(listOf("ARMSX1", "DUCKSTATION")))
        }
        for (tier in listOf(Tier.HIGH, Tier.MAX)) assertEquals("ARMSX1", Picks(tier, MapStore()).emulator("psx"))
        // A strong chip run at medium power plays PS1 in RetroArch too.
        assertEquals(com.brumeh.pocketbolts.emulators.RETROARCH, Picks(Tier.HIGH, MapStore().apply { set(Picks.POWER, Tier.MID.name) }).ourEmulator("psx"))
        // Standalone-only systems keep the chip's pick at a lower power.
        assertEquals("CEMU", Picks(Tier.HIGH, MapStore().apply { set(Picks.POWER, Tier.LOW.name) }).ourEmulator("wiiu"))
    }

    @Test fun anArmsx1ThisAppInstalledAsOurOldPickIsNotTheUsersChoice() {
        val armsx1 = { e: com.brumeh.pocketbolts.emulators.Standalone -> e == com.brumeh.pocketbolts.emulators.Standalone.ARMSX1 }
        val ra = com.brumeh.pocketbolts.emulators.RETROARCH
        // Set up by an older version: ARMSX1 was ours and this app installed it.
        val store = MapStore().apply { set(Picks.CURATION, "{\"psx\":\"ARMSX1|pcsx_rearmed|t\"}") }
        val p = Picks(Tier.MID, store, installed = armsx1)
        assertEquals(ra, p.emulator("psx"))
        assertFalse(p.changed("psx"))
        // Applying keeps RetroArch over the installed app once the new curation is stored.
        p.holdOverFormerPicks()
        store.set(Picks.CURATION, kotlinx.serialization.json.JsonObject(p.curation().mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }).toString())
        assertEquals(ra, Picks(Tier.MID, store, installed = armsx1).emulator("psx"))
        // ARMSX1 the user installed themselves (never our pick here) is their choice; so is one they picked.
        assertEquals("ARMSX1", Picks(Tier.MID, MapStore(), installed = armsx1).emulator("psx"))
        val picked = MapStore().apply { set(Picks.CURATION, "{\"psx\":\"ARMSX1|pcsx_rearmed|t\"}") }
        Picks(Tier.MID, picked, installed = armsx1).setEmulator("psx", "ARMSX1")
        Picks(Tier.MID, picked, installed = armsx1).holdOverFormerPicks()
        assertEquals("ARMSX1", Picks(Tier.MID, picked, installed = armsx1).emulator("psx"))
    }

    @Test fun swanStationGetsPgxpAndRestoreTakesItOut() {
        assertEquals("true", com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions.getValue("swanstation")["swanstation_GPU_PGXPEnable"])
        val opt = com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge("swanstation_Console_Region = \"Auto\"\n", mapOf("swanstation_GPU_PGXPEnable" to "true"))
        assertTrue("swanstation_GPU_PGXPEnable = \"true\"" in opt)
        assertEquals("swanstation_Console_Region = \"Auto\"\n", com.brumeh.pocketbolts.retroarch.RetroArchCfg.without(opt, setOf("swanstation_GPU_PGXPEnable")))
    }
}
