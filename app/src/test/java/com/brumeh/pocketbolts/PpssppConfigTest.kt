package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Ppsspp
import org.junit.Assert.assertEquals
import org.junit.Test

class PpssppConfigTest {
    private val internal = "/storage/emulated/0/PPSSPP/PSP/SYSTEM/ppsspp.ini"
    // The DMG: a 1.20.4 memory stick left on the SD card, listed before the one 2.0 uses.
    private val oldSd = "/storage/3361-3662/saves/PSP/SYSTEM/ppsspp.ini"

    @Test fun memstickDirTxtNamesTheIni() {
        assertEquals(internal, Ppsspp.memstickIni("content://com.android.externalstorage.documents/tree/primary%3APPSSPP\n"))
        assertEquals(oldSd, Ppsspp.memstickIni("content://com.android.externalstorage.documents/tree/3361-3662%3Asaves"))
        assertEquals("/storage/emulated/0/PSP/SYSTEM/ppsspp.ini", Ppsspp.memstickIni("content://com.android.externalstorage.documents/tree/primary%3A"))
        assertEquals(internal, Ppsspp.memstickIni("/storage/emulated/0/PPSSPP/"))
        assertEquals(internal, Ppsspp.memstickIni("/sdcard/PPSSPP"))
        assertEquals(null, Ppsspp.memstickIni(""))
    }

    @Test fun statOutputGivesPathsAndTimes() {
        assertEquals(mapOf(oldSd to 1_765_400_000L, internal to 1_765_300_000L), Ppsspp.found("1765400000 $oldSd\n1765300000 $internal\n"))
    }

    @Test fun theGrantedMemoryStickWinsEvenWhenAnOlderOneWasWrittenLater() {
        // Bolts wrote the SD file last (newer mtime), but PPSSPP holds its grant on primary:PPSSPP.
        val found = mapOf(oldSd to 1_765_400_000L, internal to 1_765_300_000L)
        assertEquals(internal, Ppsspp.pick(found, setOf("primary:PPSSPP")))
        // Both granted: the most recently saved, internal storage on a tie.
        assertEquals(oldSd, Ppsspp.pick(found, setOf("primary:PPSSPP", "3361-3662:saves")))
        assertEquals(internal, Ppsspp.pick(mapOf(oldSd to 5L, internal to 5L), setOf("primary:", "3361-3662:")))
        assertEquals(null, Ppsspp.pick(emptyMap(), setOf("primary:PPSSPP")))
    }

    @Test fun anUngrantedStickIsNotPpssppsEvenWhenItIsTheOnlyOne() {
        // A fresh 2.0 before its first start, with a 1.20.4 stick left on the SD card: not set up.
        assertEquals(null, Ppsspp.pick(mapOf(oldSd to 1_765_400_000L), emptySet()))
        assertEquals(null, Ppsspp.pick(mapOf(oldSd to 1_765_400_000L, internal to 1L), emptySet()))
        // "Skip for now": the stick in PPSSPP's app storage needs no grant.
        assertEquals(Ppsspp.APP_INI, Ppsspp.pick(mapOf(Ppsspp.APP_INI to 1L), emptySet()))
        assertEquals(Ppsspp.APP_INI, Ppsspp.pick(mapOf(oldSd to 9L, Ppsspp.APP_INI to 1L), emptySet()))
    }
}
