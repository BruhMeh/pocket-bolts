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
        assertEquals(0, Folders.countFiles(java.io.File(root, "missing").path, access = true))
        java.io.File(root, "core/a.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(root, "b.state").writeText("x")
        assertEquals(2, Folders.countFiles(root.path, access = true))
        // Past its limit it is not a number: listed without a count, never as empty.
        assertNull(Folders.countFiles(root.path, maxFiles = 1, access = true))
        // Without all-files access a listing hides the files: no count rather than an empty folder.
        assertNull(Folders.countFiles(root.path, access = false))
        root.deleteRecursively()
    }

    @Test fun withNoRetroArchConfigTheSavesInItsFolderAreStillFound() {
        // RetroArch installed again: no retroarch.cfg, every key reads unset; its old saves are still in its folder.
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, 7)), rows(emptyMap(), mapOf(raSaves to 7)))
        assertEquals(emptyList<KeepRow>(), rows(emptyMap()))
    }

    @Test fun aFolderInsideRetroArchsOwnIsCountedWhereItIs() {
        val mine = "/storage/emulated/0/RetroArch/mysaves"
        assertEquals(listOf(KeepRow("savefile_directory", mine, new.saves, 3)), rows(first + ("savefile_directory" to mine), mapOf(mine to 3)))
        assertEquals(emptyList<KeepRow>(), rows(first + ("savefile_directory" to mine)))
        // Its private data cannot be listed: listed with no count, never taken as empty.
        val private = "/data/user/0/com.retroarch/states"
        assertEquals(listOf(KeepRow("savestate_directory", private, new.states, null)), rows(first + ("savestate_directory" to private), mapOf(private to null)))
    }

    @Test fun systemsApplyLeavesTheFolderStepWhenItWouldAsk() {
        val asks = rows(first, mapOf(raSaves to 2))
        assertEquals(true, com.brumeh.pocketbolts.ui.applyLeavesFolders(foldersDone = false, rows = asks))
        // Nothing to ask, or the folders written before: as today.
        assertEquals(false, com.brumeh.pocketbolts.ui.applyLeavesFolders(foldersDone = false, rows = rows(first)))
        assertEquals(false, com.brumeh.pocketbolts.ui.applyLeavesFolders(foldersDone = true, rows = asks))
    }

    @Test fun backupUsesBoltsFolderOnlyWhenItIsRetroArchsOwn() {
        val b = com.brumeh.pocketbolts.backup.Backup
        assertEquals("/storage/emulated/0/Saves", b.saveFolder("savefile_directory", "/storage/emulated/0/Saves", raSaves))
        // Kept at the question with "default" left in the cfg: RetroArch's own folder.
        assertEquals(raSaves, b.saveFolder("savefile_directory", "default", raSaves))
        assertEquals(raStates, b.saveFolder("savestate_directory", null, raStates))
        // "default" for another reason while Bolts' folder is elsewhere: not a folder RetroArch uses, skipped as before.
        assertNull(b.saveFolder("savefile_directory", "default", "/storage/1A2B-3C4D/Saves"))
        assertNull(b.saveFolder("savefile_directory", "default", null))
    }

    @Test fun savesBesideTheGamesAreListedForADefaultKey() {
        val dflt = first + ("savefile_directory" to "default") + ("savestate_directory" to "")
        fun beside(saves: Int?, states: Int?) = mapOf("savefile_directory" to saves, "savestate_directory" to states)
        // Only beside the games: the row's place stays RetroArch's own (what Keep these keeps), its count the files beside.
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, 2, beside = true, there = false)),
            new.keepRows(dflt, null, null, beside(2, 0)) { 0 })
        // In RetroArch/saves as well: both counted.
        assertEquals(listOf(KeepRow("savefile_directory", raSaves, new.saves, 3, beside = true, there = true)),
            new.keepRows(dflt, null, null, beside(2, 0)) { if (it == raSaves) 1 else 0 })
        // Past the walk's limit: holding files, no count.
        assertEquals(listOf(null, null), new.keepRows(dflt, null, null, beside(null, null)) { 0 }.map { it.files })
        // A path RetroArch names: files beside the games are not its saves.
        assertEquals(emptyList<KeepRow>(), new.keepRows(first, null, null, beside(5, 5)) { 0 })
    }

    @Test fun theWalkBesideTheGamesCountsSavesAndStatesOnce() {
        val root = Files.createTempDirectory("games").toFile()
        java.io.File(root, "nes/FCEUmm/Tilt.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(root, "nes/FCEUmm/Tilt.state").writeText("x")
        java.io.File(root, "nes/FCEUmm/Tilt.state.auto").writeText("x")
        java.io.File(root, "nes/FCEUmm/Tilt.state.png").writeText("x")
        java.io.File(root, "nes/Tilt.nes").writeText("x")
        // A folder with a dot in its name is walked; a file without an extension is skipped.
        java.io.File(root, "nes/Dr. Mario/FCEUmm/Dr. Mario.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(root, "nes/README").writeText("x")
        // ES-DE's folder-as-game: walked, its saves counted; a plain .m3u file is just a file.
        java.io.File(root, "psx/Final Fantasy VII.M3U/Beetle PSX HW/Final Fantasy VII.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        java.io.File(root, "psx/Tilt.m3u").writeText("x")
        val path = root.invariantSeparatorsPath
        val counts = mapOf("savefile_directory" to 3, "savestate_directory" to 2)
        // A folder inside another is walked once; a missing one adds nothing.
        assertEquals(counts, Folders.besideGames(listOf(path, "$path/nes", "$path/gone"), access = true))
        // Past the limit, even with none found: not seen to the end, so it holds files.
        val empty = Files.createTempDirectory("big").toFile().apply { repeat(5) { java.io.File(this, "g$it.nes").writeText("x") } }
        assertEquals(mapOf("savefile_directory" to null, "savestate_directory" to null), Folders.besideGames(listOf(empty.invariantSeparatorsPath), maxEntries = 2, access = true))
        assertEquals(mapOf("savefile_directory" to null, "savestate_directory" to null), Folders.besideGames(listOf(path), access = false))
        assertEquals(mapOf("savefile_directory" to 0, "savestate_directory" to 0), Folders.besideGames(emptyList(), access = false))
        root.deleteRecursively(); empty.deleteRecursively()
    }

    @Test fun storageRootsAndRetroArchsOwnFoldersAreNeverWalked() {
        // A fresh RetroArch's file browser starts at a storage root: walking it would reach Android/data and RetroArch/saves.
        assertEquals(emptyList<String>(), Folders.gamesRoots(listOf("/storage/emulated/0", "/storage/emulated/0/", "/storage/1A2B-3C4D", "/storage/emulated/0/RetroArch", "default", "")))
        assertEquals(listOf("/storage/1A2B-3C4D/ROMs"), Folders.gamesRoots(listOf("/storage/1A2B-3C4D", "/storage/1A2B-3C4D/ROMs", "/storage/1A2B-3C4D/ROMs/nes")))
    }

    @Test fun theQuestionAndMoveShareOneListOfGamesFolders() {
        // A fresh RetroArch's browser at the storage root (left out), ES-DE's own folder elsewhere, Bolts' saved, kept and page folders.
        val list = Folders.gamesFolders("/storage/emulated/0", "/storage/5E6F-7A8B/ES-DE/ROMs", "/storage/1A2B-3C4D/ROMs", "/storage/emulated/0/Games/", "/storage/1A2B-3C4D/ROMs")
        assertEquals(listOf("/storage/5E6F-7A8B/ES-DE/ROMs", "/storage/1A2B-3C4D/ROMs", "/storage/emulated/0/Games"), list)
        assertEquals(list.distinct(), list)
    }
}
