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
        val files = mapOf("/storage/emulated/0/Saves" to 12, "/storage/emulated/0/RetroArch/states" to 0)
        val out = SortKeys.respect(profile, cfg) { files[it] ?: 0 }
        assertFalse(saves in out)
        // States: "default" is RetroArch's own folder, empty there: written as before. The rest of the profile goes through.
        assertEquals("true", out[states])
        assertEquals("vulkan", out["video_driver"])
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
