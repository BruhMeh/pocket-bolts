package com.brumeh.retrosetup

import com.brumeh.retrosetup.retroarch.BaseProfile
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.retroarch.CoreTuning
import com.brumeh.retrosetup.retroarch.Tier
import com.brumeh.retrosetup.retroarch.writeOwnFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreTuningTest {
    private fun q(v: String) = "\"" + v + "\""

    private fun core(lib: String) = Catalog.systems.flatMap { it.cores(Tier.HIGH) }.first { it.lib == lib }
    private fun file(lib: String, tier: Tier) = CoreTuning.files(listOf(core(lib)), tier).entries.single()

    @Test fun everyCatalogCoreHasAClassAndEveryClassATuningPerTier() {
        val libs = Tier.entries.flatMap { t -> Catalog.systems.flatMap { it.cores(t) } }.map { it.lib }.toSet()
        assertEquals(emptySet<String>(), libs - CoreTuning.classes.keys)
        CoreTuning.table.values.forEach { assertEquals(Tier.entries.size, it.size) }
    }

    @Test fun weakChipsGetNoRunAheadOrRewindOnHeavyCores() {
        val (path, text) = file("pcsx_rearmed", Tier.LOW)
        assertEquals("PCSX-ReARMed/PCSX-ReARMed.cfg", path)
        assertEquals(
            "# Made by RetroSetup\nrun_ahead_enabled = \"false\"\nrun_ahead_frames = \"1\"\nrewind_enable = \"false\"\nvideo_frame_delay_auto = \"false\"\n",
            text,
        )
        assertFalse(CoreTuning.tuning("snes9x", Tier.LOW).runAhead)
        assertEquals(CoreTuning.Tuning(true, 15 to 20), CoreTuning.tuning("mesen", Tier.LOW))
        assertEquals(CoreTuning.Tuning(false, null), CoreTuning.tuning("mupen64plus_next_gles3", Tier.HIGH))
        assertEquals(CoreTuning.Tuning(false, null), CoreTuning.tuning("swanstation", Tier.HIGH))
    }

    @Test fun strongChipsGetFinerRewindAndFrameDelay() {
        assertEquals(CoreTuning.Tuning(true, 15 to 20), CoreTuning.tuning("snes9x", Tier.MID))
        val (_, text) = file("mesen", Tier.HIGH)
        assertEquals(
            "# Made by RetroSetup\nrun_ahead_enabled = \"true\"\nrun_ahead_frames = \"1\"\nrewind_enable = \"true\"\n" +
                "rewind_granularity = \"8\"\nrewind_buffer_size = \"33554432\"\nvideo_frame_delay_auto = \"true\"\n",
            text,
        )
        // Beetle PSX HW draws the hidden frames too: no run-ahead on high.
        assertTrue(CoreTuning.tuning("pcsx_rearmed", Tier.HIGH).runAhead)
        assertFalse(CoreTuning.tuning("mednafen_psx_hw", Tier.HIGH).runAhead)
        // A core this app does not know gets nothing.
        assertEquals(CoreTuning.Tuning(false, null), CoreTuning.tuning("unknown_core", Tier.HIGH))
    }

    @Test fun maxTakesRewindOnTheHeaviestCores() {
        assertEquals(CoreTuning.Tuning(true, 4 to 32, true), CoreTuning.tuning("mesen", Tier.MAX))
        assertEquals(CoreTuning.Tuning(false, 15 to 32), CoreTuning.tuning("mupen64plus_next_gles3", Tier.MAX))
        assertEquals(CoreTuning.Tuning(false, 15 to 32), CoreTuning.tuning("mednafen_psx_hw", Tier.MAX))
        assertEquals(CoreTuning.Tuning(false, null), CoreTuning.tuning("flycast", Tier.MAX))
        assertEquals("64", BaseProfile.forTier(Tier.MAX)["audio_latency"])
    }

    @Test fun flycastRunsOnGlEverywhere() {
        for (tier in Tier.entries) {
            val (path, text) = file("flycast", tier)
            assertEquals("Flycast/Flycast.cfg", path)
            // Plain gl: RetroArch 1.22.2 for Android has no glcore driver; the filter comes as .glslp.
            assertTrue(text, text.contains("video_driver = " + q("gl")))
        }
        // Other cores keep the base profile's driver.
        assertFalse("video_driver" in file("mesen", Tier.HIGH).value)
    }

    @Test fun rewindBufferIsWrittenInBytes() {
        // RetroArch's own retroarch.cfg holds the 20 MB default as "20971520".
        assertEquals("20971520", CoreTuning.keys(CoreTuning.tuning("mesen", Tier.LOW))["rewind_buffer_size"])
        assertEquals("33554432", CoreTuning.keys(CoreTuning.tuning("mesen", Tier.HIGH))["rewind_buffer_size"])
        assertEquals(null, CoreTuning.keys(CoreTuning.tuning("swanstation", Tier.HIGH))["rewind_buffer_size"])
    }

    @Test fun baseProfileLeavesRunAheadAndRewindToTheCores() {
        assertEquals("false", BaseProfile.settings["run_ahead_enabled"])
        assertEquals("false", BaseProfile.settings["rewind_enable"])
        assertEquals("128", BaseProfile.forTier(Tier.LOW)["audio_latency"])
        assertEquals("64", BaseProfile.forTier(Tier.HIGH)["audio_latency"])
    }

    @Test fun aUsersOwnOverrideIsKeptAside() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val f = File(dir, "Mesen/Mesen.cfg").apply { parentFile!!.mkdirs(); writeText("video_shader_enable = \"false\"\n") }
        writeOwnFile(f, "# Made by RetroSetup\nrewind_enable = \"true\"\n", "# Made by RetroSetup")
        assertEquals("video_shader_enable = \"false\"\n", File(dir, "Mesen/Mesen.cfg.before-retrosetup").readText())
        // Ours again: replaced in place, the kept copy untouched.
        writeOwnFile(f, "# Made by RetroSetup\nrewind_enable = \"false\"\n", "# Made by RetroSetup")
        assertEquals("# Made by RetroSetup\nrewind_enable = \"false\"\n", f.readText())
        assertEquals("video_shader_enable = \"false\"\n", File(dir, "Mesen/Mesen.cfg.before-retrosetup").readText())
        dir.deleteRecursively()
    }
}
