package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.ArmsxGuide
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ArmsxDrawerTest {
    /** A drawer that opens on press number [opensOn] (0: never); presses before it are taken by the driver offer. */
    private class Drawer(val opensOn: Int, var open: Boolean = false) {
        var presses = 0
        fun entry() = "Settings".takeIf { open }
        fun press() { presses++; if (presses == opensOn) open = true }
    }

    private fun Drawer.entryAfterOpening() = runBlocking { ArmsxGuide.drawerEntry(::entry, { press() }, { entry() }) }

    @Test fun anOpenDrawerIsNotPressedAgain() {
        val d = Drawer(opensOn = 0, open = true)
        assertEquals("Settings", d.entryAfterOpening())
        assertEquals(0, d.presses)
    }

    @Test fun pressesTheOfferTookAreMadeAgain() {
        val d = Drawer(opensOn = 3)
        assertEquals("Settings", d.entryAfterOpening())
        assertEquals(3, d.presses)
    }

    @Test fun aDrawerThatNeverOpensStopsAfterThreePresses() {
        val d = Drawer(opensOn = 0)
        assertEquals(null, d.entryAfterOpening())
        assertEquals(3, d.presses)
    }
}
