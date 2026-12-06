package com.brumeh.retrosetup

import com.brumeh.retrosetup.emulators.Armsx1
import com.brumeh.retrosetup.emulators.Armsx2
import com.brumeh.retrosetup.emulators.Standalone
import com.brumeh.retrosetup.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

class StandaloneTest {
    @Test fun armsx1IsThePs1MainPick() {
        assertEquals(listOf(Standalone.ARMSX1, Standalone.DUCKSTATION), Standalone.forSystem("psx"))
        assertEquals(listOf("psx", "ps2", "gc", "wii", "dreamcast", "nds"), Standalone.systems)
        assertEquals(listOf(listOf("psx"), listOf("ps2"), listOf("gc", "wii"), listOf("dreamcast"), listOf("nds")), Standalone.groups)
    }

    @Test fun weakChipsGetTheLightDsEmulatorFirst() {
        assertEquals(listOf(Standalone.WATERMELONDS, Standalone.SEEDLESSDS), Standalone.forSystem("nds", Tier.HIGH))
        assertEquals(listOf(Standalone.SEEDLESSDS, Standalone.WATERMELONDS), Standalone.forSystem("nds", Tier.LOW))
    }

    @Test fun watermelonPrefsSetInPlaceAndAdded() {
        val xml = "<map>\n    <string name=\"soft_input_behaviour\">hide_system_buttons_when_controller_connected</string>\n</map>"
        val out = com.brumeh.retrosetup.emulators.WatermelonDs.apply(xml, com.brumeh.retrosetup.emulators.WatermelonDs.recommended(Tier.HIGH, dualScreen = true))
        assertEquals(
            "<map>\n    <string name=\"soft_input_behaviour\">always_invisible</string>\n" +
                "    <string name=\"video_renderer\">opengl</string>\n" +
                "    <string name=\"video_internal_resolution\">4</string>\n" +
                "    <string name=\"dual_screen_preset\">internal_top_external_bottom</string>\n</map>",
            out,
        )
    }

    @Test fun settingsChangeOnlyTheirLines() {
        val toml = """
            [video]
                vsync = true
                gpu_backend = "software"
                renderer = "software"
                internal_scale = 1
                pgxp = false
        """.trimIndent()
        val out = Armsx1.apply(toml, Armsx1.recommended(Tier.HIGH))
        assertEquals(
            """
            [video]
                vsync = true
                gpu_backend = "vulkan"
                renderer = "hardware"
                internal_scale = 4
                pgxp = true
            """.trimIndent(),
            out,
        )
    }

    private val armsx2Assets = listOf(
        "ARMSX2-3.0.2-a11-armv8.2-sdk30.apk", "ARMSX2-3.0.2-a13-armv8.2-sdk33.apk",
        "ARMSX2-3.0.2-a15-armv8.2-sdk35.apk", "ARMSX2-3.0.2-legacy-armv8.0-sdk26.apk", "ARMSX2-3.0.2-Linux-arm64.AppImage",
    )

    @Test fun armsx2BuildFollowsAndroidAndCpu() {
        assertEquals("ARMSX2-3.0.2-a13-armv8.2-sdk33.apk", Armsx2.pickAsset(armsx2Assets, sdk = 33, armv82 = true)) // Pocket S
        assertEquals("ARMSX2-3.0.2-a11-armv8.2-sdk30.apk", Armsx2.pickAsset(armsx2Assets, sdk = 31, armv82 = true)) // KPA, Block
        assertEquals("ARMSX2-3.0.2-a15-armv8.2-sdk35.apk", Armsx2.pickAsset(armsx2Assets, sdk = 36, armv82 = true))
        assertEquals("ARMSX2-3.0.2-legacy-armv8.0-sdk26.apk", Armsx2.pickAsset(armsx2Assets, sdk = 33, armv82 = false))
    }

    @Test fun armsx2SettingsGoInsideItsPrefsJson() {
        val xml = """
            <map>
                <boolean name="setupComplete" value="true" />
                <string name="config.global">{&quot;renderer&quot;:&quot;auto&quot;,&quot;upscaleFloat&quot;:1,&quot;osdShowFps&quot;:false}</string>
            </map>
        """.trimIndent()
        val out = Armsx2.applyToPrefs(xml, Armsx2.recommended(Tier.HIGH))
        assertEquals(
            """
            <map>
                <boolean name="setupComplete" value="true" />
                <string name="config.global">{&quot;renderer&quot;:&quot;vulkan&quot;,&quot;upscaleFloat&quot;:2,&quot;osdShowFps&quot;:false}</string>
            </map>
            """.trimIndent(),
            out,
        )
    }
}
