package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Ppsspp
import org.junit.Assert.assertEquals
import org.junit.Test

class PpssppStaleStickTest {
    private val ours = "/storage/emulated/0/PPSSPP"
    private val here = setOf("/storage/emulated/0", "/storage/1A2B-3C4D", "/storage/emulated/0/PPSSPP")
    private fun gone(memstickDir: String, dirs: Set<String> = here) = kotlinx.coroutines.runBlocking { Ppsspp.staleStick(memstickDir, ours) { it in dirs } }

    @Test fun aDeletedStickOnAMountedVolumeIsGone() {
        assertEquals("/storage/emulated/0/QA252/stick", gone("/storage/emulated/0/QA252/stick"))
        assertEquals("/storage/emulated/0/QA252/stick", gone("/sdcard/QA252/stick\n"))
        assertEquals("/storage/1A2B-3C4D/Saves/PPSSPP", gone("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ASaves%2FPPSSPP"))
    }

    @Test fun boltsOwnStickGoesEvenWhenItIsThere() {
        // Made again, empty, before the guide (or there without its ini): PPSSPP would take it and skip its welcome screen.
        assertEquals(ours, gone("/storage/emulated/0/PPSSPP"))
        assertEquals(ours, gone("/sdcard/PPSSPP/"))
        assertEquals(ours, gone("content://com.android.externalstorage.documents/tree/primary%3APPSSPP"))
    }

    @Test fun anythingElseIsLeftAlone() {
        // The person's own folder is there (without an ini too): moving them to ours could hide their saves.
        assertEquals(null, gone("/storage/emulated/0/Games/PSP", here + "/storage/emulated/0/Games/PSP"))
        assertEquals(null, gone("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3APSP", here + "/storage/1A2B-3C4D/PSP"))
        // On a card that is not mounted now: it may come back.
        assertEquals(null, gone("content://com.android.externalstorage.documents/tree/5E6F-7A8B%3APPSSPP"))
        // Outside shared storage, or unreadable.
        assertEquals(null, gone("/data/user/0/org.ppsspp.ppsspp/files"))
        assertEquals(null, gone("garbage"))
    }
}
