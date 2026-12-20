package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Updates
import com.brumeh.pocketbolts.shell.Github
import com.brumeh.pocketbolts.shell.ShizukuInstaller
import com.brumeh.pocketbolts.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GithubLimitTest {
    // Trimmed from github.com/RikkaApps/Shizuku/releases/expanded_assets/v13.6.0.
    private val assetsPage = """
        <a href="/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk" rel="nofollow" data-turbo="false">
        <a href="/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk" class="Truncate">
        <a href="/RikkaApps/Shizuku/releases/download/v13.6.0/notes%20v13.txt" rel="nofollow">
        <a href="/RikkaApps/Shizuku/archive/refs/tags/v13.6.0.zip" rel="nofollow">
    """

    @Test fun limitIsOnlyAnExhausted403OrA429() {
        assertEquals(1_765_400_000L, Github.limitReset(403, "0", "1765400000", null, now = 1_765_390_000))
        assertEquals(1_765_390_060L, Github.limitReset(429, null, null, "60", now = 1_765_390_000))
        assertEquals(1_765_393_600L, Github.limitReset(403, "0", null, null, now = 1_765_390_000))
        assertNull(Github.limitReset(403, "12", "1765400000", null, now = 1_765_390_000))
        assertNull(Github.limitReset(404, null, null, null, now = 1_765_390_000))
    }

    @Test fun overTheLimitNoStableReleaseIsTheLimit() {
        // The pages fallback saw only the newest release, a pre-release: the limit is what failed.
        val limited = Github.noStable("rfandango/azahar-rf", limitedUntil = 1_765_400_000)
        assertEquals(1_765_400_000L, (limited as GithubLimit).resetAt)
        assertEquals(R.string.err_github_limit, Failure.of(limited).title)
        // From the API itself there really is none.
        val none = Github.noStable("rfandango/azahar-rf", limitedUntil = null)
        assertEquals(java.io.IOException::class.java, none::class.java)
    }

    @Test fun pagesGiveTheTagAndTheReleaseFiles() {
        assertEquals("v13.6.0", Github.tagOf("https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0"))
        assertEquals("20260927", Github.tagOf("https://github.com/RetroCrisis/Retro-Crisis-GDV-NTSC/releases/tag/20260927"))
        assertNull(Github.tagOf("https://github.com/owner/none/releases"))
        val feed = """<feed><link rel="alternate" href="https://github.com/a/b/releases"/><entry><link rel="alternate" href="https://github.com/a/b/releases/tag/v0.3-alpha"/></entry>
            <entry><link rel="alternate" href="https://github.com/a/b/releases/tag/v0.2"/></entry></feed>"""
        assertEquals("v0.3-alpha", Github.atomTag(feed))
        assertNull(Github.atomTag("<feed></feed>"))
        assertEquals(
            listOf(
                Github.Asset("shizuku-v13.6.0.r1086.2650830c-release.apk", "https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk"),
                Github.Asset("notes v13.txt", "https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/notes%20v13.txt"),
            ),
            Github.assetsOf(assetsPage),
        )
    }

    @Test fun releaseBuiltFromPagesReadsLikeTheApiAnswer() {
        val shizuku = Github.releaseJson("RikkaApps/Shizuku", "v13.6.0", Github.assetsOf(assetsPage))
        assertEquals(
            "https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk",
            ShizukuInstaller.pickApkAsset(shizuku),
        )
        assertEquals("v13.6.0", Updates.fromJson(shizuku)?.version)
        val ours = Github.releaseJson(AppUpdater.REPO, "v0.9.1", listOf(
            Github.Asset("PocketBolts-0.9.1-release.apk", "https://github.com/BruhMeh/pocket-bolts/releases/download/v0.9.1/PocketBolts-0.9.1-release.apk"),
        ))
        val r = AppUpdater.parseLatest(ours)!!
        assertEquals("0.9.1", r.version)
        assertEquals("https://github.com/BruhMeh/pocket-bolts/releases/tag/v0.9.1", r.page)
    }

    @Test fun theMessageNamesGithubsLimitAndWhenItResets() {
        val f = Failure.of(GithubLimit(1_765_400_000))
        assertEquals(R.string.err_github_limit, f.title)
        assertEquals(R.string.err_github_limit_hint, f.hint)
        assertEquals(Failure.resetTime(1_765_400_000), f.arg)
        // 2025-12-10 20:53:20 UTC, in São Paulo (UTC-3) and in a 24-hour locale.
        assertEquals("17:53", Failure.resetTime(1_765_400_000, java.time.ZoneId.of("America/Sao_Paulo"), java.util.Locale.forLanguageTag("pt-BR")))
    }
}
