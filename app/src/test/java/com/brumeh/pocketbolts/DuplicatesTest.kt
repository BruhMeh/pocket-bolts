package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Copy
import com.brumeh.pocketbolts.folders.DuplicateFinder
import com.brumeh.pocketbolts.folders.Duplicates
import com.brumeh.pocketbolts.folders.Holding
import com.brumeh.pocketbolts.folders.Part
import com.brumeh.pocketbolts.folders.RomMover
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DuplicatesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root by lazy { tmp.newFolder("sd") }
    private val vol get() = root.invariantSeparatorsPath
    private val roms get() = "$vol/ROMs"

    private fun file(rel: String, bytes: ByteArray) = File(root, rel).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    private fun file(rel: String, text: String) = file(rel, text.toByteArray())
    private fun zip(rel: String, vararg entries: Pair<String, ByteArray>) = File(root, rel).apply {
        parentFile!!.mkdirs()
        ZipOutputStream(outputStream()).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }

    /** A CHD header of [version] with [sha] as its raw data hash, then [tail] bytes of anything. */
    private fun chd(rel: String, version: Int, sha: Byte, tail: Int) = file(rel, ByteArray(124 + tail).also { b ->
        "MComprHD".toByteArray().copyInto(b)
        b[15] = version.toByte()
        val at = when (version) { 5 -> 64; 4 -> 88; else -> 80 }
        for (i in 0 until 20) b[at + i] = sha
        for (i in 124 until b.size) b[i] = (i * version).toByte()
    })

    /** What the page does: the organizer's scan of ROMs, then each game as a copy. */
    private fun copies(): List<Copy> {
        val scan = RomMover(File(tmp.root, "log.json")).scan(listOf(roms), emptySet(), includeConsoleFolders = true, skipNames = emptySet())
        return scan.found.map { Duplicates.copyOf(it, listOf(File(root, "Saves"), File(root, "States"))) }
    }

    private fun find(cache: File = File(tmp.root, "cache.json"), progress: (Long, Long, String?) -> Unit = { _, _, _ -> }) =
        runBlocking { DuplicateFinder(cache).find(copies(), progress) }.map { g -> g.map { it.path.removePrefix("$roms/") }.sorted() }.sortedBy { it.first() }

    @Test fun sameBytesMatchAndSameSizeAloneDoesNot() {
        file("ROMs/gba/Advance Wars.gba", "AAAA")
        file("ROMs/gba/old/Advance Wars (1).gba", "AAAA")
        file("ROMs/gba/Golden Sun.gba", "BBBB")
        file("ROMs/gb/Tetris.gb", "AAAAA")
        assertEquals(listOf(listOf("gba/Advance Wars.gba", "gba/old/Advance Wars (1).gba")), find())
    }

    @Test fun aZipsOnlyEntryMatchesTheLooseFile() {
        val rom = "ROM DATA".toByteArray()
        file("ROMs/snes/Mario.sfc", rom)
        zip("ROMs/snes/Mario.zip", "Mario.sfc" to rom)
        // Same entry size, other bytes: told apart by the full hash.
        zip("ROMs/snes/Zelda.zip", "Zelda.sfc" to "ROM ZZZZ".toByteArray())
        // Two entries: the zip compares only as a whole file.
        zip("ROMs/snes/Both.zip", "Mario.sfc" to rom, "readme.txt" to "hi".toByteArray())
        assertEquals(listOf(listOf("snes/Mario.sfc", "snes/Mario.zip")), find())
    }

    @Test fun zipsWithOtherCrcsAreNeverRead() {
        zip("ROMs/gb/A.zip", "A.gb" to "1111".toByteArray())
        zip("ROMs/gb/B.zip", "B.gb" to "2222".toByteArray())
        var read = 0L
        assertEquals(emptyList<List<String>>(), find { done, _, _ -> read = done })
        assertEquals(0L, read)
    }

    @Test fun chdsMatchOnTheirDataHash() {
        // Other versions and sizes (metadata, compression), the same raw data.
        chd("ROMs/psx/Game.chd", 5, 7, 10)
        chd("ROMs/psx/sub/Game.chd", 4, 7, 30)
        chd("ROMs/psx/Other.chd", 5, 8, 10)
        var read = 0L
        assertEquals(listOf(listOf("psx/Game.chd", "psx/sub/Game.chd")), find { done, _, _ -> read = done })
        assertEquals("CHDs compare by header, nothing read", 0L, read)
        assertNull(Duplicates.chdDataHash(ByteArray(124)))
    }

    @Test fun setsCompareAsOneUnitAndDiscsAreNotDuplicates() {
        val disc1 = "DISC ONE DATA".toByteArray()
        file("ROMs/psx/Game (Disc 1).cue", "FILE \"Game (Disc 1).bin\" BINARY")
        file("ROMs/psx/Game (Disc 1).bin", disc1)
        // The same disc under another name: its cue differs, its data does not.
        file("ROMs/psx/copy/Game D1.cue", "FILE \"Game D1.bin\" BINARY")
        file("ROMs/psx/copy/Game D1.bin", disc1)
        file("ROMs/psx/Game (Disc 2).cue", "FILE \"Game (Disc 2).bin\" BINARY")
        file("ROMs/psx/Game (Disc 2).bin", "DISC TWO DATA".toByteArray())
        val found = find()
        assertEquals(listOf(listOf("psx/Game (Disc 1).cue", "psx/copy/Game D1.cue")), found)
        val set = copies().first { it.path.endsWith("Game D1.cue") }
        assertEquals(2, set.files.size)
    }

    @Test fun theCacheSkipsUnchangedFiles() {
        file("ROMs/gba/A.gba", "AAAA")
        file("ROMs/gba/sub/A.gba", "AAAA")
        var total = -1L
        find { _, t, _ -> total = t }
        assertEquals(8L, total)
        total = -1L
        assertEquals(1, find { _, t, _ -> total = t }.size)
        assertEquals("second scan reads nothing", -1L, total)
        // A changed file is read again.
        File(root, "ROMs/gba/sub/A.gba").apply { writeText("AAAB"); setLastModified(lastModified() + 2000) }
        assertEquals(emptyList<List<String>>(), find { _, t, _ -> total = t })
        assertEquals(4L, total)
    }

    private fun copy(path: String, save: Boolean = false, system: String? = "gba") = Copy(path, listOf(Part(path, 1, 0)), system, save)

    @Test fun whichCopyStays() {
        // A save wins over the console folder and the shorter path.
        var g = Duplicates.choose(listOf(copy("$roms/gba/A.gba"), copy("$roms/gba/old/deeper/A.gba", save = true)), roms)
        assertEquals(1, g.stays)
        assertFalse(g.keepAll)
        assertEquals(listOf("$roms/gba/A.gba"), g.going.map { it.path })
        // Two saves: Keep all, nothing goes.
        g = Duplicates.choose(listOf(copy("$roms/gba/A.gba", save = true), copy("$roms/gba/b/A.gba", save = true)), roms)
        assertTrue(g.keepAll && g.savesBoth)
        assertTrue(g.going.isEmpty())
        // Then the console's own folder, even with a longer path.
        g = Duplicates.choose(listOf(copy("$roms/A.gba"), copy("$roms/GBA/Advance Wars long name.gba")), roms)
        assertEquals(1, g.stays)
        // Then the shorter path.
        g = Duplicates.choose(listOf(copy("$roms/x/longer/A.gba"), copy("$roms/x/A.gba")), roms)
        assertEquals(1, g.stays)
    }

    @Test fun savesAndStatesAreFoundByContentFolder() {
        val saves = File(root, "Saves")
        val states = File(root, "States")
        file("Saves/gba/A.srm", "s")
        file("States/Game.m3u/Game.state1", "s")
        file("Saves/gba/B.v2.srm", "s")
        assertTrue(Duplicates.hasSave("$roms/gba/A.gba", false, listOf(saves, states)))
        assertFalse("other folder", Duplicates.hasSave("$roms/gba/old/A.gba", false, listOf(saves, states)))
        assertTrue("m3u folder", Duplicates.hasSave("$roms/psx/Game.m3u", true, listOf(saves, states)))
        assertFalse("another game's name", Duplicates.hasSave("$roms/gba/B.gba", false, listOf(saves, states)))
    }

    @Test fun savesSortedByCoreToo() {
        fun has(rel: String) = Duplicates.hasSave("$roms/$rel", false, listOf(File(root, "Saves"), File(root, "States")))
        file("Saves/nes/FCEUmm/Donkey Kong (Japan).srm", "s")
        file("States/snes/Snes9x/Mario.state1", "s")
        assertTrue("<saves>/<folder>/<core>/", has("nes/Donkey Kong (Japan).nes"))
        assertTrue("<states>/<folder>/<core>/", has("snes/Mario.sfc"))
        assertFalse(has("nes/Donkey Kong (USA).nes"))
        assertFalse("another content folder's core folder is another copy's", has("nes/sub/Donkey Kong (Japan).nes"))
    }

    @Test fun standaloneSavesBesideTheRomCount() {
        fun has(rel: String) = Duplicates.hasSave("$roms/$rel", false, listOf(File(root, "Saves"), File(root, "States")))
        file("ROMs/nds/dup/BlimpChicken.nds", "N")
        file("ROMs/nds/dup/BlimpChicken.sav", "s")
        file("ROMs/nds/BlimpChicken.nds", "N")
        assertTrue("WatermelonDS / melonDS: <name>.sav", has("nds/dup/BlimpChicken.nds"))
        assertFalse("no save beside this copy", has("nds/BlimpChicken.nds"))
        file("ROMs/nds/a/Game.nds", "N")
        file("ROMs/nds/a/Game.nds.sav", "s")
        assertTrue("<file name>.sav", has("nds/a/Game.nds"))
        file("ROMs/nds/b/Game.nds", "N")
        file("ROMs/nds/b/Game.dsv", "s")
        assertTrue("SeedlessDS / DeSmuME: .dsv", has("nds/b/Game.nds"))
        file("ROMs/nds/c/Game.nds", "N")
        file("ROMs/nds/c/Game_2.dss", "s")
        assertTrue("SeedlessDS state <name>_<slot>.dss", has("nds/c/Game.nds"))
        file("ROMs/nds/d/Game.nds", "N")
        file("ROMs/nds/d/Game.ml3", "s")
        assertTrue("WatermelonDS state .ml0-.ml8", has("nds/d/Game.nds"))
        file("ROMs/nds/e/Game.nds", "N")
        file("ROMs/nds/e/Game2.sav", "s")
        file("ROMs/nds/e/Game.txt", "s")
        assertFalse("another game's save, or not a save", has("nds/e/Game.nds"))
    }

    @Test fun theCopyWithASaveBesideItStays() {
        file("ROMs/nds/BlimpChicken.nds", "NDS ROM")
        file("ROMs/nds/dup/BlimpChicken.nds", "NDS ROM")
        file("ROMs/nds/dup/BlimpChicken.sav", "save")
        val group = runBlocking { DuplicateFinder(File(tmp.root, "cache.json")).find(copies()) }.single()
        val g = Duplicates.choose(group, roms)
        assertEquals("$roms/nds/dup/BlimpChicken.nds", g.copies[g.stays].path)
        assertEquals(listOf("$roms/nds/BlimpChicken.nds"), g.going.map { it.path })
    }

    @Test fun holdingMovesPutsBackAndEmpties() {
        file("ROMs/gba/A.gba", "AAAA")
        file("ROMs/gba/old/A.gba", "AAAA")
        file("ROMs/gb/T.gb", "TT")
        file("ROMs/gb/old/T.gb", "TT")
        file("ROMs/nes/M.nes", "MMM")
        file("ROMs/nes/old/M.nes", "MMM")
        val all = copies()
        fun c(rel: String) = all.first { it.path == "$roms/$rel" }
        val changed = c("ROMs/nes/old/M.nes".removePrefix("ROMs/"))
        File(changed.path).writeText("MMMM")
        val h = Holding(listOf(vol))
        val moved = h.move(listOf(c("gba/old/A.gba"), c("gb/old/T.gb"), changed))
        assertEquals(Holding.Done(done = 2, failed = 1, bytes = 6), moved)
        val held = File(root, "Pocket Bolts duplicates/ROMs/gba/old/A.gba")
        assertTrue(held.exists())
        assertFalse(File(root, "ROMs/gba/old/A.gba").exists())
        assertTrue("changed since the scan: left alone", File(changed.path).exists())
        // Put there by hand: counted, never put back, deleted by Empty.
        file("Pocket Bolts duplicates/mine.gba", "X")
        assertEquals(3, h.held().copies)
        // Something took one copy's place meanwhile: it stays held, never overwritten.
        file("ROMs/gb/old/T.gb", "NEW")
        assertEquals(Holding.Back(back = 1, there = 1), h.putBack())
        assertEquals("AAAA", File(root, "ROMs/gba/old/A.gba").readText())
        assertEquals("NEW", File(root, "ROMs/gb/old/T.gb").readText())
        assertTrue(File(root, "Pocket Bolts duplicates/ROMs/gb/old/T.gb").exists())
        assertTrue(File(root, "Pocket Bolts duplicates/mine.gba").exists())
        assertFalse("emptied folders go", File(root, "Pocket Bolts duplicates/ROMs/gba").exists())
        assertEquals(Holding.Held(2, 3, listOf(vol)), h.held())
        assertEquals(3L, h.empty())
        assertFalse(File(root, "Pocket Bolts duplicates").exists())
        assertEquals(0, h.held().copies)
    }

    @Test fun deleteNowRemovesOnlyUnchangedCopies() {
        file("ROMs/gba/A.gba", "AAAA")
        file("ROMs/gba/old/A.gba", "AAAA")
        val c = copies().first { it.path.endsWith("old/A.gba") }
        assertEquals(Holding.Done(1, 0, 4), Holding(listOf(vol)).delete(listOf(c)))
        assertFalse(File(c.path).exists())
        assertTrue(File(root, "ROMs/gba/A.gba").exists())
    }

    @Test fun theOrganizerNeverScansTheHoldingFolder() {
        file("Pocket Bolts duplicates/ROMs/gba/A.gba", "AAAA")
        file("Download/B.gba", "B")
        val found = RomMover(File(tmp.root, "log.json")).scan(listOf(vol), setOf(roms), includeConsoleFolders = false).found
        assertEquals(listOf("$vol/Download/B.gba"), found.map { it.path })
    }
}
