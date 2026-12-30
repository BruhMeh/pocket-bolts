package com.brumeh.pocketbolts.screens

import android.content.pm.PackageInfo
import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.backup.BackupFiles
import com.brumeh.pocketbolts.backup.ImportResult
import com.brumeh.pocketbolts.backup.Section
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.WrittenRecord
import com.brumeh.pocketbolts.shaders.ShaderInstaller
import com.brumeh.pocketbolts.shell.ShellManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A settings file loaded over settings the person kept with Keep these: the real import and undo, on a fake shell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [FakeShell::class], instrumentedPackages = ["com.brumeh.pocketbolts.shell"])
class ImportOverKeptTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    private val saves = File(dir, "Saves").apply { mkdirs() }
    private val sort = "sort_savefiles_by_content_enable"
    private lateinit var retroArch: RetroArch
    private lateinit var files: BackupFiles

    /** An absolute path as retroarch.cfg holds it, without the PC's drive letter. */
    private fun File.inCfg() = absolutePath.substringAfter(':').replace('\\', '/')

    @Before fun start() {
        org.robolectric.shadows.ShadowEnvironment.addExternalDir("/storage/emulated/0")
        // All-files access: Robolectric runs the real check, on the app op.
        shadowOf(app.getSystemService(android.app.AppOpsManager::class.java))
            .setMode("android:manage_external_storage", android.os.Process.myUid(), app.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = RetroArch.PKG
            firstInstallTime = 1_700_000_000_000L
            applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = RetroArch.PKG }
        })
        FakeShell.on = true
        FakeShell.slow = ""
        FakeShell.commands.clear()
        FakeShell.cfg = "rgui_config_directory = \"${File(dir, "config").inCfg()}\"\nsavefile_directory = \"${saves.inCfg()}\"\n"
        val shell = ShellManager(app)
        runBlocking { shell.refresh() }
        retroArch = RetroArch(app, shell)
        files = BackupFiles(app, retroArch, ShaderInstaller(app, retroArch))
    }

    @After fun clean() { dir.deleteRecursively() }

    private fun cfg(key: String) = RetroArchCfg.parse(FakeShell.cfg)[key]
    private fun kept() = retroArch.kept()[WrittenRecord.CFG].orEmpty()

    /** Bolts wrote [bolts], the person changed it to [theirs] in RetroArch and chose Keep these. */
    private suspend fun keepTheirs(key: String, bolts: String, theirs: String) {
        retroArch.applyConfig(mapOf(key to bolts, "video_driver" to "vulkan"))
        FakeShell.cfg = RetroArchCfg.merge(FakeShell.cfg, mapOf(key to theirs))
        retroArch.keep(WrittenRecord.CFG, setOf(key))
    }

    private suspend fun load(settings: Map<String, String>, sections: Set<Section>, saved: List<String> = emptyList(), config: Map<String, String> = emptyMap()): ImportResult {
        val zip = File(dir, "settings.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put(Backup.MANIFEST, """{"app":"0.9.12","device":"x","created":"2026-01-01T00:00:00"}""")
            put(Backup.CFG, RetroArchCfg.merge("", settings))
            config.forEach { (path, text) -> put(Backup.CONFIG + path, text) }
            saved.forEach { put(Backup.SAVES + it, "save") }
        }
        return files.import(files.open(zip), sections) { _, _ -> }
    }

    @Test fun theFilesValueReplacesAKeptOneAndStaysKept() = runBlocking {
        keepTheirs("audio_latency", bolts = "128", theirs = "150")
        load(mapOf("audio_latency" to "200", "rewind_enable" to "true"), setOf(Section.SETTINGS))
        assertEquals("200", cfg("audio_latency"))
        assertEquals("true", cfg("rewind_enable"))
        assertEquals(setOf("audio_latency"), kept())
        // The next Apply changes only what is not kept.
        retroArch.applyConfig(mapOf("audio_latency" to "128", "rewind_enable" to "false"))
        assertEquals("200", cfg("audio_latency"))
        assertEquals("false", cfg("rewind_enable"))
    }

    @Test fun undoBringsBackTheValueAndTheMark() = runBlocking {
        keepTheirs("audio_latency", bolts = "128", theirs = "150")
        val before = retroArch.written.load()
        load(mapOf("audio_latency" to "200"), setOf(Section.SETTINGS))
        // Use Bolts' values after the import takes the mark away.
        retroArch.applyConfig(mapOf("audio_latency" to "128"), taken = setOf("audio_latency"))
        assertEquals(emptySet<String>(), kept())
        assertEquals(emptyList<String>(), files.undoLastImport())
        assertEquals("150", cfg("audio_latency"))
        assertEquals("the marks and what Bolts wrote last, as before the import", before, retroArch.written.load())
        retroArch.applyConfig(mapOf("audio_latency" to "128"))
        assertEquals("150", cfg("audio_latency"))
    }

    /** Undo right after the import, nothing pressed between. */
    @Test fun undoAtOnceBringsBackTheValueAndTheMark() = runBlocking {
        keepTheirs("audio_latency", bolts = "128", theirs = "150")
        val before = retroArch.written.load()
        load(mapOf("audio_latency" to "200"), setOf(Section.SETTINGS))
        files.undoLastImport()
        assertEquals("150", cfg("audio_latency"))
        assertEquals(before, retroArch.written.load())
    }

    @Test fun importedSavesAreFoundThoughTheirSortingWasKept() = runBlocking {
        keepTheirs(sort, bolts = "true", theirs = "false")
        File(saves, "mGBA").mkdirs(); File(saves, "mGBA/Old.srm").writeText("old")
        // Only the saves are chosen: their sorting comes with them.
        val r = load(mapOf(sort to "true"), setOf(Section.SAVES), saved = listOf("gba/mGBA/New.srm"))
        assertEquals("RetroArch looks where the file's saves are", "true", cfg(sort))
        assertEquals("save", File(saves, "gba/mGBA/New.srm").readText())
        assertEquals("the device's own save, out of sight now, is counted", 1, r.outOfSight?.count)
        assertEquals(setOf(sort), kept())
        files.undoLastImport()
        assertEquals("false", cfg(sort))
        assertEquals("old", File(saves, "mGBA/Old.srm").readText())
        assertEquals(false, File(saves, "gba/mGBA/New.srm").exists())
        assertEquals(setOf(sort), kept())
    }

    @Test fun withoutSavesAKeptSortingStaysWhereSavesAre() = runBlocking {
        keepTheirs(sort, bolts = "true", theirs = "false")
        File(saves, "mGBA").mkdirs(); File(saves, "mGBA/Old.srm").writeText("old")
        val r = load(mapOf(sort to "true"), setOf(Section.SETTINGS))
        assertEquals("false", cfg(sort))
        assertNull(r.outOfSight)
    }

    /** Bolts wrote nothing here yet: after the undo a value that is the person's is not taken for Bolts' own. */
    @Test fun undoWithNothingRecordedBeforeLeavesNoRecord() = runBlocking {
        FakeShell.cfg = RetroArchCfg.merge(FakeShell.cfg, mapOf("audio_latency" to "200"))
        load(mapOf("audio_latency" to "200", "video_driver" to "vulkan"), setOf(Section.SETTINGS))
        files.undoLastImport()
        assertEquals(emptyMap<String, Any>(), retroArch.written.load().files)
    }

    @Test fun undoBringsBackACoreFileWithItsMark() = runBlocking {
        val path = "mGBA/mGBA.opt"
        val f = File(dir, "config/$path").apply { parentFile!!.mkdirs(); writeText("crop = \"mine\"\n") }
        retroArch.keep(path, setOf("crop"))
        retroArch.keep("Snes9x/Snes9x.opt", setOf("other"))
        load(emptyMap(), setOf(Section.FILES), config = mapOf(path to "crop = \"file\"\n"))
        assertEquals("crop = \"file\"\n", f.readText())
        // Looks' own page writes both and takes the marks; only the imported file comes back.
        retroArch.written.unkeep()
        files.undoLastImport()
        assertEquals("crop = \"mine\"\n", f.readText())
        assertEquals(mapOf(path to setOf("crop")), retroArch.kept())
    }

    @Test fun signInsAreNeverRecordedOrLogged() = runBlocking {
        val secret = mapOf("netplay_password" to "s3cret", "webdav_password" to "s3cret", "cheevos_token" to "s3cret")
        // As an older version recorded them.
        File(app.filesDir, "written.json").writeText("""{"installTime":1700000000000,"files":{"retroarch.cfg":{"netplay_password":"s3cret"}}}""")
        load(secret, setOf(Section.SIGN_INS))
        assertEquals("s3cret", cfg("webdav_password"))
        for (name in listOf("written.json", "last-import.json")) assertEquals(name, false, "s3cret" in File(app.filesDir, name).readText())
    }

    /** Saves "default" here: the file's saves are skipped, so its sorting is not taken either. */
    @Test fun skippedSavesBringNoSorting() = runBlocking {
        keepTheirs(sort, bolts = "true", theirs = "false")
        FakeShell.cfg = RetroArchCfg.merge(FakeShell.cfg, mapOf("savefile_directory" to "default"))
        val r = load(mapOf(sort to "true"), setOf(Section.SAVES), saved = listOf("gba/mGBA/New.srm"))
        assertEquals("the saves were skipped", 1, r.notes.size)
        assertEquals("false", cfg(sort))
    }
}
