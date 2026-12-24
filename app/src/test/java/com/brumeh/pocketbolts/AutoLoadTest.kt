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

    @Test fun keptOnTheKeyIsLeftAloneByEveryLaterWrite() {
        val profile = BaseProfile.forTier(Tier.HIGH)
        // Not kept: Set up everything and the Settings step write it off again; an older settings file writes it on.
        assertEquals("false", AutoLoad.respect(profile, kept = false)[AutoLoad.KEY])
        assertEquals("true", AutoLoad.respect(mapOf(AutoLoad.KEY to "true"), kept = false)[AutoLoad.KEY])
        // Kept: neither touches either key; the rest goes through.
        assertFalse(AutoLoad.KEY in AutoLoad.respect(profile, kept = true) || AutoLoad.SAVE in AutoLoad.respect(profile, kept = true))
        assertEquals(mapOf("video_driver" to "vulkan"), AutoLoad.respect(mapOf(AutoLoad.KEY to "true", AutoLoad.SAVE to "true", "video_driver" to "vulkan"), kept = true))
        assertEquals(profile - AutoLoad.KEYS, AutoLoad.respect(profile, kept = true))
        // The notice still looks at the load alone.
        assertFalse(AutoLoad.notice(settingsDone = true, cfg = mapOf(AutoLoad.SAVE to "true"), kept = false))
    }
}
