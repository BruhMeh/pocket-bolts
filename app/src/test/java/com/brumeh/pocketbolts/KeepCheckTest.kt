package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.KeepCheck
import com.brumeh.pocketbolts.retroarch.KeepCheck.Changed
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.retroarch.WrittenRecord
import com.brumeh.pocketbolts.retroarch.WrittenRecord.Companion.CFG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepCheckTest {
    private val gambatte = "Gambatte/Gambatte.cfg"
    private val swan = "SwanStation/SwanStation.opt"
    private val named = setOf("savestate_auto_save", "rewind_enable", "swanstation_GPU_PGXPEnable", "menu_driver", "video_driver", "audio_latency", "video_refresh_rate", "input_overlay_enable")

    // QA's step 1: Bolts wrote these, then the person changed C1, C2, C3a and C6 in the files (C3b, C4, C5: keys Bolts doesn't write).
    private val record = WrittenRecord(
        installTime = 7,
        files = mapOf(
            CFG to mapOf("savestate_auto_save" to "true", "menu_driver" to "ozone", "video_driver" to "vulkan"),
            gambatte to mapOf("rewind_enable" to "true"),
            swan to mapOf("swanstation_GPU_PGXPEnable" to "true"),
        ),
    )
    private val files = mapOf(
        CFG to mapOf("savestate_auto_save" to "false", "menu_driver" to "xmb", "video_driver" to "vulkan", "input_toggle_fast_forward_btn" to "104", "input_player1_analog_dpad_mode" to "0"),
        gambatte to mapOf("rewind_enable" to "false"),
        swan to mapOf("swanstation_GPU_PGXPEnable" to "false"),
        "mGBA/mGBA.opt" to mapOf("mgba_skip_bios" to "ON"),
    )
    private val writes = mapOf(
        CFG to mapOf("savestate_auto_save" to "true", "menu_driver" to "ozone", "video_driver" to "vulkan"),
        gambatte to mapOf("rewind_enable" to "true"),
        swan to mapOf("swanstation_GPU_PGXPEnable" to "true"),
    )

    @Test fun qaTableListsWhatThePersonChangedAndNothingElse() {
        val listed = KeepCheck.changes(writes, files::get, record, null, named)
        assertEquals(listOf(
            Changed(CFG, "savestate_auto_save", "false", "true"),
            Changed(CFG, "menu_driver", "xmb", "ozone"),
            Changed(gambatte, "rewind_enable", "false", "true"),
            Changed(swan, "swanstation_GPU_PGXPEnable", "false", "true"),
        ), listed)
    }

    @Test fun aDefaultSetBackAfterBoltsValueIsListedWithARecord() {
        // Bolts wrote the overlay off; it is on again, RetroArch's own default: someone set it back.
        val r = WrittenRecord(7, mapOf(CFG to mapOf("input_overlay_enable" to "false")))
        assertEquals(1, KeepCheck.changes(mapOf(CFG to mapOf("input_overlay_enable" to "false")), mapOf(CFG to mapOf("input_overlay_enable" to "true"))::get, r, null, named).size)
    }

    @Test fun withNoLastADefaultIsNeverListedButAnotherValueIs() {
        val first = mapOf(CFG to mapOf("video_driver" to "vulkan", "audio_latency" to "128"))
        // A RetroArch someone used: OpenGL and 128 ms are its defaults; 32 ms is somebody's.
        assertEquals(emptyList<Changed>(), KeepCheck.changes(first, mapOf(CFG to mapOf("video_driver" to "gl", "audio_latency" to "128"))::get, null, null, named))
        assertEquals(listOf(Changed(CFG, "audio_latency", "32", "128")), KeepCheck.changes(first, mapOf(CFG to mapOf("video_driver" to "gl", "audio_latency" to "32"))::get, null, null, named))
    }

    @Test fun anUpdatesNewPickIsWrittenQuietly() {
        // now = last: Bolts replaces its own value.
        val r = WrittenRecord(7, mapOf(CFG to mapOf("audio_latency" to "96")))
        assertEquals(emptyList<Changed>(), KeepCheck.changes(mapOf(CFG to mapOf("audio_latency" to "64")), mapOf(CFG to mapOf("audio_latency" to "96"))::get, r, null, named))
    }

    @Test fun theRefreshRateIsListedOnlyWithARealRecord() {
        val w = mapOf(CFG to mapOf("video_refresh_rate" to "60.66"))
        val now = mapOf(CFG to mapOf("video_refresh_rate" to "60.000000"))::get
        assertEquals(emptyList<Changed>(), KeepCheck.changes(w, now, null, null, named))
        assertEquals(emptyList<Changed>(), KeepCheck.changes(w, now, null, mapOf(CFG to mapOf("video_refresh_rate" to "60.5")), named))
        assertEquals(1, KeepCheck.changes(w, now, WrittenRecord(7, mapOf(CFG to mapOf("video_refresh_rate" to "60.66"))), null, named).size)
    }

    @Test fun aKeyMissingFromACoreFileIsRetroArchCfgsValue() {
        val cfgOnly = mapOf(CFG to mapOf("rewind_enable" to "true"), gambatte to emptyMap<String, String>())
        assertEquals(emptyList<Changed>(), KeepCheck.changes(mapOf(gambatte to mapOf("rewind_enable" to "true")), cfgOnly::get, WrittenRecord(7, mapOf(gambatte to mapOf("rewind_enable" to "false"))), null, named))
        assertEquals(listOf(Changed(gambatte, "rewind_enable", "true", "false")), KeepCheck.changes(mapOf(gambatte to mapOf("rewind_enable" to "false")), cfgOnly::get, WrittenRecord(7, mapOf(gambatte to mapOf("rewind_enable" to "false"))), null, named))
        // No core file at all: no per-core choice to lose.
        assertEquals(emptyList<Changed>(), KeepCheck.changes(mapOf(gambatte to mapOf("rewind_enable" to "false")), mapOf(CFG to mapOf("rewind_enable" to "true"))::get, WrittenRecord(7, mapOf(gambatte to mapOf("rewind_enable" to "false"))), null, named))
        // A core option missing from its file is the core's own default: nothing anyone chose.
        assertEquals(emptyList<Changed>(), KeepCheck.changes(mapOf(swan to mapOf("swanstation_GPU_PGXPEnable" to "true")), mapOf(swan to emptyMap<String, String>())::get, null, null, named))
    }

    @Test fun keptAndUnnamedKeysAreNeverListed() {
        val r = record.copy(kept = mapOf(CFG to setOf("menu_driver")))
        val listed = KeepCheck.changes(writes + (CFG to writes.getValue(CFG) + ("input_toggle_fast_forward_btn" to "105")), files::get, r, null, named)
        assertFalse(listed.any { it.key == "menu_driver" || it.key == "input_toggle_fast_forward_btn" })
    }

    @Test fun anOlderSetupIsComparedWithWhatItsLastSetupWrote() {
        val signature = "MID|gb:RETROARCH,true,gambatte|psx:RETROARCH,true,swanstation"
        val profile = BaseProfile.forTier(Tier.MID)
        val cfg = profile + ("savestate_auto_save" to "true")
        val rebuilt = KeepCheck.rebuilt(signature, mapOf("menu_driver" to "ozone"), cfg)!!
        assertEquals(profile.getValue("audio_latency"), rebuilt.getValue(CFG)["audio_latency"])
        assertTrue("the picked core's tuning file is in it", rebuilt.keys.any { it.startsWith("Gambatte/") })
        // C1 on an older setup: the profile wrote the automatic save off, the file says on.
        val listed = KeepCheck.changes(mapOf(CFG to mapOf("savestate_auto_save" to "false")), mapOf(CFG to cfg)::get, null, rebuilt, named)
        assertEquals(listOf(Changed(CFG, "savestate_auto_save", "true", "false")), listed)
    }

    /** Core options go into the file of every core Bolts knows, a system that is off too: the last setup wrote them there. */
    @Test fun anOlderSetupWroteTheOptionsOfSystemsThatAreOff() {
        val cfg = BaseProfile.forTier(Tier.MID)
        val rebuilt = KeepCheck.rebuilt("MID|gb:RETROARCH,true,gambatte|psx:RETROARCH,false,swanstation", emptyMap(), cfg)!!
        assertEquals(mapOf("swanstation_GPU_PGXPEnable" to "true"), rebuilt[swan])
    }

    @Test fun aPowerChangeOnAnOlderSetupListsNoCore() {
        val signature = "MID|" + com.brumeh.pocketbolts.retroarch.Catalog.systems.joinToString("|") { "${it.id}:RETROARCH,true,${it.coreFor(Tier.MID).lib}" }
        val cores = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { it.cores(Tier.MID) + it.cores(Tier.HIGH) }.distinctBy { it.lib }
        val before = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, Tier.MID).mapValues { RetroArchCfg.parse(it.value) }
        val after = com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, Tier.HIGH).mapValues { RetroArchCfg.parse(it.value) }
        val cfg = BaseProfile.forTier(Tier.MID)
        val rebuilt = KeepCheck.rebuilt(signature, emptyMap(), cfg)
        val named = after.values.flatMap { it.keys }.toSet()
        assertEquals(emptyList<Changed>(), KeepCheck.changes(after.filterKeys { it in before }, (before + (CFG to cfg))::get, null, rebuilt, named))
    }

    @Test fun aRebuiltLastWithNoneOfItsValuesLeftIsNotUsed() {
        val signature = "MID|gb:RETROARCH,true,gambatte"
        // A fresh retroarch.cfg: only RetroArch's defaults, some equal to Bolts' by chance.
        assertNull(KeepCheck.rebuilt(signature, emptyMap(), mapOf("video_driver" to "gl", "audio_latency" to "128", "rewind_enable" to "false")))
        assertNull(KeepCheck.rebuilt("garbage", emptyMap(), BaseProfile.forTier(Tier.MID)))
    }

    /** Looks writes into SwanStation's options too: only the setup's own options say a whole setup was recorded. */
    @Test fun onlyTheSetupsOwnOptionsMarkARecordedSetup() {
        val swan = "SwanStation/SwanStation.opt"
        fun has(files: Map<String, Map<String, String>> = emptyMap(), kept: Map<String, Set<String>> = emptyMap()) = KeepCheck.hasSetup(WrittenRecord(1, files, kept))
        assertEquals(false, KeepCheck.hasSetup(null))
        assertEquals(false, has(mapOf(CFG to mapOf("cheevos_enable" to "true"), swan to mapOf("swanstation_Display_CropMode" to "Borders"))))
        assertEquals(true, has(mapOf(swan to mapOf("swanstation_GPU_PGXPEnable" to "true"))))
        assertEquals(true, has(kept = mapOf(swan to setOf("swanstation_GPU_PGXPEnable"))))
    }
}
