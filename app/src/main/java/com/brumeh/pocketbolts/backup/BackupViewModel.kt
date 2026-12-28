package com.brumeh.pocketbolts.backup

import com.brumeh.pocketbolts.R
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.shaders.ShaderInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class BackupUi(
    /** Saves and states too. */
    val full: Boolean = false,
    val signIns: Boolean = false,
    val preview: BackupPreview? = null,
    val chosen: Set<Section> = emptySet(),
    val busy: String? = null,
    val progress: Float? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    /** The busy line and the error show in the Save card, else where the file is loaded. */
    val inSave: Boolean = false,
    /** The last import can be undone. */
    val canUndo: Boolean = false,
    /** Files the last import wrote that changed since (kept as copies on undo); null when unknown (an older log). */
    val undoChanged: Int? = null,
    /** What the last export or import did, in words. */
    val done: String? = null,
    /** What the last import left to the person (files out of sight, frames to draw), in amber under [done]. */
    val warn: List<String> = emptyList(),
)

/**
 * After a failed export: delete the file only when it is ours to have broken: it came empty from the picker
 * ([wasEmpty]), or it was opened for writing ([opened]), which empties it. A file with content never opened stays.
 */
fun deleteAfterFailure(wasEmpty: Boolean, opened: Boolean) = wasEmpty || opened

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val files = BackupFiles(app, retroArch, ShaderInstaller(app, retroArch))
    private val resolver = app.contentResolver
    /** The opened file, copied here: a zip needs random access. */
    private val incoming = File(app.cacheDir, "import.zip")

    private val _ui = MutableStateFlow(BackupUi(canUndo = files.canUndo()))
    val ui: StateFlow<BackupUi> = _ui.asStateFlow()

    fun setFull(full: Boolean) = _ui.update { it.copy(full = full, signIns = it.signIns && full, done = null, error = null) }

    fun setSignIns(on: Boolean) = _ui.update { it.copy(signIns = on && it.full, done = null, error = null) }

    /**
     * Writes the settings file to [uri]: a new empty file from the picker, or one the person chose to replace. A failure
     * deletes only a file left broken ([deleteAfterFailure]); an old backup never opened stays whole.
     */
    fun export(uri: Uri, full: Boolean, signIns: Boolean) = run(getApplication<Application>().getString(R.string.busy_saving_settings), inSave = true) {
        val wasEmpty = withContext(Dispatchers.IO) {
            runCatching { resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> c.moveToFirst() && !c.isNull(0) && c.getLong(0) == 0L } }
                .getOrNull() == true
        }
        var opened = false
        try {
            files.export({ readable { resolver.openOutputStream(uri, "wt") }.also { opened = true } }, full, signIns)
        } catch (e: Exception) {
            if (deleteAfterFailure(wasEmpty, opened)) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { runCatching { android.provider.DocumentsContract.deleteDocument(resolver, uri) } }
            }
            throw e
        }
        _ui.update { it.copy(done = getApplication<Application>().getString(R.string.backup_saved_done)) }
    }

    fun open(uri: Uri) = run(getApplication<Application>().getString(R.string.busy_reading_file)) {
        withContext(Dispatchers.IO) {
            val input = readable { resolver.openInputStream(uri) }
            input.use { i -> incoming.outputStream().use { i.copyTo(it) } }
        }
        val preview = files.open(incoming)
        // Sign-ins are someone's account: never ticked by default. Another pad's hotkeys would
        // point at the wrong buttons.
        val off = setOfNotNull(Section.SIGN_INS, Section.CONTROLS.takeIf { preview.otherPad != null })
        _ui.update { it.copy(preview = preview, chosen = preview.sections.keys - off, done = null) }
    }

    fun toggle(section: Section) = _ui.update { u ->
        u.copy(chosen = if (section in u.chosen) u.chosen - section else u.chosen + section)
    }

    fun import() = run(getApplication<Application>().getString(R.string.busy_importing)) {
        if (!closeGameFirst()) return@run
        val u = _ui.value
        val preview = u.preview ?: return@run
        val r = files.import(preview, u.chosen) { label, p -> _ui.update { it.copy(busy = label, progress = p) } }
        val app = getApplication<Application>()
        val copies = r.copies.takeIf { it > 0 }?.let { app.resources.getQuantityString(R.plurals.backup_copies_kept, it, it, places(r.copiedIn)) }
        val warn = listOfNotNull(
            r.outOfSight?.let { app.resources.getQuantityString(R.plurals.backup_out_of_sight, it.count, it.count, places(it.folders)) },
            app.getString(R.string.backup_frames_to_draw).takeIf { r.frame },
        )
        _ui.update { it.copy(preview = null, done = (listOfNotNull(app.getString(R.string.backup_imported), copies) + r.notes).joinToString("\n"), warn = warn) }
    }

    /** The page opens again: the line to draw the frames goes once Looks was applied since the import. */
    fun reopened() {
        val app = getApplication<Application>()
        if (app.getSharedPreferences("setup", 0).getBoolean("looks_applied", false)) _ui.update { it.copy(warn = it.warn - app.getString(R.string.backup_frames_to_draw)) }
    }

    /** Folders as the folders question shows a place ("SD card · Saves"), joined the same way. */
    private fun places(paths: List<String>): String {
        val app = getApplication<Application>()
        val volumes = com.brumeh.pocketbolts.folders.Folders.volumes(app)
        val names = paths.map { p -> com.brumeh.pocketbolts.folders.questionPlace(p, volumes) { app.getString(R.string.folders_sd, it) } }
        return if (names.size < 2) names.joinToString() else app.getString(R.string.folders_and, names.dropLast(1).joinToString(", "), names.last())
    }

    /** [looks]: Looks' files drawn again for the choices put back (true), or taken away (false); see [BackupFiles.undoLastImport]. */
    fun undo(looks: suspend (redraw: Boolean) -> Unit = {}) = run(getApplication<Application>().getString(R.string.busy_undoing)) {
        if (!closeGameFirst()) return@run
        val left = files.undoLastImport(looks)
        val app = getApplication<Application>()
        _ui.update { it.copy(done = if (left.isEmpty()) app.getString(R.string.backup_undone) else app.getString(R.string.backup_undone_left, left.joinToString(", "))) }
    }

    /** Counts, for the undo confirm, the imported files that changed since. */
    fun countChanged() = viewModelScope.launch {
        val n = withContext(Dispatchers.IO) { runCatching { files.changedSinceImport() }.getOrNull() }
        _ui.update { it.copy(undoChanged = n) }
    }

    private suspend fun closeGameFirst() = com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<PocketBoltsApp>().shell)

    fun closePreview() = _ui.update { it.copy(preview = null) }

    /** A picked file's stream; a picker URI that is gone (or a removed card) is [com.brumeh.pocketbolts.FileUnreadable]. */
    private fun <T> readable(open: () -> T?): T =
        try { open() } catch (e: java.io.IOException) { throw com.brumeh.pocketbolts.FileUnreadable(e) } catch (e: SecurityException) { throw com.brumeh.pocketbolts.FileUnreadable(e) }
            ?: throw com.brumeh.pocketbolts.FileUnreadable()

    private fun run(label: String, inSave: Boolean = false, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null, done = null, warn = emptyList(), inSave = inSave) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Backup", block)
            _ui.update { it.copy(busy = null, progress = null, canUndo = files.canUndo(), error = failure) }
        }
    }
}
