package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.folders.Folders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Which of this device's saves an import with saves puts out of RetroArch's sight. */
class BackupOutOfSightTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { dir.deleteRecursively() }

    private val saves = File(dir, "Saves").apply { mkdirs() }
    private val states = File(dir, "States").apply { mkdirs() }
    private val count = { p: String -> Folders.countFiles(p, access = true) }
    private val brings = Backup.brings(listOf("saves/gba/Game.srm", "states/gba/Game.state1"), saves = true, here(true))
    private fun here(sorted: Boolean) = mapOf(
        "savefile_directory" to saves.path, "savestate_directory" to states.path,
        "sort_savefiles_by_content_enable" to "$sorted", "sort_savestates_by_content_enable" to "$sorted",
    )
    private fun backup(sorted: Boolean) = mapOf("sort_savefiles_by_content_enable" to "$sorted", "sort_savestates_by_content_enable" to "$sorted")

    @Test fun sortedHereUnsortedInTheBackupCountsSavesAndStates() {
        File(saves, "mGBA").mkdirs(); File(saves, "mGBA/A.srm").writeText("a"); File(saves, "mGBA/B.srm").writeText("b")
        File(states, "mGBA").mkdirs(); File(states, "mGBA/A.state1").writeText("s")
        val o = Backup.outOfSight(backup(false), brings, here(true), count)!!
        assertEquals(3, o.count)
        assertEquals("the backup keeps saves without a folder per system", false, o.bySystem)
        assertEquals(listOf(saves.path, states.path), o.folders)
    }

    @Test fun theReverseSaysAFolderPerSystem() {
        File(saves, "A.srm").writeText("a")
        val o = Backup.outOfSight(backup(true), brings, here(false), count)!!
        assertEquals(1, o.count)
        assertEquals(true, o.bySystem)
        // Sorting unset here is RetroArch's default, off: the same as false.
        assertEquals(1, Backup.outOfSight(backup(true), brings, here(false) - "sort_savefiles_by_content_enable" - "sort_savestates_by_content_enable", count)!!.count)
    }

    @Test fun noLineWhenNothingWouldBeHidden() {
        File(saves, "A.srm").writeText("a")
        assertNull("same sorting", Backup.outOfSight(backup(true), brings, here(true), count))
        assertNull("the backup brings no saves", Backup.outOfSight(backup(false), Backup.brings(listOf("config/x.cfg"), saves = true, here(true)), here(true), count))
        assertNull("Saves and states unticked", Backup.outOfSight(backup(false), Backup.brings(listOf("saves/A.srm"), saves = false, here(true)), here(true), count))
        File(saves, "A.srm").delete()
        assertNull("the folder is empty", Backup.outOfSight(backup(false), brings, here(true), count))
        assertNull("the file has no sorting", Backup.outOfSight(emptyMap(), brings, here(true), count))
    }

    @Test fun oneFolderForBothIsCountedOnce() {
        File(saves, "A.srm").writeText("a")
        val cfg = here(true) + ("savestate_directory" to saves.path)
        assertEquals(1, Backup.outOfSight(backup(false), brings, cfg, count)!!.count)
    }

    @Test fun theFramesLineOnlyWhenTheImportBringsAFrame() {
        fun p(v: String?) = v?.let { mapOf("frame_style" to kotlinx.serialization.json.JsonPrimitive(it)) } ?: emptyMap()
        assertEquals(true, Backup.bringsFrame(p(com.brumeh.pocketbolts.looks.Frames.Style.entries.first().name)))
        assertEquals("Frame off in the file", false, Backup.bringsFrame(p("off")))
        assertEquals("no frame choice imported (settings unticked)", false, Backup.bringsFrame(p(null)))
    }
}
