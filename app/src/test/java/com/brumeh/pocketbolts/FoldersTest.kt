package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Folders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersTest {
    @Test fun treeDocIdsBecomePaths() {
        assertEquals("/storage/emulated/0/Games/BIOS", Folders.pathOfDocId("primary:Games/BIOS"))
        assertEquals("/storage/1A2B-3C4D", Folders.pathOfDocId("1A2B-3C4D:"))
        assertEquals("/storage/1A2B-3C4D/Emulation", Folders.pathOfDocId("1A2B-3C4D:Emulation/"))
        assertNull(Folders.pathOfDocId("noColon"))
    }

    @Test fun downloadsShortcutFoldersBecomePaths() {
        assertEquals("/storage/emulated/0/Download/Games", Folders.rawPath("raw:/storage/emulated/0/Download/Games/"))
        // MediaStore-backed ids name no folder on disk.
        assertNull(Folders.rawPath("msd:1234"))
        assertNull(Folders.rawPath("downloads"))
    }

    @Test fun layoutUnderARoot() {
        val f = Folders.under("/storage/1A2B-3C4D")
        assertEquals("/storage/1A2B-3C4D/BIOS", f.retroArchKeys()["system_directory"])
        assertEquals("/storage/1A2B-3C4D/ROMs", f.retroArchKeys()["rgui_browser_directory"])
        assertTrue("/storage/1A2B-3C4D/ROMs/gba" in f.toCreate())
    }

    @Test fun aKeptRomsFolderStaysKeptOnTheNextApply() {
        val kept = mapOf(Folders.ROMS_KEY to "/storage/emulated/0/Games")
        // First apply: the answer keeps it (and is remembered). Second apply: no row, no answer; it still stays.
        assertEquals(kept, Folders.withKeptRoms(kept, null))
        assertEquals(kept, Folders.withKeptRoms(emptyMap(), "/storage/emulated/0/Games"))
        assertEquals(kept + ("system_directory" to "/b"), Folders.withKeptRoms(mapOf("system_directory" to "/b"), "/storage/emulated/0/Games"))
        // This answer's own ROMs choice wins; nothing kept before: nothing added.
        assertEquals(mapOf(Folders.ROMS_KEY to "/x"), Folders.withKeptRoms(mapOf(Folders.ROMS_KEY to "/x"), "/storage/emulated/0/Games"))
        assertEquals(emptyMap<String, String>(), Folders.withKeptRoms(emptyMap(), null))
        // Applied: RetroArch's ROMs key is left out of what is written.
        val f = Folders.under("/storage/1A2B-3C4D")
        assertFalse(Folders.ROMS_KEY in f.retroArchKeys() - Folders.withKeptRoms(emptyMap(), "/storage/emulated/0/Games").keys)
    }
}
