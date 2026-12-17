package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.CardLead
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

    @Test fun focusNeverLandsOnADisabledInstall() {
        fun lead(installed: Boolean, current: Boolean, store: Boolean, hasShell: Boolean) = CardLead.of(installed, current, store, hasShell)
        assertEquals(CardLead.INSTALL, lead(installed = false, current = false, store = false, hasShell = true))
        assertEquals(CardLead.INSTALL, lead(installed = true, current = false, store = false, hasShell = true))
        assertEquals(CardLead.REASON, lead(installed = false, current = false, store = false, hasShell = false))
        assertEquals(CardLead.OPEN, lead(installed = true, current = false, store = false, hasShell = false))
        for (shell in listOf(true, false)) {
            assertEquals(CardLead.OPEN, lead(installed = true, current = true, store = false, hasShell = shell))
            assertEquals(CardLead.STORE, lead(installed = false, current = false, store = true, hasShell = shell))
            assertEquals(CardLead.STORE, lead(installed = true, current = false, store = true, hasShell = shell))
        }
    }
}
