package com.brumeh.pocketbolts.folders

import android.app.Application
import android.text.format.Formatter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class DuplicatesUi(
    /** The Duplicates page shows (over Folders). */
    val open: Boolean = false,
    val scanning: Boolean = false,
    /** Games listed in ROMs so far; then the comparing step: bytes read of bytes to read, and whose. */
    val listed: Int = 0,
    /** One version per game (1G1R): its switch, and the Recognizing games step with its counts. */
    val oneVersion: Boolean = false,
    val recognizing: Boolean = false,
    val recognized: Int = 0,
    val unknown: Int = 0,
    val comparing: Boolean = false,
    val read: Long = 0,
    val toRead: Long = 0,
    val readingSystem: String? = null,
    /** Null until a scan finished; empty after Move or Delete. */
    val groups: List<Group>? = null,
    /** The tile open on the page: null the Summary, else a console ("" for games of no known console). */
    val tile: String? = null,
    val deleteNow: Boolean = false,
    val busy: Boolean = false,
    val done: String? = null,
    val notDone: Int = 0,
    val error: com.brumeh.pocketbolts.Failure? = null,
    /** The holding folders, on the Folders panel. */
    val held: Holding.Held = Holding.Held(0, 0, emptyList()),
    val heldBusy: Boolean = false,
    val heldDone: String? = null,
    val heldError: com.brumeh.pocketbolts.Failure? = null,
)

/** Find duplicates: exact copies in the ROMs folder, the holding folder, Put them back and Empty it. */
class DuplicatesViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val finder = DuplicateFinder(File(app.filesDir, "duplicates-cache.json"))
    private val names = GameNames { runCatching { app.assets.open(it) }.getOrNull() }
    private val _ui = MutableStateFlow(DuplicatesUi())
    val ui: StateFlow<DuplicatesUi> = _ui.asStateFlow()
    private var job: Job? = null

    /** The page just closed: Folders gives focus back to Look for duplicates. */
    var backToPanel = false

    private val context get() = getApplication<Application>()
    private fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    private fun holding() = Holding(Folders.volumes(context).map { it.path })

    /** Consoles with duplicates, by name: the system ("" when unknown, last) and the indices of its groups. */
    fun consoles(groups: List<Group>): List<Pair<String, List<Int>>> =
        groups.indices.groupBy { groups[it].system.orEmpty() }.toList().sortedWith(compareBy({ it.first.isEmpty() }, { systemName(it.first).lowercase() }))

    fun refreshHeld() {
        viewModelScope.launch {
            val h = withContext(Dispatchers.IO) { runCatching { holding().held() }.getOrNull() } ?: return@launch
            _ui.update { it.copy(held = h) }
        }
    }

    fun scan(folders: Folders) {
        if (job?.isActive == true || _ui.value.busy || _ui.value.heldBusy) return
        _ui.update { DuplicatesUi(open = true, scanning = true, deleteNow = it.deleteNow, held = it.held, oneVersion = it.oneVersion) }
        val oneVersion = _ui.value.oneVersion
        job = viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(context, "Duplicates") {
                retroArch.grantOwnStorage()
                val groups = withContext(Dispatchers.IO) {
                    // Only the ROMs folder, every console folder in it (ROMs/psp too, a name the organizer skips elsewhere).
                    val s = RomMover(File(context.filesDir, "organizer-log.json"))
                        .scan(listOf(folders.roms), emptySet(), includeConsoleFolders = true, skipNames = emptySet()) { n -> _ui.update { it.copy(listed = n) } }
                    val saveDirs = listOf(File(folders.saves), File(folders.states))
                    val copies = s.found.map { Duplicates.copyOf(it, saveDirs) }
                    // One version per game: cartridge games recognized by checksum (a zip's CRC from its directory).
                    val known = HashMap<Copy, GameName>()
                    if (oneVersion) {
                        _ui.update { it.copy(listed = copies.size, recognizing = true) }
                        var unknown = 0
                        for (c in copies) {
                            currentCoroutineContext().ensureActive()
                            if (c.system == null || names.table(c.system) == null || c.isFolder || c.files.size != 1) continue
                            Duplicates.recognize(names, c)?.let { known[c] = it } ?: unknown++
                            _ui.update { it.copy(recognized = known.size, unknown = unknown) }
                        }
                    }
                    _ui.update { it.copy(listed = copies.size, recognizing = false, comparing = true) }
                    val exact = finder.find(copies) { read, total, system -> _ui.update { it.copy(read = read, toRead = total, readingSystem = system) } }
                        .map { Duplicates.choose(it, folders.roms) }
                    // Other regions among one copy per content: an exact group's copy that stays, or the only copy.
                    val going = exact.flatMap { g -> g.copies.filterIndexed { i, _ -> i != g.stays } }.toSet()
                    val regions = if (!oneVersion) emptyList() else Duplicates.regionGroups(known.filterKeys { it !in going }.toList())
                    (exact + regions).sortedBy { g -> (g.game ?: g.copies[g.stays].path.substringAfterLast('/')).lowercase() }
                }
                _ui.update { it.copy(groups = groups, tile = null) }
            }
            _ui.update { it.copy(scanning = false, comparing = false, error = failure) }
        }
    }

    /** Stop and B: nothing has moved yet, so the page just closes. */
    fun close() {
        job?.cancel()
        backToPanel = true
        _ui.update { it.copy(open = false, scanning = false, comparing = false) }
    }

    fun openTile(console: String?) = _ui.update { it.copy(tile = console) }

    /** A on a copy: that one stays (and Keep all ends). */
    fun stay(group: Int, copy: Int) = edit(group) { it.copy(stays = copy, keepAll = false) }

    fun keepAll(group: Int) = edit(group) { it.copy(keepAll = true) }

    private fun edit(i: Int, change: (Group) -> Group) = _ui.update { u ->
        u.copy(groups = u.groups?.mapIndexed { j, g -> if (j == i) change(g) else g }, done = null)
    }

    fun setDeleteNow(on: Boolean) = _ui.update { it.copy(deleteNow = on) }

    fun setOneVersion(on: Boolean) = _ui.update { it.copy(oneVersion = on) }

    /** Moves the copies that go to the holding folder, or deletes them with [DuplicatesUi.deleteNow]. */
    fun act() {
        val u = _ui.value
        val going = u.groups.orEmpty().flatMap { it.going }
        if (u.busy || u.scanning || going.isEmpty()) return
        _ui.update { it.copy(busy = true, error = null, done = null, notDone = 0) }
        viewModelScope.launch {
            var r: Holding.Done? = null
            val failure = com.brumeh.pocketbolts.attempt(context, "Duplicates") {
                retroArch.grantOwnStorage()
                r = withContext(Dispatchers.IO) { if (u.deleteNow) holding().delete(going) else holding().move(going) }
            }
            val done = r?.let { d ->
                if (u.deleteNow) context.resources.getQuantityString(R.plurals.dup_deleted, d.done, d.done, size(d.bytes))
                else context.resources.getQuantityString(R.plurals.dup_moved, d.done, d.done)
            }
            _ui.update { it.copy(busy = false, error = failure, done = done, notDone = r?.failed ?: 0, groups = if (r != null) emptyList() else it.groups, tile = null) }
            refreshHeld()
        }
    }

    fun putBack() = heldWork { h ->
        val b = h.putBack()
        context.getString(R.string.dup_put_back_done, b.back, b.there)
    }

    fun empty() = heldWork { h -> context.getString(R.string.dup_emptied, size(h.empty())) }

    private fun heldWork(block: (Holding) -> String) {
        if (_ui.value.heldBusy || _ui.value.busy) return
        _ui.update { it.copy(heldBusy = true, heldDone = null, heldError = null) }
        viewModelScope.launch {
            var text: String? = null
            val failure = com.brumeh.pocketbolts.attempt(context, "Duplicates") {
                retroArch.grantOwnStorage()
                text = withContext(Dispatchers.IO) { block(holding()) }
            }
            val h = withContext(Dispatchers.IO) { runCatching { holding().held() }.getOrNull() }
            _ui.update { it.copy(heldBusy = false, heldDone = text, heldError = failure, held = h ?: it.held) }
        }
    }

    companion object {
        fun systemName(id: String) = com.brumeh.pocketbolts.retroarch.Catalog.systems.firstOrNull { it.id == id }?.name
            ?: com.brumeh.pocketbolts.emulators.Standalone.SYSTEM_NAMES[id] ?: id
    }
}
