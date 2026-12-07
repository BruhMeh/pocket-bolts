package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.RaRejected
import com.brumeh.pocketbolts.shell.NoBackendException
import com.brumeh.pocketbolts.shell.Privilege
import org.junit.Assert.assertEquals
import org.junit.Test

class FailureTest {
    private fun title(t: Throwable, stopped: Boolean = false) = Failure.of(t, stopped).title

    @Test fun eachKnownCauseGetsItsTexts() {
        assertEquals(Failure(R.string.emu_needs_access), Failure.of(NoBackendException(Privilege.SHELL)))
        assertEquals(R.string.err_needs_root, title(NoBackendException(Privilege.ROOT)))
        assertEquals(Failure(R.string.err_offline, R.string.err_offline_hint), Failure.of(DownloadFailed(java.net.UnknownHostException("buildbot.libretro.com"))))
        assertEquals(R.string.err_server, title(DownloadFailed(java.io.FileNotFoundException("https://x/404"))))
        assertEquals(R.string.err_server, title(DownloadFailed()))
        assertEquals(R.string.err_no_space, title(NoSpace()))
        assertEquals(R.string.folders_needs_ra, title(RetroArchNotOpened("cat: no such file")))
        assertEquals(R.string.err_first_run, title(FirstRunTimeout()))
        assertEquals(R.string.err_install, title(InstallFailed("Failure [INSTALL_FAILED_ABORTED]")))
        assertEquals(R.string.err_files, title(NoFileAccess("denied")))
        assertEquals(Failure(R.string.err_never_opened, R.string.err_never_opened_hint, "Dolphin"), Failure.of(NeverOpened("Dolphin")))
        assertEquals(R.string.err_not_settings, title(NotSettingsFile()))
        assertEquals(R.string.err_file, title(FileUnreadable()))
        assertEquals(R.string.err_copy, title(CopyIncomplete()))
        assertEquals(R.string.err_ra_sign_in, title(RaRejected("Invalid User/Password combination")))
        assertEquals(R.string.err_ra_key, title(RaRejected("Web API key refused", webKey = true)))
        assertEquals(R.string.err_timeout, title(ShellTimedOut("cp a b")))
        assertEquals(Failure(R.string.err_said, arg = "Set up the game folders first (Folders)."), Failure.of(Told("Set up the game folders first (Folders).")))
    }

    @Test fun downloadWrapsOnlyIoErrors() {
        val e = runCatching { download { throw java.net.ConnectException("refused") } }.exceptionOrNull()
        assertEquals(R.string.err_offline, title(e!!))
        // A plain network exception that escaped the wrapper still reads as no connection.
        assertEquals(R.string.err_offline, title(java.net.SocketTimeoutException()))
    }

    @Test fun unknownIsTheGenericText() {
        assertEquals(Failure(R.string.err_other, R.string.err_other_hint), Failure.of(IllegalStateException("cat: /storage/x: No such file")))
        assertEquals(R.string.err_other, title(java.io.FileNotFoundException("/sdcard/x")))
    }

    @Test fun shellGoneDuringTheActionWinsOverWhatWasThrown() {
        assertEquals(Failure(R.string.err_shizuku_stopped, R.string.err_shizuku_stopped_hint), Failure.of(IllegalStateException("Shizuku: binder died"), shellStopped = true))
        assertEquals(R.string.err_shizuku_stopped, title(NoBackendException(Privilege.SHELL), stopped = true))
    }

    @Test fun anAppNeverOpenedIsAToDoNotAFailure() {
        assertEquals(true, needsFirstOpen(NeverOpened("WatermelonDS")))
        assertEquals(true, needsFirstOpen(IllegalStateException("settings", NeverOpened("WatermelonDS"))))
        assertEquals(false, needsFirstOpen(DownloadFailed()))
        assertEquals(false, needsFirstOpen(IllegalStateException("cat failed")))
    }
}
