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
