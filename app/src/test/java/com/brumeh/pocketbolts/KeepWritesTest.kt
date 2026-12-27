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

    // --- The writers as RetroArch.writeOverrides and Looks run them, on a temp config folder, with a real record ---

    private val records by lazy { com.brumeh.pocketbolts.retroarch.WrittenRecords(File(dir, "written.json")) }
    private val conf by lazy { File(dir, "config").apply { mkdirs() } }
    private val cores = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { it.cores(com.brumeh.pocketbolts.retroarch.Tier.MID) }.distinctBy { it.lib }

    /** Systems › Apply's core files: the tuning, keeping Looks' line our file had. */
    private fun apply(files: Map<String, String> = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, com.brumeh.pocketbolts.retroarch.Tier.MID)) =
        KeepWrites.writeFiles(conf, files.mapValues { (p, text) ->
            com.brumeh.pocketbolts.looks.ScreenFit.keepScreen(File(conf, p).takeIf { it.isFile }?.readText()?.takeIf(Marks::ours), text)
        }, records.load(), emptySet()) { p, v -> records.remember(p, v, 7, whole = true) }

    /** Looks' files: the per-system screen files again, then the core files' screen line. */
    private fun looks(aspect: com.brumeh.pocketbolts.looks.Aspect = com.brumeh.pocketbolts.looks.Aspect.SHARP) {
        val fit = com.brumeh.pocketbolts.looks.ScreenFit
        fit.allPaths().forEach { com.brumeh.pocketbolts.retroarch.removeOwnFile(File(conf, it)) }
        KeepWrites.writeFiles(conf, fit.files(aspect, 1280, 960, false), records.load(), emptySet()) { p, v -> records.remember(p, v, 7, whole = true) }
        fit.writeCoreLevel(conf, fit.coreLevel(aspect, 1280, 960, false), { records.load().files[it] }) { p, v, whole -> records.remember(p, v, 7, whole) }
    }

    private fun copies() = conf.walkTopDown().filter { it.isFile && Marks.isKept(it.name) }.map { it.relativeTo(conf).path.replace('\\', '/') }.toList()

    @Test fun applyLooksApplyMakesNoCopyOfAFileNobodyTouched() {
        apply(); looks(); apply(); apply(); looks(); apply()
        assertEquals(emptyList<String>(), copies())
        // Looks taking its lines out, then Apply: still none.
        looks(com.brumeh.pocketbolts.looks.Aspect.STRETCHED); apply()
        assertEquals(emptyList<String>(), copies())
    }

    @Test fun aPersonsEditBetweenLooksAndApplyIsCopied() {
        apply(); looks()
        val f = conf.walkTopDown().first { it.isFile && it.name.endsWith(".cfg") && com.brumeh.pocketbolts.looks.ScreenFit.KEY in it.readText() && it.parentFile.name == it.nameWithoutExtension }
        val edited = f.readText() + "audio_latency = \"32\"\n"
        f.writeText(edited)
        apply()
        assertEquals(listOf(f.relativeTo(conf).path.replace('\\', '/') + Marks.KEEP), copies())
        assertEquals(edited, File(f.path + Marks.KEEP).readText())
    }

    @Test fun aFileThatFailsIsNotRecordedAndTheOneBeforeIs() {
        File(conf, "Snes9x").writeText("a file where the folder should be\n")
        val files = linkedMapOf(path to bolts, "Snes9x/Snes9x.cfg" to bolts)
        val failed = runCatching { apply(files) }.exceptionOrNull()
        assertTrue("the second write fails: $failed", failed != null)
        assertEquals(RetroArchCfg.parse(bolts), records.load().files[path])
        assertEquals(null, records.load().files["Snes9x/Snes9x.cfg"])
    }
}
