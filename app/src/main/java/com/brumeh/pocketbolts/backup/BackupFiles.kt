package com.brumeh.pocketbolts.backup

import com.brumeh.pocketbolts.R
import android.content.Context
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.controls.connectedPads
import com.brumeh.pocketbolts.folders.Folders
import com.brumeh.pocketbolts.retroarch.CantKeep
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.moveOrCopy
import com.brumeh.pocketbolts.retroarch.moveOver
import com.brumeh.pocketbolts.retroarch.setAside
import com.brumeh.pocketbolts.retroarch.writeSafely
import com.brumeh.pocketbolts.shaders.ShaderInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.OutputStream
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** What an import changed, so it can be undone. */
@Serializable
internal data class ImportLog(
    val files: List<Written> = emptyList(),
    val prefs: Map<String, JsonPrimitive> = emptyMap(),
    /** Only files an undo left as they were: retroarch.cfg and the choices were already put back. */
    val filesOnly: Boolean = false,
    /** Looks' run count at the import (null: an older log), and whether Looks was applied before it. */
    val looksRuns: Int? = null,
    val looksBefore: Boolean = false,
    /** What Bolts had written last and the keys kept, at the import (null: an older log). */
    val record: com.brumeh.pocketbolts.retroarch.WrittenRecord? = null,
)

/**
 * A file an import wrote. [keptAs]: the exact name the file that was there was set aside under, by this import ([madeCopy])
 * or a copy that already held its bytes; [sha]: SHA-256 of the bytes written. A log from an older version has only
 * [kept] (the file that was there is the first copy).
 */
@Serializable
internal data class Written(
    val path: String,
    val kept: Boolean,
    val wasThere: Boolean,
    val keptAs: String? = null,
    val madeCopy: Boolean = false,
    val sha: String? = null,
)

/** The files side of an import and its undo. */
internal object ImportFiles {
    /**
     * Writes [bytes] to [dir]/[path], setting a different file already there aside first. Null when nothing was written.
     * Throws [CantKeep] (nothing written) when the file there could not be kept.
     */
    fun write(dir: File, path: String, bytes: ByteArray, keep: (File, File) -> Boolean = ::moveOrCopy): Written? {
        val out = File(dir, path)
        // Zip slip: never write outside dir.
        if (!out.canonicalPath.startsWith(dir.canonicalPath + File.separator)) return null
        val wasThere = out.exists()
        if (wasThere && out.readBytes().contentEquals(bytes)) return null
        val aside = writeSafely(out, bytes, theirs = true, keep = keep)
        return Written(out.path, aside != null, wasThere, aside?.copy?.path, aside?.made == true, sha(bytes))
    }

    /**
     * Puts back the files [files] wrote: the person's own come back from the name they were kept under, new ones go. A file
     * changed since the import (a save played on), or any file under a log with no hashes (an older version), is kept as a
     * copy first, never deleted. The person's copy replaces the file in one move; nothing is deleted before. Returns the
     * files left as they were because a copy could not be made or put back.
     */
    fun undo(files: List<Written>, move: (File, File) -> Boolean = ::moveOver): List<Written> {
        val left = mutableListOf<Written>()
        for (w in files) {
            val f = File(w.path)
            val changed = f.isFile && (w.sha == null || sha(f.readBytes()) != w.sha)
            val older = when {
                w.keptAs != null -> File(w.keptAs)
                w.kept -> Marks.kept(f)
                else -> null
            }?.takeIf { it.isFile }
            if (older == null) {
                // Its copy is gone, or an older version wrote over it while a copy held the first name: left as is.
                if (w.wasThere) continue
                if (changed && runCatching { setAside(f) }.isFailure) { left += w; continue }
                f.delete()
                continue
            }
            // What changed is kept as a checked copy; f itself stays until the person's copy replaces it.
            val kept = if (changed) runCatching { setAside(f) { a, b -> moveOrCopy(a, b) { _, _ -> false } } } else Result.success(null)
            if (kept.isFailure) { left += w; continue }
            val aside = kept.getOrNull()
            // A copy that held these bytes before the import stays; one the import made (or an older version's) is used up.
            if (!putBack(older, f, consume = w.keptAs == null || w.madeCopy, move)) {
                aside?.takeIf { it.made }?.copy?.delete()
                left += w
            }
        }
        return left
    }

    /** [from]'s bytes in place of [to]: [from] moved over it ([consume]), else a checked copy beside it moved over it. */
    private fun putBack(from: File, to: File, consume: Boolean, move: (File, File) -> Boolean): Boolean {
        if (consume && move(from, to)) return true
        val tmp = File(to.path + Marks.TEMP)
        val want = from.readBytes()
        val ok = runCatching { tmp.writeBytes(want); tmp.readBytes().contentEquals(want) && move(tmp, to) }.getOrDefault(false)
        if (!ok) tmp.delete() else if (consume) from.delete()
        return ok
    }

    /** How many of [files] changed since the import; null when the log has no hashes (an older version). */
    fun changed(files: List<Written>): Int? =
        if (files.any { it.sha == null }) null else files.count { w -> File(w.path).let { it.isFile && sha(it.readBytes()) != w.sha } }

    fun sha(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** A settings file opened for import: what it holds, per section, in words. */
data class BackupPreview(
    val file: File,
    val manifest: Manifest,
    val sections: Map<Section, String>,
    /** The file's controller profiles fit none of this device's pads; names this device's pad. */
    val otherPad: String? = null,
    /** This device's saves and states RetroArch would stop seeing if Saves and states is imported. */
    val outOfSight: Backup.OutOfSight? = null,
)

/**
 * What an import did, for its result: [notes] (what was skipped), [copies] files set aside as copies in the folders
 * [copiedIn], the device's files it put [outOfSight], and whether it brought a [frame] (drawn only by Looks).
 */
data class ImportResult(
    val notes: List<String>,
    val copies: Int = 0,
    val copiedIn: List<String> = emptyList(),
    val outOfSight: Backup.OutOfSight? = null,
    val frame: Boolean = false,
)

/** Writes and reads settings files (zip). Needs all-files access, which RetroArch.grantOwnStorage gives. */
class BackupFiles(private val context: Context, private val retroArch: RetroArch, private val shaders: ShaderInstaller) {
    private val prefs = context.getSharedPreferences("setup", 0)
    private val logFile = File(context.filesDir, "last-import.json")

    fun canUndo() = logFile.exists()

    /** Files the last import wrote that changed since; null when its log has no hashes. */
    fun changedSinceImport(): Int? = json.decodeFromString(ImportLog.serializer(), logFile.readText()).files.let(ImportFiles::changed)

    /**
     * Writes the settings file to the stream [open] gives. Everything that can fail without writing runs first; the
     * stream (which empties a file the person chose to replace) is opened only just before the first entry.
     */
    suspend fun export(open: () -> OutputStream, full: Boolean, signIns: Boolean) {
        retroArch.grantOwnStorage()
        val cfg = retroArch.readConfig()
        val values = RetroArchCfg.parse(cfg)
        val configDir = File(retroArch.configDir())
        val autoconfig = retroArch.ownAutoconfig()
        withContext(Dispatchers.IO) {
            ZipOutputStream(open().buffered()).use { z ->
                fun put(name: String, bytes: ByteArray) {
                    z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry()
                }
                fun putTree(prefix: String, dir: File, bytes: (File) -> ByteArray? = { it.readBytes() }, keep: (File) -> Boolean) =
                    dir.walkTopDown().filter { it.isFile && keep(it) && !Marks.isKept(it.name) && !Marks.isTemp(it.name) }.forEach { f ->
                        bytes(f)?.let { put(prefix + f.relativeTo(dir).invariantSeparatorsPath, it) }
                    }
                val manifest = Manifest(
                    app = BuildConfig.VERSION_NAME,
                    device = Backup.thisDeviceName(context),
                    created = LocalDateTime.now().withNano(0).toString(),
                    prefs = Backup.exportPrefs(prefs.all),
                )
                put(Backup.MANIFEST, json.encodeToString(Manifest.serializer(), manifest).toByteArray())
                put(Backup.CFG, Backup.exportCfg(cfg, signIns).toByteArray())
                putTree(Backup.CONFIG, configDir, { f -> if (f.name.endsWith(".cfg")) Backup.portableConfig(f.readText())?.toByteArray() else f.readBytes() }) { Backup.isConfigFile(it.name) }
                autoconfig.forEach { (name, text) -> put(Backup.AUTOCONFIG + name, text.toByteArray()) }
                if (full) {
                    // "default" (unset) saves live next to the games: nothing of ours to take.
                    // RetroArch's own folder kept at the folders question stays "default" in its cfg: Bolts' saved folder names it.
                    Backup.saveFolder("savefile_directory", values["savefile_directory"], prefs.getString("saves", null))?.let { putTree(Backup.SAVES, File(it)) { true } }
                    Backup.saveFolder("savestate_directory", values["savestate_directory"], prefs.getString("states", null))?.let { putTree(Backup.STATES, File(it)) { true } }
                }
            }
        }
    }

    suspend fun open(file: File): BackupPreview = withContext(Dispatchers.IO) {
        ZipFile(file).use { zip ->
            val manifest = zip.getEntry(Backup.MANIFEST)?.let { json.decodeFromString(Manifest.serializer(), zip.text(it)) }
                ?: throw com.brumeh.pocketbolts.NotSettingsFile()
            val cfg = zip.getEntry(Backup.CFG)?.let { zip.text(it) }.orEmpty()
            val keys = RetroArchCfg.parse(cfg)
            val names = zip.entries().toList().filter { !it.isDirectory }.map { it.name }
            fun count(prefix: String) = names.count { it.startsWith(prefix) }
            val sd = sdCard()
            val profiles = names.filter { it.startsWith(Backup.AUTOCONFIG) }.map { zip.text(zip.getEntry(it)) }
            val here = connectedPads()
            val sections = buildMap {
                keys.keys.count { Backup.sectionOf(it) == Section.SETTINGS }.takeIf { it > 0 }?.let { put(Section.SETTINGS, context.resources.getQuantityString(R.plurals.backup_n_settings, it, it)) }
                val pads = profiles.map { RetroArchCfg.parse(it)["input_device"] ?: "a controller" }
                if (pads.isNotEmpty() || keys.keys.any { Backup.sectionOf(it) == Section.CONTROLS }) {
                    put(Section.CONTROLS, pads.joinToString().ifEmpty { context.getString(R.string.backup_hotkeys_only) })
                }
                Backup.FOLDER_KEYS.mapNotNull { k -> keys[k]?.let { "${label(k)}: ${Backup.remap(it, sd)}" } }
                    .takeIf { it.isNotEmpty() }?.let { put(Section.FOLDERS, it.joinToString("\n")) }
                count(Backup.CONFIG).takeIf { it > 0 }?.let { put(Section.FILES, context.resources.getQuantityString(R.plurals.backup_n_files, it, it)) }
                if (count(Backup.SAVES) + count(Backup.STATES) > 0) put(Section.SAVES, context.getString(R.string.backup_saves_states, count(Backup.SAVES), count(Backup.STATES)))
                if (keys.keys.any { Backup.sectionOf(it) == Section.SIGN_INS }) put(Section.SIGN_INS, context.getString(R.string.backup_signins_detail))
            }
            val cfgNow = runCatching { RetroArchCfg.parse(retroArch.readConfig()) }.getOrNull()
            val hidden = cfgNow?.let(::inFolders)?.let { Backup.outOfSight(keys, Backup.brings(names, saves = true, it), it) { d -> Folders.countFiles(d) } }
            BackupPreview(file, manifest, sections, here.firstOrNull()?.name?.takeIf { Backup.padsDiffer(profiles, here) }, hidden)
        }
    }

    /**
     * Imports [sections] of [preview]. Files already here are set aside first ([setAside]); one that
     * can't be is skipped and named in the notes. retroarch.cfg keeps its first backup, so the
     * checklist's Restore still works. Returns what it did ([ImportResult]).
     */
    suspend fun import(preview: BackupPreview, sections: Set<Section>, onProgress: (String, Float?) -> Unit): ImportResult {
        val notes = mutableListOf<String>()
        var copies = 0
        val copiedIn = linkedSetOf<String>()
        var hidden: Backup.OutOfSight? = null
        var frame = false
        retroArch.grantOwnStorage()
        retroArch.snapshotConfig()
        val record = withContext(Dispatchers.IO) { retroArch.recordNow() }
        val written = mutableListOf<Written?>()
        val prefsBefore = Backup.exportPrefs(prefs.all)
        val frameBefore = prefs.all["frame_style"]
        val looksRuns = prefs.getInt(com.brumeh.pocketbolts.ui.ExtrasViewModel.KEY_LOOKS_RUNS, 0)
        val looksBefore = prefs.getBoolean("looks_applied", false)
        val sd = sdCard()
        // A copy made of a file already here is counted, with the top folder it sits in (saves, states, RetroArch's config).
        fun writeKeeping(dir: File, path: String, bytes: ByteArray): Written? =
            try { ImportFiles.write(dir, path, bytes)?.also { if (it.madeCopy) { copies++; copiedIn += dir.path } } }
            catch (e: CantKeep) { notes += context.getString(R.string.backup_not_kept, path); null }
        // Logged even when the import stops half way, so what it did can still be undone.
        try { ZipFile(preview.file).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory }
            val values = Backup.importValues(zip.getEntry(Backup.CFG)?.let { zip.text(it) }.orEmpty(), sections, sd).toMutableMap()

            if (Section.FOLDERS in sections) {
                val roms = values["rgui_browser_directory"]
                val dirs = listOfNotNull(values["system_directory"], values["savefile_directory"], values["savestate_directory"]) +
                    (roms?.let { r -> Catalog.systems.map { "$r/${it.id}" }.distinct() } ?: emptyList())
                if (dirs.isNotEmpty()) retroArch.createFolders(dirs)
            }
            val model = runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(context)?.id }.getOrNull()
            var padsLeft = true
            if (Section.CONTROLS in sections) {
                val all = entries.filter { it.name.startsWith(Backup.AUTOCONFIG) }
                    .associate { it.name.substringAfter('/') to zip.text(it) }
                val pads = Backup.padsFor(all, model)
                padsLeft = all.isEmpty() || pads.isNotEmpty()
                if (pads.isNotEmpty()) {
                    onProgress(context.getString(R.string.progress_pad_profiles), null)
                    values += retroArch.installAutoconfig(pads)
                }
            }
            // A file from an older Bolts turns the automatic load on again where it is off (Setup asks then); where it is on now
            // or kept on, the file's value never turns it off unasked.
            val cfgNow = RetroArchCfg.parse(retroArch.readConfig())
            // The sorting of saves and states too: a file's value never hides the saves already in the folder the import keeps,
            // unless the import brings saves (or states) itself, laid out by the file's own value.
            val brings = Backup.brings(entries.map { it.name }, Section.SAVES in sections, inFolders(cfgNow + values.filterKeys { it in com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.values }))
            val fileCfg = RetroArchCfg.parse(zip.getEntry(Backup.CFG)?.let { zip.text(it) }.orEmpty())
            // Their sorting comes with them even when the file's settings are not chosen.
            val sorting = fileCfg.filterKeys { it in brings }
            // Counted before anything is written: the device's own files that the new sorting hides.
            hidden = withContext(Dispatchers.IO) { Backup.outOfSight(fileCfg, brings, inFolders(cfgNow)) { Folders.countFiles(it) } }
            val auto = withContext(Dispatchers.IO) {
                com.brumeh.pocketbolts.retroarch.SortKeys.respect(
                    com.brumeh.pocketbolts.retroarch.AutoLoad.respect(values + sorting, prefs.getBoolean(com.brumeh.pocketbolts.retroarch.AutoLoad.KEEP, false), cfgNow),
                    cfgNow + values.filterKeys { it in com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.values }, brings,
                ) { Folders.countFiles(it) }
            }
            // Loading a file is the person's choice: its values replace kept ones too, and those stay kept.
            if (auto.isNotEmpty()) retroArch.applyConfig(auto, overKept = true)

            if (Section.FILES in sections) {
                val configDir = File(retroArch.configDir())
                val files = entries.filter { it.name.startsWith(Backup.CONFIG) }
                // Without the file's settings this device's Looks stay: so do the frames in the system files.
                val framed = if (Section.SETTINGS in sections) emptySet() else com.brumeh.pocketbolts.looks.ScreenFit.allPaths()
                withContext(Dispatchers.IO) {
                    files.forEach {
                        val path = it.name.removePrefix(Backup.CONFIG)
                        val bytes = if (path !in framed) zip.bytes(it)
                            else Backup.keepFrame(File(configDir, path).takeIf(File::isFile)?.readText(), zip.text(it)).toByteArray()
                        written += writeKeeping(configDir, path, bytes)
                    }
                }
                val needsPacks = files.any { it.name.endsWith(".slangp") && "shaders_slang" in zip.text(it) }
                if (needsPacks && !shaders.packsInstalled()) shaders.installPacks(onProgress)
                withContext(Dispatchers.IO) { shaders.writeOwnPresets() }
            }
            if (Section.SAVES in sections) {
                for ((prefix, key) in listOf(Backup.SAVES to "savefile_directory", Backup.STATES to "savestate_directory")) {
                    val part = entries.filter { it.name.startsWith(prefix) }
                    if (part.isEmpty()) continue
                    val dir = Backup.saveFolder(key, retroArch.cfgPath(key), prefs.getString(if (key == "savefile_directory") "saves" else "states", null))
                    if (dir == null) {
                        notes += context.getString(R.string.backup_skipped, label(key))
                        continue
                    }
                    onProgress(context.getString(R.string.progress_copying, label(key)), null)
                    withContext(Dispatchers.IO) { part.forEach { written += writeKeeping(File(dir), it.name.removePrefix(prefix), zip.bytes(it)) } }
                }
            }
            val chosen = Backup.fitPrefs(Backup.importPrefs(preview.manifest.prefs, sections, sd), model, padsLeft)
            putPrefs(chosen)
            frame = Backup.bringsFrame(chosen)
        } } finally {
            withContext(Dispatchers.IO) {
                logFile.writeText(json.encodeToString(ImportLog.serializer(), ImportLog(written.filterNotNull(), prefsBefore, looksRuns = looksRuns, looksBefore = looksBefore, record = record)))
            }
            if (Section.SETTINGS in sections) framesToDraw(frameBefore)
        }
        return ImportResult(notes, copies, copiedIn.toList(), hidden, frame)
    }

    /**
     * Puts back what the last import changed: retroarch.cfg, the files it wrote ([ImportFiles.undo])
     * and this app's choices. Returns the names of files left as they were. Controller
     * profiles stay in their folder: the restored cfg no longer points at it unless it did before. When Looks ran after
     * the import, its files were drawn for the imported choices: [looks] then draws them again for the choices put back
     * (true), or takes them away when Looks was never applied before the import (false). That runs last; if it fails, the
     * undo still counts and Setup shows Looks as not done.
     */
    suspend fun undoLastImport(looks: suspend (redraw: Boolean) -> Unit = {}): List<String> {
        retroArch.grantOwnStorage()
        val log = json.decodeFromString(ImportLog.serializer(), logFile.readText())
        val left = withContext(Dispatchers.IO) { ImportFiles.undo(log.files) }
        if (!log.filesOnly) {
            retroArch.restoreSnapshot(log.record, log.files.filter { it !in left }.map { it.path }.toSet())
            val frameBefore = prefs.all["frame_style"]
            prefs.edit().apply { prefs.all.keys.filter { Backup.prefSection(it) != null }.forEach { remove(it) } }.apply()
            putPrefs(log.prefs)
            framesToDraw(frameBefore)
            if (log.looksRuns != null && prefs.getInt(com.brumeh.pocketbolts.ui.ExtrasViewModel.KEY_LOOKS_RUNS, 0) != log.looksRuns) {
                val drawn = try { looks(log.looksBefore); true } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    android.util.Log.w("Backup", "Looks not drawn again after undo", e)
                    false
                }
                // Drawn again: Looks as it was before the import. Failed: not done, as before this step.
                prefs.edit().putBoolean("looks_applied", drawn && log.looksBefore).apply()
            } else if (log.looksRuns != null && left.isEmpty()) {
                // Looks did not run since and every file is back: its frames are the ones drawn before the import.
                prefs.edit().putBoolean("looks_applied", log.looksBefore).apply()
            }
        }
        // While a file is left, the log keeps only those, so undo can be tried again.
        withContext(Dispatchers.IO) {
            if (left.isEmpty()) logFile.delete() else logFile.writeText(json.encodeToString(ImportLog.serializer(), ImportLog(left, filesOnly = true)))
        }
        return left.map { File(it.path).name }
    }

    /** [cfg] with the folders saves and states are really in ([Backup.saveFolder]); a kind with none has no key. */
    private fun inFolders(cfg: Map<String, String>) = cfg - com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.values.toSet() +
        com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.values.mapNotNull { k ->
            Backup.saveFolder(k, cfg[k]?.trim(), prefs.getString(if (k == "savefile_directory") "saves" else "states", null))?.let { k to it }
        }

    /** Frames are drawn for this panel and never travel: Setup and Looks then ask for Looks again. */
    private fun framesToDraw(before: Any?) {
        if (Backup.framesToDraw(before, prefs.all)) prefs.edit().putBoolean("looks_applied", false).apply()
    }

    private fun putPrefs(values: Map<String, JsonPrimitive>) = prefs.edit().apply {
        values.forEach { (k, v) ->
            when {
                v.isString -> putString(k, v.content)
                v.content == "true" || v.content == "false" -> putBoolean(k, v.content.toBoolean())
                else -> v.content.toIntOrNull()?.let { putInt(k, it) }
            }
        }
    }.apply()

    private fun sdCard() = Folders.volumes(context).firstOrNull { it.removable }?.path

    private fun label(key: String) = context.getString(
        when (key) {
            "system_directory" -> R.string.step_bios
            "savefile_directory" -> R.string.label_saves
            "savestate_directory" -> R.string.label_states
            else -> R.string.label_games
        },
    )

    private fun ZipFile.bytes(e: ZipEntry) = getInputStream(e).use { it.readBytes() }
    private fun ZipFile.text(e: ZipEntry) = bytes(e).decodeToString()

    private companion object {
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    }
}
