package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.CfgRoute
import com.brumeh.pocketbolts.retroarch.RaFolder
import com.brumeh.pocketbolts.retroarch.RetroArch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RaFolderTest {
    @Test fun shellFirstThenGrantElseNone() {
        assertEquals(CfgRoute.SHELL, RetroArch.route(hasShell = true, granted = true))
        assertEquals(CfgRoute.SHELL, RetroArch.route(hasShell = true, granted = false))
        assertEquals(CfgRoute.GRANT, RetroArch.route(hasShell = false, granted = true))
        assertEquals(CfgRoute.NONE, RetroArch.route(hasShell = false, granted = false))
    }

    @Test fun onlyRetroArchsFilesFolderCounts() {
        // As the picker returned it on the Pocket S and the Pocket Air Mini.
        assertTrue(RaFolder.isRetroArchFiles("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata%2Fcom.retroarch.aarch64%2Ffiles"))
        // Its parent, a subfolder, another app, another volume, another provider.
        assertFalse(RaFolder.isRetroArchFiles("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata%2Fcom.retroarch.aarch64"))
        assertFalse(RaFolder.isRetroArchFiles("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata%2Fcom.retroarch.aarch64%2Ffiles%2Fshaders"))
        assertFalse(RaFolder.isRetroArchFiles("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata%2Fcom.retroarch%2Ffiles"))
        assertFalse(RaFolder.isRetroArchFiles("content://com.android.externalstorage.documents/tree/9848-0049%3AAndroid%2Fdata%2Fcom.retroarch.aarch64%2Ffiles"))
        assertFalse(RaFolder.isRetroArchFiles("content://com.android.providers.downloads.documents/tree/primary%3AAndroid%2Fdata%2Fcom.retroarch.aarch64%2Ffiles"))
    }
}
