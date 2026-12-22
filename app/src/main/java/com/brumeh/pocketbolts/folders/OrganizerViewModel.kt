package com.brumeh.pocketbolts.folders

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.PocketBoltsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class OrganizerUi(
    /** One folder the user picked; null scans internal storage and SD cards. */
    val source: String? = null,
    val includeConsoleFolders: Boolean = false,
    val copy: Boolean = false,
    /** Null until a scan ran. */
    val found: List<Found>? = null,
    val consoleFolders: List<String> = emptyList(),
    /** Consoles the user picked for games the scan could not tell (path → system). */
    val chosen: Map<String, String> = emptyMap(),
    val busy: String? = null,
    val progress: Float? = null,
    val message: String? = null,
    /** Some files failed: [message] is a warning, not a success. */
    val messageWarn: Boolean = false,
    val error: com.brumeh.pocketbolts.Failure? = null,
    val canUndo: Boolean = false,
)

/** Finds games lying around (Download, an old folder) and moves them into ROMs/<system>. */
class OrganizerViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val mover = RomMover(File(app.filesDir, "organizer-log.json"))

    private val _ui = MutableStateFlow(OrganizerUi(canUndo = mover.canUndo()))
    val ui: StateFlow<OrganizerUi> = _ui.asStateFlow()

    fun setSource(path: String?) = _ui.update { it.copy(source = path, found = null) }
    fun setIncludeConsoleFolders(on: Boolean) = _ui.update { it.copy(includeConsoleFolders = on, found = null) }
    fun setCopy(on: Boolean) = _ui.update { it.copy(copy = on) }
    fun choose(path: String, system: String?) = _ui.update { u ->
        if (system == null) return@update u.copy(chosen = u.chosen - path)
        // Files of the same kind in the same folder (the other discs) most likely share the console.
        fun kind(p: String) = p.substringBeforeLast('/') to p.substringAfterLast('.').lowercase()
        val same = u.found.orEmpty().filter { it.system == null && it.path !in u.chosen && system in it.candidates && kind(it.path) == kind(path) }.map { it.path }
        u.copy(chosen = u.chosen + (same + path).associateWith { system })
    }

    /** The games as they will be placed: the scan's console, or the one the user picked. */
    fun games(u: OrganizerUi = _ui.value) = u.found.orEmpty().map { f -> u.chosen[f.path]?.let { f.copy(system = it) } ?: f }

    fun plan(folders: Folders, u: OrganizerUi = _ui.value) = Organizer.plan(games(u), folders.roms)

    fun scan(folders: Folders) = work(R.string.organizer_looking) {
        val u = _ui.value
        val roots = u.source?.let(::listOf) ?: Folders.volumes(getApplication()).map { it.path }
        val skip = setOf(folders.roms, folders.bios, folders.saves, folders.states)
        val s = withContext(Dispatchers.IO) { mover.scan(roots, skip, u.includeConsoleFolders) }
        _ui.update { it.copy(found = s.found, consoleFolders = s.consoleFolders, chosen = emptyMap()) }
    }

    /**
     * Set when a run or an undo starts: its result takes focus when it ends. A key pressed meanwhile
     * clears it, so a user who moved elsewhere on the page keeps their place.
     */
    var focusResult = false

    fun run(folders: Folders) = work(R.string.organizer_moving, result = true) {
        val u = _ui.value
        val r = withContext(Dispatchers.IO) { mover.run(plan(folders, u), u.copy, ::progress) }
        val app = getApplication<Application>()
        val text = if (r.failed == 0) app.getString(R.string.organizer_done, r.done, r.existed, r.failed)
            else app.getString(R.string.organizer_failed, r.done, r.existed, r.failed, r.failedList())
        _ui.update { it.copy(found = null, message = text, messageWarn = r.failed > 0) }
    }

    fun undo() = work(R.string.organizer_undoing, result = true) {
        val u = withContext(Dispatchers.IO) { mover.undo(::progress) }
        val text = getApplication<Application>().resources.getQuantityString(if (u.copies) R.plurals.organizer_undone_copies else R.plurals.organizer_undone, u.files, u.files)
        _ui.update { it.copy(found = null, message = text, messageWarn = false) }
    }

    private fun progress(i: Int, total: Int, name: String) =
        _ui.update { it.copy(busy = getApplication<Application>().getString(R.string.organizer_progress, i + 1, total, name), progress = i / total.toFloat()) }

    private fun work(label: Int, result: Boolean = false, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        focusResult = result
        _ui.update { it.copy(busy = getApplication<Application>().getString(label), progress = null, error = null, message = null) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Organizer") { retroArch.grantOwnStorage(); block() }
            _ui.update { it.copy(busy = null, progress = null, error = failure, canUndo = mover.canUndo()) }
        }
    }
}
