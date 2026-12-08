package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.RaAchievement
import com.brumeh.pocketbolts.achievements.RaMatch
import com.brumeh.pocketbolts.achievements.scrollAnchor
import com.brumeh.pocketbolts.looks.ScreenFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowupsTest {
    @Test fun unlockedComeFirstNewestFirstThenLockedInSetOrder() {
        val list = listOf(
            RaAchievement(1, "A", DisplayOrder = 2),
            RaAchievement(2, "B", DisplayOrder = 1),
            RaAchievement(3, "C", DisplayOrder = 3, DateEarned = "2026-12-01 10:00:00"),
            RaAchievement(4, "D", DisplayOrder = 4, DateEarned = "2026-12-07 21:00:00"),
        )
        val (unlocked, locked) = RaMatch.unlockedFirst(list)
        assertEquals(listOf(4, 3), unlocked.map { it.ID })
        assertEquals(listOf(2, 1), locked.map { it.ID })
    }

    @Test fun aFirstRowScrollsWithItsHeading() {
        // Heading, game, game, heading, fold.
        val headings = listOf(true, false, false, true, false)
        assertEquals(0, scrollAnchor(headings, 1))
        assertEquals(2, scrollAnchor(headings, 2))
        assertEquals(3, scrollAnchor(headings, 4))
    }

    @Test fun restoreTakesOutOnlyTheCropLines() {
        val mixed = "mesen_region = \"Auto\"\nmesen_overscan_up = \"8px\"\nmesen_overscan_down = \"8px\"\n"
        assertEquals("mesen_region = \"Auto\"\n", ScreenFit.withoutCrop(mixed, "mesen"))
        // Only ours: the file goes.
        assertNull(ScreenFit.withoutCrop("pcsx_rearmed_show_overscan = \"disabled\"\n", "pcsx_rearmed"))
        // A core Looks does not touch keeps its file as it is.
        assertEquals("mgba_x = \"1\"\n", ScreenFit.withoutCrop("mgba_x = \"1\"\n", "mgba"))
    }
}
