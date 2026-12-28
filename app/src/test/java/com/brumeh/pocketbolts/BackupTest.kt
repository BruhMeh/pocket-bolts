package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.backup.Section
import com.brumeh.pocketbolts.controls.sameDevice
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val cfg = """
        video_driver = "vulkan"
        video_refresh_rate = "60.000000"
        input_enable_hotkey_btn = "110"
        savefile_directory = "/storage/1A2B-3C4D/Saves"
        system_directory = "/storage/emulated/0/BIOS"
        cheevos_username = "someone"
        cheevos_password = ""
        xmb_menu_color_theme = "1"
    """.trimIndent()

    @Test fun onlyManagedKeysTravel() {
        val out = RetroArchCfg.parse(Backup.exportCfg(cfg, signIns = false))
        assertEquals("vulkan", out["video_driver"])
        assertEquals("110", out["input_enable_hotkey_btn"])
        assertEquals("1", out["xmb_menu_color_theme"])
        assertNull("device-specific", out["video_refresh_rate"])
        assertNull(out["cheevos_username"])
    }

    @Test fun signInsOnlyWhenAskedAndNeverEmpty() {
        val out = RetroArchCfg.parse(Backup.exportCfg(cfg, signIns = true))
        assertEquals("someone", out["cheevos_username"])
        assertFalse("an empty value would wipe a login", "cheevos_password" in out)
    }

    @Test fun importPicksSectionsAndMovesSdFolders() {
        val v = Backup.importValues(Backup.exportCfg(cfg, true), setOf(Section.FOLDERS), sd = "/storage/ABCD-1234")
        assertEquals(mapOf("savefile_directory" to "/storage/ABCD-1234/Saves", "system_directory" to "/storage/emulated/0/BIOS"), v)
        assertEquals("/storage/emulated/0/Saves", Backup.remap("/storage/1A2B-3C4D/Saves", sd = null))
        assertEquals("/storage/ABCD-1234", Backup.remap("/storage/1A2B-3C4D", "/storage/ABCD-1234"))
    }

    @Test fun hotkeysGoWithControls() {
        assertEquals(Section.CONTROLS, Backup.sectionOf("input_enable_hotkey_axis"))
        assertEquals(Section.CONTROLS, Backup.sectionOf("menu_swap_ok_cancel_buttons"))
        assertEquals(Section.SETTINGS, Backup.sectionOf("menu_driver"))
    }

    @Test fun prefsFollowSections() {
        val all = mapOf("shader_gb" to "gb-lcd", "cores_installed" to true, "roms" to "/storage/1A2B-3C4D/ROMs", "menu_theme" to 3)
        val exported = Backup.exportPrefs(all)
        assertFalse("cores are per device", "cores_installed" in exported)
        val imported = Backup.importPrefs(exported, setOf(Section.FOLDERS, Section.SETTINGS), null)
        assertEquals(mapOf("roms" to JsonPrimitive("/storage/emulated/0/ROMs"), "menu_theme" to JsonPrimitive(3)), imported)
    }

    @Test fun framesNeverTravelButTheirPicksDo() {
        // Our system file: the frame keys stay behind, the rest goes; a file left with nothing else stays behind too.
        val frame = com.brumeh.pocketbolts.looks.Frames.keys("/sdcard/RetroArch/overlays/pocketbolts/snes-us-1172x896.cfg")
        val ours = RetroArchCfg.merge("${com.brumeh.pocketbolts.retroarch.Marks.MARK}\nvideo_scale_integer = \"true\"\n", frame)
        val out = RetroArchCfg.parse(Backup.portableConfig(ours)!!)
        assertEquals("true", out["video_scale_integer"])
        assertTrue(out.keys.none { it.startsWith("input_overlay") })
        assertNull(Backup.portableConfig(RetroArchCfg.merge("${com.brumeh.pocketbolts.retroarch.Marks.MARK}\n", frame)))
        // The person's own overlay is theirs: it travels as it is.
        val own = "input_overlay_enable = \"true\"\ninput_overlay = \"/sdcard/mine.cfg\"\n"
        assertEquals(own, Backup.portableConfig(own))
        // The picks go with the settings; the count of kept overlays is this device's.
        val exported = Backup.exportPrefs(mapOf("frame_style" to "CONSOLE", "frame_snes_look" to "sfc", "frame_kept" to 2))
        assertEquals(setOf("frame_style", "frame_snes_look"), exported.keys)
        assertEquals(exported, Backup.importPrefs(exported, setOf(Section.SETTINGS), null))
        // Looks is due after an import or undo that picks a frame or changes the pick; an old file without the keys changes nothing.
        assertTrue(Backup.framesToDraw("OFF", mapOf("frame_style" to "CONSOLE")))
        assertTrue(Backup.framesToDraw("CONSOLE", mapOf("frame_style" to "CONSOLE")))
        assertTrue(Backup.framesToDraw("PATTERN", mapOf("frame_style" to "OFF")))
        assertFalse(Backup.framesToDraw("OFF", mapOf("frame_style" to "OFF")))
        assertFalse(Backup.framesToDraw(null, emptyMap<String, Any>()))
    }

    @Test fun aSystemFileImportedOverAFramedOneKeepsTheFrame() {
        val mark = "${com.brumeh.pocketbolts.retroarch.Marks.MARK}\n"
        val frame = com.brumeh.pocketbolts.looks.Frames.keys("/x/console-600x540.cfg")
        val here = RetroArchCfg.merge("${mark}video_scale_integer = \"true\"\n", frame)
        val file = "${mark}video_scale_integer = \"false\"\naudio_volume = \"3\"\n"
        assertEquals(frame + mapOf("video_scale_integer" to "true", "audio_volume" to "3"), RetroArchCfg.parse(Backup.keepFrame(here, file)))
        // A screen line the frame here was not drawn with does not come in.
        val bare = RetroArchCfg.merge(mark, frame)
        assertEquals(frame, RetroArchCfg.parse(Backup.keepFrame(bare, "${mark}video_scale_integer = \"true\"\n")))
        assertTrue("still ours, so Looks can take the frame out", com.brumeh.pocketbolts.retroarch.Marks.ours(Backup.keepFrame(bare, "${mark}video_scale_integer = \"true\"\n")))
        // No frame here, no file here, or a person's own file on either side: the file comes in as it is.
        assertEquals(file, Backup.keepFrame("${mark}video_scale_integer = \"true\"\n", file))
        assertEquals(file, Backup.keepFrame(null, file))
        assertEquals(file, Backup.keepFrame("input_overlay = \"/mine.cfg\"\n", file))
        assertEquals("audio_volume = \"3\"\n", Backup.keepFrame(here, "audio_volume = \"3\"\n"))
    }

    @Test fun warnsWhenTheControllerModeDiffers() {
        val aya = "# Made by RetroSetup\ninput_device = \"AYANEO Controller\"\ninput_vendor_id = \"16385\"\ninput_product_id = \"1064\"\n"
        val xbox = com.brumeh.pocketbolts.controls.Pad(7, "Microsoft X-box 360 pad", 1118, 654, true, true)
        val ayaPad = com.brumeh.pocketbolts.controls.Pad(44, "AYANEO Controller", 16385, 1064, true, true)
        assertTrue(Backup.padsDiffer(listOf(aya), listOf(xbox)))
        assertFalse(Backup.padsDiffer(listOf(aya), listOf(xbox, ayaPad)))
        assertFalse("nothing to compare", Backup.padsDiffer(listOf(aya), emptyList()))
        assertFalse(Backup.padsDiffer(emptyList(), listOf(xbox)))
    }

    @Test fun samePadByIdsOrName() {
        val ours = "# Made by RetroSetup\ninput_device = \"AYANEO Controller\"\ninput_vendor_id = \"16385\"\ninput_product_id = \"1064\"\n"
        assertTrue(sameDevice("input_vendor_id = \"16385\"\ninput_product_id = \"1064\"\n", ours))
        assertFalse(sameDevice("input_device = \"Xbox\"\n", ours))
        assertFalse("no ids on either side is not a match", sameDevice("input_device = \"Xbox\"\n", "input_driver = \"android\"\n"))
    }
}
