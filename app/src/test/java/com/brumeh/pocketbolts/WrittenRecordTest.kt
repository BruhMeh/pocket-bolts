package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.WrittenRecord
import com.brumeh.pocketbolts.retroarch.WrittenRecords
import com.brumeh.pocketbolts.retroarch.writeOwnFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WrittenRecordTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { dir.deleteRecursively() }

    private val ours = "# Made by Pocket Bolts\nrewind_enable = \"true\"\nrun_ahead_enabled = \"true\"\n"
    private val bolts = mapOf("rewind_enable" to "true", "run_ahead_enabled" to "true")
    private fun core() = File(dir, "Gambatte/Gambatte.cfg").apply { parentFile.mkdirs() }

    // --- 220-0: a core file with our line that the person changed is copied before the write ---

    @Test fun anEditedOwnFileIsCopiedBeforeTheWrite() {
        val f = core()
        val edited = ours.replace("rewind_enable = \"true\"", "rewind_enable = \"false\"")
        f.writeText(edited)
        writeOwnFile(f, ours.replace("\"true\"\nrun", "\"true\"\nvideo_smooth = \"false\"\nrun"), keepEdits = true, written = bolts)
        assertEquals("byte-equal copy of the file as the person left it", edited, File(f.path + Marks.KEEP).readText())
    }

    @Test fun anUntouchedOwnFileMakesNoCopy() {
        val f = core()
        f.writeText(ours)
        writeOwnFile(f, ours.replace("\"true\"\nrun", "\"true\"\nvideo_smooth = \"false\"\nrun"), keepEdits = true, written = bolts)
        assertFalse(File(f.path + Marks.KEEP).exists())
    }

    @Test fun withNoRecordTheFileIsCopiedOnlyWhenTheWriteWouldChangeIt() {
        val f = core()
        f.writeText(ours)
        writeOwnFile(f, ours, keepEdits = true, written = null)
        assertFalse("the same text: nothing to keep", File(f.path + Marks.KEEP).exists())
        val newer = ours.replace("\"true\"\nrun", "\"true\"\nvideo_smooth = \"false\"\nrun")
        writeOwnFile(f, newer, keepEdits = true, written = null)
        assertEquals(ours, File(f.path + Marks.KEEP).readText())
        assertEquals(newer, f.readText())
    }

    @Test fun copiesAreNumberedAndNeverReplaced() {
        val f = core()
        f.writeText(ours.replace("\"true\"\nrun", "\"false\"\nrun"))
        writeOwnFile(f, ours, keepEdits = true, written = bolts)
        f.writeText(ours.replace("run_ahead_enabled = \"true\"", "run_ahead_enabled = \"false\""))
        writeOwnFile(f, ours, keepEdits = true, written = bolts)
        assertEquals(ours.replace("\"true\"\nrun", "\"false\"\nrun"), File(f.path + Marks.KEEP).readText())
        assertEquals(ours.replace("run_ahead_enabled = \"true\"", "run_ahead_enabled = \"false\""), File(f.path + Marks.KEEP + "-2").readText())
    }

    @Test fun withoutKeepEditsOtherOwnFilesAreWrittenAsBefore() {
        val f = File(dir, "remap.rmp")
        f.writeText("# Made by Pocket Bolts\ninput_player1_btn_a = \"1\"\n")
        writeOwnFile(f, "# Made by Pocket Bolts\ninput_player1_btn_a = \"2\"\n")
        assertFalse(File(f.path + Marks.KEEP).exists())
    }

    // --- 220-1, 220-2: the record of what was written ---

    @Test fun theRecordKeepsEachValueWrittenAndRetroArchsInstallTime() {
        val records = WrittenRecords(File(dir, "written.json"))
        records.remember(WrittenRecord.CFG, mapOf("rewind_enable" to "false", "cheevos_token" to "secret"), installTime = 7)
        records.remember("Gambatte/Gambatte.cfg", bolts, installTime = 7, whole = true)
        records.remember(WrittenRecord.CFG, mapOf("audio_latency" to "64"), installTime = 7)
        val r = WrittenRecords(File(dir, "written.json")).load()
        assertEquals(7L, r.installTime)
        assertEquals(mapOf("rewind_enable" to "false", "audio_latency" to "64"), r.files[WrittenRecord.CFG])
        assertEquals(bolts, r.files["Gambatte/Gambatte.cfg"])
        assertFalse("sign-ins are never recorded", "secret" in File(dir, "written.json").readText())
    }

    @Test fun aWholeFileReplacesWhatWasRecordedForIt() {
        val records = WrittenRecords(File(dir, "written.json"))
        records.remember("Gambatte/Gambatte.cfg", bolts, installTime = 7, whole = true)
        records.remember("Gambatte/Gambatte.cfg", mapOf("rewind_enable" to "false"), installTime = 7, whole = true)
        assertEquals(mapOf("rewind_enable" to "false"), records.load().files["Gambatte/Gambatte.cfg"])
    }

    // --- 220-3, 220-4, 220-5: when the record stops counting ---

    private val written = WrittenRecord(
        installTime = 7,
        files = mapOf(WrittenRecord.CFG to mapOf("video_driver" to "vulkan", "input_overlay_enable" to "false", "run_ahead_frames" to "1", "audio_latency" to "128")),
    )

    @Test fun anotherInstallOfRetroArchDropsIt() {
        assertTrue(written.holds(7, mapOf("video_driver" to "vulkan")))
        assertFalse(written.holds(8, mapOf("video_driver" to "vulkan")))
    }

    @Test fun aConfigWithNoneOfOurNonDefaultValuesDropsIt() {
        // A fresh retroarch.cfg holds run_ahead_frames 1 and audio_latency 128 by chance: RetroArch's own defaults, not counted.
        assertFalse(written.holds(7, mapOf("video_driver" to "gl", "input_overlay_enable" to "true", "run_ahead_frames" to "1", "audio_latency" to "128")))
        assertTrue(written.holds(7, mapOf("video_driver" to "gl", "input_overlay_enable" to "false")))
    }

    @Test fun droppingForgetsValuesAndKeptMarks() {
        val records = WrittenRecords(File(dir, "written.json"))
        records.remember(WrittenRecord.CFG, mapOf("video_driver" to "vulkan"), installTime = 7)
        records.drop()
        assertEquals(WrittenRecord(), records.load())
    }

    @Test fun aRecordThatNoLongerHoldsIsDroppedWhenRead() {
        val records = WrittenRecords(File(dir, "written.json"))
        records.remember(WrittenRecord.CFG, mapOf("video_driver" to "vulkan"), installTime = 7)
        assertEquals("another install", WrittenRecord(), records.current(installTime = 8, cfg = mapOf("video_driver" to "vulkan")))
        assertFalse(File(dir, "written.json").exists())
    }

    @Test fun aConfigThatCannotBeReadKeepsIt() {
        val records = WrittenRecords(File(dir, "written.json"))
        records.remember(WrittenRecord.CFG, mapOf("video_driver" to "vulkan"), installTime = 7)
        assertEquals(mapOf("video_driver" to "vulkan"), records.current(installTime = 7, cfg = null).files[WrittenRecord.CFG])
        assertTrue(File(dir, "written.json").exists())
        // Another install still does not count, and is not dropped on a read that says nothing.
        assertEquals(WrittenRecord(), records.current(installTime = 8, cfg = null))
    }

    @Test fun marksMadeWithNoRecordYetOutliveTheFirstWrites() {
        val r = WrittenRecords(File(dir, "written.json"))
        r.keep("Gambatte/Gambatte.cfg", setOf("rewind_enable"), installTime = 7)
        r.remember(WrittenRecord.CFG, mapOf("video_driver" to "vulkan"), installTime = 7)
        assertEquals(setOf("rewind_enable"), r.current(7, mapOf("video_driver" to "vulkan")).kept["Gambatte/Gambatte.cfg"])
    }

    @Test fun marksOutliveARunThatWroteOnlyLooksKeys() {
        val r = WrittenRecords(File(dir, "written.json"))
        r.remember(WrittenRecord.CFG, mapOf("menu_driver" to "ozone"), installTime = 7)
        r.keep(WrittenRecord.CFG, setOf("menu_driver"), installTime = 7)
        assertEquals(setOf("menu_driver"), r.current(7, mapOf("menu_driver" to "xmb")).kept[WrittenRecord.CFG])
    }
}
