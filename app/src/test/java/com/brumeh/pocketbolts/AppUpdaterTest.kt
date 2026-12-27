package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.update.AppUpdater
import com.brumeh.pocketbolts.update.CheckResult
import com.brumeh.pocketbolts.update.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test fun theShellInstallGoesThroughTmpAndCleansUp() {
        assertEquals(
            "cp '/x/update/pocketbolts.apk' /data/local/tmp/pocketbolts-update.apk && pm install -r /data/local/tmp/pocketbolts-update.apk; r=${'$'}?; rm -f /data/local/tmp/pocketbolts-update.apk; (exit ${'$'}r)",
            AppUpdater.pmInstall("/x/update/pocketbolts.apk"),
        )
    }

    @Test fun theLeftoverCleanupRemovesOnlyTheUpdatesOwnFile() {
        assertEquals("rm -f /data/local/tmp/pocketbolts-update.apk", AppUpdater.REMOVE_LEFTOVER)
        assertTrue(AppUpdater.pmInstall("/x.apk").contains("/data/local/tmp/pocketbolts-update.apk"))
    }

    @Test fun versionsCompareByNumbers() {
        assertTrue(AppUpdater.isNewer("0.9.1", "0.9.0"))
        assertTrue(AppUpdater.isNewer("0.10.0", "0.9.10"))
        assertTrue(AppUpdater.isNewer("v1.0", "0.9.9"))
        assertTrue(AppUpdater.isNewer("0.9.1", "0.9.0-debug"))
        assertFalse(AppUpdater.isNewer("0.9.0", "0.9.0"))
        assertFalse(AppUpdater.isNewer("0.9.0", "0.9.0.0"))
        assertFalse(AppUpdater.isNewer("0.8.9", "0.9.0"))
        assertFalse(AppUpdater.isNewer("next", "0.9.0"))
    }

    private val own = setOf("aa11")

    @Test fun onlyANewerBuildOfThisAppWithTheSameSignerIsAccepted() {
        val pkg = "com.brumeh.pocketbolts"
        assertTrue(AppUpdater.acceptable(pkg, 11, own, pkg, 10, own))
        // Another signer (a rebuilt or tampered APK), or an extra one.
        assertFalse(AppUpdater.acceptable(pkg, 11, setOf("bb22"), pkg, 10, own))
        assertFalse(AppUpdater.acceptable(pkg, 11, own + "bb22", pkg, 10, own))
        // Same or older version code, another package.
        assertFalse(AppUpdater.acceptable(pkg, 10, own, pkg, 10, own))
        assertFalse(AppUpdater.acceptable("com.other.app", 11, own, pkg, 10, own))
        // An install whose signers could not be read accepts nothing, not even an unsigned file.
        assertFalse(AppUpdater.acceptable(pkg, 11, emptySet(), pkg, 10, emptySet()))
    }

    @Test fun latestReleaseTakesItsReleaseApk() {
        val body = """{"tag_name":"v0.9.1","html_url":"https://github.com/o/r/releases/tag/v0.9.1","assets":[
            {"name":"PocketBolts-0.9.1-debug.apk","browser_download_url":"https://github.com/o/r/releases/download/v0.9.1/PocketBolts-0.9.1-debug.apk"},
            {"name":"PocketBolts-0.9.1-release.apk","browser_download_url":"https://github.com/o/r/releases/download/v0.9.1/PocketBolts-0.9.1-release.apk"}]}"""
        val r = AppUpdater.parseLatest(body)!!
        assertEquals("0.9.1", r.version)
        assertTrue(r.apk.endsWith("PocketBolts-0.9.1-release.apk"))
        assertNull(AppUpdater.parseLatest("""{"tag_name":"v1.0","html_url":"x","prerelease":true,"assets":[]}"""))
        // An APK hosted anywhere but GitHub is ignored.
        assertNull(AppUpdater.parseLatest("""{"tag_name":"v1.0","html_url":"x","assets":[{"name":"a.apk","browser_download_url":"https://evil.example/a.apk"}]}"""))
    }

    @Test fun aCheckSaysUpToDateUnlessSomethingNewerHasAnApk() {
        val r = Release("0.9.1", "https://github.com/o/r/releases/tag/v0.9.1", "https://github.com/o/r/a.apk")
        assertEquals(CheckResult.NEWER, AppUpdater.outcome(r, "0.9.0"))
        assertEquals(CheckResult.CURRENT, AppUpdater.outcome(r, "0.9.1"))
        assertEquals(CheckResult.CURRENT, AppUpdater.outcome(r.copy(version = "0.8.0"), "0.9.0-debug"))
        // A release without a usable APK is nothing to install: up to date.
        assertEquals(CheckResult.CURRENT, AppUpdater.outcome(null, "0.9.0"))
    }

    @Test fun onlyASuccessfulInstallKeepsTheReopenMark() {
        // Success arrives just before the package-replaced broadcast, which reopens the app.
        assertTrue(AppUpdater.keepsReopen(android.content.pm.PackageInstaller.STATUS_SUCCESS))
        assertFalse(AppUpdater.keepsReopen(android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED))
        assertFalse(AppUpdater.keepsReopen(android.content.pm.PackageInstaller.STATUS_FAILURE))
        assertFalse(AppUpdater.keepsReopen(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT))
    }
}
