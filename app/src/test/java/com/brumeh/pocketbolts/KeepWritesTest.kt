package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.KeepWrites
import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.writeOwnFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeepWritesTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { dir.deleteRecursively() }

    private val path = "Gambatte/Gambatte.cfg"
    private val bolts = "# Made by Pocket Bolts\nrewind_enable = \"true\"\nrun_ahead_enabled = \"true\"\n"
    private val theirs = "rewind_enable = \"false\"\nvideo_smooth = \"true\"\n"

    private var record: Map<String, String>? = null

    /** One write as RetroArch.writeOverrides does it, with the record it keeps of the keys Bolts set. */
    private fun write(f: File, replace: Set<String> = emptySet(), kept: Set<String> = emptySet()) {
        val (out, set) = KeepWrites.override(path, bolts, f.takeIf { it.isFile }?.readText(), kept, replace, record?.keys)
        writeOwnFile(f, out, keepEdits = true, written = record)
        record = set
    }

    @Test fun boltsWritesIntoThePersonsOwnCoreFile() {
        val f = File(dir, path).apply { parentFile.mkdirs(); writeText(theirs) }
        write(f)
        val now = RetroArchCfg.parse(f.readText())
        assertEquals("their keys stay", "false", now["rewind_enable"])
        assertEquals("true", now["video_smooth"])
        assertEquals("Bolts' key where they had none", "true", now["run_ahead_enabled"])
        assertTrue("our line on top", f.readText().startsWith(Marks.MARK))
        assertEquals("the first time, a copy byte-equal to theirs", theirs, File(f.path + Marks.KEEP).readText())
    }

    @Test fun aListedKeyFollowsUseBolts() {
        val f = File(dir, path).apply { parentFile.mkdirs(); writeText(theirs) }
        write(f, replace = setOf("$path|rewind_enable"))
        assertEquals("true", RetroArchCfg.parse(f.readText())["rewind_enable"])
    }

    @Test fun changedAgainMakesNumberedCopiesNeverOverwritten() {
        val f = File(dir, path).apply { parentFile.mkdirs(); writeText(theirs) }
        write(f)
        val second = f.readText().replace("video_smooth = \"true\"", "video_smooth = \"false\"")
        f.writeText(second)
        write(f)
        val third = f.readText().replace("rewind_enable = \"false\"", "rewind_enable = \"1\"")
        f.writeText(third)
        write(f)
        assertEquals(theirs, File(f.path + Marks.KEEP).readText())
        assertEquals(second, File(f.path + Marks.KEEP + "-2").readText())
        assertEquals(third, File(f.path + Marks.KEEP + "-3").readText())
        assertEquals("a key they added stays in the file", "false", RetroArchCfg.parse(f.readText())["video_smooth"])
    }

    @Test fun theRecordHoldsOnlyWhatBoltsSet() {
        // Their rewind value stayed: Bolts did not write it, so the next check sees it as theirs, not Bolts' own.
        val (_, set) = KeepWrites.override(path, bolts, theirs, emptySet(), emptySet())
        assertEquals(mapOf("run_ahead_enabled" to "true"), set)
    }

    @Test fun aTakenCopyNameGetsTheNextFreeOne() {
        val f = File(dir, path).apply { parentFile.mkdirs(); writeText(theirs) }
        File(f.path + Marks.KEEP).writeText("someone else's")
        write(f)
        assertEquals("someone else's", File(f.path + Marks.KEEP).readText())
        assertEquals(theirs, File(f.path + Marks.KEEP + "-2").readText())
    }

    @Test fun perSystemScreenFilesAreSetAsideAsBefore() {
        val screen = "Gambatte/gb.cfg"
        val f = File(dir, screen).apply { parentFile.mkdirs(); writeText(theirs) }
        val out = KeepWrites.override(screen, bolts, theirs, emptySet(), emptySet()).first
        assertEquals("written whole, not merged", bolts, out)
        writeOwnFile(f, out, keepEdits = true, written = null)
        assertEquals(theirs, File(f.path + Marks.KEEP).readText())
    }

    @Test fun keptKeysAreNeverWritten() {
        // In Bolts' own file: the kept key keeps the value in effect now; one kept and gone stays gone.
        val ours = "# Made by Pocket Bolts\nrewind_enable = \"false\"\n"
        val out = RetroArchCfg.parse(KeepWrites.override(path, bolts, ours, setOf("rewind_enable", "run_ahead_enabled"), emptySet()).first)
        assertEquals(mapOf("rewind_enable" to "false"), out)
        // In the person's file: never added.
        assertFalse("run_ahead_enabled" in RetroArchCfg.parse(KeepWrites.override(path, bolts, theirs, setOf("run_ahead_enabled"), emptySet()).first))
        // Core options.
        assertEquals(mapOf("dosbox_pure_mouse_input" to "true"), KeepWrites.options(mapOf("dosbox_pure_mouse_input" to "true", "x" to "1"), setOf("x")))
    }
}
