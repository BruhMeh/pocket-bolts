package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceReport.hidePaths
import org.junit.Assert.assertEquals
import org.junit.Test

class HidePathsTest {
    private val head = "2026-12-22T14:05:31 Folders java.lang.IllegalStateException: "

    @Test fun aNameWithSpacesBracketsAndQuotesIsHiddenWhole() {
        assertEquals(
            "${head}cat: /storage/emulated/0/…: No such file or directory",
            hidePaths("${head}cat: /storage/emulated/0/Kid's Games/ROMs/gba/Golden Sun (USA, Europe) [!].zip: No such file or directory"),
        )
    }

    @Test fun twoPathsInOneLineAndACardId() {
        assertEquals(
            "${head}mv: /storage/emulated/0/…: /storage/<card>/…: No space left on device",
            hidePaths("${head}mv: /storage/emulated/0/Download/Zelda - A Link (USA).3ds: /storage/1A2B-3C4D/ROMs/n3ds/Zelda - A Link (USA).3ds: No space left on device"),
        )
        // A card's volume alone, and the same under /mnt/media_rw and /sdcard.
        assertEquals("volume /storage/<card> is full", hidePaths("volume /storage/1A2B-3C4D is full"))
        assertEquals("/mnt/media_rw/<card>/…", hidePaths("/mnt/media_rw/1A2B-3C4D/My Games/x.zip"))
        assertEquals("cp /sdcard/…", hidePaths("cp /sdcard/Pictures/me.png /data/local/tmp"))
    }

    @Test fun anEmulatorsAppFolderStaysWhatFollowsGoes() {
        assertEquals(
            "could not keep /storage/emulated/0/Android/data/org.ppsspp.ppsspp/…",
            hidePaths("could not keep /storage/emulated/0/Android/data/org.ppsspp.ppsspp/files/PSP/SYSTEM/ppsspp.ini"),
        )
        assertEquals("/data/media/0/Android/obb/com.armsx2", hidePaths("/data/media/0/Android/obb/com.armsx2"))
    }

    @Test fun aFolderGrantUriKeepsOnlyItsVolume() {
        assertEquals(
            "no grant for content://com.android.externalstorage.documents/tree/primary%3A… (Dolphin)",
            hidePaths("no grant for content://com.android.externalstorage.documents/tree/primary%3AROMs%2FGC%20Games/document/primary%3AROMs (Dolphin)"),
        )
        assertEquals(
            "content://com.android.externalstorage.documents/tree/<card>%3A…",
            hidePaths("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AROMs"),
        )
    }

    @Test fun otherUsersAndTheKernelViewsAreHiddenToo() {
        // A second user or a work profile.
        assertEquals("open /storage/emulated/10/…", hidePaths("open /storage/emulated/10/Games/Secret Title.zip"))
        assertEquals("/data/media/10/…", hidePaths("/data/media/10/Secret/a.zip"))
        // The same storage as FUSE and the kernel show it.
        assertEquals("fuse: /mnt/user/0/emulated/0/…", hidePaths("fuse: /mnt/user/0/emulated/0/Download/Secret Title.zip"))
        assertEquals("/mnt/pass_through/0/emulated/0/…", hidePaths("/mnt/pass_through/0/emulated/0/Download/Secret Title.zip"))
        assertEquals("/mnt/runtime/write/emulated/0/…", hidePaths("/mnt/runtime/write/emulated/0/Download/Secret Title.zip"))
        // A card there: its volume id goes too.
        assertEquals("fuse: /mnt/user/0/<card>/…", hidePaths("fuse: /mnt/user/0/1A2B-3C4D/ROMs/Secret Title.zip"))
        assertEquals("/mnt/pass_through/0/<card>/…", hidePaths("/mnt/pass_through/0/1A2B-3C4D/ROMs/Secret Title.zip"))
        assertEquals("/mnt/runtime/write/<card>/…", hidePaths("/mnt/runtime/write/1A2B-3C4D/ROMs/Secret Title.zip"))
        assertEquals("/mnt/user/0/self/primary/…", hidePaths("/mnt/user/0/self/primary/Download/Secret Title.zip"))
        // Other /mnt paths name no user file.
        assertEquals("/mnt/vendor/persist/data", hidePaths("/mnt/vendor/persist/data"))
    }

    @Test fun aLineWithNoUserPathIsUnchanged() {
        val line = "${head}HTTP 503 for https://api.github.com/repos/azahar-emu/azahar/releases/latest (/data/data/com.brumeh.pocketbolts/cache)"
        assertEquals(line, hidePaths(line))
        assertEquals("mkdir /storage/emulated/0", hidePaths("mkdir /storage/emulated/0"))
    }
}
