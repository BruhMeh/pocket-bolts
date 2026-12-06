package com.brumeh.retrosetup

import com.brumeh.retrosetup.achievements.RaApi
import com.brumeh.retrosetup.achievements.RaConfig
import com.brumeh.retrosetup.achievements.RaLogin
import com.brumeh.retrosetup.achievements.RaRejected
import com.brumeh.retrosetup.emulators.Ini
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
        assertEquals("[achievements]\nEnabled = yes\nUserName = Bolt\nToken = tok\nHardcoreMode = yes\n", Ini.merge("", RaConfig.flycast(login, true)))
        assertEquals("[Achievements]\nAchievementsEnable = True\nAchievementsUserName = Bolt\nAchievementsChallengeMode = False\n", Ini.merge("", RaConfig.ppsspp(login, false)))
    }

    @Test fun signOutClearsTheAccount() {
        val off = RaConfig.retroArch(null, false)
        assertEquals("false", off["cheevos_enable"])
        assertEquals("", off["cheevos_token"])
        assertEquals("False", RaConfig.dolphin(null, false).getValue("Achievements")["Enabled"])
    }
}
