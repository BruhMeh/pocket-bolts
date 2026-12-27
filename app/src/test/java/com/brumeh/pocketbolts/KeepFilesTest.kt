package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.ImportFiles
import com.brumeh.pocketbolts.backup.ImportLog
import com.brumeh.pocketbolts.retroarch.CantKeep
import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.moveOrCopy
import com.brumeh.pocketbolts.retroarch.removeOwnFile
import com.brumeh.pocketbolts.retroarch.setAside
import com.brumeh.pocketbolts.retroarch.writeOwnFile
import com.brumeh.pocketbolts.retroarch.writeSafely
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class KeepFilesTest {
    private val ours = "# Made by Pocket Bolts\nrewind_enable = \"true\"\n"
    private val dir = kotlin.io.path.createTempDirectory().toFile()

    @After fun clean() { dir.deleteRecursively() }

    /** Every file in [dir] other than [f], name to text. */
    private fun others(f: File) = dir.walkTopDown().filter { it.isFile && it != f }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readText() }

    private fun override() = File(dir, "Mesen/Mesen.cfg").apply { parentFile!!.mkdirs() }

    @Test fun aSecondAndThirdOwnFileAreKeptToo() {
        val f = override().apply { writeText("first\n") }
        writeOwnFile(f, ours)
        // The person saves an override in RetroArch over ours, then the setup runs again; twice.
        f.writeText("second\n")
        writeOwnFile(f, ours)
        f.writeText("third\n")
        writeOwnFile(f, ours)
        assertEquals(
            mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "first\n", "Mesen/Mesen.cfg.before-pocketbolts-2" to "second\n", "Mesen/Mesen.cfg.before-pocketbolts-3" to "third\n"),
            others(f),
        )
        assertEquals(ours, f.readText())
    }

    @Test fun theSameBytesMakeNoNewCopy() {
        val f = override().apply { writeText("first\n") }
        writeOwnFile(f, ours)
        f.writeText("first\n")
        writeOwnFile(f, ours)
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "first\n"), others(f))
    }

    @Test fun aCopyUnderTheOldNameIsTheFirst() {
        val f = override().apply { writeText("newer\n") }
        File(dir, "Mesen/Mesen.cfg.before-retrosetup").writeText("oldest\n")
        writeOwnFile(f, ours)
        assertEquals(mapOf("Mesen/Mesen.cfg.before-retrosetup" to "oldest\n", "Mesen/Mesen.cfg.before-pocketbolts-2" to "newer\n"), others(f))
        assertEquals(File(dir, "Mesen/Mesen.cfg.before-pocketbolts-2").absoluteFile, Marks.copies(f).last().absoluteFile)
    }

    @Test fun whatCantBeKeptIsNotWrittenOver() {
        val f = override().apply { writeText("mine\n") }
        try { setAside(f) { _, _ -> false }; fail() } catch (_: CantKeep) {}
        try { ImportFiles.write(dir, "Mesen/Mesen.cfg", "theirs\n".toByteArray()) { _, _ -> false }; fail() } catch (_: CantKeep) {}
        assertEquals("mine\n", f.readText())
        assertEquals(emptyMap<String, String>(), others(f))
        // A rename that fails falls back to a copy checked by content; the original stays where it was.
        val to = File(dir, "copy")
        assertTrue(moveOrCopy(f, to) { _, _ -> false })
        assertEquals("mine\n", to.readText())
        assertEquals("mine\n", f.readText())
    }

    @Test fun removingOursBringsBackTheNewestAndRepeatedAppliesPileNothingUp() {
        val f = override().apply { writeText("first\n") }
        writeOwnFile(f, ours)
        f.writeText("second\n")
        writeOwnFile(f, ours)
        removeOwnFile(f)
        assertEquals("second\n", f.readText())
        // Looks: remove then write, back to back, again and again.
        repeat(3) { removeOwnFile(f); writeOwnFile(f, ours) }
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "first\n", "Mesen/Mesen.cfg.before-pocketbolts-2" to "second\n"), others(f))
        removeOwnFile(f)
        assertEquals("second\n", f.readText())
        // A person's own file is never removed or moved.
        removeOwnFile(f)
        assertEquals("second\n", f.readText())
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "first\n"), others(f))
    }

    @Test fun removingPutsBackThePersonsCopyNeverACopyOfOurEditedFile() {
        val f = File(dir, "Mesen/Mesen.cfg").apply { parentFile!!.mkdirs(); writeText("theirs\n") }
        val ours = "${Marks.MARK}\nrewind_enable = \"true\"\n"
        writeOwnFile(f, ours)
        // They edited our file; the next write sets it aside, mark and all.
        f.writeText("$ours" + "audio_latency = \"32\"\n")
        writeOwnFile(f, ours, keepEdits = true, written = mapOf("rewind_enable" to "true"))
        removeOwnFile(f)
        assertEquals("theirs\n", f.readText())
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts-2" to "$ours" + "audio_latency = \"32\"\n"), others(f))
    }

    @Test fun removingWithOnlyACopyOfOurEditedFileLeavesNoFileAndKeepsTheCopy() {
        val f = File(dir, "Mesen/Mesen.cfg").apply { parentFile!!.mkdirs() }
        val ours = "${Marks.MARK}\nrewind_enable = \"true\"\n"
        writeOwnFile(f, ours)
        f.writeText("$ours" + "audio_latency = \"32\"\n")
        writeOwnFile(f, ours, keepEdits = true, written = mapOf("rewind_enable" to "true"))
        removeOwnFile(f)
        assertFalse(f.exists())
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "$ours" + "audio_latency = \"32\"\n"), others(f))
    }

    @Test fun twoImportsWithASavePlayedBetweenKeepBothSaves() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("played before\n") }
        val first = ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray())!!
        save.writeText("played after\n")
        val second = ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray())!!
        assertEquals(setOf("played before\n", "played after\n"), others(save).values.toSet())
        assertEquals(File(dir, "gba/game.srm.before-pocketbolts").path, File(first.keptAs!!).path)
        assertEquals(File(dir, "gba/game.srm.before-pocketbolts-2").path, File(second.keptAs!!).path)
        assertTrue(first.madeCopy && second.madeCopy)
    }

    @Test fun undoSetsAsideASavePlayedSinceTheImport() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("mine\n") }
        val made = File(dir, "gba/new.srm")
        val log = listOfNotNull(
            ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray()),
            ImportFiles.write(dir, "gba/new.srm", "from the file\n".toByteArray()),
        )
        assertEquals(0, ImportFiles.changed(log))
        save.writeText("played on\n")
        made.writeText("played on too\n")
        assertEquals(2, ImportFiles.changed(log))
        ImportFiles.undo(log)
        assertEquals("mine\n", save.readText())
        assertFalse(made.exists())
        assertEquals(setOf("played on\n", "played on too\n"), others(save).filterKeys { it != "gba/new.srm" }.values.toSet())
    }

    @Test fun undoUnchangedPutsTheFilesBackAsTheyWere() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("mine\n") }
        val log = listOfNotNull(ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray()), ImportFiles.write(dir, "gba/new.srm", "x\n".toByteArray()))
        ImportFiles.undo(log)
        assertEquals("mine\n", save.readText())
        assertEquals(emptyMap<String, String>(), others(save))
    }

    @Test fun anUndoThatCantPutBackLeavesBothAndCanBeTriedAgain() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("mine\n") }
        val log = listOfNotNull(ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray()))
        save.writeText("played on\n")
        val left = ImportFiles.undo(log) { _, _ -> false }
        // Nothing moved: the file as it is, the person's copy under its name, no extra copy or temp.
        assertEquals(log, left)
        assertEquals("played on\n", save.readText())
        assertEquals(mapOf("gba/game.srm.before-pocketbolts" to "mine\n"), others(save))
        // Tried again with moves that work.
        assertEquals(emptyList<Any>(), ImportFiles.undo(left))
        assertEquals("mine\n", save.readText())
        assertEquals(mapOf("gba/game.srm.before-pocketbolts-2" to "played on\n"), others(save))
    }

    @Test fun aWriteThatFailsLeavesTheFileAsItWas() {
        val f = override().apply { writeText("mine\n") }
        File(f.path + Marks.TEMP).writeText("cut\n") // left by an earlier cut write
        for (theirs in listOf(true, false)) {
            try { writeSafely(f, "new\n".toByteArray(), theirs) { _, _ -> false }.let { fail() } } catch (_: java.io.IOException) {}
            assertEquals("mine\n", f.readText())
            assertEquals(emptyMap<String, String>(), others(f))
        }
        // The same with the person's file set aside by a checked copy instead of a rename.
        try { writeSafely(f, "new\n".toByteArray(), true, keep = { a, b -> moveOrCopy(a, b) { _, _ -> false } }) { _, _ -> false }; fail() } catch (_: java.io.IOException) {}
        assertEquals("mine\n", f.readText())
        assertEquals(emptyMap<String, String>(), others(f))
        // A leftover temp is cleaned by the next write.
        File(f.path + Marks.TEMP).writeText("cut\n")
        writeOwnFile(f, ours)
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "mine\n"), others(f))
        assertTrue(Marks.isTemp("game.srm" + Marks.TEMP) && !Marks.isTemp("game.srm"))
    }

    @Test fun aFailedRenameOnRemoveFallsBackToACopy() {
        val f = override().apply { writeText("mine\n") }
        writeOwnFile(f, ours)
        removeOwnFile(f) { _, _ -> false }
        assertEquals("mine\n", f.readText())
        assertEquals(mapOf("Mesen/Mesen.cfg.before-pocketbolts" to "mine\n"), others(f))
    }

    @Test fun undoLeavesAFileWhoseCopyIsGone() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("mine\n") }
        val log = listOfNotNull(ImportFiles.write(dir, "gba/game.srm", "from the file\n".toByteArray()))
        File(log.single().keptAs!!).delete()
        ImportFiles.undo(log)
        assertEquals("from the file\n", save.readText())
    }

    @Test fun aLogFromAnOlderVersionStillUndoes() {
        val save = File(dir, "gba/game.srm").apply { parentFile!!.mkdirs(); writeText("imported\n") }
        File(dir, "gba/game.srm.before-pocketbolts").writeText("mine\n")
        val made = File(dir, "gba/new.srm").apply { writeText("imported\n") }
        val p = { f: File -> f.path.replace("\\", "\\\\") }
        val old = """{"files":[{"path":"${p(save)}","kept":true,"wasThere":true},{"path":"${p(made)}","kept":false,"wasThere":false}],"prefs":{}}"""
        val files = Json { ignoreUnknownKeys = true }.decodeFromString(ImportLog.serializer(), old).files
        assertNull(ImportFiles.changed(files))
        ImportFiles.undo(files)
        assertEquals("mine\n", save.readText())
        assertFalse(made.exists())
        // No hashes: what is there may have been played on, so it is set aside, never deleted.
        assertEquals(mapOf("gba/game.srm.before-pocketbolts-2" to "imported\n", "gba/new.srm.before-pocketbolts" to "imported\n"), others(save))
    }

    @Test fun numberedCopiesAreCopies() {
        assertTrue(Marks.isKept("game.srm.before-pocketbolts-3"))
        assertTrue(Marks.isKept("game.srm.before-pocketbolts") && Marks.isKept("game.srm.before-retrosetup"))
        assertFalse(Marks.isKept("game.srm"))
        assertFalse(Marks.isKept("game.before-pocketbolts-2.srm"))
    }
}
