package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Cemu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CemuTest {
    private val pocketDs = """
        input_b_btn = "96"
        input_a_btn = "97"
        input_y_btn = "99"
        input_x_btn = "100"
        input_l_btn = "102"
        input_r_btn = "103"
        input_l2_axis = "+6"
        input_r2_axis = "+7"
        input_start_btn = "108"
        input_select_btn = "109"
        input_l_y_minus_axis = "-1"
        input_r_y_minus_axis = "-3"
    """.trimIndent()

    private fun pairs(xml: String) = Regex("""<mapping>(\d+)</mapping>\s*<button>(\d+)</button>""").findAll(xml)
        .associate { it.groupValues[1].toInt() to it.groupValues[2].toInt() }

    @Test fun gamePadByPosition() {
        val xml = Cemu.gamePadProfile("dc46", "Microsoft X-Box 360 pad", pocketDs)
        val m = pairs(xml)
        assertEquals(97, m[1]) // Wii U A = right button
        assertEquals(96, m[2]) // B = bottom
        assertEquals(100, m[3]) // X = top
        assertEquals(99, m[4]) // Y = left
        assertEquals(42, m[7]) // ZL on the analog trigger
        assertEquals(34, m[11]) // D-pad from the hat
        assertEquals(45, m[17]) // left stick up
        assertEquals(47, m[21]) // right stick up
        assertTrue("<uuid>dc46</uuid>" in xml)
    }

    @Test fun ayaneoTriggersUseTheKeys() {
        // AYANEO pads send BRAKE/GAS, which Cemu does not read.
        val ayaneo = """
            input_l2_btn = "104"
            input_l2_axis = "+8"
            input_r2_btn = "105"
            input_r2_axis = "+9"
        """.trimIndent()
        val m = pairs(Cemu.gamePadProfile("x", "AYANEO Controller", ayaneo))
        assertEquals(104, m[7])
        assertEquals(105, m[8])
    }

    @Test fun withoutSticksTheDpadMovesTheLeftStick() {
        val m = pairs(Cemu.gamePadProfile("x", "pad", pocketDs.lines().filterNot { "_axis" in it }.joinToString("\n") + "\ninput_l2_btn = \"104\""))
        assertEquals(34, m[17])
        assertFalse(11 in m)
        assertFalse(21 in m)
        assertEquals(104, m[7])
    }

    @Test fun dualScreenKeepsOtherSettings() {
        assertEquals(
            """{"guiSettings":{"language":"en"},"emulationSettings":{"gamePadPosition":"LEFT","isPadVisible":true,"isPadOnExternalDisplay":true}}""",
            Cemu.dualScreen("""{"guiSettings":{"language":"en"},"emulationSettings":{"gamePadPosition":"LEFT","isPadVisible":false}}"""),
        )
        assertEquals("""{"emulationSettings":{"isPadVisible":true,"isPadOnExternalDisplay":true}}""", Cemu.dualScreen(""))
    }

    @Test fun eachBodyInstallsItsPinnedRelease() {
        assertEquals("0.5.2", Cemu.release(dualScreen = false))
        assertEquals("0.3.1", Cemu.release(dualScreen = true))
    }
}
