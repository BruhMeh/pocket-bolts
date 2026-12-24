package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.FollowDirs
import com.brumeh.pocketbolts.folders.LibraryMove
import com.brumeh.pocketbolts.folders.LibraryPaths
import com.brumeh.pocketbolts.folders.MoveItem
import com.brumeh.pocketbolts.folders.MovePair
import com.brumeh.pocketbolts.folders.MoveRunner
import com.brumeh.pocketbolts.folders.MoveSteps
import com.brumeh.pocketbolts.folders.RenameLog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The order of the move's steps that write: what a kill, an error or a late change at the old place must not break. */
class MoveStepsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val old by lazy { tmp.newFolder("old") }
    private val new by lazy { tmp.newFolder("new") }
    private val oldP get() = old.invariantSeparatorsPath
    private val newP get() = new.invariantSeparatorsPath
    private val movePairs get() = listOf(MovePair("$oldP/ROMs", "$newP/ROMs"), MovePair("$oldP/Saves", "$newP/Saves", check = true))

    private fun put(root: File, rel: String, text: String, mtime: Long = 1_700_000_000_000) =
        File(root, rel).apply { parentFile!!.mkdirs(); writeText(text); setLastModified(mtime) }

    private class Sink(val cfg: MutableMap<String, String>) : LibraryPaths.Sink {
        var failFolders = 0
        var failKeys = 0
        override suspend fun cfg() = cfg.toMap()
        override suspend fun writeKeys(keys: Map<String, String>) { if (failKeys-- > 0) throw java.io.IOException("cfg"); cfg.putAll(keys) }
        override fun moveFolders(roots: Map<String, String>, back: Boolean) { if (failFolders-- > 0) throw java.io.IOException("prefs") }
    }

    private lateinit var playlist: File
    private val sink by lazy { Sink(mutableMapOf("rgui_browser_directory" to "$oldP/ROMs")) }
    private val paths by lazy { LibraryPaths(File(tmp.root, "paths.json")) }
    private fun steps(m: LibraryMove) = MoveSteps(m, paths, sink, { listOf(playlist) }, {})
    private fun go(block: suspend () -> Unit) = runBlocking { block() }

    /** A library at the old place, copied (not switched yet), and a playlist naming it. */
    private fun copied(): LibraryMove {
        put(old, "ROMs/snes/Zelda.sfc", "zelda rom ".repeat(50))
        put(old, "Saves/Zelda.srm", "save one")
        playlist = put(tmp.root, "Nintendo - SNES.lpl", """{"items":[{"path":"$oldP/ROMs/snes/Zelda.sfc","label":"Zelda"}]}""")
        return LibraryMove(File(tmp.root, "move.json")).apply { start(movePairs); copy(fat32 = false) }
    }

    private fun names(f: File) = LibraryPaths.strings(f.readText())

    @Test fun theSwitchFirstCopiesWhatChangedAtTheOldPlaceSinceTheCopy() = go {
        val m = copied()
        // RetroArch opened during the copy, or the files not copied waited for days: a newer save at the old place.
        put(old, "Saves/Zelda.srm", "save two", 1_800_000_000_000)
        val o = steps(m).switch(fat32 = false, stop = { false }) {}
        assertTrue(o is MoveSteps.Outcome.Moved)
        assertEquals("save two", File(new, "Saves/Zelda.srm").readText())
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        assertEquals("$newP/ROMs", sink.cfg["rgui_browser_directory"])
    }

    @Test fun cancelAfterAHalfSwitchPutsThePathsBackBeforeDeletingTheCopies() = go {
        val m = copied()
        sink.failFolders = 1
        runCatching { steps(m).switch(fat32 = false, stop = { false }) {} }
        assertEquals(LibraryPaths.Stage.SWITCHING, paths.stage)
        assertTrue("$newP/ROMs/snes/Zelda.sfc" in names(playlist))
        assertTrue(steps(LibraryMove(File(tmp.root, "move.json"))).cancel() is MoveSteps.Outcome.Over)
        assertTrue("$oldP/ROMs/snes/Zelda.sfc" in names(playlist))
        assertEquals("$oldP/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
        assertFalse(File(new, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "ROMs/snes/Zelda.sfc").exists())
    }

    @Test fun continueFinishesAStoppedSwitchAndAStoppedWayBack() = go {
        val m = copied()
        sink.failKeys = 1
        runCatching { steps(m).copy(fat32 = false, stop = { false }, step = {}) { _, _, _ -> } }
        assertEquals(LibraryPaths.Stage.SWITCHING, paths.stage)
        assertTrue(steps(m).copy(fat32 = false, stop = { false }, step = {}) { _, _, _ -> } is MoveSteps.Outcome.Moved)
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        sink.failFolders = 1
        runCatching { steps(m).back {} }
        assertEquals(LibraryPaths.Stage.UNDOING, paths.stage)
        assertTrue(steps(m).copy(fat32 = false, stop = { false }, step = {}) { _, _, _ -> } is MoveSteps.Outcome.Back)
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
        assertTrue("$oldP/ROMs/snes/Zelda.sfc" in names(playlist))
    }

    @Test fun goingBackNamesFilesChangedInBothPlaces() = go {
        val m = copied()
        steps(m).switch(fat32 = false, stop = { false }) {}
        put(new, "Saves/Zelda.srm", "played at the new place", 1_800_000_000_000)
        put(old, "Saves/Zelda.srm", "played at the old place", 1_810_000_000_000)
        val o = steps(m).back {} as MoveSteps.Outcome.Back
        assertEquals(listOf(MoveItem(1, "Zelda.srm")), o.bothKept)
        assertEquals("played at the old place", File(old, "Saves/Zelda.srm").readText())
    }

    @Test fun fat32FromTheMounts() {
        val mounts = "/dev/block/vold/public:179,1 /mnt/media_rw/1A2B-3C4D vfat rw,dirsync 0 0\n/dev/fuse /storage/1A2B-3C4D fuse rw 0 0\n" +
            "/dev/block/vold/public:179,65 /mnt/media_rw/5E6F-7A8B exfat rw 0 0"
        assertTrue(MoveRunner.isFat32(mounts, "1A2B-3C4D"))
        assertFalse(MoveRunner.isFat32(mounts, "5E6F-7A8B"))
    }

    @Test fun renameUndoFindsItsGamesAfterAMoveAndAfterGoingBack() {
        // Renamed at the old place before the move; the log stays on the old volume.
        put(old, "ROMs/snes/Zelda.sfc", "rom")
        RenameLog(oldP).add(RenameLog.Entry("$oldP/ROMs/snes/Zelda (USA).sfc", "$oldP/ROMs/snes/Zelda.sfc"))
        val log = File(old, ".pocket-bolts-renames/log.json")
        val roots = mapOf("$oldP/ROMs" to "$newP/ROMs")
        // Moved: the game is at the new place and the log names it there.
        put(new, "ROMs/snes/Zelda.sfc", "rom")
        log.writeText(LibraryPaths.rewrite(log.readText(), roots))
        assertEquals(1 to 0, RenameLog(oldP).putBack(FollowDirs()))
        assertTrue(File(new, "ROMs/snes/Zelda (USA).sfc").exists())
        // Gone back before that: the log names the old place again, and the undo runs there.
        RenameLog(oldP).add(RenameLog.Entry("$newP/ROMs/snes/Zelda (USA).sfc", "$newP/ROMs/snes/Zelda.sfc"))
        log.writeText(LibraryPaths.rewrite(log.readText(), roots.entries.associate { (o, n) -> n to o }))
        assertEquals(1 to 0, RenameLog(oldP).putBack(FollowDirs()))
        assertTrue(File(old, "ROMs/snes/Zelda (USA).sfc").exists())
    }

    /** Copied and switched: the paths point at the new place, the old copy is still there. */
    private fun moved(): LibraryMove = go2 { copied().also { steps(it).switch(fat32 = false, stop = { false }) {} } }
    private fun <T> go2(block: suspend () -> T): T = runBlocking { block() }

    @Test fun theDeleteBringsNewerFilesOverFirstThenDeletesTheOldCopy() = go {
        val m = moved()
        // Played at the old place after the switch (an app still on it): copied over before anything goes.
        put(old, "Saves/Zelda.srm", "save three", 1_900_000_000_000)
        val o = steps(m).deleteOld(fat32 = false, stop = { false }) { _, _ -> } as MoveSteps.Outcome.Deleted
        assertEquals("save three", File(new, "Saves/Zelda.srm").readText())
        assertEquals(2, o.files)
        assertEquals(emptyMap<MoveItem, LibraryMove.Stays>(), o.stays)
        assertFalse(File(old, "Saves/Zelda.srm").exists())
        assertFalse(File(old, "ROMs/snes/Zelda.sfc").exists())
        // Nothing left to go back to.
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
    }

    @Test fun aCopyGoneFromTheNewPlaceKeepsItsOldFile() = go {
        val m = moved()
        File(new, "Saves/Zelda.srm").delete()
        val o = steps(m).deleteOld(fat32 = false, stop = { false }) { _, _ -> } as MoveSteps.Outcome.Deleted
        assertEquals(LibraryMove.Stays.GONE_AT_TARGET, o.stays[MoveItem(1, "Zelda.srm")])
        assertTrue(File(old, "Saves/Zelda.srm").exists())
    }

    @Test fun aFileThatCannotBeReadStays() = go {
        val m = moved()
        m.hashOf = { f -> if (f.name == "Zelda.srm") throw java.io.IOException("read refused") else LibraryMove.hash(f) }
        val o = steps(m).deleteOld(fat32 = false, stop = { false }) { _, _ -> } as MoveSteps.Outcome.Deleted
        assertEquals(LibraryMove.Stays.UNREADABLE, o.stays[MoveItem(1, "Zelda.srm")])
        assertTrue(File(old, "Saves/Zelda.srm").exists())
    }

    @Test fun aFileChangedBetweenItsCompareAndTheDeleteStays() = go {
        val m = moved()
        // Compared first (path order: the ROM), then an app saves into it while the next file is compared.
        val o = steps(m).deleteOld(fat32 = false, stop = { false }) { i, _ ->
            if (i == 1) put(old, "ROMs/snes/Zelda.sfc", "zelda rom ".repeat(50) + "!", 1_950_000_000_000)
        } as MoveSteps.Outcome.Deleted
        assertEquals(LibraryMove.Stays.CHANGED_DURING, o.stays[MoveItem(0, "snes/Zelda.sfc")])
        assertTrue(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertFalse(File(old, "Saves/Zelda.srm").exists())
    }

    @Test fun aKillInTheMiddleOfTheDeleteThenGoBackBringsEverythingBack() = go {
        moved()
        // Armed at the last compare: its own volume check, the first delete's, then killed at the second delete.
        var armed = false
        var calls = 0
        val killed = LibraryMove(File(tmp.root, "move.json")) { if (armed && ++calls >= 3) throw LibraryMove.Killed() else true }
        runCatching { steps(killed).deleteOld(fat32 = false, stop = { false }) { i, n -> if (i == n - 1) armed = true } }
        assertFalse(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "Saves/Zelda.srm").exists())
        // The paths still point at the new place: going back is still possible, and brings the deleted file back.
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        val m = LibraryMove(File(tmp.root, "move.json"))
        assertTrue(steps(m).back {} is MoveSteps.Outcome.Back)
        assertEquals("zelda rom ".repeat(50), File(old, "ROMs/snes/Zelda.sfc").readText())
        assertTrue("$oldP/ROMs/snes/Zelda.sfc" in names(playlist))
    }

    @Test fun aCardTakenOutInTheMiddleOfTheDeleteStopsItAndPressingDeleteAgainFinishes() = go {
        moved()
        // The card goes at the second delete: the ROM is already gone, the save not yet.
        var armed = false
        var calls = 0
        val out = LibraryMove(File(tmp.root, "move.json")) { !(armed && ++calls >= 3) }
        try { steps(out).deleteOld(fat32 = false, stop = { false }) { i, n -> if (i == n - 1) armed = true }; org.junit.Assert.fail() } catch (e: com.brumeh.pocketbolts.folders.CardOut) {}
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        assertFalse(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "Saves/Zelda.srm").exists())
        val o = steps(LibraryMove(File(tmp.root, "move.json"))).deleteOld(fat32 = false, stop = { false }) { _, _ -> } as MoveSteps.Outcome.Deleted
        assertFalse(File(old, "Saves/Zelda.srm").exists())
        assertEquals(emptyMap<MoveItem, LibraryMove.Stays>(), o.stays)
    }

    @Test fun stopBeforeTheDeleteDeletesNothing() = go {
        val m = moved()
        assertEquals(MoveSteps.Outcome.Stopped, steps(m).deleteOld(fat32 = false, stop = { true }) { _, _ -> })
        assertTrue(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "Saves/Zelda.srm").exists())
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
    }

    @Test fun appsStillOnTheOldPlaceBlockTheDelete() {
        val roots = mapOf("/storage/emulated/0/ROMs" to "/storage/5E6F-7A8B/ROMs")
        val dumpsys = """
  * UID 10231 holds:
    UriPermission{5d2e1c0 0 content://com.android.externalstorage.documents/tree/primary%3AROMs%2Fgc}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=org.dolphinemu.dolphinemu
      persistedModeFlags=0x3
    UriPermission{5d2e1c1 0 content://com.android.externalstorage.documents/tree/primary%3AROMs%2Fps2}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=com.armsx2
      persistedModeFlags=0x3
    UriPermission{5d2e1c2 0 content://com.android.externalstorage.documents/tree/5E6F-7A8B%3AROMs%2Fps2}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=com.armsx2
      persistedModeFlags=0x3
"""
        val apps = listOf(
            MoveSteps.App("Dolphin", "org.dolphinemu.dolphinemu", listOf("gc", "wii")),
            MoveSteps.App("ARMSX2", "com.armsx2", listOf("ps2")),
            MoveSteps.App("Cemu", "info.cemu.cemu", listOf("wiiu")),
        )
        val cfgOld = mapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs")
        val cfgNew = mapOf("rgui_browser_directory" to "/storage/5E6F-7A8B/ROMs")
        // Dolphin holds only the old gc folder; ARMSX2 holds both, the new one added; Cemu holds none.
        assertEquals(listOf("RetroArch", "Dolphin"), MoveSteps.stillOnOld(cfgOld, roots, "/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", dumpsys, apps) { true })
        assertEquals(listOf("Dolphin"), MoveSteps.stillOnOld(cfgNew, roots, "/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", dumpsys, apps) { true })
        // Without a shell the standalones are not checked: only RetroArch's config decides here.
        assertEquals(emptyList<String>(), MoveSteps.stillOnOld(cfgNew, roots, "/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", null, apps) { true })
    }

    @Test fun aCopyThatStillDiffersAfterOneMoreCopyDeletesNothing() = go {
        val m = moved()
        // A failing card: the copy reads back wrong whatever is written to it.
        val bad = File(new, "ROMs/snes/Zelda.sfc")
        val mtime = bad.lastModified()
        bad.writeText("zelda rom ".repeat(49) + "broken rom")
        bad.setLastModified(mtime)
        m.hashOf = { f -> if (f.path == bad.path) "0000" else LibraryMove.hash(f) }
        try { steps(m).deleteOld(fat32 = false, stop = { false }) { _, _ -> }; org.junit.Assert.fail() } catch (e: com.brumeh.pocketbolts.folders.BadCopy) {}
        assertTrue(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "Saves/Zelda.srm").exists())
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
    }

    @Test fun anEmptyOldFolderDoesNotBlock() {
        val roots = mapOf("/storage/emulated/0/ROMs" to "/storage/5E6F-7A8B/ROMs")
        val dumpsys = """
    UriPermission{5d2e1c0 0 content://com.android.externalstorage.documents/tree/primary%3AROMs%2Fgc}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=org.dolphinemu.dolphinemu
      persistedModeFlags=0x3
    UriPermission{5d2e1c1 0 content://com.android.externalstorage.documents/tree/primary%3AROMs%2Fwii}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=org.dolphinemu.dolphinemu
      persistedModeFlags=0x3
    UriPermission{5d2e1c2 0 content://com.android.externalstorage.documents/tree/5E6F-7A8B%3AROMs%2Fgc}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=org.dolphinemu.dolphinemu
      persistedModeFlags=0x3
"""
        val dolphin = listOf(MoveSteps.App("Dolphin", "org.dolphinemu.dolphinemu", listOf("gc", "wii")))
        // The old wii folder is empty: not copied, so its guide cannot add a new one; it must not block for ever.
        val withFiles = setOf("/storage/emulated/0/ROMs/gc")
        assertEquals(emptyList<String>(), MoveSteps.stillOnOld(emptyMap(), roots, "/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", dumpsys, dolphin) { it in withFiles })
        assertEquals(listOf("Dolphin"), MoveSteps.stillOnOld(emptyMap(), roots, "/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", dumpsys, dolphin) { true })
    }

    @Test fun theDeleteChecksTheAppsItselfBeforeItCompares() = go {
        val m = moved()
        assertEquals(MoveSteps.Outcome.Blocked(listOf("Dolphin")), steps(m).deleteOld(fat32 = false, stop = { false }, blocked = { listOf("Dolphin") }) { _, _ -> })
        assertTrue(File(old, "ROMs/snes/Zelda.sfc").exists())
        assertTrue(File(old, "Saves/Zelda.srm").exists())
    }

    @Test fun stoppedInTheDeleteShowsWhatTheDiskSays() {
        // The paths point at the new place: Stop in the delete's check is MOVED again, never Continue/Cancel.
        assertEquals(MoveRunner.Phase.MOVED, MoveRunner.phaseFor(LibraryPaths.Stage.MOVED, journal = true, back = false))
        assertEquals(MoveRunner.Phase.MOVED, MoveRunner.phaseFor(LibraryPaths.Stage.UNDOING, journal = true, back = false))
        assertEquals(MoveRunner.Phase.STOPPED, MoveRunner.phaseFor(LibraryPaths.Stage.SWITCHING, journal = true, back = false))
        assertEquals(MoveRunner.Phase.STOPPED, MoveRunner.phaseFor(LibraryPaths.Stage.NONE, journal = true, back = false))
        assertEquals(MoveRunner.Phase.BACK, MoveRunner.phaseFor(LibraryPaths.Stage.NONE, journal = true, back = true))
        assertEquals(MoveRunner.Phase.IDLE, MoveRunner.phaseFor(LibraryPaths.Stage.NONE, journal = false, back = false))
    }

    /** A save played at the new place and a new file made there, then Cancel: both come back before anything goes. */
    private suspend fun cancelKeepsWhatWasMadeAtTheNewPlace() {
        put(new, "Saves/Zelda.srm", "played at the new place", 1_800_000_000_000)
        put(new, "Saves/Other.srm", "made at the new place", 1_800_000_000_000)
        val o = steps(LibraryMove(File(tmp.root, "move.json"))).cancel() as MoveSteps.Outcome.Over
        assertEquals(emptyList<MoveItem>(), o.stay)
        assertEquals("played at the new place", File(old, "Saves/Zelda.srm").readText())
        assertEquals("made at the new place", File(old, "Saves/Other.srm").readText())
        assertTrue("$oldP/ROMs/snes/Zelda.sfc" in names(playlist))
        assertEquals("$oldP/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
        assertFalse(File(new, "ROMs/snes/Zelda.sfc").exists())
        assertFalse(File(new, "Saves/Zelda.srm").exists())
    }

    @Test fun cancelAfterAHalfSwitchBringsBackSavesMadeAtTheNewPlace() = go {
        val m = copied()
        sink.failFolders = 1
        runCatching { steps(m).switch(fat32 = false, stop = { false }) {} }
        assertEquals(LibraryPaths.Stage.SWITCHING, paths.stage)
        cancelKeepsWhatWasMadeAtTheNewPlace()
    }

    @Test fun cancelAfterTheSwitchBringsBackSavesMadeAtTheNewPlace() = go {
        moved()
        cancelKeepsWhatWasMadeAtTheNewPlace()
    }

    @Test fun theEmulatorsScreenSkipsAnEsdeFolderTheMoveLeft() {
        val old = setOf("/storage/emulated/0/ROMs")
        assertEquals("/storage/5E6F-7A8B/ROMs", MoveRunner.gamesFolder("/storage/emulated/0/ROMs", "/storage/5E6F-7A8B/ROMs", old))
        // Gone from disk (esdeRoms gives null): the saved folder.
        assertEquals("/storage/5E6F-7A8B/ROMs", MoveRunner.gamesFolder(null, "/storage/5E6F-7A8B/ROMs", old))
        // Picked again in ES-DE: its folder again.
        assertEquals("/storage/5E6F-7A8B/Games", MoveRunner.gamesFolder("/storage/5E6F-7A8B/Games", "/storage/5E6F-7A8B/ROMs", old))
        assertEquals("/storage/emulated/0/ROMs2", MoveRunner.gamesFolder("/storage/emulated/0/ROMs2", "/storage/5E6F-7A8B/ROMs", old))
    }

    @Test fun aStepWhoseFileAccessFailsLeavesJournalRecordAndFilesAlone() = go {
        moved()
        val journal = File(tmp.root, "move.json")
        val record = File(tmp.root, "paths.json")
        fun disk() = listOf(journal.readText(), record.readText(), old.walkTopDown().filter { it.isFile }.map { it.path to it.readText() }.toList().toString(),
            new.walkTopDown().filter { it.isFile }.map { it.path to it.readText() }.toList().toString(), playlist.readText(), sink.cfg.toString())
        val before = disk()
        // Without the access every file reads as missing: each step must stop before it reads anything.
        val denied = MoveSteps(LibraryMove(journal), paths, sink, { listOf(playlist) }, {}) { throw com.brumeh.pocketbolts.NoFileAccess("refused") }
        val steps: List<suspend () -> Any> = listOf(
            { denied.cancel() }, { denied.deleteOld(false, { false }) { _, _ -> } }, { denied.prepareDelete(false) { false } },
            { denied.back {} }, { denied.deleteNew() }, { denied.switch(false, { false }) {} },
            { denied.copy(false, { false }, {}) { _, _, _ -> } },
        )
        for (step in steps) {
            try { step(); org.junit.Assert.fail() } catch (e: com.brumeh.pocketbolts.NoFileAccess) {}
            assertEquals(before, disk())
        }
    }

    @Test fun aDeleteOrCancelResultIsSeenBeforeANewSummary() {
        val idle = com.brumeh.pocketbolts.folders.MoveRunner.State()
        val deleted = idle.copy(deleted = 120 to 4_000_000L)
        val left = idle.copy(notCopied = listOf("/storage/emulated/0/ROMs/x.zip"))
        assertTrue(com.brumeh.pocketbolts.folders.MoveRunner.resultFirst(ran = true, s = deleted))
        assertTrue(com.brumeh.pocketbolts.folders.MoveRunner.resultFirst(ran = true, s = left))
        // Opened later by Choose where, or nothing to say: the Summary as before.
        assertFalse(com.brumeh.pocketbolts.folders.MoveRunner.resultFirst(ran = false, s = deleted))
        assertFalse(com.brumeh.pocketbolts.folders.MoveRunner.resultFirst(ran = true, s = idle))
    }

    @Test fun ppssppsMemoryStickByWhereItReallyIs() {
        val roots = mapOf("/storage/emulated/0/Saves" to "/storage/1A2B-3C4D/Saves", "/storage/emulated/0/ROMs" to "/storage/1A2B-3C4D/ROMs")
        // Inside the Saves folder that moves: its new place, and the delete waits for it.
        assertEquals("/storage/1A2B-3C4D/Saves/PPSSPP", MoveSteps.ppssppMoves("/storage/emulated/0/Saves/PPSSPP", roots))
        // Elsewhere: it stays (said with its real place); not found: unknown, so it is one Bolts cannot check.
        assertEquals("", MoveSteps.ppssppMoves("/storage/emulated/0/PSP", roots))
        assertEquals(null, MoveSteps.ppssppMoves(null, roots))
    }
}

