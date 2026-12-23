package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTileTest {
    @Test fun bReturnsToTheTileOnlyFromTheSectionItOpened() {
        assertEquals(Screen.FOLDERS, backTile(Screen.FOLDERS, Screen.FOLDERS))
        // Opened from the rail or L1/R1 (no tile), or moved on to another section since: Setup's primary control.
        assertNull(backTile(null, Screen.FOLDERS))
        assertNull(backTile(Screen.FOLDERS, Screen.LOOKS))
    }
}
