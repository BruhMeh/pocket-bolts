package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Latest
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.emulators.Updates
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdatesTest {
    @Test fun tagsAndVersionNamesCompare() {
        assertEquals(true, Updates.same("3.0.2", "3.0.2"))
        assertEquals(true, Updates.same("1.3.0", "v1.3.0"))
        assertEquals(true, Updates.same("0b11201", "XenDroid-0b11201"))
        assertEquals(true, Updates.same("1.22.2_GIT", "1.22.2"))
        assertEquals(false, Updates.same("3.0.2", "3.0.3"))
        assertEquals(false, Updates.same("1.22", "1.2"))
        assertEquals(false, Updates.same("1.2.1", "1.2"))
    }

    @Test fun versionsCompareAsVersionsWhateverTheInstallDate() {
        // WatermelonDS 0.7.0.rc5 installed by hand after 0.8.0 came out: still offered.
        assertEquals(true, Updates.newer("0.7.0.rc5", Latest("v0.8.0", 1_000), installedAt = 2_000))
        assertEquals(true, Updates.newer("0.8.0.rc1", Latest("0.8.0", 1_000), installedAt = 2_000))
        assertEquals(true, Updates.newer("1.9", Latest("1.10", 1_000), installedAt = 2_000))
        // A newer build than the source's latest is not "behind".
        assertEquals(false, Updates.newer("0.9.0", Latest("0.8.0", 3_000), installedAt = 2_000))
        assertEquals(false, Updates.newer("1.20.4.1", Latest("1.20.4", 3_000), installedAt = 2_000))
        assertEquals(null, Updates.parse("XenDroid-0b11201"))
        assertEquals(null, Updates.parse("2412"))
    }

    @Test fun newerOnlyWhenReleasedAfterTheInstall() {
        assertEquals(true, Updates.newer("3.0.2", Latest("3.0.3", 2_000), installedAt = 1_000))
        // A tag that never matches the versionName, released before this install: not newer.
        assertEquals(false, Updates.newer("1.0", Latest("XenDroid-0b11201", 1_000), installedAt = 2_000))
        // No date from the source (PPSSPP, RetroArch): the version decides.
        assertEquals(true, Updates.newer("1.19.3", Latest("1.20.4", null), installedAt = 2_000))
        assertEquals(false, Updates.newer("1.20.4", Latest("1.20.4", null), installedAt = 2_000))
    }

    @Test fun ppsspp20IsCurrentWhateverTheTrailingZeros() {
        assertEquals("2.0", Updates.ppssppVersion("https://www.ppsspp.org/files/2_0/ppsspp.apk"))
        assertEquals(false, Updates.newer("2.0", Latest("2.0.0", null), installedAt = 2_000))
        assertEquals(false, Updates.newer("2.0.0", Latest("2.0", null), installedAt = 2_000))
        assertEquals(false, Updates.newer("2.0", Latest("2.0", null), installedAt = 2_000))
        assertEquals(true, Updates.newer("1.20.4", Latest("2.0", null), installedAt = 2_000))
        // The card's main button and the Updates view read this one rule.
        val row = com.brumeh.pocketbolts.emulators.UpdateRow(null, "PPSSPP", "2.0", "2.0.0", newer = false, store = false)
        assertEquals(true, row.current)
        assertEquals(false, row.copy(newer = true).current)
        assertEquals(false, row.copy(latest = null).current)
        assertEquals(false, row.copy(store = true).current)
    }

    @Test fun releasesFromGithubForgejoAndDolphinFeeds() {
        assertEquals(Latest("0.7.0", 1796584420000), Updates.fromJson("""{"tag_name":"0.7.0","published_at":"2026-12-06T19:13:40Z","assets":[]}"""))
        assertEquals(Latest("v0.2.1", 1780336661000), Updates.fromJson("""{"tag_name":"v0.2.1","published_at":"2026-06-01T19:57:41+02:00"}"""))
        assertEquals(Latest("2609b", 1794101431535), Updates.fromJson("""{"shortrev":"2609b","date":"2026-11-08T01:30:31.535Z","artifacts":[]}"""))
        assertEquals(null, Updates.fromJson("""{"message":"API rate limit exceeded"}"""))
        assertEquals("1.20.4", Updates.ppssppVersion("https://www.ppsspp.org/files/1_20_4/ppsspp.apk"))
    }

    @Test fun aPinnedAppIgnoresTheVersionAnEarlierCheckSaved() {
        // Cemu's repository now publishes WatermelonU as its latest release; an earlier check saved it.
        val saved = Latest("2.6.097020d-0.0.1", 1_000)
        val cemu = Updates.row(Standalone.CEMU, "Cemu", "0.5.2", saved, installedAt = 2_000)
        assertEquals(false, cemu.newer)
        // Up to date also when never checked: the card shows Open instead of Update.
        assertEquals(true, cemu.current)
        assertEquals(true, Updates.row(Standalone.CEMU, "Cemu", "99a3909a", null, installedAt = 2_000).current)
        assertEquals(true, Updates.row(Standalone.DOLPHIN, "Dolphin", "0.5.2", saved, installedAt = 2_000).newer)
    }
}
