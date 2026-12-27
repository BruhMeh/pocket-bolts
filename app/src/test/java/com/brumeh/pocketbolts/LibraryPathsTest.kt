package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.LibraryPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryPathsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val roots = mapOf(
        "/storage/emulated/0/ROMs" to "/storage/1A2B-3C4D/ROMs",
        "/storage/emulated/0/Saves" to "/storage/1A2B-3C4D/Saves",
    )

    @Test fun onlyPathsUnderAMovedFolderMove() {
        assertEquals("/storage/1A2B-3C4D/ROMs/snes/Zelda.sfc", LibraryPaths.moved("/storage/emulated/0/ROMs/snes/Zelda.sfc", roots))
        assertEquals("/storage/1A2B-3C4D/ROMs", LibraryPaths.moved("/storage/emulated/0/ROMs", roots))
        assertEquals("/storage/1A2B-3C4D/ROMs/a.zip#b.bin", LibraryPaths.moved("/storage/emulated/0/ROMs/a.zip#b.bin", roots))
        assertNull(LibraryPaths.moved("/storage/emulated/0/ROMs2/x.sfc", roots))
        assertNull(LibraryPaths.moved("/storage/emulated/0/RetroArch/cores/snes9x.so", roots))
        // The longest folder wins: a saves folder inside ROMs goes with its own pair.
        val nested = mapOf("/a/ROMs" to "/b/ROMs", "/a/ROMs/saves" to "/c/S")
        assertEquals("/c/S/x.srm", LibraryPaths.moved("/a/ROMs/saves/x.srm", nested))
    }

    @Test fun theFourKeysOnlyWhereTheyNameAMovedFolder() {
        val cfg = mapOf(
            "rgui_browser_directory" to "/storage/emulated/0/ROMs",
            "savefile_directory" to "/storage/emulated/0/Saves",
            "savestate_directory" to "/somewhere/else",
            "system_directory" to "default",
            "libretro_directory" to "/storage/emulated/0/ROMs/not-a-key-we-touch",
        )
        assertEquals(
            mapOf("savefile_directory" to "/storage/1A2B-3C4D/Saves", "rgui_browser_directory" to "/storage/1A2B-3C4D/ROMs"),
            LibraryPaths.keys(cfg, roots),
        )
    }

    private val playlist = """
        {
          "version": "1.5",
          "default_core_path": "/data/user/0/com.retroarch/cores/snes9x_libretro_android.so",
          "scan_content_dir": "/storage/emulated/0/ROMs/snes",
          "items": [
            {"path": "/storage/emulated/0/ROMs/snes/Zelda.sfc", "label": "Zelda", "core_path": "DETECT", "db_name": "Nintendo - SNES.lpl"},
            {"path": "/storage/emulated/0/ROMs/arcade/x.zip#x.bin", "label": "X"},
            {"path": "/storage/1A2B-3C4D/ROMs/snes/Already there.sfc", "label": "Already"},
            {"path": "/storage/emulated/0/Download/elsewhere.sfc", "label": "Elsewhere"}
          ]
        }
    """.trimIndent()

    /** RetroArch's config and Bolts' folders in memory; [failKeys] throws on the next writes, as a kill or an error would. */
    private class Sink(var cfg: MutableMap<String, String>) : LibraryPaths.Sink {
        var failKeys = 0
        var failFolders = 0
        val folders = mutableListOf<Pair<Map<String, String>, Boolean>>()
        /** A copy kept of retroarch.cfg (Restore's, or the one before an import). */
        var copy: String? = null
        override suspend fun moveCopies(roots: Map<String, String>) { copy = copy?.let { LibraryPaths.movedCfg(it, roots) ?: it } }
        override suspend fun cfg() = cfg.toMap()
        override suspend fun writeKeys(keys: Map<String, String>) {
            if (failKeys-- > 0) throw java.io.IOException("cfg not written")
            cfg.putAll(keys)
        }
        override fun moveFolders(roots: Map<String, String>, back: Boolean) {
            if (failFolders-- > 0) throw java.io.IOException("prefs not written")
            folders += roots to back
        }
    }

    private fun run(block: suspend () -> Unit) = kotlinx.coroutines.runBlocking { block() }

    @Test fun playlistPathsMoveAndComeBackExceptThoseAlreadyThere() = run {
        val f = File(tmp.newFolder("playlists"), "Nintendo - SNES.lpl").apply { writeText(playlist) }
        val state = File(tmp.root, "ra-hashes.json").apply { writeText("""{"/storage/emulated/0/ROMs/snes/Zelda.sfc":{"hash":"abc"}}""") }
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        assertEquals(emptyList<File>(), paths.switch(roots, listOf(f, state, File(tmp.root, "missing.lpl")), sink))
        assertEquals("/storage/1A2B-3C4D/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals(listOf(roots to false), sink.folders)
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        val moved = LibraryPaths.strings(f.readText())
        assertTrue("/storage/1A2B-3C4D/ROMs/snes/Zelda.sfc" in moved)
        assertTrue("/storage/1A2B-3C4D/ROMs/arcade/x.zip#x.bin" in moved)
        assertTrue("/storage/1A2B-3C4D/ROMs/snes" in moved)
        assertTrue("/storage/emulated/0/Download/elsewhere.sfc" in moved)
        assertTrue("/data/user/0/com.retroarch/cores/snes9x_libretro_android.so" in moved)
        assertTrue(state.readText().contains("\"/storage/1A2B-3C4D/ROMs/snes/Zelda.sfc\""))
        // A game played at the new place since: going back takes it along.
        f.writeText(f.readText().replace("\"items\": [", "\"items\": [\n    {\"path\": \"/storage/1A2B-3C4D/ROMs/snes/New.sfc\", \"label\": \"New\"},"))
        paths.back(listOf(f, state), sink)
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals(true, sink.folders.last().second)
        val after = LibraryPaths.strings(f.readText())
        assertTrue("/storage/emulated/0/ROMs/snes/Zelda.sfc" in after)
        assertTrue("/storage/emulated/0/ROMs/snes/New.sfc" in after)
        // Named the new place before the move: stays.
        assertTrue("/storage/1A2B-3C4D/ROMs/snes/Already there.sfc" in after)
        assertTrue(state.readText().contains("\"/storage/emulated/0/ROMs/snes/Zelda.sfc\""))
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
    }

    @Test fun aSwitchStoppedHalfWayIsNotMovedAndFinishesWithWhatItAlreadyDid() = run {
        val f = File(tmp.newFolder("playlists"), "Nintendo - SNES.lpl").apply { writeText(playlist) }
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs", "savefile_directory" to "/storage/emulated/0/Saves"))
        // retroarch.cfg half written, then the error: one key new, one old.
        sink.failKeys = 1
        runCatching { paths.switch(roots, listOf(f), sink) }
        sink.cfg["rgui_browser_directory"] = "/storage/1A2B-3C4D/ROMs"
        assertEquals(LibraryPaths.Stage.SWITCHING, paths.stage)
        assertTrue("/storage/1A2B-3C4D/ROMs/snes/Zelda.sfc" in LibraryPaths.strings(f.readText()))
        // Continue: the record keeps the first run's keys and what each file named before the first run.
        paths.switch(roots, listOf(f), sink)
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
        assertEquals("/storage/1A2B-3C4D/Saves", sink.cfg["savefile_directory"])
        paths.back(listOf(f), sink)
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals("/storage/emulated/0/Saves", sink.cfg["savefile_directory"])
        assertTrue("/storage/emulated/0/ROMs/snes/Zelda.sfc" in LibraryPaths.strings(f.readText()))
        assertTrue("/storage/1A2B-3C4D/ROMs/snes/Already there.sfc" in LibraryPaths.strings(f.readText()))
    }

    @Test fun theConfigCopiesMoveWithTheLibrarySoPuttingOneBackFindsTheFolders() = run {
        // Undo import or Restore my config after the move and the old copy's delete: the copy names the new place.
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        val copy = "video_driver = \"vulkan\"\nrgui_browser_directory = \"/storage/emulated/0/ROMs\"\nsavefile_directory = \"default\"\n"
        sink.copy = copy
        val kept = roots + ("/storage/emulated/0/RetroArch/saves" to "/storage/1A2B-3C4D/Saves")
        paths.switch(kept, emptyList(), sink)
        val moved = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(sink.copy!!)
        assertEquals("/storage/1A2B-3C4D/ROMs", moved["rgui_browser_directory"])
        // RetroArch's own saves folder, kept and moved: the copy's "default" would point at the emptied one.
        assertEquals("/storage/1A2B-3C4D/Saves", moved["savefile_directory"])
        assertEquals("vulkan", moved["video_driver"])
        // Going back: the copy names the old place again (the same folder "default" named).
        paths.back(emptyList(), sink)
        val back = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(sink.copy!!)
        assertEquals("/storage/emulated/0/ROMs", back["rgui_browser_directory"])
        assertEquals("/storage/emulated/0/RetroArch/saves", back["savefile_directory"])
        // Nothing under a moved folder: no rewrite at all.
        assertEquals(null, LibraryPaths.movedCfg("rgui_browser_directory = \"/storage/emulated/0/Other\"\n", roots))
    }

    @Test fun keptDefaultSavesMoveAndGoBackToDefault() = run {
        // Kept at the folders question: RetroArch's own folders, its cfg still says "default" (states unset).
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("savefile_directory" to "default", "rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        val kept = mapOf("/storage/emulated/0/RetroArch/saves" to "/storage/1A2B-3C4D/Saves", "/storage/emulated/0/RetroArch/states" to "/storage/1A2B-3C4D/States")
        paths.switch(kept, emptyList(), sink)
        assertEquals("/storage/1A2B-3C4D/Saves", sink.cfg["savefile_directory"])
        assertEquals("/storage/1A2B-3C4D/States", sink.cfg["savestate_directory"])
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
        paths.back(emptyList(), sink)
        assertEquals("default", sink.cfg["savefile_directory"])
        assertEquals("", sink.cfg["savestate_directory"])
        // "default" while Bolts' saves are elsewhere: not moved.
        val other = LibraryPaths(File(tmp.root, "move-paths-2.json"))
        val sink2 = Sink(mutableMapOf("savefile_directory" to "default"))
        other.switch(mapOf("/storage/emulated/0/Saves" to "/storage/1A2B-3C4D/Saves"), emptyList(), sink2)
        assertEquals("default", sink2.cfg["savefile_directory"])
    }

    @Test fun theRecordIsCompleteOnlyAfterTheFolders() = run {
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        sink.failFolders = 1
        runCatching { paths.switch(roots, emptyList(), sink) }
        assertEquals(LibraryPaths.Stage.SWITCHING, paths.stage)
        paths.switch(roots, emptyList(), sink)
        assertEquals(LibraryPaths.Stage.MOVED, paths.stage)
    }

    @Test fun goingBackStoppedHalfWayKeepsTheRecordAndFinishes() = run {
        val f = File(tmp.newFolder("playlists"), "Nintendo - SNES.lpl").apply { writeText(playlist) }
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        paths.switch(roots, listOf(f), sink)
        sink.failKeys = 1
        runCatching { paths.back(listOf(f), sink) }
        // RetroArch still on the new place: the record is there, marked, so the move cannot be cancelled into a deleted folder.
        assertEquals(LibraryPaths.Stage.UNDOING, paths.stage)
        assertEquals("/storage/1A2B-3C4D/ROMs", sink.cfg["rgui_browser_directory"])
        sink.failFolders = 1
        runCatching { paths.back(listOf(f), sink) }
        assertEquals(LibraryPaths.Stage.UNDOING, paths.stage)
        paths.back(listOf(f), sink)
        assertEquals(LibraryPaths.Stage.NONE, paths.stage)
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
        assertTrue("/storage/emulated/0/ROMs/snes/Zelda.sfc" in LibraryPaths.strings(f.readText()))
        try { paths.switch(roots, emptyList(), sink) } catch (e: IllegalStateException) { fail() }
    }

    @Test fun goingBackLeavesAKeyTheUserChangedSince() = run {
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs", "savefile_directory" to "/storage/emulated/0/Saves"))
        paths.switch(roots, emptyList(), sink)
        sink.cfg["savefile_directory"] = "/their/own"
        paths.back(emptyList(), sink)
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
        assertEquals("/their/own", sink.cfg["savefile_directory"])
    }

    @Test fun aPlaylistThatIsNotJsonIsListedAndLeftAsItIs() = run {
        val old = File(tmp.root, "old format.lpl").apply { writeText("/storage/emulated/0/ROMs/snes/Zelda.sfc\nZelda\nDETECT\n") }
        val text = old.readText()
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        assertEquals(listOf(old), paths.switch(roots, listOf(old), Sink(mutableMapOf())))
        assertEquals(text, old.readText())
        val json = """{"items":[{"path":"/elsewhere/x.sfc"}]}"""
        assertEquals(json, LibraryPaths.rewrite(json, roots, pretty = true))
        val f = File(tmp.root, "a.lpl").apply { writeText(json); setLastModified(1_700_000_000_000) }
        paths.back(listOf(f), Sink(mutableMapOf()))
        paths.switch(roots, listOf(f), Sink(mutableMapOf()))
        assertEquals(1_700_000_000_000, f.lastModified())
    }

    @Test fun nothingToGoBackToWithoutARecord() = run {
        val paths = LibraryPaths(File(tmp.root, "none.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/x"))
        assertEquals(emptyList<File>(), paths.back(emptyList(), sink))
        assertEquals("/x", sink.cfg["rgui_browser_directory"])
        paths.switch(roots, emptyList(), sink)
        paths.forget()
        assertNull(paths.read())
    }

    @Test fun keysSetBackToTheOldPlaceArePointedAgainAndStillGoBack() = run {
        val paths = LibraryPaths(File(tmp.root, "move-paths.json"))
        val sink = Sink(mutableMapOf("rgui_browser_directory" to "/storage/emulated/0/ROMs"))
        paths.switch(roots, emptyList(), sink)
        // Set back in RetroArch after the switch (or never written): fixed before the delete's check.
        sink.cfg["savefile_directory"] = "/storage/emulated/0/Saves"
        assertEquals(emptyList<String>(), paths.fixKeys(sink))
        assertEquals("/storage/1A2B-3C4D/Saves", sink.cfg["savefile_directory"])
        // The write failing: still on the old folder, said by name.
        sink.cfg["savefile_directory"] = "/storage/emulated/0/Saves"
        sink.failKeys = 1
        assertEquals(listOf("savefile_directory"), paths.fixKeys(sink))
        sink.cfg["savefile_directory"] = "/storage/1A2B-3C4D/Saves"
        paths.back(emptyList(), sink)
        assertEquals("/storage/emulated/0/Saves", sink.cfg["savefile_directory"])
        assertEquals("/storage/emulated/0/ROMs", sink.cfg["rgui_browser_directory"])
    }
}

