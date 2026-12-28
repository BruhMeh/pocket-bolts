package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.emulators.guidedEsdeSystems
import com.brumeh.pocketbolts.retroarch.FrontendCores
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.systems.PickStore
import com.brumeh.pocketbolts.systems.Picks
import com.brumeh.pocketbolts.ui.EsdeFacts
import com.brumeh.pocketbolts.ui.changedSince
import com.brumeh.pocketbolts.ui.esdeBeforeKey
import com.brumeh.pocketbolts.ui.esdeLabelKey
import com.brumeh.pocketbolts.ui.writeEsdeLabels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The whole ES-DE write on temp data folders, with the device's facts given. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EsdeWriteTest {
    private val root = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { root.deleteRecursively() }

    private val labels = File("src/main/assets/esde_cores.json").readText()
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("esde-test", 0).also { it.edit().clear().commit() }
    private val values = mutableMapOf<String, String>()
    private val store = object : PickStore { override fun get(key: String) = values[key]; override fun set(key: String, value: String?) { if (value == null) values.remove(key) else values[key] = value } }
    private val picks get() = Picks(Tier.HIGH, store)

    private fun esde(name: String, gamelists: Map<String, String> = emptyMap()) = File(root, name).apply {
        File(this, "settings").mkdirs(); File(this, "gamelists").mkdirs()
        gamelists.forEach { (s, text) -> File(this, "gamelists/$s/gamelist.xml").apply { parentFile.mkdirs(); writeText(text) } }
    }
    private fun choice(dir: File, s: String) = FrontendCores.esdeChoices(dir)[s]
    private fun saves(vararg files: String) = File(root, "Saves").apply { mkdirs(); files.forEach { File(this, it).apply { parentFile.mkdirs(); writeText("s") } } }
    private fun folders() = mapOf("savefile_directory" to saves().path, "savestate_directory" to File(root, "States").apply { mkdirs() }.path)
    private fun facts(cores: Set<String>? = emptySet(), cfg: Map<String, String>? = folders(), installed: Map<String, Boolean?> = emptyMap()) =
        EsdeFacts(cores, cfg, installed)

    private val game = "<?xml version=\"1.0\"?>\n<gameList>\n\t<game>\n\t\t<path>./A.iso</path>\n\t\t<favorite>true</favorite>\n\t</game>\n</gameList>\n"

    @Test fun twoFoldersEachByTheRulesAndTheFirstsBeforeKept() {
        val a = esde("ES-DE")
        val b = esde("ES-DE-card", mapOf("ps2" to chose("AetherSX2 (Standalone)")))
        writeEsdeLabels(listOf(a, b), labels, prefs, picks, setOf("ps2"), null, facts())
        assertEquals("ARMSX2 (Standalone)", choice(a, "ps2"))
        assertEquals("a choice made in ES-DE stays", "AetherSX2 (Standalone)", choice(b, "ps2"))
        assertEquals("what was before the first folder's write", "", prefs.getString(esdeBeforeKey(a) + "ps2", null))
        assertNull("the second folder remembers nothing", prefs.getString(esdeLabelKey(b) + "ps2", null))
    }

    @Test fun aGuidedSetupTouchesOnlyItsOwnSystems() {
        val others = mapOf("snes" to game, "nes" to game, "psx" to game, "gc" to game)
        val a = esde("ES-DE", others)
        val before = others.keys.associateWith { File(a, "gamelists/$it/gamelist.xml").readBytes() }
        writeEsdeLabels(listOf(a), labels, prefs, picks, setOf("ps2"), setOf("ps2"), facts())
        assertEquals("ARMSX2 (Standalone)", choice(a, "ps2"))
        others.keys.forEach { assertTrue("$it byte-equal", File(a, "gamelists/$it/gamelist.xml").readBytes().contentEquals(before.getValue(it))) }
    }

    @Test fun savesBesideTheGamesCantBeTold() {
        picks.setEmulator("psx", "ARMSX1")
        val a = esde("ES-DE")
        val cfg = folders() + ("savefiles_in_content_dir" to "true")
        writeEsdeLabels(listOf(a), labels, prefs, picks, setOf("psx"), null, facts(setOf("mednafen_psx_libretro_android.so"), cfg))
        assertNull(choice(a, "psx"))
        // The same with RetroArch's save folder in use and empty: switched.
        writeEsdeLabels(listOf(a), labels, prefs, picks, setOf("psx"), null, facts(setOf("mednafen_psx_libretro_android.so")))
        assertEquals("ARMSX1 (Standalone)", choice(a, "psx"))
    }

    @Test fun aDefaultCoreThatMaySaveElsewhereCantBeTold() {
        val a = esde("ES-DE")
        writeEsdeLabels(listOf(a), labels, prefs, picks, setOf("ps2"), null, facts(setOf("pcee2_libretro_android.so")))
        assertNull("PCEE2 installed: its memory cards may be elsewhere", choice(a, "ps2"))
    }

    @Test fun aGuidedSetupCountsOnlyWhereItIsThePick() {
        picks.setEmulator("psx", "ARMSX1")
        assertEquals(emptySet<String>(), guidedEsdeSystems(Standalone.DUCKSTATION, picks, null))
        assertEquals(setOf("psx"), guidedEsdeSystems(Standalone.ARMSX1, picks, null))
        assertEquals("from the move page", emptySet<String>(), guidedEsdeSystems(Standalone.ARMSX1, picks, "/storage/emulated/0/ROMs"))
    }

    @Test fun onlyAChoiceOnTheSystemsPageIsAPress() {
        val before = picks.choices()
        // Power and our own curation are not the person's choice of an emulator.
        picks.choosePower(Tier.LOW)
        assertEquals(emptySet<String>(), changedSince(before, picks.choices()))
        picks.setEmulator("psx", "DUCKSTATION")
        assertEquals(setOf("psx"), changedSince(before, picks.choices()))
    }

    @Test fun leavingTheEmulatorPutsBackWhatWasThere() {
        val a = esde("ES-DE")
        writeEsdeLabels(listOf(a), labels, prefs, picks, setOf("n3ds"), null, facts())
        assertEquals("Azahar (Standalone)", choice(a, "n3ds"))
        picks.setEmulator("n3ds", "AZAHAR_RF")
        writeEsdeLabels(listOf(a), labels, prefs, picks, emptySet(), null, facts())
        assertNull("the block that was not there goes again", choice(a, "n3ds"))
        assertNull(prefs.getString(esdeLabelKey(a) + "n3ds", null))
    }

    /** A gamelist.xml with a choice made in ES-DE, as ES-DE writes it (after the declaration). */
    private fun chose(label: String) = game.replaceFirst("?>\n", "?>\n<alternativeEmulator>\n\t<label>$label</label>\n</alternativeEmulator>\n")

    @Test fun twoFoldersWithTheirOwnEarlierChoicesEachGetTheirsBack() {
        val a = esde("ES-DE", mapOf("psx" to chose("PCSX ReARMed")))
        val b = esde("ES-DE-card", mapOf("psx" to chose("SwanStation")))
        // Picked in Bolts: RetroArch for PS1, with Beetle PSX HW.
        picks.setEmulator("psx", com.brumeh.pocketbolts.emulators.RETROARCH)
        picks.setCore(com.brumeh.pocketbolts.retroarch.Catalog.systems.first { it.id == "psx" }, "mednafen_psx_hw")
        writeEsdeLabels(listOf(a, b), labels, prefs, picks, setOf("psx"), null, facts())
        assertEquals("Beetle PSX HW", choice(a, "psx"))
        assertEquals("Beetle PSX HW", choice(b, "psx"))
        // Left: each folder gets its own earlier choice back.
        picks.setEmulator("psx", "ARMSX1")
        writeEsdeLabels(listOf(a, b), labels, prefs, picks, emptySet(), null, facts())
        assertEquals("PCSX ReARMed", choice(a, "psx"))
        assertEquals("SwanStation", choice(b, "psx"))
    }

    @Test fun oldKeysWithOneFolderStillPutBackWhatWasThere() {
        val a = esde("ES-DE", mapOf("psx" to chose("Beetle PSX HW")))
        prefs.edit().putString("esde_label_psx", "Beetle PSX HW").putString("esde_before_psx", "SwanStation").commit()
        picks.setEmulator("psx", "ARMSX1")
        writeEsdeLabels(listOf(a), labels, prefs, picks, emptySet(), null, facts())
        assertEquals("SwanStation", choice(a, "psx"))
        assertNull("old keys gone", prefs.getString("esde_label_psx", null))
    }

    @Test fun oldKeysWithTwoFoldersGoOnlyToTheOneHoldingOurLabel() {
        val a = esde("ES-DE", mapOf("psx" to chose("Beetle PSX HW")))
        val b = esde("ES-DE-card", mapOf("psx" to chose("DuckStation (Standalone)")))
        prefs.edit().putString("esde_label_psx", "Beetle PSX HW").putString("esde_before_psx", "SwanStation").commit()
        picks.setEmulator("psx", "ARMSX1")
        writeEsdeLabels(listOf(a, b), labels, prefs, picks, emptySet(), null, facts())
        assertEquals("SwanStation", choice(a, "psx"))
        assertEquals("theirs stays", "DuckStation (Standalone)", choice(b, "psx"))
        assertNull(prefs.getString(esdeLabelKey(b) + "psx", null))
        assertNull(prefs.getString("esde_before_psx", null))
    }

    @Test fun aSystemNewInTheNoteWasNotChosen() {
        val low = Picks(Tier.LOW, store)
        val before = low.choices()
        low.choosePower(Tier.HIGH)
        assertEquals("more power, more systems, nothing pressed", emptySet<String>(), changedSince(before, low.choices()))
        val old = "chosen|psx:,|nds:,"
        assertEquals("a system new in this version", emptySet<String>(), changedSince(old, "chosen|psx:,|nds:,|ps2:,"))
    }
}
