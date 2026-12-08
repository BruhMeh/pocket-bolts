package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.ArmsxFolders
import com.brumeh.pocketbolts.emulators.UriGrants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UriGrantsTest {
    /** `dumpsys activity permissions` as Android 11-14 print it. */
    private val dumpsys = """
ACTIVITY MANAGER URI PERMISSIONS (dumpsys activity permissions)
  Granted Uri Permissions:
  * UID 10231 holds:
    UriPermission{5d2e1c0 0 content://com.android.externalstorage.documents/tree/9848-0049%3AROMs%2Fpsx}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=com.nanodata.armsx
      mode=0x3 owner=null
      persistedModeFlags=0x3 persistedCreateTime=2026-12-07 21:10:02
  * UID 10240 holds:
    UriPermission{7a1b2c3 0 content://com.android.externalstorage.documents/tree/9848-0049%3AROMs}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=me.magnum.melondualds
      mode=0x3 owner=null
      persistedModeFlags=0x3 persistedCreateTime=2026-12-07 21:20:00
    UriPermission{1111111 0 content://com.android.externalstorage.documents/tree/9848-0049%3AROMs%2Fps2}
      sourceUserId=0 targetUserId=0 sourcePkg=com.android.externalstorage.documents targetPkg=com.armsx2.ext
      mode=0x1 owner=null
      persistedModeFlags=0x0
"""

    @Test fun persistedTreesPerPackage() {
        assertEquals(setOf("9848-0049:ROMs/psx"), UriGrants.persistedTrees(dumpsys, "com.nanodata.armsx"))
        assertEquals(setOf("9848-0049:ROMs"), UriGrants.persistedTrees(dumpsys, "me.magnum.melondualds"))
        // ARMSX2 holds no grant at all (the QA case); a package whose name only starts the same does not count,
        // and a temporary grant (persistedModeFlags 0x0) neither.
        assertEquals(emptySet<String>(), UriGrants.persistedTrees(dumpsys, "com.armsx2"))
        assertEquals(emptySet<String>(), UriGrants.persistedTrees(dumpsys, "com.armsx2.ext"))
    }

    @Test fun aGrantReachesItsFolderAndBelow() {
        val trees = setOf("9848-0049:ROMs")
        assertTrue(UriGrants.covers(trees, "9848-0049:ROMs/ps2"))
        assertTrue(UriGrants.covers(trees, "9848-0049:ROMs"))
        assertFalse(UriGrants.covers(trees, "9848-0049:ROMsX/ps2"))
        assertFalse(UriGrants.covers(setOf("9848-0049:ROMs/psx"), "9848-0049:ROMs/ps2"))
        assertTrue(UriGrants.covers(setOf("9848-0049:"), "9848-0049:ROMs/ps2"))
    }

    @Test fun romsDirsSayHowAFolderIsRead() {
        val xml = """<string name="romsDirs">[&quot;content://com.android.externalstorage.documents/tree/9848-0049%3AROMs%2Fps2&quot;,&quot;/storage/emulated/0/Games/ps2&quot;]</string>"""
        assertEquals(true, ArmsxFolders.listedAsTree(xml, "/storage/9848-0049/ROMs/ps2"))
        assertEquals(false, ArmsxFolders.listedAsTree(xml, "/storage/emulated/0/Games/ps2"))
        assertNull(ArmsxFolders.listedAsTree(xml, "/storage/9848-0049/ROMs/psx"))
    }
}
