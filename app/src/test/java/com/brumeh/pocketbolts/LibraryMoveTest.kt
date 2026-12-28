package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.CardOut
import com.brumeh.pocketbolts.folders.LibraryMove
import com.brumeh.pocketbolts.folders.LibraryMove.Stays
import com.brumeh.pocketbolts.folders.MoveItem
import com.brumeh.pocketbolts.folders.MovePair
import com.brumeh.pocketbolts.folders.MoveRefused
import com.brumeh.pocketbolts.folders.Refusal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryMoveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val old by lazy { tmp.newFolder("old") }
    private val new by lazy { tmp.newFolder("new") }
    private val journal by lazy { File(tmp.root, "move.json") }
    private val folders by lazy { listOf(MovePair("$old/ROMs", "$new/ROMs"), MovePair("$old/Saves", "$new/Saves", check = true)) }

    private fun put(root: File, rel: String, text: String, mtime: Long = 1_700_000_000_000) =
        File(root, rel).apply { parentFile!!.mkdirs(); writeText(text); setLastModified(mtime) }

    /** A small library at the old place. */
    private fun library() {
        put(old, "ROMs/gba/Golden Sun.gba", "gba rom ".repeat(200))
        put(old, "ROMs/gba/Zelda.gba", "zelda ".repeat(300))
        put(old, "ROMs/psx/Game (Disc 1).bin", "disc ".repeat(500))
        put(old, "Saves/Golden Sun.srm", "save-a".repeat(8))
    }

    /** Every file under [dir]: path to (content, time). */
    private fun snapshot(dir: File) = dir.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(dir).invariantSeparatorsPath to (it.readText() to it.lastModified()) }

    private fun move(present: () -> Boolean = { true }) = LibraryMove(journal, present)

    private fun moved(): LibraryMove {
        library()
        return move().apply { start(folders); copy(fat32 = false) }
    }

    @Test fun copyAndChecksNeverWriteTheSourceAndKeepTimes() {
        library()
        val before = snapshot(old)
        val m = move()
        m.start(folders)
        val r = m.copy(fat32 = false)
        assertFalse(r.stopped)
        assertEquals(emptyList<String>(), m.quickCheck())
        m.newerFiles(fat32 = false)
        assertEquals(before, snapshot(old))
        // Same content, same times (where the file system keeps them), same folder names.
        assertEquals(before, snapshot(new))
    }

    @Test fun aDifferentFileWithTheSameNameIsNeverOverwrittenNorItsSourceDeleted() {
        library()
        put(new, "ROMs/psx/Game (Disc 1).bin", "someone else's, other size")
        // Same name and size, other content: saves are often fixed size.
        put(new, "Saves/Golden Sun.srm", "save-b".repeat(8))
        val m = move()
        m.start(folders)
        assertEquals(listOf(rom("psx/Game (Disc 1).bin"), save("Golden Sun.srm")), m.copy(fat32 = false).conflicts)
        assertEquals(emptyList<String>(), m.quickCheck())
        m.newerFiles(fat32 = false)
        val d = m.deleteOld()!!
        assertEquals("someone else's, other size", File(new, "ROMs/psx/Game (Disc 1).bin").readText())
        assertEquals("save-b".repeat(8), File(new, "Saves/Golden Sun.srm").readText())
        assertTrue(File(old, "ROMs/psx/Game (Disc 1).bin").exists())
        assertTrue(File(old, "Saves/Golden Sun.srm").exists())
        assertEquals(Stays.NOT_COPIED, d.stays[rom("psx/Game (Disc 1).bin")])
        assertEquals(Stays.NOT_COPIED, d.stays[save("Golden Sun.srm")])
        // The rest went.
        assertFalse(File(old, "ROMs/gba/Zelda.gba").exists())
    }

    @Test fun cancelDeletesOnlyWhatBoltsMadeAndStillAsItMadeIt() {
        library()
        val before = snapshot(old)
        put(new, "ROMs/gba/Golden Sun.gba", "gba rom ".repeat(200))
        put(new, "ROMs/gba/Mine.gba", "the user's own")
        put(new, "ROMs/psx/Game (Disc 1).bin", "different")
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        // Played at the new place before the cancel: not as Bolts made it.
        put(new, "Saves/Golden Sun.srm", "played on")
        assertEquals(listOf(save("Golden Sun.srm")), m.cancel())
        assertFalse(File(new, "ROMs/gba/Zelda.gba").exists())
        assertTrue(File(new, "ROMs/gba/Golden Sun.gba").exists())
        assertEquals("the user's own", File(new, "ROMs/gba/Mine.gba").readText())
        assertEquals("different", File(new, "ROMs/psx/Game (Disc 1).bin").readText())
        assertEquals("played on", File(new, "Saves/Golden Sun.srm").readText())
        assertEquals(before, snapshot(old))
        assertFalse(m.started)
    }

    @Test fun cancelRemovesTheFoldersItMadeWhenEmpty() {
        library()
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        m.cancel()
        assertFalse(File(new, "ROMs").exists())
        assertFalse(File(new, "Saves").exists())
    }

    @Test fun aKillBeforeTheRenameLeavesNoHalfFileAndResumeCopiesItAgain() {
        library()
        val before = snapshot(old)
        val m = move()
        m.start(folders)
        m.hook = { if (it == "temp") throw killed() }
        runCatching { m.copy(fat32 = false) }
        val first = File(new, "ROMs/gba/Golden Sun.gba")
        assertFalse(first.exists())
        assertTrue(LibraryMove.temp(first).exists())
        move().copy(fat32 = false)
        assertFalse(LibraryMove.temp(first).exists())
        assertEquals(before, snapshot(new))
        assertEquals(before, snapshot(old))
    }

    @Test fun aKillAfterTheRenameIsOursOnlyIfItEqualsTheSource() {
        library()
        val m = move()
        m.start(folders)
        m.hook = { if (it == "renamed") throw killed() }
        runCatching { m.copy(fat32 = false) }
        // Resumed with the file as Bolts wrote it: it counts as Bolts', so Cancel deletes it.
        move().cancel()
        assertFalse(File(new, "ROMs/gba/Golden Sun.gba").exists())

        val again = move()
        again.start(folders)
        again.hook = { if (it == "renamed") throw killed() }
        runCatching { again.copy(fat32 = false) }
        // Someone else's file under that name by the time of the resume: left alone and listed.
        put(new, "ROMs/gba/Golden Sun.gba", "replaced meanwhile")
        assertTrue("ROMs entry listed", rom("gba/Golden Sun.gba") in move().copy(fat32 = false).conflicts)
        move().cancel()
        assertEquals("replaced meanwhile", File(new, "ROMs/gba/Golden Sun.gba").readText())
    }

    @Test fun aCutOrUnknownJournalLineNeverCountsAsDone() {
        library()
        val m = move()
        m.start(folders)
        journal.appendText("{\"e\":\"wormhole\",\"r\":0,\"p\":\"gba/Zelda.gba\"}\n")
        // A power loss mid-line: no newline at the end.
        journal.appendText("{\"e\":\"done\",\"r\":0,\"p\":\"gba/Golden Sun.gba\",\"size\":1600")
        m.copy(fat32 = false)
        assertEquals(snapshot(old), snapshot(new))
        // Lines written after the cut one are read.
        assertEquals(listOf(save("Golden Sun.srm")), move().apply { put(new, "Saves/Golden Sun.srm", "x") }.cancel())
    }

    @Test fun tempFilesTheJournalDoesNotNameAreLeftAlone() {
        library()
        val strayNew = put(new, "ROMs/gba/${LibraryMove.TEMP}other.gba", "not ours")
        val strayOld = put(old, "ROMs/gba/${LibraryMove.TEMP}x.gba", "not ours either")
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        m.cancel()
        assertTrue(strayNew.exists())
        assertTrue(strayOld.exists())
    }

    @Test fun theConfirmCountsOnlyWhatTheDeleteRemoves() {
        library()
        // Not copied (another file of that name there): it stays, so the confirm does not count it.
        put(new, "Saves/Golden Sun.srm", "save-b".repeat(8))
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        m.newerFiles(fat32 = false)
        val gone = m.toDelete()
        assertEquals(setOf(0), gone.keys)
        val d = m.deleteOld()!!
        assertEquals(d.files to d.bytes, gone.getValue(0))
        assertEquals(3, d.files)
    }

    @Test fun deleteRemovesOnlyFilesJustComparedEqual() {
        val m = moved()
        put(new, "Saves/Golden Sun.srm", "played at the new place")
        put(old, "ROMs/gba/New Game.gba", "added after the copy")
        // A bad card: same size and time, other bytes. Ours as written, so copied once more, then equal.
        val bad = File(new, "ROMs/gba/Zelda.gba")
        val t = bad.lastModified()
        bad.writeText("ZELDA ".repeat(300))
        bad.setLastModified(t)
        val d = m.deleteOld()!!
        assertEquals(Stays.CHANGED_AT_TARGET, d.stays[save("Golden Sun.srm")])
        assertTrue(File(old, "Saves/Golden Sun.srm").exists())
        assertTrue(File(old, "ROMs/gba/New Game.gba").exists())
        assertFalse(File(old, "ROMs/gba/Zelda.gba").exists())
        assertEquals("zelda ".repeat(300), bad.readText())
        assertEquals(3, d.files)
        assertTrue(m.finished)
    }

    @Test fun aCopyThatDiffersButWasChangedSinceIsNotCopiedOver() {
        val m = moved()
        val copy = File(new, "Saves/Golden Sun.srm")
        copy.writeText("SAVE-A".repeat(8))
        copy.setLastModified(1_800_000_000_000)
        assertEquals(listOf(save("Golden Sun.srm")), m.quickCheck())
        assertEquals("SAVE-A".repeat(8), copy.readText())
    }

    @Test fun stopBeforeTheDeleteDeletesNothing() {
        val m = moved()
        val before = snapshot(old)
        assertNull(m.deleteOld(stop = { true }))
        assertEquals(before, snapshot(old))
    }

    @Test fun aCardTakenOutStopsAndDeletesNothing() {
        val m = moved()
        val before = snapshot(old)
        var calls = 0
        val out = LibraryMove(journal) { ++calls <= 2 }
        try { out.deleteOld(); fail() } catch (e: CardOut) {}
        assertEquals(before, snapshot(old))
        // Out between the check and the first delete: still nothing deleted.
        calls = 0
        val later = LibraryMove(journal) { ++calls <= 4 }
        try { later.deleteOld(); fail() } catch (e: CardOut) {}
        assertEquals(before, snapshot(old))
        // And during the copy: nothing written.
        val other = File(tmp.root, "other.json")
        val copyOut = LibraryMove(other) { false }
        try { copyOut.start(listOf(MovePair("$old/ROMs", "${tmp.newFolder("new2")}/ROMs"))); fail() } catch (e: CardOut) {}
        assertFalse(File(tmp.root, "new2/ROMs").exists())
        assertTrue(m.started)
    }

    @Test fun foldersInsideEachOtherAreRefused() {
        library()
        fun r(vararg p: Pair<String, String>) = LibraryMove.refusal(p.map { MovePair(it.first, it.second) })
        assertEquals(Refusal.TARGET_IN_SOURCE, r("$old/ROMs" to "$old/ROMs/new"))
        assertEquals(Refusal.SOURCE_IN_TARGET, r("$old/ROMs" to "$old"))
        assertEquals(Refusal.NESTED_SOURCES, r("$old/ROMs" to "$new/ROMs", "$old/ROMs/psx" to "$new/PS1"))
        assertEquals(Refusal.NESTED_TARGETS, r("$old/ROMs" to "$new/ROMs", "$old/Saves" to "$new/ROMs/saves"))
        // The same folder through two paths.
        assertEquals(Refusal.TARGET_IN_SOURCE, r("$old/ROMs" to "$old/Saves/../ROMs"))
        assertEquals(Refusal.NESTED_SOURCES, r("$old/ROMs" to "$new/ROMs", "$old/Saves/../ROMs" to "$new/Other"))
        assertNull(r(*folders.map { it.from to it.to }.toTypedArray()))
        try { move().start(listOf(MovePair("$old/ROMs", "$old/ROMs/x"))); fail() } catch (e: MoveRefused) {}
        assertFalse(move().started)
    }

    @Test fun savesInsideROMsFoldWithTheirParent() {
        val folded = LibraryMove.fold(listOf(MovePair("$old/ROMs", "$new/ROMs"), MovePair("$old/ROMs/saves", "$new/ROMs/saves")))
        assertEquals(listOf(MovePair("$old/ROMs", "$new/ROMs")), folded)
        assertNull(LibraryMove.refusal(folded))
        // Going somewhere else than inside the parent's target: not foldable, refused.
        val apart = LibraryMove.fold(listOf(MovePair("$old/ROMs", "$new/ROMs"), MovePair("$old/ROMs/saves", "$new/Saves")))
        assertEquals(Refusal.NESTED_SOURCES, LibraryMove.refusal(apart))
    }

    @Test fun aTimeZoneChangeAloneChangesNothing() {
        val m = moved()
        // FAT keeps local time: a time zone change moves every time on the card.
        (old.walkTopDown() + new.walkTopDown()).filter { it.isFile }.forEach { it.setLastModified(it.lastModified() + 3_600_000) }
        val n = m.newerFiles(fat32 = false)
        assertEquals(LibraryMove.Newer(0, emptyList(), emptyList()), n)
        assertEquals(4, m.deleteOld()!!.files)
    }

    @Test fun newerFilesAreCopiedAndChangedInBothKeepsBoth() {
        val m = moved()
        put(old, "ROMs/gba/Zelda.gba", "zelda patched", 1_800_000_000_000)
        put(old, "Saves/Golden Sun.srm", "saved at the old place", 1_800_000_000_000)
        put(new, "Saves/Golden Sun.srm", "saved at the new place", 1_800_000_000_000)
        val n = m.newerFiles(fat32 = false)
        assertEquals(1, n.copied)
        assertEquals(listOf(save("Golden Sun.srm")), n.bothKept)
        assertEquals("zelda patched", File(new, "ROMs/gba/Zelda.gba").readText())
        assertEquals("saved at the new place", File(new, "Saves/Golden Sun.srm").readText())
        assertEquals("saved at the old place", File(new, "Saves/Golden Sun (old place).srm").readText())
        val d = m.deleteOld()!!
        assertEquals(Stays.BOTH_CHANGED, d.stays[save("Golden Sun.srm")])
        assertTrue(File(old, "Saves/Golden Sun.srm").exists())
        assertFalse(File(old, "ROMs/gba/Zelda.gba").exists())
    }

    @Test fun filesOverFat32sLimitStayAndAreListed() {
        library()
        val m = move()
        m.fat32Max = 2_000
        val scan = m.scan(folders, fat32 = true)
        assertEquals(listOf(rom("psx/Game (Disc 1).bin")), scan.big)
        assertEquals(3, scan.files)
        m.start(folders)
        assertEquals(listOf(rom("psx/Game (Disc 1).bin")), m.copy(fat32 = true).big)
        assertFalse(File(new, "ROMs/psx/Game (Disc 1).bin").exists())
        assertEquals(Stays.NOT_COPIED, m.deleteOld()!!.stays[rom("psx/Game (Disc 1).bin")])
        assertTrue(File(old, "ROMs/psx/Game (Disc 1).bin").exists())
    }

    @Test fun goingBackCopiesNewSavesBackAndDeletesOnlyOurUnchangedCopies() {
        val m = moved()
        put(new, "Saves/Golden Sun.srm", "played at the new place", 1_800_000_000_000)
        assertEquals(1, m.copyBack().copied)
        assertEquals("played at the new place", File(old, "Saves/Golden Sun.srm").readText())
        // Changed at the new place after going back: the old place does not hold it, so it stays.
        put(new, "ROMs/gba/Zelda.gba", "patched after", 1_900_000_000_000)
        put(new, "ROMs/gba/Mine.gba", "not ours")
        assertEquals(listOf(rom("gba/Zelda.gba")), m.deleteNew())
        assertFalse(File(new, "Saves/Golden Sun.srm").exists())
        assertFalse(File(new, "ROMs/gba/Golden Sun.gba").exists())
        assertTrue(File(new, "ROMs/gba/Zelda.gba").exists())
        assertTrue(File(new, "ROMs/gba/Mine.gba").exists())
        assertTrue(File(old, "ROMs/gba/Golden Sun.gba").exists())
    }

    @Test fun besideNamesKeepTheExtension() {
        assertEquals("Pokemon Emerald (old place).srm", LibraryMove.besideName("Pokemon Emerald.srm", "old place"))
        assertEquals("README (new place)", LibraryMove.besideName("README", "new place"))
    }

    @Test fun anOlderSaveOfTheSameSizeAtTheTargetIsAConflict() {
        library()
        put(new, "Saves/Golden Sun.srm", "older-".repeat(8))
        // A .sav beside the ROMs: small, so compared in any folder.
        put(old, "ROMs/gba/Golden Sun.sav", "new progress")
        put(new, "ROMs/gba/Golden Sun.sav", "old progress")
        val m = move()
        m.start(folders)
        assertEquals(setOf(save("Golden Sun.srm"), rom("gba/Golden Sun.sav")), m.copy(fat32 = false).conflicts.toSet())
        assertEquals("older-".repeat(8), File(new, "Saves/Golden Sun.srm").readText())
        assertEquals("old progress", File(new, "ROMs/gba/Golden Sun.sav").readText())
    }

    @Test fun aBigFileOfTheSameNameAndSizeIsTakenAsTheSameButStillComparedBeforeTheDelete() {
        library()
        put(new, "ROMs/gba/Zelda.gba", "ZELDA ".repeat(300))
        val m = move()
        m.compareMax = 10
        m.start(folders)
        assertEquals(emptyList<String>(), m.copy(fat32 = false).conflicts)
        assertEquals(Stays.DIFFERENT, m.deleteOld()!!.stays[rom("gba/Zelda.gba")])
        assertTrue(File(old, "ROMs/gba/Zelda.gba").exists())
        assertEquals("ZELDA ".repeat(300), File(new, "ROMs/gba/Zelda.gba").readText())
    }

    @Test fun cancelKeepsACopyWhoseSourceWentOrChanged() {
        val m = moved()
        File(old, "ROMs/gba/Zelda.gba").delete()
        put(old, "ROMs/psx/Game (Disc 1).bin", "changed at the old place", 1_800_000_000_000)
        // Only the time moved (a time zone change): equal by content, so the copy goes.
        File(old, "ROMs/gba/Golden Sun.gba").let { it.setLastModified(it.lastModified() + 3_600_000) }
        assertEquals(setOf(rom("gba/Zelda.gba"), rom("psx/Game (Disc 1).bin")), m.cancel().toSet())
        assertEquals("zelda ".repeat(300), File(new, "ROMs/gba/Zelda.gba").readText())
        assertTrue(File(new, "ROMs/psx/Game (Disc 1).bin").exists())
        assertFalse(File(new, "ROMs/gba/Golden Sun.gba").exists())
    }

    @Test fun anIntactCopyIsNotReplacedByAFailingOldCard() {
        val m = moved()
        // Same size and time, other bytes: the old card reads wrong now.
        val src = File(old, "ROMs/gba/Zelda.gba")
        val t = src.lastModified()
        src.writeText("zeldA ".repeat(300))
        src.setLastModified(t)
        // Really changed at the old place (size or time): copied again, then deleted.
        put(old, "ROMs/psx/Game (Disc 1).bin", "patched disc", 1_800_000_000_000)
        val d = m.deleteOld()!!
        assertEquals(Stays.OLD_PLACE_DIFFERS, d.stays[rom("gba/Zelda.gba")])
        assertEquals("zelda ".repeat(300), File(new, "ROMs/gba/Zelda.gba").readText())
        assertTrue(src.exists())
        assertEquals("patched disc", File(new, "ROMs/psx/Game (Disc 1).bin").readText())
        assertFalse(File(old, "ROMs/psx/Game (Disc 1).bin").exists())
    }

    @Test fun goingBackBringsWhatWasMadeAtTheNewPlaceAndListsTheRest() {
        library()
        put(new, "ROMs/gba/Mine.gba", "on the card before the move")
        put(new, "Saves/Golden Sun.srm", "save-a".repeat(8))
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        put(new, "Saves/Pokemon.srm", "first played at the new place")
        put(new, "Saves/Golden Sun.srm", "same file at first, played since", 1_800_000_000_000)
        put(new, "ROMs/gba/Zelda.sav", "new place's")
        put(old, "ROMs/gba/Zelda.sav", "old place's")
        val b = m.copyBack()
        assertEquals("first played at the new place", File(old, "Saves/Pokemon.srm").readText())
        assertFalse(File(old, "ROMs/gba/Mine.gba").exists())
        assertEquals(listOf(save("Golden Sun.srm")), b.beside)
        assertEquals("same file at first, played since", File(old, "Saves/Golden Sun (new place).srm").readText())
        assertEquals("save-a".repeat(8), File(old, "Saves/Golden Sun.srm").readText())
        assertEquals(listOf(rom("gba/Zelda.sav")), b.notBack)
        assertEquals("old place's", File(old, "ROMs/gba/Zelda.sav").readText())
        // The new copy goes where the old place holds the same; what is not Bolts' stays.
        m.deleteNew()
        assertFalse(File(new, "Saves/Pokemon.srm").exists())
        assertTrue(File(new, "ROMs/gba/Mine.gba").exists())
        assertTrue(File(new, "Saves/Golden Sun.srm").exists())
        assertTrue(File(new, "ROMs/gba/Zelda.sav").exists())
    }

    @Test fun aFileThatCannotBeWrittenIsListedAndTheMoveGoesOn() {
        library()
        val before = snapshot(old)
        val m = move()
        m.start(folders)
        m.hook = { if (it == "open Zelda.gba") throw java.io.IOException("name refused") }
        val c = m.copy(fat32 = false)
        assertEquals(listOf(rom("gba/Zelda.gba")), c.failed)
        assertTrue(File(new, "ROMs/psx/Game (Disc 1).bin").exists())
        assertFalse(File(new, "ROMs/gba/Zelda.gba").exists())
        assertEquals(Stays.FAILED, m.deleteOld()!!.stays[rom("gba/Zelda.gba")])
        assertEquals(before["ROMs/gba/Zelda.gba"], snapshot(old)["ROMs/gba/Zelda.gba"])
    }

    @Test fun aFullCardStopsTheMove() {
        library()
        val m = move()
        m.start(folders)
        m.hook = { if (it == "open Zelda.gba") throw java.io.IOException("write failed: ENOSPC (No space left on device)") }
        try { m.copy(fat32 = false); fail() } catch (e: NoSpace) {}
        assertFalse(File(new, "ROMs/psx/Game (Disc 1).bin").exists())
    }

    @Test fun theTempNameStaysShortWhateverTheFileName() {
        val long = File("x", "a".repeat(240) + ".gba")
        assertEquals(LibraryMove.TEMP.length + 16, LibraryMove.temp(long).name.length)
    }

    @Test fun newerFilesPassesStopAndProgress() {
        val m = moved()
        put(old, "ROMs/gba/Added.gba", "added after the copy")
        val seen = mutableListOf<String>()
        m.newerFiles(fat32 = false, progress = { _, _, p -> seen += p })
        assertTrue("gba/Added.gba" in seen)
        put(old, "ROMs/gba/Added 2.gba", "another")
        assertTrue(m.newerFiles(fat32 = false, stop = { true }).stopped)
        assertFalse(File(new, "ROMs/gba/Added 2.gba").exists())
    }

    // Measured with 5,000 files on the build PC (NTFS): copy 25.5 s, check and delete 7.0 s, about 5 ms a file, nearly all
    // of it the three flushes per file. No wall-clock limit: it fails on a busy PC. The test checks that all of them
    // move and that a file's journal lines do not grow with the files before it; a slower copy it does not catch.
    @Test fun manySmallFilesMoveAndTheJournalGrowsEvenly() {
        File(old, "ROMs").mkdirs()
        repeat(1_000) { put(old, "Saves/s${it / 100}/game $it.srm", "save $it") }
        val m = move()
        // The journal's length each time a file is renamed into place.
        val lengths = mutableListOf<Long>()
        m.hook = { if (it == "renamed") lengths += journal.length() }
        m.start(folders)
        assertEquals(emptyList<String>(), m.copy(fat32 = false).failed)
        assertEquals(1_000, lengths.size)
        val first = (lengths[100] - lengths[0]) / 100.0
        val last = (lengths[999] - lengths[899]) / 100.0
        assertTrue("journal per file: first hundred $first bytes, last hundred $last", last < first * 1.2)
        assertEquals(1_000, m.deleteOld()!!.files)
    }

    @Test fun aFolderThatCannotBeListedIsFailedNotEmpty() {
        library()
        val m = move()
        m.start(folders)
        m.listDir = { if (it.name == "psx") null else it.listFiles() }
        val c = m.copy(fat32 = false)
        assertEquals(listOf(rom("psx/")), c.failed)
        assertTrue(File(new, "ROMs/gba/Zelda.gba").exists())
        assertEquals(Stays.FAILED, m.deleteOld()!!.stays[rom("psx/")])
        assertTrue(File(old, "ROMs/psx/Game (Disc 1).bin").exists())
        // A source folder that is not there at all.
        assertEquals(listOf(MoveItem(0, "")), LibraryMove(File(tmp.root, "x.json")).scan(listOf(MovePair("$old/Nope", "$new/Nope")), fat32 = false).failed)
    }

    @Test fun aCardTakenOutWhileListingIsNotAnEmptyLibrary() {
        library()
        move().start(folders)
        var calls = 0
        // In before the listing, out after it.
        val m = LibraryMove(journal) { ++calls < 2 }
        try { m.copy(fat32 = false); fail() } catch (e: CardOut) {}
        calls = 0
        try { LibraryMove(File(tmp.root, "y.json")) { ++calls < 2 }.scan(folders, fat32 = false); fail() } catch (e: CardOut) {}
    }

    @Test fun goingBackAfterADeleteThatStoppedBringsTheDeletedFilesBack() {
        val m = moved()
        var calls = 0
        // Four compares, then the first delete, then the card goes.
        try { LibraryMove(journal) { ++calls <= 5 }.deleteOld(); fail() } catch (e: CardOut) {}
        assertFalse(File(old, "ROMs/gba/Golden Sun.gba").exists())
        val b = move().copyBack()
        assertEquals(1, b.copied)
        assertEquals("gba rom ".repeat(200), File(old, "ROMs/gba/Golden Sun.gba").readText())
        assertTrue(m.started)
    }

    @Test fun goingBackAfterAFullDeleteBringsSameFilesBackToo() {
        library()
        put(new, "Saves/Golden Sun.srm", "save-a".repeat(8))
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        assertEquals(4, m.deleteOld()!!.files)
        assertEquals(4, m.copyBack().copied)
        assertEquals("save-a".repeat(8), File(old, "Saves/Golden Sun.srm").readText())
        assertTrue(File(old, "ROMs/psx/Game (Disc 1).bin").exists())
    }

    @Test fun aKillAfterTheRenameOfACopyAgainCountsAsDone() {
        val m = moved()
        put(old, "ROMs/gba/Zelda.gba", "zelda patched", 1_800_000_000_000)
        m.hook = { if (it == "renamed") throw killed() }
        runCatching { m.newerFiles(fat32 = false) }
        val n = move().newerFiles(fat32 = false)
        assertEquals(emptyList<MoveItem>(), n.bothKept)
        assertFalse(File(new, "ROMs/gba/Zelda (old place).gba").exists())
        assertEquals("zelda patched", File(new, "ROMs/gba/Zelda.gba").readText())
    }

    @Test fun theSamePathInTwoFoldersStaysTwoItems() {
        library()
        put(old, "ROMs/Golden Sun.srm", "a save kept with the games")
        put(new, "ROMs/Golden Sun.srm", "someone else's")
        put(new, "Saves/Golden Sun.srm", "another one")
        val m = move()
        m.start(folders)
        assertEquals(setOf(rom("Golden Sun.srm"), save("Golden Sun.srm")), m.copy(fat32 = false).conflicts.toSet())
        val d = m.deleteOld()!!
        assertEquals(Stays.NOT_COPIED, d.stays[rom("Golden Sun.srm")])
        assertEquals(Stays.NOT_COPIED, d.stays[save("Golden Sun.srm")])
    }

    @Test fun aTargetRootThatCouldNotBeListedLeavesItsFilesAlone() {
        library()
        // Already at the new place, unseen at the start because the folder could not be listed.
        put(new, "Saves/Other game.srm", "someone's own save")
        val m = move()
        m.listDir = { if (it.path == File("$new/Saves").path) null else it.listFiles() }
        m.start(folders)
        m.listDir = { it.listFiles() }
        m.copy(fat32 = false)
        val b = m.copyBack()
        assertTrue(save("Other game.srm") in b.notBack)
        assertFalse(File(old, "Saves/Other game.srm").exists())
    }

    @Test fun deleteNewLeavesAFileThatWasAtTheNewPlaceBefore() {
        library()
        put(new, "Saves/Golden Sun.srm", "save-a".repeat(8))
        val m = move()
        m.start(folders)
        m.copy(fat32 = false)
        m.deleteOld()
        // Deleted at the old place as the same file, brought back by going back.
        m.copyBack()
        assertEquals(emptyList<MoveItem>(), m.deleteNew())
        assertEquals("save-a".repeat(8), File(new, "Saves/Golden Sun.srm").readText())
        assertFalse(File(new, "ROMs/gba/Zelda.gba").exists())
    }

    @Test fun aFolderListedFineByALaterCopyIsNoLongerFailed() {
        library()
        val m = move()
        m.start(folders)
        m.listDir = { if (it.name == "psx") null else it.listFiles() }
        assertEquals(listOf(rom("psx/")), m.copy(fat32 = false).failed)
        m.listDir = { it.listFiles() }
        assertEquals(emptyList<MoveItem>(), m.copy(fat32 = false).failed)
        val d = move().deleteOld()!!
        assertEquals(emptyMap<MoveItem, Stays>(), d.stays)
        assertEquals(4, d.files)
        // Failing again after that counts once more.
        val again = LibraryMove(File(tmp.root, "again.json"))
        put(old, "ROMs/psx/Game (Disc 1).bin", "disc ".repeat(500))
        again.start(folders)
        again.listDir = { if (it.name == "psx") null else it.listFiles() }
        again.copy(fat32 = false)
        again.listDir = { it.listFiles() }
        again.copy(fat32 = false)
        again.listDir = { if (it.name == "psx") null else it.listFiles() }
        again.copy(fat32 = false)
        assertEquals(Stays.FAILED, again.deleteOld()!!.stays[rom("psx/")])
    }

    /** The library with empty .nomedia markers, in ROMs and in a save folder. */
    private fun withMarkers(): LibraryMove {
        library()
        put(old, "ROMs/gba/.nomedia", "")
        put(old, "Saves/.nomedia", "")
        return move().apply { start(folders); copy(fat32 = false) }
    }

    /** What Android's media scanner does to an empty .nomedia: writes its folder's path into it. */
    private fun scanner(root: File) = root.walkTopDown().filter { it.name == ".nomedia" }
        .forEach { it.writeText(it.parentFile!!.path); it.setLastModified(1_900_000_000_000) }

    @Test fun aNomediaTheScannerFilledPassesTheCheck() {
        val m = withMarkers()
        scanner(new)
        assertEquals(emptyList<MoveItem>(), m.quickCheck())
        scanner(old)
        assertEquals(emptyList<MoveItem>(), m.quickCheck())
    }

    @Test fun aNomediaTheScannerFilledIsNoNewerFile() {
        val m = withMarkers()
        scanner(new)
        scanner(old)
        val n = m.newerFiles(fat32 = false)
        assertEquals(0, n.copied)
        assertEquals(emptyList<MoveItem>(), n.bothKept)
        assertEquals(emptyList<MoveItem>(), n.changedAtTarget)
        assertEquals(emptyList<String>(), new.walkTopDown().filter { "(old place)" in it.name }.map { it.name }.toList())
    }

    @Test fun deleteFinishesWithNomediaTheScannerFilled() {
        val m = withMarkers()
        scanner(new)
        m.newerFiles(fat32 = false)
        scanner(old)
        val d = m.deleteOld()!!
        assertEquals(emptyMap<MoveItem, Stays>(), d.stays)
        assertEquals(emptyList<File>(), old.walkTopDown().filter { it.isFile }.toList())
        assertFalse(File(old, "ROMs/gba").exists())
        assertTrue(File(new, "ROMs/gba/.nomedia").exists())
        assertTrue(File(new, "Saves/.nomedia").exists())
    }

    @Test fun cancelRemovesACopyWhoseNomediaTheScannerFilled() {
        val m = withMarkers()
        scanner(new)
        assertEquals(emptyList<MoveItem>(), m.cancel())
        assertFalse(File(new, "ROMs").exists())
        assertFalse(File(new, "Saves").exists())
    }

    @Test fun goingBackWithNomediaTheScannerFilled() {
        val m = withMarkers()
        scanner(new)
        scanner(old)
        val b = m.copyBack()
        assertEquals(emptyList<MoveItem>(), b.beside)
        assertEquals(emptyList<MoveItem>(), b.notBack)
        assertEquals(emptyList<MoveItem>(), m.deleteNew())
        assertFalse(File(new, "ROMs").exists())
        assertFalse(File(new, "Saves").exists())
        assertTrue(File(old, "ROMs/gba/.nomedia").exists())
    }

    @Test fun anotherNomediaAtTheTargetIsNoConflictAndStays() {
        library()
        put(old, "ROMs/gba/.nomedia", "")
        put(new, "ROMs/gba/.nomedia", "/storage/emulated/0/ROMs/gba")
        val m = move()
        m.start(folders)
        assertEquals(emptyList<MoveItem>(), m.copy(fat32 = false).conflicts)
        assertEquals(emptyList<MoveItem>(), m.quickCheck())
        assertEquals(emptyMap<MoveItem, Stays>(), m.deleteOld()!!.stays)
        assertEquals("/storage/emulated/0/ROMs/gba", File(new, "ROMs/gba/.nomedia").readText())
    }

    @Test fun aNomediaWithContentFromTheStartPassesTheCheckToo() {
        library()
        put(old, "ROMs/gba/.nomedia", "/storage/1A2B-3C4D/ROMs/gba")
        put(old, "Saves/.nomedia", "/storage/1A2B-3C4D/Saves")
        val m = move().apply { start(folders); copy(fat32 = false) }
        scanner(new)
        assertEquals(emptyList<MoveItem>(), m.quickCheck())
        scanner(old)
        assertEquals(emptyMap<MoveItem, Stays>(), m.deleteOld()!!.stays)
    }

    @Test fun onlyAFileNamedExactlyNomediaMayDiffer() {
        library()
        put(old, "ROMs/gba/.nomedia", "")
        put(old, "ROMs/gba/x.nomedia", "")
        put(old, "ROMs/psx/.NoMedia", "")
        put(old, "Saves/.nomedia", "")
        val m = move().apply { start(folders); copy(fat32 = false) }
        scanner(new)
        // The files beside the markers, changed the same way: these still stop the move, and only they are named.
        for (rel in listOf("ROMs/gba/x.nomedia", "ROMs/psx/.NoMedia", "ROMs/gba/Zelda.gba", "Saves/Golden Sun.srm"))
            File(new, rel).apply { writeText(parentFile!!.path); setLastModified(1_900_000_000_000) }
        assertEquals(listOf(rom("gba/Zelda.gba"), rom("gba/x.nomedia"), rom("psx/.NoMedia"), save("Golden Sun.srm")).sortedBy { it.toString() },
            m.quickCheck().sortedBy { it.toString() })
    }

    @Test fun aSaveChangedTheSameWayIsStillCaught() {
        val m = withMarkers()
        File(new, "Saves/Golden Sun.srm").apply { writeText(parentFile!!.path); setLastModified(1_900_000_000_000) }
        assertEquals(listOf(save("Golden Sun.srm")), m.quickCheck())
    }

    private fun killed(): RuntimeException = LibraryMove.Killed()
    private fun rom(p: String) = MoveItem(0, p)
    private fun save(p: String) = MoveItem(1, p)

    @Test fun anOptionsFileBesideTheGamesIsDeletedButIsNotAGame() {
        library()
        // A core's options file and a folder override in a system folder: they move and go with the old copy.
        put(old, "ROMs/gba/mgba.opt", "mgba_skip_bios = \"ON\"\n")
        put(old, "ROMs/psx/psx.cfg", "video_smooth = \"true\"\n")
        val m = move().apply { start(folders); copy(fat32 = false) }
        val all = m.toDelete()
        val notGames = m.toDelete(LibraryMove::notAGame)
        // ROMs: three games and two settings files.
        assertEquals(5, all[0]?.first)
        assertEquals(2, notGames[0]?.first)
        assertEquals(3, all.getValue(0).first - notGames.getValue(0).first)
        assertTrue(LibraryMove.notAGame("gba/mgba.opt") && LibraryMove.notAGame("nds/melonDualDS.opts") && LibraryMove.notAGame("psx/x.INI"))
        assertFalse(LibraryMove.notAGame("gba/Golden Sun.gba") || LibraryMove.notAGame("psx/Game (Disc 1).cue"))
    }

}
