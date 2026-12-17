package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.SeedlessGuide
import org.junit.Assert.assertEquals
import org.junit.Test

class SeedlessGuideTest {
    /** The two switches as SeedlessDS 1.0.4 handles a press (SettingsScreen.kt, TouchSettings). */
    private data class Switches(val all: Boolean, val mapped: Boolean) {
        fun press(name: String) = when (name) {
            "settings_hide_when_a_gamepad_is_connected" -> (!all).let { Switches(it, !it && mapped) }
            "settings_hide_already_mapped_buttons" -> (!(mapped && !all)).let { Switches(!it && all, it) }
            else -> error(name)
        }
    }

    @Test fun hideAllEndsOnWhateverItWas() {
        for (all in listOf(false, true)) for (mapped in listOf(false, true)) {
            val end = SeedlessGuide.HIDE_PRESSES.fold(Switches(all, mapped)) { s, (name, _) -> s.press(name) }
            assertEquals("from all=$all mapped=$mapped", Switches(all = true, mapped = false), end)
        }
    }
}
