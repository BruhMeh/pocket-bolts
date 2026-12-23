package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Folders
import com.brumeh.pocketbolts.folders.Folders.KeepRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class FoldersKeepTest {
    private val new = Folders.under("/storage/1A2B-3C4D")
    private val raSaves = "/storage/emulated/0/RetroArch/saves"
    private val raStates = "/storage/emulated/0/RetroArch/states"
    private fun cfg(roms: String, bios: String, saves: String, states: String) =
        mapOf("rgui_browser_directory" to roms, "system_directory" to bios, "savefile_directory" to saves, "savestate_directory" to states)
    private fun rows(cfg: Map<String, String>, counts: Map<String, Int?> = emptyMap(), saved: Folders? = null, roms: String? = null) =
        new.keepRows(cfg, saved, roms) { if (it in counts) counts[it] else 0 }
    private val first = cfg("default", "/storage/emulated/0/RetroArch/system", raSaves, raStates)

    @Test fun aFirstRunWithEmptyFoldersAsksNothing() {
        assertEquals(emptyList<KeepRow>(), rows(first))
        assertEquals(emptyList<KeepRow>(), rows(cfg("/storage/emulated/0", "", "", "default")))
        assertEquals(emptyList<KeepRow>(), rows(emptyMap()))
    }

    @Test fun aFolderSomeoneChoseIsListedForEachOfTheFour() {
        assertEquals(listOf(KeepRow("rgui_browser_directory", "/storage/emulated/0/Games", new.roms, null)), rows(first + ("rgui_browser_directory" to "/storage/emulated/0/Games/")))
        assertEquals(listOf("system_directory"), rows(first + ("system_directory" to "/storage/emulated/0/MyBios")).map { it.key })
        // A chosen saves or states folder carries its count, empty or not.
        assertEquals(listOf(KeepRow("savefile_directory", "/storage/emulated/0/MySaves", new.saves, 4)),
            rows(first + ("savefile_directory" to "/storage/emulated/0/MySaves"), mapOf("/storage/emulated/0/MySaves" to 4)))
        assertEquals(listOf(KeepRow("savestate_directory", "/storage/5E6F-7A8B/states", new.states, 0)), rows(first + ("savestate_directory" to "/storage/5E6F-7A8B/states")))
    }

    @Test fun retroArchsOwnFolderIsListedOnlyWithFiles() {
        // B: "default", empty or its own folder, holding files; the row names its real place.
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, 12), KeepRow("savestate_directory", raStates, new.states, 3)),
            rows(first, mapOf(raSaves to 12, raStates to 3)))
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, 2)), rows(first + ("savefile_directory" to "default"), mapOf(raSaves to 2)))
        assertEquals(listOf("savestate_directory"), rows(first + ("savestate_directory" to ""), mapOf(raStates to 1)).map { it.key })
        // A folder that cannot be listed is not empty: listed, with no count.
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, null)), rows(first, mapOf(raSaves to null)))
    }

    @Test fun bothKindsGoInOneList() {
        val r = rows(first + ("rgui_browser_directory" to "/storage/emulated/0/Games"), mapOf(raSaves to 12, raStates to 3))
        assertEquals(listOf("rgui_browser_directory", "savefile_directory", "savestate_directory"), r.map { it.key })
    }

    @Test fun boltsOwnTheNewOnesAndAKeptRomsValueAreNotAsked() {
        val bolts = Folders.under("/storage/emulated/0")
        assertEquals(emptyList<KeepRow>(), rows(bolts.retroArchKeys(), saved = bolts))
        assertEquals(emptyList<KeepRow>(), rows(new.retroArchKeys().mapValues { it.value + "/" }))
        val games = first + ("rgui_browser_directory" to "/storage/emulated/0/Games")
        assertEquals(emptyList<KeepRow>(), rows(games, roms = "/storage/emulated/0/Games"))
        // RetroArch's value changed since: asked again.
        assertEquals(listOf("rgui_browser_directory"), rows(games + ("rgui_browser_directory" to "/storage/emulated/0/Other"), roms = "/storage/emulated/0/Games").map { it.key })
    }

    @Test fun keepTheseThenAsksNothingAgain() {
        val counts = mapOf(raSaves to 12, raStates to 3, "/storage/emulated/0/MyBios" to null)
        val cfg = first + ("system_directory" to "/storage/emulated/0/MyBios") + ("savefile_directory" to "default")
        val asked = rows(cfg, counts)
        val kept = asked.associate { it.key to it.now }
        val saved = new.keeping(kept)
        // Kept BIOS, saves and states become Bolts' folders; ROMs stays new.
        assertEquals(Folders(new.roms, "/storage/emulated/0/MyBios", raSaves, raStates), saved)
        // The cfg keeps the kept keys as they were ("default" stays) and gets the rest.
        val after = cfg + (saved.retroArchKeys() - kept.keys)
        assertEquals("default", after["savefile_directory"])
        assertEquals(emptyList<KeepRow>(), new.keepRows(after, saved, null) { if (it in counts) counts[it] else 0 })
        // Use the new folders: all four written, nothing asked the next time.
        assertEquals(emptyList<KeepRow>(), new.keepRows(cfg + new.retroArchKeys(), new, null) { if (it in counts) counts[it] else 0 })
    }

    @Test fun countingIsAListingThatStopsShort() {
        val root = Files.createTempDirectory("count").toFile()
        assertEquals(0, Folders.countFiles(java.io.File(root, "missing").path))
        java.io.File(root, "core/a.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(root, "b.state").writeText("x")
        assertEquals(2, Folders.countFiles(root.path))
        // Past its limit it is not a number: listed without a count, never as empty.
        assertNull(Folders.countFiles(root.path, maxFiles = 1))
        root.deleteRecursively()
    }
}
