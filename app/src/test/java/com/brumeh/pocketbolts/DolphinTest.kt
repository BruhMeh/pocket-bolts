package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Dolphin
import com.brumeh.pocketbolts.emulators.Ini
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DolphinTest {
    @Test fun androidApkFromTheFeed() {
        val feed = """{"shortrev":"2609b","artifacts":[{"system":"Windows x64","url":"https://dl.dolphin-emu.org/releases/2609b/dolphin-2609b-x64.7z"},{"system":"Android","url":"https://dl.dolphin-emu.org/releases/2609b/dolphin-2609b.apk"}]}"""
        assertEquals("https://dl.dolphin-emu.org/releases/2609b/dolphin-2609b.apk", Dolphin.apkUrl(feed))
    }

    // The Pocket S profile saved by the Controls step.
    private val pocketS = """
        input_device = "AYANEO Controller"
        input_up_btn = "h0up"
        input_down_btn = "h0down"
        input_left_btn = "h0left"
        input_right_btn = "h0right"
        input_b_btn = "96"
        input_a_btn = "97"
        input_y_btn = "99"
        input_x_btn = "100"
        input_r_btn = "103"
        input_l2_btn = "104"
        input_r2_btn = "105"
        input_l_y_minus_axis = "-1"
        input_l_y_plus_axis = "+1"
        input_l_x_minus_axis = "-0"
        input_l_x_plus_axis = "+0"
        input_r_y_minus_axis = "-3"
        input_r_x_plus_axis = "+2"
        input_start_btn = "108"
    """.trimIndent()

    @Test fun gameCubeButtonsByPosition() {
        val pad = Dolphin.gcPad(pocketS)
        assertEquals("`Button A`", pad["Buttons/A"]) // bottom
        assertEquals("`Button X`", pad["Buttons/B"]) // left (keycode 99)
        assertEquals("`Button R1`", pad["Buttons/Z"])
        assertEquals("`Axis 1-`", pad["Main Stick/Up"])
        assertEquals("`Axis 14-`", pad["C-Stick/Up"]) // RetroArch axis 3 = Android RZ
        assertEquals("`Axis 16-`", pad["D-Pad/Up"])
        assertEquals("`Button L2`", pad["Triggers/L-Analog"])
    }

    @Test fun withoutSticksTheDpadMovesTheMainStick() {
        val noSticks = pocketS.lines().filterNot { "_axis" in it }.joinToString("\n")
        val pad = Dolphin.gcPad(noSticks)
        assertEquals("`Axis 15-`", pad["Main Stick/Left"])
        assertNull(pad["D-Pad/Left"])
        assertNull(pad["C-Stick/Up"])
    }

    /** Applied over what 0.9.12 wrote: mode 2 (background ubershaders) froze the picture; the owner's other lines stay. */
    @Test fun applyingAgainTakesTheFreezingShaderModeAway() {
        val before = "[Settings]\nInternalResolution = 2\nShaderCompilationMode = 2\nWaitForShadersBeforeStarting = True\nMSAA = 4\n"
        fun mode(t: Tier) = Ini.merge(before, Dolphin.recommended(t).getValue("GFX.ini")).lines().filter { it.startsWith("ShaderCompilationMode") }
        for (t in Tier.entries) assertEquals("$t", listOf("ShaderCompilationMode = " + if (t == Tier.LOW) "3" else "0"), mode(t))
        assertEquals(true, "MSAA = 4" in Ini.merge(before, Dolphin.recommended(Tier.HIGH).getValue("GFX.ini")).lines())
    }

    @Test fun armsxTouchControlsHidden() {
        val set = com.brumeh.pocketbolts.emulators.ArmsxTouch.hide("<map>\n    <int name=\"touch.visibilityMode\" value=\"11\" />\n</map>")
        assertEquals("<map>\n    <int name=\"touch.visibilityMode\" value=\"0\" />\n</map>", set)
        val added = com.brumeh.pocketbolts.emulators.ArmsxTouch.hide("<map>\n</map>")
        assertEquals("<map>\n    <int name=\"touch.visibilityMode\" value=\"0\" />\n</map>", added)
    }

    @Test fun iniKeysSetInPlaceAndAppended() {
        val ini = "[Core]\nGFXBackend = OGL\n[Settings]\nShowFPS = True\n"
        val out = Ini.merge(ini, mapOf("Core" to mapOf("GFXBackend" to "Vulkan"), "Settings" to mapOf("InternalResolution" to "2"), "New" to mapOf("A" to "1")))
        assertEquals("[Core]\nGFXBackend = Vulkan\n[Settings]\nShowFPS = True\nInternalResolution = 2\n[New]\nA = 1\n", out)
    }

    @Test fun analogTriggersUseTheAxisWhenThereIsOne() {
        val pad = Dolphin.gcPad(pocketS + "\ninput_l2_axis = \"+8\"\ninput_r2_axis = \"+9\"")
        assertEquals("`Button L2`", pad["Triggers/L"])
        assertEquals("`Axis 23+`", pad["Triggers/L-Analog"]) // BRAKE
        assertEquals("`Axis 22+`", pad["Triggers/R-Analog"]) // GAS
    }
}
