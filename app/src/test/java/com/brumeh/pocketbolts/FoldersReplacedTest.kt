package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Folders
import org.junit.Assert.assertEquals
import org.junit.Test

class FoldersReplacedTest {
    private val new = Folders.under("/storage/1A2B-3C4D")
    private fun cfg(roms: String, bios: String, saves: String, states: String) =
        mapOf("rgui_browser_directory" to roms, "system_directory" to bios, "savefile_directory" to saves, "savestate_directory" to states)

    @Test fun retroArchsFirstRunIsReplacedWithoutAsking() {
        // A first run as QA's backups show it.
        val first = cfg("default", "/storage/emulated/0/RetroArch/system", "/storage/emulated/0/RetroArch/saves", "/storage/emulated/0/RetroArch/states")
        assertEquals(emptyList<Any>(), new.replaced(first, null))
        // Empty, unset, private data and the browser at a storage root are RetroArch's own too.
        val own = cfg("/storage/emulated/0", "", "/data/user/0/com.retroarch/saves", "/storage/emulated/0/Android/data/com.retroarch.aarch64/files/states")
        assertEquals(emptyList<Any>(), new.replaced(own, null))
        assertEquals(emptyList<Any>(), new.replaced(emptyMap(), null))
    }

    @Test fun boltsOwnAndTheSameFoldersAreNotAskedAbout() {
        val bolts = Folders.under("/storage/emulated/0")
        assertEquals(emptyList<Any>(), new.replaced(bolts.retroArchKeys(), bolts))
        // A trailing slash is the same folder.
        assertEquals(emptyList<Any>(), new.replaced(new.retroArchKeys().mapValues { it.value + "/" }, null))
    }

    @Test fun aFolderSomeoneChoseIsNamedOnItsOwn() {
        val mine = cfg("default", "/storage/emulated/0/RetroArch/system", "/storage/emulated/0/MySaves/", "/storage/emulated/0/RetroArch/states")
        assertEquals(listOf(Triple("savefile_directory", "/storage/emulated/0/MySaves", "/storage/1A2B-3C4D/Saves")), new.replaced(mine, null))
        // AYANEO's preset on an SD card (seen on the DMG) is someone's choice as well.
        assertEquals(listOf("savefile_directory", "savestate_directory"),
            new.replaced(cfg("default", "/storage/1A2B-3C4D/BIOS", "/storage/5E6F-7A8B/saves", "/storage/5E6F-7A8B/states"), null).map { it.first })
    }
}
