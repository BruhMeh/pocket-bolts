package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.AwayCount
import com.brumeh.pocketbolts.automation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenWindowsTest {
    private val bolts = "com.brumeh.pocketbolts"
    private val armsx = "com.nanodata.armsx"
    private val picker = "com.android.documentsui"

    private fun choose(listed: List<String>, active: String? = null) = Screen.choose(listed, { active }, bolts) { it }

    @Test fun boltsOwnPageIsNeverRead() {
        assertEquals(listOf(armsx), choose(listOf(armsx, bolts)))
        // The emulator closed: Bolts is in front, alone and active. Nothing to read, not Bolts' rail.
        assertEquals(emptyList<String>(), choose(listOf(bolts), active = bolts))
        assertEquals(emptyList<String>(), choose(emptyList(), active = bolts))
        assertEquals(emptyList<String>(), choose(emptyList()))
        assertEquals(listOf(picker), choose(listOf(picker, bolts), active = bolts))
        // No window could be listed: the active one is still read when it is the emulator's.
        assertEquals(listOf(armsx), choose(emptyList(), active = armsx))
    }

    @Test fun boltsAloneInFrontMeansTheAppIsGone() {
        assertFalse(Screen.stillOn(listOf(bolts), armsx))
        assertFalse(Screen.stillOn(listOf(picker), armsx))
        assertTrue(Screen.stillOn(listOf(armsx, bolts), armsx))
        // A window that can't be read yet may be the app's; with nothing listed it is not taken for gone either.
        assertTrue(Screen.stillOn(listOf(null, bolts), armsx))
        assertTrue(Screen.stillOn(emptyList(), armsx))
        // A wait in the app ends after about 5 s with only Bolts in front.
        val away = AwayCount()
        assertTrue((1..20).map { away.look(Screen.stillOn(listOf(bolts), armsx)) }.last())
    }
}
