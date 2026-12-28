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
        // A key of Bolts' changed: the write puts Bolts' value back, so the edit goes aside first, each time.
        val second = f.readText().replace("run_ahead_enabled = \"true\"", "run_ahead_enabled = \"false\"")
        f.writeText(second)
        write(f)
        val third = f.readText().replace("run_ahead_enabled = \"true\"", "run_ahead_enabled = \"1\"")
        f.writeText(third)
        write(f)
        assertEquals(theirs, File(f.path + Marks.KEEP).readText())
        assertEquals(second, File(f.path + Marks.KEEP + "-2").readText())
        assertEquals(third, File(f.path + Marks.KEEP + "-3").readText())
        // A key of theirs changed: it stays in the file, so nothing is lost and nothing is copied.
        f.writeText(f.readText().replace("video_smooth = \"true\"", "video_smooth = \"false\""))
        write(f)
        assertEquals("false", RetroArchCfg.parse(f.readText())["video_smooth"])
        assertFalse(File(f.path + Marks.KEEP + "-4").exists())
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
        KeepWrites.removeFiles(conf, fit.allPaths(), records.load().files)
        KeepWrites.writeFiles(conf, fit.files(aspect, 1280, 960, false), records.load(), emptySet()) { p, v -> records.remember(p, v, 7, whole = true) }
        fit.writeCoreLevel(conf, fit.coreLevel(aspect, 1280, 960, false), records.load().kept, page = false, { records.load().files[it] }) { p, v, whole -> records.remember(p, v, 7, whole) }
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
        // A value Bolts set, changed by the person: the next Apply writes Bolts' value, so the edit is copied first.
        // One of the core's tuning keys (Apply carries the screen line over as it is, so that one is never overwritten).
        val tuning = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, com.brumeh.pocketbolts.retroarch.Tier.MID).getValue(f.relativeTo(conf).path.replace('\\', '/'))
        val key = RetroArchCfg.parse(tuning).keys.first { it != com.brumeh.pocketbolts.looks.ScreenFit.KEY }
        val edited = RetroArchCfg.merge(f.readText(), mapOf(key to "edited"))
        f.writeText(edited)
        apply()
        assertEquals(listOf(f.relativeTo(conf).path.replace('\\', '/') + Marks.KEEP), copies())
        assertEquals(edited, File(f.path + Marks.KEEP).readText())
    }

    /** A per-system screen file Looks wrote. */
    private fun systemFile(): File { looks(); return File(conf, com.brumeh.pocketbolts.looks.ScreenFit.allPaths().first { File(conf, it).isFile }) }
    private val screen = com.brumeh.pocketbolts.looks.ScreenFit.KEY

    @Test fun aLineAddedToASystemFileIsCopiedOnceBeforeLooksRemovesIt() {
        val f = systemFile(); val ours = f.readText()
        f.appendText("audio_volume = \"3\"\n"); val edited = f.readText()
        looks()
        assertEquals(edited, File(f.path + Marks.KEEP).readText())
        assertEquals("Bolts' file again", ours, f.readText())
        looks(); looks()
        assertEquals("one copy", 1, copies().size)
    }

    @Test fun aValueChangedInASystemFileIsCopied() {
        val f = systemFile()
        val edited = RetroArchCfg.merge(f.readText(), mapOf(screen to if (RetroArchCfg.parse(f.readText())[screen] == "true") "false" else "true"))
        f.writeText(edited)
        looks()
        assertEquals(edited, File(f.path + Marks.KEEP).readText())
    }

    @Test fun aFrameBoltsDrewIsNoEditButAChangedFrameLineIs() {
        val f = systemFile()
        val framed = RetroArchCfg.merge(f.readText(), com.brumeh.pocketbolts.looks.Frames.keys("${com.brumeh.pocketbolts.looks.Frames.overlayDir(conf).invariantSeparatorsPath}/gb-640x576.cfg"))
        f.writeText(framed)
        looks()
        assertEquals(emptyList<String>(), copies())
        val dim = RetroArchCfg.merge(framed, mapOf("input_overlay_opacity" to "0.500000"))
        f.writeText(dim)
        looks()
        assertEquals(dim, File(f.path + Marks.KEEP).readText())
        // An overlay of the person's in our file.
        val own = RetroArchCfg.merge(framed, com.brumeh.pocketbolts.looks.Frames.keys("/mine/frame.cfg"))
        f.writeText(own)
        looks()
        assertEquals(own, Marks.copies(f).last().readText())
    }

    /** A setup from before the record: only a line Bolts never writes there says the file was edited. */
    @Test fun withNoRecordOnlyAnAddedLineCounts() {
        apply(); val f = systemFile()
        File(dir, "written.json").delete()
        val all = com.brumeh.pocketbolts.looks.ScreenFit.allPaths() + com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, com.brumeh.pocketbolts.retroarch.Tier.MID).keys
        f.appendText("audio_volume = \"3\"\n")
        KeepWrites.removeFiles(conf, all, records.load().files)
        assertEquals(listOf(f.relativeTo(conf).path.replace('\\', '/') + Marks.KEEP), copies())
        // The same when only Looks ran since the update: a core file's record is then its screen line alone.
        conf.walkBottomUp().forEach { it.delete() }
        apply(); File(dir, "written.json").delete(); looks()
        KeepWrites.removeFiles(conf, all, records.load().files)
        assertEquals(emptyList<String>(), copies())
    }

    /**
     * Updated from a version without the record, Looks' page used first: a later power change still brings the new tuning,
     * also with the copy that version made of the person's own file beside it, and after another shape took the line out.
     */
    @Test fun theOldTuningGoesAfterLooksRanFirst() {
        val tier = com.brumeh.pocketbolts.retroarch.Tier.entries
        fun tuning(t: com.brumeh.pocketbolts.retroarch.Tier) = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, t)
        val low = tuning(tier.first()); val max = tuning(tier.last())
        val screen = com.brumeh.pocketbolts.looks.ScreenFit.KEY
        val changed = low.keys.filter { it in max && RetroArchCfg.parse(low.getValue(it)) != RetroArchCfg.parse(max.getValue(it)) }
        assertTrue("files that differ by power", changed.isNotEmpty())
        val shapes = com.brumeh.pocketbolts.looks.Aspect.entries
        for (first in shapes) for (second in listOf(null) + shapes) for (copy in listOf(false, true)) {
            conf.walkBottomUp().forEach { it.delete() }
            apply(low); File(dir, "written.json").delete()
            if (copy) changed.forEach { File(conf, it + Marks.KEEP).writeText("run_ahead_frames = \"4\"\n") }
            looks(first); second?.let(::looks)
            apply(low); apply(max)
            for (p in changed) assertEquals("$p, $first then $second, copy $copy", RetroArchCfg.parse(max.getValue(p)), RetroArchCfg.parse(File(conf, p).readText()) - screen)
        }
    }

    /** A file only Looks wrote (its core not picked): a line the person adds there stays when the core is set up. */
    @Test fun aLineAddedToAFileOnlyLooksWroteStays() {
        val tuned = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, com.brumeh.pocketbolts.retroarch.Tier.MID).keys
        looks()
        val path = tuned.first { File(conf, it).isFile }
        File(conf, path).appendText("run_ahead_enabled = \"person\"\n")
        apply()
        assertEquals("person", RetroArchCfg.parse(File(conf, path).readText())["run_ahead_enabled"])
    }

    /** The same with a core file the person made: Looks put its line in, and their own tuning stays. */
    @Test fun aPersonsTuningStaysAfterLooksRanFirst() {
        val path = com.brumeh.pocketbolts.looks.ScreenFit.coreLevel(com.brumeh.pocketbolts.looks.Aspect.SHARP, 1280, 960, false).entries.first { it.value != null && it.key in com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, com.brumeh.pocketbolts.retroarch.Tier.MID) }.key
        File(conf, path).apply { parentFile!!.mkdirs(); writeText("run_ahead_enabled = \"true\"\nrun_ahead_frames = \"4\"\n") }
        looks(); apply()
        assertEquals("4", RetroArchCfg.parse(File(conf, path).readText())["run_ahead_frames"])
    }

    @Test fun aKeptLineInACoreFileIsCopiedWhenTheFileGoes() {
        apply(mapOf(path to bolts))
        records.keep(path, setOf("rewind_enable"), 7)
        val f = File(conf, path)
        f.writeText(RetroArchCfg.merge(f.readText(), mapOf("rewind_enable" to "false")))
        apply(mapOf(path to bolts)); val now = f.readText()
        val before = copies()
        KeepWrites.removeFiles(conf, listOf(path), records.load().files)
        assertFalse(f.exists())
        assertEquals(before.size + 1, copies().size)
        assertEquals(now, Marks.copies(f).last().readText())
    }

    @Test fun whenOneCopyFailsNoFileIsDeleted() {
        val f = systemFile(); f.appendText("audio_volume = \"3\"\n")
        fun tree() = conf.walkTopDown().filter { it.isFile }.associate { it.path to it.readText() }
        val before = tree()
        val failed = runCatching { KeepWrites.removeFiles(conf, com.brumeh.pocketbolts.looks.ScreenFit.allPaths(), records.load().files) { _, _ -> false } }.exceptionOrNull()
        assertTrue("$failed", failed is com.brumeh.pocketbolts.retroarch.CantKeep)
        assertEquals(before, tree())
    }

    /** Shared storage ignores case: a system file's name must never be a core file's. */
    @Test fun noSystemFileIsACoresOwnFile() {
        val all = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.map { "${it.configDir}/${it.configDir}.cfg".lowercase() }.toSet()
        val fit = com.brumeh.pocketbolts.looks.ScreenFit
        val written = com.brumeh.pocketbolts.looks.Aspect.entries.flatMap { a -> listOf(960 to 640, 1280 to 960, 1920 to 1080).flatMap { (w, h) -> fit.files(a, w, h, true).keys } }
        assertEquals(emptyList<String>(), (fit.allPaths() + written).filter { it.lowercase() in all })
        assertEquals("every file Looks writes is taken away again", emptyList<String>(), written.filter { it !in fit.allPaths() })
    }

    /** RetroArch's own Save override leaves no Bolts line: the person's file, never removed. */
    @Test fun aSystemFileSavedInRetroArchIsLeftWhereItIs() {
        val f = systemFile(); f.writeText("audio_volume = \"3\"\n")
        KeepWrites.removeFiles(conf, com.brumeh.pocketbolts.looks.ScreenFit.allPaths(), records.load().files)
        assertEquals("audio_volume = \"3\"\n", f.readText())
        assertEquals(emptyList<String>(), copies())
    }

    @Test fun aFileThatFailsIsNotRecordedAndTheOneBeforeIs() {
        File(conf, "Snes9x").writeText("a file where the folder should be\n")
        val files = linkedMapOf(path to bolts, "Snes9x/Snes9x.cfg" to bolts)
        val failed = runCatching { apply(files) }.exceptionOrNull()
        assertTrue("the second write fails: $failed", failed != null)
        assertEquals(RetroArchCfg.parse(bolts), records.load().files[path])
        assertEquals(null, records.load().files["Snes9x/Snes9x.cfg"])
    }

    @Test fun aValueOfTheirsLeftAloneTheFirstTimeStaysTheSecondTime() {
        val (first, set) = KeepWrites.override(path, bolts, "rewind_enable = \"false\"\n", emptySet(), emptySet())
        val (second, again) = KeepWrites.override(path, bolts, first, emptySet(), emptySet(), set.keys)
        assertEquals("false", RetroArchCfg.parse(second)["rewind_enable"])
        assertEquals("their key is not recorded as Bolts'", set, again)
        // Use Bolts' on it: Bolts' value goes in.
        val (third, _) = KeepWrites.override(path, bolts, second, emptySet(), setOf("$path|rewind_enable"), again.keys)
        assertEquals("true", RetroArchCfg.parse(third)["rewind_enable"])
    }

    @Test fun anOlderSetupsMarkedFileKeepsTheKeysBoltsNeverWrites() {
        val now = bolts.replace("rewind_enable = \"true\"", "rewind_enable = \"false\"") + "video_smooth = \"true\"\n"
        val (out, set) = KeepWrites.override(path, bolts, now, emptySet(), emptySet(), last = null)
        val written = RetroArchCfg.parse(out)
        assertEquals("a key Bolts never writes stays", "true", written["video_smooth"])
        assertEquals("a key Bolts writes takes Bolts' value", "true", written["rewind_enable"])
        assertFalse(set.containsKey("video_smooth"))
    }

    @Test fun anEditedFileIsNotCopiedAgainWhenTheWriteLeavesItAsItIs() {
        val f = File(dir, path).apply { parentFile.mkdirs() }
        write(f)
        // The person changes a key and keeps it: every later write leaves the file as it is.
        f.writeText(f.readText().replace("rewind_enable = \"true\"", "rewind_enable = \"false\""))
        write(f, kept = setOf("rewind_enable"))
        write(f, kept = setOf("rewind_enable"))
        assertEquals(emptyList<String>(), dir.walkTopDown().filter { it.isFile && Marks.isKept(it.name) }.map { it.name }.toList())
        assertEquals("false", RetroArchCfg.parse(f.readText())["rewind_enable"])
    }

    @Test fun useBoltsValuesWritesOnlyTheKeptKeys() {
        val planned = mapOf(
            com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG to mapOf("audio_latency" to "128", "menu_driver" to "ozone"),
            path to mapOf("rewind_enable" to "true", "run_ahead_enabled" to "true"),
        )
        val kept = mapOf(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG to setOf("audio_latency"), path to setOf("rewind_enable"))
        assertEquals(
            mapOf(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG to mapOf("audio_latency" to "128"), path to mapOf("rewind_enable" to "true")),
            KeepWrites.boltsValues(planned, kept),
        )
    }

    /** An older setup (no record): Keep these, Apply again, then a power change; every kept key stays as the person had it. */
    @Test fun keptKeysHoldThroughApplyAndAPowerChangeWithTheRealWriters() {
        val CFG = com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG
        fun cores(t: com.brumeh.pocketbolts.retroarch.Tier) = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { it.cores(t) }.distinctBy { it.lib }
        val tuning = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores(com.brumeh.pocketbolts.retroarch.Tier.MID), com.brumeh.pocketbolts.retroarch.Tier.MID)
        val corePath = tuning.keys.first()
        val coreKey = RetroArchCfg.parse(tuning.getValue(corePath)).keys.first()
        val (lib, options) = com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions.entries.first()
        val optDir = cores(com.brumeh.pocketbolts.retroarch.Tier.MID).first { it.lib == lib }.configDir
        val optPath = "$optDir/$optDir.opt"
        val optKey = options.keys.first()
        // What an older Bolts left, then the person's three changes.
        var cfg = com.brumeh.pocketbolts.retroarch.BaseProfile.forTier(com.brumeh.pocketbolts.retroarch.Tier.MID) + ("audio_latency" to "32")
        tuning.forEach { (p, t) -> File(conf, p).apply { parentFile.mkdirs(); writeText(t) } }
        File(conf, corePath).writeText(RetroArchCfg.merge(File(conf, corePath).readText(), mapOf(coreKey to "mine")))
        File(conf, optPath).apply { parentFile.mkdirs(); writeText(RetroArchCfg.merge("", options + (optKey to "mine"))) }
        // Keep these.
        records.keep(CFG, setOf("audio_latency"), 7)
        records.keep(corePath, setOf(coreKey), 7)
        records.keep(optPath, setOf(optKey), 7)
        fun press(t: com.brumeh.pocketbolts.retroarch.Tier) {
            val r = records.current(7, cfg)
            // retroarch.cfg as applyConfig writes it, the core files as writeOverrides does, options as writeCoreOptions.
            val values = com.brumeh.pocketbolts.retroarch.BaseProfile.forTier(t) - r.kept[CFG].orEmpty()
            cfg = cfg + values
            records.remember(CFG, values, 7)
            KeepWrites.writeFiles(conf, com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores(t), t), records.current(7, cfg), emptySet()) { p, v -> records.remember(p, v, 7, whole = true) }
            val write = KeepWrites.options(options, records.current(7, cfg).kept[optPath].orEmpty())
            File(conf, optPath).writeText(RetroArchCfg.merge(File(conf, optPath).readText(), write))
            records.remember(optPath, write, 7)
        }
        press(com.brumeh.pocketbolts.retroarch.Tier.MID)
        press(com.brumeh.pocketbolts.retroarch.Tier.HIGH)
        assertEquals("32", cfg["audio_latency"])
        assertEquals("mine", RetroArchCfg.parse(File(conf, corePath).readText())[coreKey])
        assertEquals("mine", RetroArchCfg.parse(File(conf, optPath).readText())[optKey])
        assertEquals(setOf("audio_latency"), records.current(7, cfg).kept[CFG])
    }

    // --- Looks' screen line in a person's own core file ---

    private val fit = com.brumeh.pocketbolts.looks.ScreenFit
    private val line by lazy { fit.coreLevel(com.brumeh.pocketbolts.looks.Aspect.SHARP, 1280, 960, false).entries.first { it.value != null } }
    private fun looksLine(page: Boolean, kept: Map<String, Set<String>> = emptyMap()) =
        fit.writeCoreLevel(conf, mapOf(line.key to line.value), kept, page, { records.load().files[it] }) { p, v, whole -> records.remember(p, v, 7, whole) }

    @Test fun looksWritesIntoAPersonsOwnCoreFile() {
        val f = File(conf, line.key).apply { parentFile.mkdirs(); writeText(theirs) }
        looksLine(page = false)
        val now = RetroArchCfg.parse(f.readText())
        assertTrue("our line on top", f.readText().startsWith(Marks.MARK))
        assertEquals("their keys stay", "false", now["rewind_enable"])
        assertEquals("true", now["video_smooth"])
        assertEquals("our key added", "${line.value}", now[fit.KEY])
        assertEquals("a copy of theirs, the first time", theirs, File(f.path + Marks.KEEP).readText())
        looksLine(page = false)
        assertEquals("no second copy", listOf(line.key + Marks.KEEP), copies())
        assertEquals("their keys still there", "true", RetroArchCfg.parse(f.readText())["video_smooth"])
    }

    @Test fun aScreenLineAlreadyTheirsIsWrittenOnlyByTheLooksPage() {
        val mine = "${!line.value!!}"
        val f = File(conf, line.key).apply { parentFile.mkdirs(); writeText(theirs + "${fit.KEY} = \"$mine\"\n") }
        assertEquals("inside a setup it stays", emptySet<String>(), looksLine(page = false))
        assertEquals(mine, RetroArchCfg.parse(f.readText())[fit.KEY])
        assertEquals(setOf(line.key), looksLine(page = true))
        assertEquals("${line.value}", RetroArchCfg.parse(f.readText())[fit.KEY])
        assertEquals("their other keys stay", "true", RetroArchCfg.parse(f.readText())["video_smooth"])
    }

    @Test fun aKeptScreenLineStaysInsideASetup() {
        looksLine(page = false)
        val f = File(conf, line.key)
        val mine = "${!line.value!!}"
        f.writeText(RetroArchCfg.merge(f.readText(), mapOf(fit.KEY to mine)))
        val kept = mapOf(line.key to setOf(fit.KEY))
        looksLine(page = false, kept = kept)
        assertEquals(mine, RetroArchCfg.parse(f.readText())[fit.KEY])
        looksLine(page = true, kept = kept)
        assertEquals("${line.value}", RetroArchCfg.parse(f.readText())[fit.KEY])
    }

    @Test fun aKeptCropOptionStaysInsideASetupAndUseTheseLooksWritesIt() {
        val core = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { it.cores(com.brumeh.pocketbolts.retroarch.Tier.MID) }
            .first { fit.cropOptions(it.lib, true).isNotEmpty() }
        val target = "${core.configDir}/${core.configDir}.opt"
        val crop = fit.cropOptions(core.lib, true)
        val (key, ours) = crop.entries.first()
        File(conf, target).apply { parentFile.mkdirs(); writeText("$key = \"mine\"\nother_option = \"theirs\"\n") }
        val kept = mapOf(target to setOf(key))
        fun looks(page: Boolean) = KeepWrites.writeOptions(conf, mapOf(target to crop), kept, page) { t, v -> records.remember(t, v, 7) }
        looks(page = false)
        assertEquals("inside a setup it stays", "mine", RetroArchCfg.parse(File(conf, target).readText())[key])
        assertEquals(setOf(target), looks(page = true))
        val now = RetroArchCfg.parse(File(conf, target).readText())
        assertEquals("Use these looks writes it", ours, now[key])
        assertEquals("the rest of the file stays", "theirs", now["other_option"])
    }
}
