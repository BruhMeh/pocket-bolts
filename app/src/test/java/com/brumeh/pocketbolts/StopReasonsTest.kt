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
        assertEquals(R.string.emu_why_setup_app to listOf("Eden"), StopReasons.of("Eden's setup did not show (already set up?)"))
        assertEquals(R.string.emu_why_setup to emptyList<String>(), StopReasons.of("the setup did not show"))
        // The app's own button label stays as that app writes it.
        assertEquals(R.string.emu_why_missing_in to listOf("Add Games", "Dolphin"), StopReasons.of("no 'Add Games' in Dolphin"))
        assertEquals(R.string.emu_why_missing to listOf("Use this folder"), StopReasons.of("no 'Use this folder'"))
        assertEquals(R.string.emu_why_missing_in to listOf("Settings", "SeedlessDS"), StopReasons.of("no Settings in SeedlessDS"))
        assertEquals(R.string.emu_why_missing_in to listOf("+", "Cemu"), StopReasons.of("no + in Cemu"))
        assertEquals(R.string.emu_why_not_open to listOf("Cemu"), StopReasons.of("Cemu did not open"))
        assertEquals(R.string.emu_why_not_taken to listOf("SeedlessDS", "Hide all"), StopReasons.of("SeedlessDS did not take 'Hide all'"))
    }

    @Test fun aShapeItDoesNotKnowIsLeftToThePlainLine() {
        assertNull(StopReasons.of("no usable BIOS in /storage/emulated/0/BIOS"))
        assertNull(StopReasons.of("no 'Saves' in the folder picker"))
        assertNull(StopReasons.of("no menu in Cemu"))
    }
}
