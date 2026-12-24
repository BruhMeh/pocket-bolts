package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.SortKeys
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SortKeysTest {
    private val saves = "sort_savefiles_by_content_enable"
    private val states = "sort_savestates_by_content_enable"
    private val profile = BaseProfile.forTier(Tier.HIGH)

    @Test fun savesAlreadyThereKeepTheSortingTheyWereFiledBy() {
        // A RetroArch Bolts never touched: sorting by game folder off, saves in its folder.
        val cfg = mapOf(saves to "false", states to "false", "savefile_directory" to "/storage/emulated/0/Saves", "savestate_directory" to "default")
        val files = mapOf("/storage/emulated/0/Saves" to 12, "/storage/emulated/0/States" to 0)
        val out = SortKeys.respect(profile, cfg) { files[it] ?: 0 }
        assertFalse(saves in out)
        // States: "default" is left alone, whatever RetroArch/states holds. The rest of the profile goes through.
        assertFalse(states in out)
        assertEquals("vulkan", out["video_driver"])
        // An empty folder of its own: written as before.
        assertEquals("true", SortKeys.respect(profile, cfg + ("savestate_directory" to "/storage/emulated/0/States")) { files[it] ?: 0 }[states])
    }

    @Test fun aDefaultOrUnsetFolderNeverGetsASortKey() {
        // From a frontend, "default" saves sit beside the games in <core>/: by game folder would hide them too.
        for (cfg in listOf(mapOf(saves to "false", "savefile_directory" to "default"), mapOf(saves to "false", "savefile_directory" to ""), mapOf(saves to "false")))
            assertFalse(saves in SortKeys.respect(profile, cfg) { 0 })
    }

    @Test fun anImportThatBringsSavesWritesTheFilesSorting() {
        // A new device with a few saves, sorting off; the backup's saves lie in its by-game-folder layout.
        val cfg = mapOf(saves to "false", states to "false", "savefile_directory" to "/storage/emulated/0/Saves", "savestate_directory" to "/storage/emulated/0/States")
        val file = mapOf(saves to "true", states to "true")
        // Saves in the zip, no states: the saves' key follows the file, the states' rule stands.
        val out = SortKeys.respect(file, cfg, setOf(saves)) { 3 }
        assertEquals("true", out[saves])
        assertFalse(states in out)
        // Both kinds brought: both follow the file.
        assertEquals(file, SortKeys.respect(file, cfg, setOf(saves, states)) { 3 })
        // None brought: the device's values stay.
        assertEquals(emptyMap<String, String>(), SortKeys.respect(file, cfg) { 3 })
    }

    @Test fun aFolderThatCannotBeListedCountsAsHoldingFiles() {
        val cfg = mapOf(saves to "false", "savefile_directory" to "/storage/1A2B-3C4D/Saves")
        assertFalse(saves in SortKeys.respect(profile, cfg) { null })
    }

    @Test fun alreadyOnOrANewFolderIsWrittenAsToday() {
        assertEquals("true", SortKeys.respect(profile, mapOf(saves to "true", "savefile_directory" to "/x")) { 50 }[saves])
        assertEquals("true", SortKeys.respect(profile, mapOf(saves to "false", "savefile_directory" to "/x")) { 0 }[saves])
    }

    @Test fun anImportNeverTurnsItOffOverSavesInTheSubfolders() {
        // Someone on a published version: on, new saves in the subfolders. A file from an older setup says off.
        val cfg = mapOf(saves to "true", "savefile_directory" to "/storage/emulated/0/Saves")
        assertFalse(saves in SortKeys.respect(mapOf(saves to "false"), cfg) { 3 })
        // The folder the import itself sets is the one looked at.
        assertTrue(saves in SortKeys.respect(mapOf(saves to "false"), cfg + ("savefile_directory" to "/new")) { if (it == "/new") 0 else 3 })
    }

    @Test fun anUnreadConfigLeavesBoth() {
        val out = SortKeys.respect(profile, null) { 0 }
        assertFalse(saves in out || states in out)
    }
}
