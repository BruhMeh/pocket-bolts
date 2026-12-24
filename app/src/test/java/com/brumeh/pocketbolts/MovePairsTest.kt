package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Folders
import com.brumeh.pocketbolts.folders.LibraryPaths
import com.brumeh.pocketbolts.folders.MovePair
import com.brumeh.pocketbolts.folders.MoveRunner
import com.brumeh.pocketbolts.folders.MoveRunner.Kind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MovePairsTest {
    @Test fun rowsThatDifferFromTheMovedFoldersCannotBeApplied() {
        val moved = Folders.under("/storage/5E6F-7A8B")
        val old = Folders.under("/storage/emulated/0")
        // Paths at the new place, rows still on the old folders: applying would point RetroArch back.
        assertEquals(true, MoveRunner.rowsStale(MoveRunner.Phase.MOVED, old, moved))
        assertEquals(true, MoveRunner.rowsStale(MoveRunner.Phase.CONFIRM_DELETE, old, moved))
        // Rows reloaded with the moved folders, or no move in progress: apply as usual.
        assertEquals(false, MoveRunner.rowsStale(MoveRunner.Phase.MOVED, moved, moved))
        assertEquals(false, MoveRunner.rowsStale(MoveRunner.Phase.IDLE, old, moved))
        assertEquals(false, MoveRunner.rowsStale(MoveRunner.Phase.BACK, old, moved))
    }

    @Test fun savesBesideTheGamesAreLeftOutOfTheCopy() {
        // Kept at "default": Bolts' saves and states folders are RetroArch's own.
        val f = Folders("/storage/emulated/0/ROMs", "/storage/emulated/0/BIOS", Folders.DEFAULT_PLACES.getValue("savefile_directory"), Folders.DEFAULT_PLACES.getValue("savestate_directory"))
        val cfg = mapOf("savefile_directory" to "default", "savestate_directory" to "")
        val left = MoveRunner.besideKinds(f, cfg, mapOf("savefile_directory" to 2, "savestate_directory" to 0))
        assertEquals(setOf(Kind.SAVES), left)
        val pairs = MoveRunner.pairs(f, "/storage/1A2B-3C4D", Kind.entries.toSet() - left)
        // RetroArch/saves is never copied, so never deleted with the old copy; the games (and the saves beside them) go.
        assertEquals(false, pairs.any { it.from == f.saves })
        assertEquals(true, pairs.any { it.from == f.roms })
        assertEquals(true, pairs.any { it.from == f.states })
        // Unknown (unlisted) counts as holding files; a path in the key, or Bolts' own Saves folder: copied as before.
        assertEquals(setOf(Kind.SAVES, Kind.STATES), MoveRunner.besideKinds(f, cfg, mapOf("savefile_directory" to null, "savestate_directory" to null)))
        assertEquals(emptySet<Kind>(), MoveRunner.besideKinds(f, mapOf("savefile_directory" to f.saves, "savestate_directory" to f.states), mapOf("savefile_directory" to 2, "savestate_directory" to 2)))
        assertEquals(emptySet<Kind>(), MoveRunner.besideKinds(Folders.under("/storage/emulated/0"), cfg, mapOf("savefile_directory" to 2, "savestate_directory" to 2)))
    }

    @Test fun savesOnlyBesideAKeptGamesFolderKeepSavesOutOfTheCopy() {
        // Bolts' own ROMs empty; the games (and their saves) in the folder kept at the question.
        val roms = tmp.newFolder("roms").invariantSeparatorsPath
        val kept = tmp.newFolder("kept").invariantSeparatorsPath
        java.io.File(kept, "snes/Snes9x/Game.srm").apply { parentFile!!.mkdirs(); writeText("x") }
        val f = Folders(roms, "$roms/../BIOS", Folders.DEFAULT_PLACES.getValue("savefile_directory"), Folders.DEFAULT_PLACES.getValue("savestate_directory"))
        val cfg = mapOf("savefile_directory" to "default", "savestate_directory" to "default")
        val counts = Folders.besideGames(Folders.gamesFolders(cfg[Folders.ROMS_KEY], null, roms, kept), access = true)
        val left = MoveRunner.besideKinds(f, cfg, counts)
        assertEquals(setOf(Kind.SAVES), left)
        assertEquals(false, MoveRunner.pairs(f, "/storage/1A2B-3C4D", Kind.entries.toSet() - left).any { it.from == f.saves })
        // Looking at Bolts' ROMs alone, as before, found nothing: SAVES would have been copied and its key changed.
        assertEquals(emptySet<Kind>(), MoveRunner.besideKinds(f, cfg, Folders.besideGames(listOf(roms), access = true)))
    }

    @get:Rule val tmp = TemporaryFolder()

    private val old by lazy { tmp.newFolder("old").invariantSeparatorsPath }
    private val new by lazy { tmp.newFolder("new").invariantSeparatorsPath }

    @Test fun eachTickedFolderGoesUnderTheTarget() {
        val pairs = MoveRunner.pairs(Folders.under(old), new, Kind.entries.toSet())
        assertEquals(
            listOf(
                MovePair("$old/ROMs", "$new/ROMs"), MovePair("$old/BIOS", "$new/BIOS", check = true),
                MovePair("$old/Saves", "$new/Saves", check = true), MovePair("$old/States", "$new/States", check = true),
            ),
            pairs,
        )
        assertEquals(listOf(MovePair("$old/ROMs", "$new/ROMs")), MoveRunner.pairs(Folders.under(old), new, setOf(Kind.ROMS)))
    }

    @Test fun savesKeptInRomsGoOnceWithTheirParent() {
        val folders = Folders("$old/ROMs", "$old/BIOS", "$old/ROMs/saves", "$old/States")
        val pairs = MoveRunner.pairs(folders, new, Kind.entries.toSet())
        assertEquals(listOf("$old/ROMs", "$old/BIOS", "$old/States"), pairs.map { it.from })
        // Their new path follows ROMs: the saves pref and RetroArch's key point inside the new ROMs.
        assertEquals("$new/ROMs/saves", LibraryPaths.moved(folders.saves, pairs.associate { it.from to it.to }))
        // ROMs not ticked: the saves folder is moved on its own, to the new Saves.
        assertEquals(listOf(MovePair("$old/ROMs/saves", "$new/Saves", check = true)), MoveRunner.pairs(folders, new, setOf(Kind.SAVES)))
    }
}
