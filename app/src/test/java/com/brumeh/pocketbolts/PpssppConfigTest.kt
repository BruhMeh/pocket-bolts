package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Ppsspp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PpssppConfigTest {
    private val internal = "/storage/emulated/0/PPSSPP/PSP/SYSTEM/ppsspp.ini"
    // The DMG: a 1.20.4 memory stick left on the SD card, listed before the one 2.0 uses.
    private val oldSd = "/storage/1A2B-3C4D/saves/PSP/SYSTEM/ppsspp.ini"

    @Test fun memstickDirTxtNamesTheIni() {
        assertEquals(internal, Ppsspp.memstickIni("content://com.android.externalstorage.documents/tree/primary%3APPSSPP\n"))
        assertEquals(oldSd, Ppsspp.memstickIni("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3Asaves"))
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
        assertEquals(oldSd, Ppsspp.pick(found, setOf("primary:PPSSPP", "1A2B-3C4D:saves")))
        assertEquals(internal, Ppsspp.pick(mapOf(oldSd to 5L, internal to 5L), setOf("primary:", "1A2B-3C4D:")))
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

    @Test fun aMemoryStickTwoLevelsDownIsFoundThroughItsGrant() {
        val granted = setOf("1A2B-3C4D:Saves/PPSSPP", "primary:", "5E6F-7A8B:My Games/PSP's stick")
        val deep = "/storage/1A2B-3C4D/Saves/PPSSPP/PSP/SYSTEM/ppsspp.ini"
        assertEquals(deep, Ppsspp.iniIn("1A2B-3C4D:Saves/PPSSPP"))
        assertEquals("/storage/emulated/0/PSP/SYSTEM/ppsspp.ini", Ppsspp.iniIn("primary:"))
        // Each granted folder's ini is stat'ed too, quoted (a space and an apostrophe stay whole).
        val find = Ppsspp.findConfig(granted)
        assertTrue(find.startsWith("stat -c '%Y %n' ") && find.endsWith(" 2>/dev/null"))
        assertTrue(com.brumeh.pocketbolts.shell.sq(deep) in find)
        assertTrue(com.brumeh.pocketbolts.shell.sq("/storage/5E6F-7A8B/My Games/PSP's stick/PSP/SYSTEM/ppsspp.ini") in find)
        // Then picked as today: it is inside a granted folder.
        assertEquals(deep, Ppsspp.pick(Ppsspp.found("1765400000 $deep\n"), granted))
        // A granted games folder with no ini changes nothing.
        assertEquals(null, Ppsspp.pick(Ppsspp.found(""), setOf("1A2B-3C4D:ROMs")))
    }
}
