package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Azahar
import com.brumeh.pocketbolts.emulators.AzaharRf
import com.brumeh.pocketbolts.emulators.Device
import com.brumeh.pocketbolts.emulators.Joey64
import com.brumeh.pocketbolts.emulators.Latest
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.emulators.Updates
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.shell.Github
import com.brumeh.pocketbolts.systems.PickStore
import com.brumeh.pocketbolts.systems.Picks
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AzaharRfTest {
    private val adreno = Device.adreno

    @After fun restore() { Device.adreno = adreno }

    private val store = object : PickStore { override fun get(key: String): String? = null; override fun set(key: String, value: String?) {} }

    @Test fun offeredOnAdrenoOnlyAndNeverOurPick() {
        Device.adreno = { false }
        assertEquals(listOf(Standalone.AZAHAR), Standalone.forSystem("n3ds"))
        Device.adreno = { true }
        assertEquals(listOf(Standalone.AZAHAR, Standalone.AZAHAR_RF), Standalone.forSystem("n3ds"))
        for (tier in Tier.entries) {
            assertEquals(Standalone.AZAHAR, Standalone.mainFor("n3ds", tier))
            assertEquals(Standalone.AZAHAR.name, Picks(tier, store).ourEmulator("n3ds"))
        }
    }

    @Test fun takesTheNewestStableApkNeverAnRcOrADriverRelease() {
        fun r(tag: String, pre: Boolean, vararg assets: String) = Github.Release(tag, assets.map { Github.Asset(it, "u/$it") }, pre)
        val releases = listOf(
            r("9fa3232b1-rc", true, "azahar-rf-9fa3232b1-rc.apk"),
            r("turnip-v52", false, "Turnip_Azahar_v52.zip"),
            r("333d9c782", false, "azahar-rf-333d9c782.apk"),
            r("32ffb2762", false, "azahar-rf-32ffb2762.apk"),
        )
        assertEquals("333d9c782", Github.firstStable(releases, AzaharRf::pickAsset)?.tag_name)
        // Over the API limit the release comes from github.com's pages, unmarked: the name still rules out an rc.
        assertNull(Github.firstStable(listOf(r("9fa3232b1-rc", false, "azahar-rf-9fa3232b1-rc.apk")), AzaharRf::pickAsset))
    }

    @Test fun hashTagsUpdateOnlyToAnotherTagPublishedLater() {
        val installedAt = 1_000L
        assertFalse(Updates.newer("333d9c782-vanilla", Latest("333d9c782", 2_000L), installedAt))
        assertTrue(Updates.newer("333d9c782-vanilla", Latest("a41c0e9d7", 2_000L), installedAt))
        assertFalse(Updates.newer("333d9c782-vanilla", Latest("a41c0e9d7", 500L), installedAt))
        assertEquals(Latest("333d9c782", 1_765_793_150_000L), Updates.of("333d9c782", "2025-12-15T10:05:50Z"))
    }

    @Test fun rfTakesVulkanAtNativeResolutionOnMediumChips() {
        fun renderer(rf: Boolean, t: Tier) = Azahar.recommended(t, dualScreen = false, vulkanOnMid = rf).getValue("Renderer")
        assertEquals("2", renderer(true, Tier.MID)["graphics_api"])
        assertEquals("1", renderer(true, Tier.MID)["resolution_factor"])
        // Official Azahar keeps OpenGL there; every other tier is the same for both.
        assertEquals("1", renderer(false, Tier.MID)["graphics_api"])
        for (t in Tier.entries - Tier.MID) assertEquals(renderer(false, t), renderer(true, t))
    }

    @Test fun officialAzaharNeverTakesRfsFolder() {
        val found = listOf("${AzaharRf.DATA}/config/config.ini", "/storage/emulated/0/Azahar/config/config.ini", "")
        assertEquals("/storage/emulated/0/Azahar/config/config.ini", Azahar.official(found))
        assertNull(Azahar.official(found.take(1)))
    }

    @Test fun esdeGetsRfInN3dsBesideJoey64() {
        val systems = AzaharRf.ESDE.systems(Joey64.esdeSystems(null))!!
        assertTrue("<name>n64</name>" in systems && "<name>n3ds</name>" in systems)
        assertTrue("%EMULATOR_AZAHAR-RF%" in systems && AzaharRf.ESDE_LABEL in systems)
        assertNull(AzaharRf.ESDE.systems(systems))
        // The user's own n3ds system keeps its commands and gets RF after them.
        val own = "<systemList>\n<system>\n<name>n3ds</name>\n<command label=\"Mine\">x</command>\n</system>\n</systemList>"
        val merged = AzaharRf.ESDE.systems(own)!!
        assertTrue(merged.indexOf("Mine") < merged.indexOf(AzaharRf.ESDE_LABEL) && merged.split("<system>").size == 2)
        val rules = AzaharRf.ESDE.rules(Joey64.esdeRules(null))!!
        assertTrue("name=\"JOEY64\"" in rules && "<entry>${AzaharRf.PKG}/org.citra.citra_emu.activities.EmulationActivity</entry>" in rules)
        assertNull(AzaharRf.ESDE.rules(rules))
    }
}
