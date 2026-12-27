package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTileTest {
    @Test fun bReturnsToTheTileOnlyFromTheSectionItOpened() {
        assertEquals("step:FOLDERS", backTile(Screen.FOLDERS to "step:FOLDERS", Screen.FOLDERS))
        // BIOS opened from the "We picked" card: back to that button, not to the step's Open below.
        assertEquals("picked:BIOS", backTile(Screen.BIOS to "picked:BIOS", Screen.BIOS))
        // Opened from the rail or L1/R1 (no tile), or moved on to another section since: Setup's primary control.
        assertNull(backTile(null, Screen.FOLDERS))
        assertNull(backTile(Screen.FOLDERS to "step:FOLDERS", Screen.LOOKS))
    }
}
