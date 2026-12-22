package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Armsx1
import com.brumeh.pocketbolts.emulators.Armsx2
import com.brumeh.pocketbolts.emulators.Device
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import com.brumeh.pocketbolts.emulators.ArmsxFolders
import com.brumeh.pocketbolts.emulators.PickTags
import com.brumeh.pocketbolts.emulators.EmulatorsUi
import org.junit.Test

class StandaloneTest {
    @Test fun armsx1IsThePs1MainPick() {
        assertEquals(listOf(Standalone.ARMSX1, Standalone.DUCKSTATION), Standalone.forSystem("psx"))
        assertEquals(listOf("psx", "n64", "ps2", "gc", "wii", "nds", "n3ds", "wiiu", "switch", "psp", "ps3", "xbox", "xbox360"), Standalone.systems)
        assertEquals(listOf(listOf("psx"), listOf("n64"), listOf("ps2"), listOf("gc", "wii"), listOf("nds"), listOf("n3ds"), listOf("wiiu"), listOf("switch"), listOf("psp"), listOf("ps3"), listOf("xbox"), listOf("xbox360")), Standalone.groups)
    }

    @Test fun installedEmulatorIsKeptUnlessTheUserChose() {
        val duck = { e: Standalone -> e == Standalone.DUCKSTATION }
        assertEquals("DUCKSTATION", Standalone.defaultFor("psx", Tier.HIGH, duck))
        assertEquals(listOf(listOf("psx") to Standalone.DUCKSTATION), Standalone.kept(Tier.HIGH, { null }, duck))
        // A saved choice wins and nothing is "kept".
        assertEquals(emptyList<Pair<List<String>, Standalone>>(), Standalone.kept(Tier.HIGH, { s -> if (s == "psx") "ARMSX1" else null }, duck))
        // Main pick installed too: it stays the default.
        val both = { e: Standalone -> e == Standalone.DUCKSTATION || e == Standalone.ARMSX1 }
        assertEquals("ARMSX1", Standalone.defaultFor("psx", Tier.HIGH, both))
        assertEquals(emptyList<Pair<List<String>, Standalone>>(), Standalone.kept(Tier.HIGH, { null }, both))
        // Nothing installed: the main pick; no emulator for this chip: RetroArch.
        assertEquals("ARMSX1", Standalone.defaultFor("psx", Tier.HIGH) { false })
        assertEquals(com.brumeh.pocketbolts.emulators.RETROARCH, Standalone.defaultFor("switch", Tier.LOW) { false })
    }

    @Test fun newestPpssppApkOnTheDownloadPage() {
        val page = "<a href=\"https://www.ppsspp.org/files/1_9_4/ppsspp.apk\"> <a href=\"https://www.ppsspp.org/files/1_20_4/ppsspp.apk\"> <a href=\"https://www.ppsspp.org/files/1_20/ppsspp.apk\">"
        assertEquals("https://www.ppsspp.org/files/1_20_4/ppsspp.apk", com.brumeh.pocketbolts.emulators.Ppsspp.apkUrl(page))
    }

    @Test fun wiiUAndSwitchNotOfferedOnWeakChips() {
        assertEquals(emptyList<Standalone>(), Standalone.forSystem("switch", Tier.LOW))
        assertEquals(listOf(Standalone.EDEN), Standalone.forSystem("switch", Tier.MID))
        assertEquals(false, Standalone.groupsFor(Tier.LOW).any { "wiiu" in it || "switch" in it })
    }

    @Test fun everyOfferedEmulatorHasItsGroup() {
        for (tier in Tier.entries) for (e in Standalone.entries) {
            val group = Standalone.groupsFor(tier).getOrNull(Standalone.groupOf(e, tier))
            // Adreno-only emulators are not offered on the test JVM, which has no GPU.
            if (e.adrenoOnly && !Device.adreno()) assertEquals("$e at $tier", false, e in Standalone.forSystem(e.systems.first(), tier))
            else if (tier >= e.minTier) assertEquals("$e at $tier", true, e in Standalone.forSystem(group!!.first(), tier))
            else assertEquals("$e at $tier", null, group)
        }
    }

    @Test fun weakChipsGetTheLightDsEmulatorFirst() {
        assertEquals(listOf(Standalone.WATERMELONDS, Standalone.SEEDLESSDS), Standalone.forSystem("nds", Tier.HIGH))
        assertEquals(listOf(Standalone.SEEDLESSDS, Standalone.WATERMELONDS), Standalone.forSystem("nds", Tier.LOW))
    }

    @Test fun azaharVanillaApkAndDualScreenLayout() {
        val az = com.brumeh.pocketbolts.emulators.Azahar
        assertEquals(
            "azahar-android-vanilla-2127.1.apk",
            az.pickAsset(listOf("azahar-android-googleplay-2127.1.apk", "azahar-android-vanilla-2127.1.aab", "azahar-android-vanilla-2127.1.apk")),
        )
        // The [Storage] section repeats some layout keys: only [Layout] may change.
        val ini = "[Renderer]\nresolution_factor = \n[Layout]\nlayout_option = \nswap_screen = true\n[Storage]\nswap_screen = \n"
        assertEquals(
            "[Renderer]\nresolution_factor = 1\ngraphics_api = 2\nasync_shader_compilation = true\ndisable_right_eye_render = true\n" +
                "[Layout]\nlayout_option = 1\nswap_screen = false\nenable_secondary_display = true\nsecondary_display_layout = 2\n[Storage]\nswap_screen = \n",
            com.brumeh.pocketbolts.emulators.Ini.merge(ini, az.recommended(Tier.LOW, dualScreen = true)),
        )
        assertEquals(setOf("Renderer"), az.recommended(Tier.HIGH, dualScreen = false).keys)
        assertEquals(
            "<map>\n    <boolean name=\"EmulationMenuSettings_ShowOverlay\" value=\"false\" />\n" +
                "    <boolean name=\"EmulationMenuSettings_SwapScreens\" value=\"false\" />\n</map>",
            az.prefs("<map>\n    <boolean name=\"EmulationMenuSettings_ShowOverlay\" value=\"true\" />\n</map>"),
        )
    }

    @Test fun watermelonPrefsSetInPlaceAndAdded() {
        val xml = "<map>\n    <string name=\"soft_input_behaviour\">hide_system_buttons_when_controller_connected</string>\n</map>"
        val out = com.brumeh.pocketbolts.emulators.WatermelonDs.apply(xml, com.brumeh.pocketbolts.emulators.WatermelonDs.recommended(Tier.HIGH, dualScreen = true))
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

    @Test fun ps1PadBootsInAnalogMode() {
        val toml = """
            [video]
                renderer = "software"
            [input]
                analog_mode_default = false
                multitap = false
        """.trimIndent()
        val out = Armsx1.apply(toml, Armsx1.recommended(Tier.LOW) + Armsx1.BOOT_ANALOG)
        assertEquals(
            """
            [video]
                renderer = "software"
            [input]
                analog_mode_default = true
                multitap = false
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

    @Test fun armv82NeedsFp16AndDotProd() {
        fun check(features: String) = Device.armv82("processor\t: 0\nBogoMIPS\t: 26.00\nFeatures\t: $features\nCPU implementer\t: 0x41\n")
        // The kernel's lists from real chips. Helio G90T (MT6785) and Snapdragon 865 are the same; 8 Gen 2.
        assertTrue(check("fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp"))
        assertTrue(check("fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm jscvt fcma lrcpc dcpop sha3 sm3 sm4 asimddp sha512 asimdfhm dit uscat ilrcpc flagm ssbs sb paca pacg dcpodp flagm2 frint i8mm bf16 bti"))
        // FP16 without DotProd: Tegra Xavier, Snapdragon 845.
        assertFalse(check("fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm dcpop"))
        assertFalse(check("fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp"))
        assertFalse("unreadable", Device.armv82(""))
    }

    @Test fun armsx3BuildGoesByTheAndroidLabelNotTheSdkNumber() {
        // 1.9.2 on: a11 and legacy are both sdk29. Up to 1.8.2 both were sdk30.
        for ((v, low) in listOf("1.9.3" to 29, "1.8.2" to 30)) {
            val a11 = "ARMSX3-$v-a11-armv8.2-sdk$low.apk"
            val a13 = "ARMSX3-$v-a13-armv8.2-sdk33.apk"
            val a15 = "ARMSX3-$v-a15-armv8.2-sdk35.apk"
            val legacy = "ARMSX3-$v-legacy-armv8.1-sdk$low.apk"
            // Legacy first: the release's order must not matter.
            val names = listOf(legacy, a11, a13, a15)
            for (sdk in 30..32) assertEquals(a11, Armsx2.pickAsset(names, sdk, armv82 = true))
            for (sdk in 33..34) assertEquals(a13, Armsx2.pickAsset(names, sdk, armv82 = true))
            for (sdk in 35..37) assertEquals(a15, Armsx2.pickAsset(names, sdk, armv82 = true))
            for (sdk in 30..37) assertEquals(legacy, Armsx2.pickAsset(names, sdk, armv82 = false))
        }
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

    @Test fun watermelonMirrorHoldsOnlyOurSettings() {
        val json = com.brumeh.pocketbolts.emulators.WatermelonDs.mirror(mapOf("video_renderer" to "opengl", "video_internal_resolution" to "4"))
        assertEquals("{\"version\":1,\"settings\":{\"video_renderer\":\"opengl\",\"video_internal_resolution\":\"4\"}}", json)
    }

    @Test fun armsxFoldersMatchTheExactFolder() {
        val xml = """<map>
    <string name="romsDirs">[&quot;content://com.android.externalstorage.documents/tree/5E6F-7A8B%3AROMs%2Fpsx&quot;,&quot;/storage/emulated/0/Games/ps2&quot;]</string>
</map>"""
        assertTrue(ArmsxFolders.listed(xml, "/storage/5E6F-7A8B/ROMs/psx"))
        assertTrue(ArmsxFolders.listed(xml, "/storage/5E6F-7A8B/ROMs/psx/"))
        assertTrue(ArmsxFolders.listed(xml, "/storage/emulated/0/Games/ps2"))
        // A sibling, a parent or another volume is not the folder ES-DE hands over.
        assertFalse(ArmsxFolders.listed(xml, "/storage/5E6F-7A8B/ROMs/psx2"))
        assertFalse(ArmsxFolders.listed(xml, "/storage/5E6F-7A8B/ROMs"))
        assertFalse(ArmsxFolders.listed(xml, "/storage/emulated/0/ROMs/psx"))
        assertFalse(ArmsxFolders.listed("<map />", "/storage/5E6F-7A8B/ROMs/psx"))
        assertTrue(ArmsxFolders.listed(xml.replace("5E6F-7A8B%3AROMs%2Fpsx", "primary%3AROMs%2Fpsx"), "/storage/emulated/0/ROMs/psx"))
    }

    @Test fun treeIdsFollowTheVolume() {
        assertEquals("primary:ROMs/psx", ArmsxFolders.treeId("/storage/emulated/0/ROMs/psx"))
        assertEquals("5E6F-7A8B:ROMs/psx", ArmsxFolders.treeId("/storage/5E6F-7A8B/ROMs/psx"))
        assertEquals(null, ArmsxFolders.treeId("/data/ROMs"))
    }

    @Test fun cardTagsFollowTheChoiceNotTheOrder() {
        // Our pick chosen: one card is both.
        assertEquals(true to true, PickTags.of("ARMSX1", "ARMSX1", "ARMSX1"))
        // The user chose the other emulator: it is in use, ours keeps only its tag.
        assertEquals(true to false, PickTags.of("DUCKSTATION", "DUCKSTATION", "ARMSX1"))
        assertEquals(false to true, PickTags.of("ARMSX1", "DUCKSTATION", "ARMSX1"))
        // RetroArch chosen: no card is in use.
        assertEquals(false to true, PickTags.of("ARMSX1", "RETROARCH", "ARMSX1"))
        assertEquals(false to false, PickTags.of("DUCKSTATION", "RETROARCH", "ARMSX1"))
    }

    @Test fun aNewChoiceClearsTheLastResultLine() {
        val before = EmulatorsUi(
            preferred = mapOf("nds" to "WATERMELONDS"),
            error = Failure(R.string.emu_guided_stopped, arg = "x"),
            done = "WatermelonDS was already set up.", doneFor = Standalone.WATERMELONDS,
        )
        val after = before.cleared()
        assertEquals(null, after.error)
        assertEquals(null, after.done)
        assertEquals(null, after.doneFor)
        // Only the result lines go: what is installed and picked stays.
        assertEquals(before.preferred, after.preferred)
    }

    @Test fun azaharPerTierAndOrientation() {
        fun renderer(t: com.brumeh.pocketbolts.retroarch.Tier) = com.brumeh.pocketbolts.emulators.Azahar.recommended(t, dualScreen = false).getValue("Renderer")
        // Medium chips: OpenGL at native resolution (Vulkan crashed at game start on the MICRO 2).
        assertEquals("1", renderer(com.brumeh.pocketbolts.retroarch.Tier.MID)["graphics_api"])
        assertEquals("1", renderer(com.brumeh.pocketbolts.retroarch.Tier.MID)["resolution_factor"])
        assertEquals("2", renderer(com.brumeh.pocketbolts.retroarch.Tier.HIGH)["graphics_api"])
        assertEquals("4", renderer(com.brumeh.pocketbolts.retroarch.Tier.MAX)["resolution_factor"])
        assertEquals("2", renderer(com.brumeh.pocketbolts.retroarch.Tier.LOW)["graphics_api"])
        assertEquals("1", renderer(com.brumeh.pocketbolts.retroarch.Tier.LOW)["resolution_factor"])
        // Held in landscape: Azahar keeps the system's landscape; upright bodies keep its default.
        val a = com.brumeh.pocketbolts.emulators.Azahar
        assertEquals("0", a.orientation(android.view.Surface.ROTATION_90, landscapeNow = true))
        assertEquals("0", a.orientation(android.view.Surface.ROTATION_0, landscapeNow = true))
        assertEquals("8", a.orientation(android.view.Surface.ROTATION_270, landscapeNow = true))
        assertEquals(null, a.orientation(android.view.Surface.ROTATION_0, landscapeNow = false))
        assertEquals(mapOf("screen_orientation" to "8"), a.recommended(com.brumeh.pocketbolts.retroarch.Tier.MID, false, "8")["Layout"])
        assertEquals(null, a.recommended(com.brumeh.pocketbolts.retroarch.Tier.MID, false, null)["Layout"])
        // The dual-screen layout keeps its keys beside the orientation.
        assertEquals("2", a.recommended(com.brumeh.pocketbolts.retroarch.Tier.HIGH, true, "0").getValue("Layout")["secondary_display_layout"])
    }
}
