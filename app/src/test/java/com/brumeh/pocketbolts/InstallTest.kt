package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.shell.NoBackendException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class InstallTest {
    private val apk = File.createTempFile("bolts", ".apk").apply { deleteOnExit() }

    @Test fun noDownloadStartsWithoutAccess() {
        var fetched = false
        assertThrows(NoBackendException::class.java) {
            runBlocking { RetroArch.fetchAndInstall(apk, { false }, { fetched = true }) { } }
        }
        assertFalse(fetched)
    }

    @Test fun theApkGoesWhateverHappens() {
        val write = { apk.writeText("half an apk") }
        assertEquals("ok", runBlocking { RetroArch.fetchAndInstall(apk, { true }, write) { assertTrue(apk.exists()); "ok" } })
        assertFalse(apk.exists())
        assertThrows(IOException::class.java) { runBlocking { RetroArch.fetchAndInstall(apk, { true }, { write(); throw IOException() }) { } } }
        assertFalse(apk.exists())
        // Access lost during the download.
        assertThrows(IllegalStateException::class.java) { runBlocking { RetroArch.fetchAndInstall(apk, { true }, write) { error("no shell") } } }
        assertFalse(apk.exists())
    }
}
