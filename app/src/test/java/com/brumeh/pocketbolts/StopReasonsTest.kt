package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.StopReasons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StopReasonsTest {
    @Test fun everyShapeGetsItsSentenceWithTheNamesAsWritten() {
        assertEquals(R.string.emu_why_closed to listOf("Eden"), StopReasons.of("Eden closed or left the screen"))
        assertEquals(R.string.emu_why_not_installed to listOf("com.example.emu"), StopReasons.of("com.example.emu is not installed"))
        assertEquals(R.string.emu_why_picker to emptyList<String>(), StopReasons.of("folder picker did not open"))
        assertEquals(R.string.emu_why_firmware to emptyList<String>(), StopReasons.of("the firmware did not install"))
        assertEquals(R.string.emu_why_setup_app to listOf("Eden"), StopReasons.of("Eden's setup did not finish"))
        assertEquals(R.string.emu_why_setup to emptyList<String>(), StopReasons.of("setup did not finish"))
        // Did not show: its own sentence, it may be set up already.
        assertEquals(R.string.emu_why_not_shown_app to listOf("Eden"), StopReasons.of("Eden's setup did not show (already set up?)"))
        assertEquals(R.string.emu_why_not_shown to emptyList<String>(), StopReasons.of("the setup did not show"))
        // The app's own button label stays as that app writes it.
        assertEquals(R.string.emu_why_missing_in to listOf("Add Games", "Dolphin"), StopReasons.of("no 'Add Games' in Dolphin"))
        assertEquals(R.string.emu_why_missing to listOf("Use this folder"), StopReasons.of("no 'Use this folder'"))
        assertEquals(R.string.emu_why_missing_in to listOf("Settings", "SeedlessDS"), StopReasons.of("no Settings in SeedlessDS"))
        assertEquals(R.string.emu_why_missing_in to listOf("+", "Cemu"), StopReasons.of("no + in Cemu"))
        assertEquals(R.string.emu_why_not_open to listOf("Cemu"), StopReasons.of("Cemu did not open"))
        assertEquals(R.string.emu_why_not_taken to listOf("SeedlessDS", "Hide all"), StopReasons.of("SeedlessDS did not take 'Hide all'"))
        assertEquals(R.string.emu_why_kept_folder to listOf("ARMSX2"), StopReasons.of("ARMSX2 kept its data folder"))
    }

    @Test fun whatThePersonCanActOnKeepsItsName() {
        // As the call sites write them; a path with spaces and an apostrophe stays whole.
        assertEquals(R.string.emu_why_folder_missing to listOf("Mario's Games"), StopReasons.of("no folder 'Mario's Games'"))
        assertEquals(R.string.emu_why_folder_missing to listOf("n64"), StopReasons.of("no folder 'n64' in XenDroid"))
        assertEquals(R.string.emu_why_folder_missing to listOf("ROMs"), StopReasons.of("no 'ROMs' in the folder picker"))
        assertEquals(R.string.emu_why_folder_missing to listOf("dev_hdd0"), StopReasons.of("no 'dev_hdd0' in ARMSX3's file browser"))
        assertEquals(R.string.emu_why_folder_missing to listOf("/storage/1A2B-3C4D/My Games/xbox"), StopReasons.of("could not reach /storage/1A2B-3C4D/My Games/xbox in XenDroid"))
        assertEquals(R.string.emu_why_folder_missing to listOf("/storage/emulated/0/Bob's ROMs/ps3"), StopReasons.of("could not reach /storage/emulated/0/Bob's ROMs/ps3"))
        assertEquals(R.string.emu_why_folder_missing to listOf("/storage/5E6F-7A8B/ROMs"), StopReasons.of("no volume for /storage/5E6F-7A8B/ROMs"))
        assertEquals(R.string.emu_why_file_missing to listOf("scph5501.bin"), StopReasons.of("no file 'scph5501.bin'"))
        assertEquals(R.string.emu_why_bios_unusable to listOf("/storage/emulated/0/BIOS"), StopReasons.of("no usable BIOS in /storage/emulated/0/BIOS"))
        assertEquals(R.string.emu_why_could_not_use to listOf("Joey64", "/storage/emulated/0/Joey64 data"), StopReasons.of("Joey64 could not use /storage/emulated/0/Joey64 data"))
    }

    @Test fun aShapeItDoesNotKnowIsLeftToThePlainLine() {
        assertNull(StopReasons.of("no menu in Cemu"))
        assertNull(StopReasons.of("PPSSPP's welcome screen took no tap"))
    }
}
