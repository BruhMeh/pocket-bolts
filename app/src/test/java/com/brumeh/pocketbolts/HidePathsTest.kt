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
            hidePaths("${head}mv: /storage/emulated/0/Download/Zelda - A Link (USA).3ds: /storage/3361-3662/ROMs/n3ds/Zelda - A Link (USA).3ds: No space left on device"),
        )
        // A card's volume alone, and the same under /mnt/media_rw and /sdcard.
        assertEquals("volume /storage/<card> is full", hidePaths("volume /storage/3361-3662 is full"))
        assertEquals("/mnt/media_rw/<card>/…", hidePaths("/mnt/media_rw/3361-3662/My Games/x.zip"))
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
            hidePaths("content://com.android.externalstorage.documents/tree/3361-3662%3AROMs"),
        )
    }

    @Test fun aLineWithNoUserPathIsUnchanged() {
        val line = "${head}HTTP 503 for https://api.github.com/repos/azahar-emu/azahar/releases/latest (/data/data/com.brumeh.pocketbolts/cache)"
        assertEquals(line, hidePaths(line))
        assertEquals("mkdir /storage/emulated/0", hidePaths("mkdir /storage/emulated/0"))
    }
}
