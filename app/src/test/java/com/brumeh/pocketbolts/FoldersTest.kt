package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Folders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersTest {
    @Test fun treeDocIdsBecomePaths() {
        assertEquals("/storage/emulated/0/Games/BIOS", Folders.pathOfDocId("primary:Games/BIOS"))
        assertEquals("/storage/3361-3662", Folders.pathOfDocId("3361-3662:"))
        assertEquals("/storage/3361-3662/Emulation", Folders.pathOfDocId("3361-3662:Emulation/"))
        assertNull(Folders.pathOfDocId("noColon"))
    }

    @Test fun downloadsShortcutFoldersBecomePaths() {
        assertEquals("/storage/emulated/0/Download/Games", Folders.rawPath("raw:/storage/emulated/0/Download/Games/"))
        // MediaStore-backed ids name no folder on disk.
        assertNull(Folders.rawPath("msd:1234"))
        assertNull(Folders.rawPath("downloads"))
    }

    @Test fun layoutUnderARoot() {
        val f = Folders.under("/storage/3361-3662")
        assertEquals("/storage/3361-3662/BIOS", f.retroArchKeys()["system_directory"])
        assertEquals("/storage/3361-3662/ROMs", f.retroArchKeys()["rgui_browser_directory"])
        assertTrue("/storage/3361-3662/ROMs/gba" in f.toCreate())
    }
}
