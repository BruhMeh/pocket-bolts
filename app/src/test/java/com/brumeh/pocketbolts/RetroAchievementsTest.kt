package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.RaApi
import com.brumeh.pocketbolts.achievements.RaConfig
import com.brumeh.pocketbolts.achievements.RaFile
import com.brumeh.pocketbolts.achievements.RaLogin
import com.brumeh.pocketbolts.achievements.RaRejected
import com.brumeh.pocketbolts.emulators.Ini
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroAchievementsTest {
    @Test fun loginReplyGivesTheCaseCorrectedUserAndToken() {
        val ok = RaApi.parse("""{"Success":true,"User":"Bolt","Token":"abcDEF1234567890","Score":1234,"SoftcoreScore":5}""").getOrThrow()
        assertEquals(RaLogin("Bolt", "abcDEF1234567890", 1234, 5), ok)
        val bad = RaApi.parse("""{"Success":false,"Error":"Invalid username/password.","Code":"invalid_credentials","Status":401}""")
        assertTrue(bad.exceptionOrNull() is RaRejected)
        assertEquals("Invalid username/password.", bad.exceptionOrNull()!!.message)
    }

    private val login = RaLogin("Bolt", "tok")

    @Test fun eachEmulatorGetsTokenNeverPassword() {
        assertEquals(mapOf("cheevos_enable" to "true", "cheevos_username" to "Bolt", "cheevos_token" to "tok", "cheevos_password" to "", "cheevos_hardcore_mode_enable" to "false"), RaConfig.retroArch(login, false))
        assertEquals("[Achievements]\nEnabled = True\nUsername = Bolt\nApiToken = tok\nHardcoreEnabled = False\n", Ini.merge("", RaConfig.dolphin(login, false)))
        assertEquals("[Achievements]\nAchievementsEnable = True\nAchievementsUserName = Bolt\nAchievementsChallengeMode = False\n", Ini.merge("", RaConfig.ppsspp(login, false)))
    }

    @Test fun signOutClearsTheAccount() {
        val off = RaConfig.retroArch(null, false)
        assertEquals("false", off["cheevos_enable"])
        assertEquals("", off["cheevos_token"])
        assertEquals("False", RaConfig.dolphin(null, false).getValue("Achievements")["Enabled"])
    }

    private fun dolphin(text: String?) = RaConfig.fileState(text?.let { Ini.section(it, "Achievements") }, "Enabled", "ApiToken")

    @Test fun fileSaysSignedInOnlyWithSwitchOnAndToken() {
        assertEquals(RaFile.SIGNED_IN, dolphin(Ini.merge("[General]\nX = 1\n", RaConfig.dolphin(login, false))))
        assertEquals(RaFile.MISSING, dolphin(null))
        assertEquals(RaFile.OFF, dolphin(Ini.merge("", RaConfig.dolphin(null, false))))
        // Token left behind but achievements switched off inside the emulator.
        assertEquals(RaFile.OFF, dolphin("[Achievements]\nEnabled = False\nApiToken = tok\n"))
        assertEquals(RaFile.OFF, dolphin("[Achievements]\nEnabled = True\nApiToken = \n"))
        // An empty file (or one without the section) is off, not missing.
        assertEquals(RaFile.OFF, dolphin(""))
        // A later section's keys do not count.
        assertEquals(RaFile.OFF, dolphin("[Achievements]\nEnabled = True\n[Other]\nApiToken = tok\n"))
    }

    @Test fun retroArchKeychainWinsOverCfg() {
        val cfg = RetroArchCfg.parse(RetroArchCfg.merge("", RaConfig.retroArch(login, false)))
        assertEquals(RaFile.SIGNED_IN, RaConfig.fileState(cfg, "cheevos_enable", "cheevos_token"))
        assertEquals(RaFile.OFF, RaConfig.fileState(cfg + RetroArchCfg.parse("cheevos_token = \"\"\n"), "cheevos_enable", "cheevos_token"))
    }
}
