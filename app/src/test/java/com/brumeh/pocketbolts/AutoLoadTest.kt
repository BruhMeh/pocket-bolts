package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.AutoLoad
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLoadTest {
    @Test fun theProfileTurnsTheAutomaticStateOffLoadAndSave() {
        for (t in Tier.entries) {
            assertEquals("false", BaseProfile.forTier(t)[AutoLoad.KEY])
            assertEquals("false", BaseProfile.forTier(t)[AutoLoad.SAVE])
        }
    }

    @Test fun setupAsksOnlyThoseAnOlderSetupLeftWithTheLoadOn() {
        val on = mapOf(AutoLoad.KEY to "true")
        assertTrue(AutoLoad.notice(settingsDone = true, cfg = on, kept = false))
        // Not Bolts' setup, already off, kept on by choice, or a config Bolts can't read: no notice.
        assertFalse(AutoLoad.notice(settingsDone = false, cfg = on, kept = false))
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = mapOf(AutoLoad.KEY to "false"), kept = false))
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = emptyMap(), kept = false))
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = on, kept = true))
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = null, kept = false))
    }

    @Test fun theKeysAreNeverTurnedOffWithoutAsking() {
        val profile = BaseProfile.forTier(Tier.HIGH)
        val on = mapOf(AutoLoad.KEY to "true", AutoLoad.SAVE to "true")
        val off = mapOf(AutoLoad.KEY to "false", AutoLoad.SAVE to "false")
        // RetroArch loads it now, no answer yet (an older setup, or the person's own RetroArch): both keys stay, the rest goes through.
        assertEquals(profile - AutoLoad.KEYS, AutoLoad.respect(profile, kept = false, cfg = on))
        assertTrue(AutoLoad.notice(settingsDone = true, cfg = on, kept = false))
        // After Turn it off: both written false again by every apply.
        assertEquals("false", AutoLoad.respect(profile, kept = false, cfg = off)[AutoLoad.KEY])
        assertEquals("false", AutoLoad.respect(profile, kept = false, cfg = off)[AutoLoad.SAVE])
        // After Keep it on: neither key, whatever RetroArch has.
        assertEquals(profile - AutoLoad.KEYS, AutoLoad.respect(profile, kept = true, cfg = off))
        assertEquals(profile - AutoLoad.KEYS, AutoLoad.respect(profile, kept = true, cfg = on))
        // Fresh RetroArch, no key yet: Bolts' values.
        assertEquals("false", AutoLoad.respect(profile, kept = false, cfg = emptyMap())[AutoLoad.KEY])
        // The notice still looks at the load alone.
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = mapOf(AutoLoad.SAVE to "true"), kept = false))
    }

    @Test fun importsBothWays() {
        val older = mapOf(AutoLoad.KEY to "true", AutoLoad.SAVE to "true", "video_driver" to "vulkan")
        val newer = mapOf(AutoLoad.KEY to "false", AutoLoad.SAVE to "false", "video_driver" to "vulkan")
        // An older file where the load is off: written, and the notice shows.
        assertEquals(older, AutoLoad.respect(older, kept = false, cfg = mapOf(AutoLoad.KEY to "false")))
        // A newer file where the load is on: the keys stay as they are until the card is answered.
        assertEquals(mapOf("video_driver" to "vulkan"), AutoLoad.respect(newer, kept = false, cfg = mapOf(AutoLoad.KEY to "true")))
        // Kept on: neither way touches them.
        assertEquals(mapOf("video_driver" to "vulkan"), AutoLoad.respect(newer, kept = true, cfg = mapOf(AutoLoad.KEY to "false")))
    }
}
