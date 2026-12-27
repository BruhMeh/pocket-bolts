package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.ArmsxPrefsRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ArmsxRestoreZipTest {
    @get:Rule val tmp = TemporaryFolder()

    private val manifest = """{"schemaVersion":1,"package":"com.armsx2","versionName":"3.0.6"}"""
    private val prefs = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name="touch.visibilityMode" value="11" /></map>"""

    private fun backup(vararg entries: Pair<String, String>): File = tmp.newFile().also { f ->
        ZipOutputStream(f.outputStream()).use { z -> for ((name, text) in entries) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
    }

    private fun read(f: File) = ZipFile(f).use { z -> z.entries().toList().associate { it.name to z.getInputStream(it).reader().readText() } }

    @Test fun keepsTheManifestAndOnlyTheEditedPrefs() {
        val out = File(tmp.root, "ours.zip")
        ArmsxPrefsRoute.restoreZip(backup("armsx2-backup.json" to manifest, "prefs/ARMSX2.xml" to prefs, "files/sstates/a.p2s" to "x"), out) { it.replace("\"11\"", "\"0\"") }
        assertEquals(mapOf("armsx2-backup.json" to manifest, "prefs/ARMSX2.xml" to prefs.replace("\"11\"", "\"0\"")), read(out))
    }

    @Test fun aBackupWithoutManifestGivesOnlyThePrefs() {
        val out = File(tmp.root, "ours.zip")
        ArmsxPrefsRoute.restoreZip(backup("prefs/ARMSX2.xml" to prefs), out) { it }
        assertEquals(mapOf("prefs/ARMSX2.xml" to prefs), read(out))
    }
}
