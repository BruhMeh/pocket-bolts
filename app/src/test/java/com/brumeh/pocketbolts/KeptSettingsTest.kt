package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.KeptFile
import com.brumeh.pocketbolts.emulators.KeptFileOps
import com.brumeh.pocketbolts.emulators.KeptSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeptSettingsTest {
    /** Files in memory; a path in [failing] cannot be written. */
    private class Disk : KeptFileOps {
        val files = mutableMapOf<String, String>()
        val failing = mutableSetOf<String>()
        override suspend fun exists(path: String, root: Boolean) = path in files
        override suspend fun copy(from: String, to: String, root: Boolean, own: Boolean): Boolean {
            if (to in failing) return false
            files[to] = files[from] ?: return false
            return true
        }
        override suspend fun delete(path: String, root: Boolean): Boolean { files.remove(path); return true }
    }

    private val disk = Disk()
    private val prefs = mutableMapOf<String, String>()
    private val kept = KeptSettings("/kept", disk, { prefs[it] }, { k, v -> if (v == null) prefs.remove(k) else prefs[k] = v })
    private val ini = "/sdcard/Android/data/org.ppsspp.ppsspp/files/PSP/SYSTEM/ppsspp.ini"
    private val prefsXml = "/data/data/xyz.armsx2/shared_prefs/ARMSX2.xml"

    @Test
    fun firstChangeKeepsSecondDoesNot() = runBlocking {
        disk.files[ini] = "mine"
        kept.keep("PPSSPP", 1, ini, root = false)
        disk.files[ini] = "bolts 1"
        kept.keep("PPSSPP", 1, ini, root = false)
        disk.files[ini] = "bolts 2"
        assertEquals(listOf(KeptFile(ini, root = false, had = true)), kept.files("PPSSPP", 1))
        kept.restore("PPSSPP", 1)
        assertEquals("mine", disk.files[ini])
        // Used up: the copy is gone and nothing is offered any more.
        assertEquals(listOf(ini), disk.files.keys.toList())
        assertTrue(kept.files("PPSSPP", 1).isEmpty())
    }

    @Test
    fun anExistingCopyIsNeverOverwritten() = runBlocking {
        disk.files[ini] = "mine"
        kept.keep("PPSSPP", 1, ini, root = false)
        // Bolts' own data cleared, the copy left: the next change must not replace it with Bolts' file.
        prefs.clear()
        disk.files[ini] = "bolts"
        kept.keep("PPSSPP", 1, ini, root = false)
        kept.restore("PPSSPP", 1)
        assertEquals("mine", disk.files[ini])
    }

    @Test
    fun aFileBoltsCreatedIsDeletedOnRestore() = runBlocking {
        val profile = "/sdcard/ARMSX2/inputprofiles/Bolts.pad.json"
        kept.keep("ARMSX2", 1, profile, root = false)
        disk.files[profile] = "bolts"
        kept.restore("ARMSX2", 1)
        assertFalse(profile in disk.files)
    }

    @Test
    fun allOrNoneLeavesEveryCopyAfterAFailure() = runBlocking {
        disk.files[ini] = "mine ini"
        disk.files[prefsXml] = "mine prefs"
        kept.keep("X", 1, ini, root = false)
        kept.keep("X", 1, prefsXml, root = true)
        disk.files[ini] = "bolts ini"
        disk.files[prefsXml] = "bolts prefs"
        disk.failing += prefsXml
        assertTrue(runCatching { kept.restore("X", 1) }.isFailure)
        // Still offered, both copies there: the next try puts both back.
        assertEquals(2, kept.files("X", 1).size)
        disk.failing.clear()
        kept.restore("X", 1)
        assertEquals("mine ini", disk.files[ini])
        assertEquals("mine prefs", disk.files[prefsXml])
    }

    @Test
    fun aMissingCopyStopsBeforeAnyWrite() = runBlocking {
        disk.files[ini] = "mine ini"
        disk.files[prefsXml] = "mine prefs"
        kept.keep("X", 1, ini, root = false)
        kept.keep("X", 1, prefsXml, root = true)
        disk.files[ini] = "bolts ini"
        disk.files.keys.filter { it.startsWith("/kept/") && it.endsWith("ARMSX2.xml") }.forEach { disk.files.remove(it) }
        assertTrue(runCatching { kept.restore("X", 1) }.isFailure)
        assertEquals("bolts ini", disk.files[ini])
    }

    @Test
    fun aReinstalledEmulatorHasNoCopy() = runBlocking {
        disk.files[ini] = "mine"
        kept.keep("PPSSPP", 1, ini, root = false)
        assertTrue(kept.files("PPSSPP", 2).isEmpty())
        // Its first change after the reinstall keeps the file as it is then, not the old copy.
        disk.files[ini] = "fresh"
        kept.keep("PPSSPP", 2, ini, root = false)
        disk.files[ini] = "bolts"
        kept.restore("PPSSPP", 2)
        assertEquals("fresh", disk.files[ini])
    }

    @Test
    fun keepFailingThrows() = runBlocking {
        disk.files[ini] = "mine"
        disk.failing += disk.files.keys.map { "/kept/PPSSPP/" + java.net.URLEncoder.encode(it, "UTF-8") }
        assertTrue(runCatching { kept.keep("PPSSPP", 1, ini, root = false) }.isFailure)
        assertTrue(kept.files("PPSSPP", 1).isEmpty())
    }

    @Test
    fun linesRoundTrip() {
        val f = KeptFile("/data/data/a b/x.xml", root = true, had = false)
        assertEquals(f, KeptSettings.decode(KeptSettings.encode(f)))
    }
}
