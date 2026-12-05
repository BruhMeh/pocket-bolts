package com.brumeh.retrosetup.backup

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.retrosetup.RetroSetupApp
import com.brumeh.retrosetup.shaders.ShaderInstaller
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
    val error: String? = null,
    /** The last import can be undone. */
    val canUndo: Boolean = false,
    /** What the last export or import did, in words. */
    val done: String? = null,
)

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as RetroSetupApp).retroArch
    private val files = BackupFiles(app, retroArch, ShaderInstaller(app, retroArch))
    private val resolver = app.contentResolver
    /** The opened file, copied here: a zip needs random access. */
    private val incoming = File(app.cacheDir, "import.zip")

    private val _ui = MutableStateFlow(BackupUi(canUndo = files.canUndo()))
    val ui: StateFlow<BackupUi> = _ui.asStateFlow()

    fun setFull(full: Boolean) = _ui.update { it.copy(full = full, signIns = it.signIns && full, done = null) }

    fun setSignIns(on: Boolean) = _ui.update { it.copy(signIns = on && it.full, done = null) }

    fun export(uri: Uri) = run("Saving your settings") {
        val u = _ui.value
        val out = withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt") } ?: error("cannot write that file")
        files.export(out, u.full, u.signIns)
        _ui.update { it.copy(done = "Saved. Share the file or keep it to set up another device.") }
    }

    fun open(uri: Uri) = run("Reading the file") {
        withContext(Dispatchers.IO) {
            val input = resolver.openInputStream(uri) ?: error("cannot read that file")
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

    fun import() = run("Importing") {
        val u = _ui.value
        val preview = u.preview ?: return@run
        val notes = files.import(preview, u.chosen) { label, p -> _ui.update { it.copy(busy = label, progress = p) } }
        _ui.update { it.copy(preview = null, done = (listOf("Imported. Your own files were kept as .before-retrosetup.") + notes).joinToString("\n")) }
    }

    fun undo() = run("Undoing the import") {
        files.undoLastImport()
        _ui.update { it.copy(done = "The import was undone.") }
    }

    fun closePreview() = _ui.update { it.copy(preview = null) }

    private fun run(label: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null, done = null) }
        viewModelScope.launch {
            val error = runCatching { block() }.exceptionOrNull()
            _ui.update { it.copy(busy = null, progress = null, canUndo = files.canUndo(), error = error?.let { e -> e.message ?: e.toString() }) }
        }
    }
}
