package com.brumeh.pocketbolts.folders

import android.content.Context
import com.brumeh.pocketbolts.Failure
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.shell.Privilege
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Move my library, app-wide: the page shows it and the foreground service runs every step that writes
 * (copy, switch, going back, deleting the new copy, cancel), one at a time. Everything that must survive
 * a kill is on disk: the copy's journal ([LibraryMove]), the paths record ([LibraryPaths]) and three prefs.
 */
class MoveRunner(private val app: PocketBoltsApp) {
    enum class Phase {
        /** Nothing in progress. */
        IDLE,
        /** The page measures the folders for a target. */
        MEASURING,
        /** Measured: Summary can start the copy. */
        READY,
        COPYING,
        /** The quick check after the copy. */
        CHECKING,
        /** Newer files, the check again, then the paths point at the new place. */
        SWITCHING,
        /** Copied and checked, but some files were not copied: shown before the paths change. */
        NOT_COPIED,
        /** Stopped, failed, or found half done after a kill: Continue or Cancel the move. */
        STOPPED,
        /** A file still differs after the quick check: nothing changed yet. */
        FAILED,
        /** The paths point at the new place; the old copy is still there. */
        MOVED,
        GOING_BACK,
        /** Gone back to the old place; the new copy is still there. */
        BACK,
        DELETING,
        CANCELLING,
        /** Before the old copy's delete: newer files copied over, the apps checked. */
        PREPARING,
        /** The delete's confirm, with what blocks it and what Bolts cannot check. */
        CONFIRM_DELETE,
        /** Every file compared by content, then the old copy deleted. */
        DELETING_OLD,
    }

    /** What the service runs. */
    enum class Action(val phase: Phase) {
        RUN(Phase.COPYING), USE_NEW(Phase.SWITCHING), BACK(Phase.GOING_BACK), DELETE_NEW(Phase.DELETING), CANCEL(Phase.CANCELLING),
        PREPARE_DELETE(Phase.PREPARING), DELETE_OLD(Phase.DELETING_OLD),
    }

    /** Which of the four folders moves (ROMs, BIOS, Saves, States). */
    enum class Kind { ROMS, BIOS, SAVES, STATES }

    data class State(
        val phase: Phase = Phase.IDLE,
        /** The folder the library goes under (the new ROMs, BIOS, Saves, States are made there). */
        val target: String? = null,
        val kinds: Set<Kind> = Kind.entries.toSet(),
        val scan: LibraryMove.Scan? = null,
        /** Each folder's size, ticked or not, for What moves. */
        val sizes: Map<Kind, Long> = emptyMap(),
        /** A chosen folder at the target already holds files: the library is added to them. */
        val targetHasFiles: Boolean = false,
        val free: Long = 0,
        val fat32: Boolean = false,
        val done: Long = 0,
        val total: Long = 0,
        val file: String = "",
        /** Not copied (a different file with the same name there, too big for FAT32), or left where they are. */
        val notCopied: List<String> = emptyList(),
        /** Files that still differ after the quick check, or could not be read. */
        val bad: List<String> = emptyList(),
        /** Changed in both places: both kept, the other one beside it. */
        val bothKept: List<String> = emptyList(),
        /** Playlists left unchanged because they are not JSON. */
        val skipped: List<String> = emptyList(),
        val failure: Failure? = null,
        /** A card was taken out during the last step. */
        val cardOut: Boolean = false,
        /** Old folder to new folder, once the move has started. */
        val roots: Map<String, String> = emptyMap(),
        /** Apps still on the old place only: the delete waits for them. */
        val blockers: List<String> = emptyList(),
        /** Installed apps whose folder Bolts cannot read; with [noShell], every app. */
        val cantSee: List<String> = emptyList(),
        val noShell: Boolean = false,
        /** Files at the old place per folder (ROMs, BIOS, Saves, States) and their size, for the delete's confirm. */
        val oldCounts: Map<Kind, Int> = emptyMap(),
        val oldBytes: Long = 0,
        /** The old folders the delete takes files from, from the delete's own list: the question names these. */
        val oldFolders: List<String> = emptyList(),
        /** Files that stay at the old place whatever happens: not copied, or changed in both places. */
        val kept: Int = 0,
        /** The old copy deleted: files and bytes freed. */
        val deleted: Pair<Int, Long>? = null,
        /** PPSSPP's memory stick (its saves and states) when it is installed and found, and the pairs measured with it. */
        val ppsspp: String? = null,
        val pairs: Map<String, String> = emptyMap(),
        /** Stop was pressed: the step ends after the file (or the step) in hand. */
        val stopping: Boolean = false,
    ) {
        val working get() = phase in WORKING
        /** From the copy until the paths point at one place again: other actions must not move files under it. */
        val underWay get() = working || phase in setOf(Phase.NOT_COPIED, Phase.STOPPED, Phase.FAILED) && roots.isNotEmpty()
    }

    private val files = app.filesDir
    private val journalFile = File(files, "library-move.json")
    private val paths = LibraryPaths(File(files, "library-move-paths.json"))
    private val prefs = app.getSharedPreferences("setup", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val queued = AtomicBoolean(false)
    private var measuring: Job? = null
    @androidx.annotation.VisibleForTesting internal val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var stopping = false

    init { scope.launch { lock.withLock { restore() } } }

    /** The phase from what is on disk: after a start, a kill, or a step that failed. */
    private fun restore() {
        val m = LibraryMove(journalFile)
        // Finished (the new copy deleted after going back): nothing left to do with it.
        if (m.finished) journalFile.delete()
        val phase = phaseFor(paths.stage, journalFile.exists(), prefs.getBoolean(KEY_BACK, false))
        val roots = paths.read()?.roots ?: m.pairs.associate { it.from to it.to }
        // After Cancel or Delete the saved target goes: the place the person chose stays chosen on the page.
        _state.update { it.copy(phase = phase, target = prefs.getString(KEY_TARGET, null) ?: it.target, roots = roots) }
    }

    /** The saved folders, as Folders' apply wrote them. */
    fun current(): Folders? = prefs.getString("roms", null)?.takeIf { prefs.getBoolean("folders_applied", false) }?.let {
        Folders(it, prefs.getString("bios", "")!!, prefs.getString("saves", "")!!, prefs.getString("states", "")!!)
    }

    /** Measures [kinds] for [target]: sizes, free space there, files too big for FAT32. A result for an older ask is dropped. */
    fun measure(target: String, kinds: Set<Kind>) {
        val folders = current() ?: return
        if (_state.value.working || journalFile.exists()) return
        measuring?.cancel()
        _state.update { it.copy(phase = Phase.MEASURING, target = target, kinds = kinds, scan = null, failure = null) }
        measuring = scope.launch {
            fun asked() = _state.value.let { it.phase == Phase.MEASURING && it.target == target && it.kinds == kinds }
            val failure = com.brumeh.pocketbolts.attempt(app, "Move") {
                // Without the access every folder reads as empty: "0 B to move".
                app.retroArch.grantOwnStorage()
                val fat32 = fat32(target)
                val scanner = LibraryMove(File(files, "library-move-scan.json"))
                val left = beside(folders)
                val chosen = pairs(folders, target, kinds - left)
                val scan = scanner.scan(chosen, fat32)
                val targetHasFiles = chosen.any { p -> File(p.to).walkTopDown().any { it.isFile } }
                val own = mapOf(Kind.ROMS to folders.roms, Kind.BIOS to folders.bios, Kind.SAVES to folders.saves, Kind.STATES to folders.states)
                // A kind left out of the copy shows no size: its line goes.
                val sizes = own.filterValues { it.isNotEmpty() }.mapValues { (k, f) -> if (k in left) 0L else scanner.scan(listOf(MovePair(f, f)), fat32 = false).bytes }
                val free = free(target)
                val stick = ppssppStick()
                _state.update { s -> if (!asked()) s else s.copy(phase = Phase.READY, scan = scan, sizes = sizes, fat32 = fat32, free = free, targetHasFiles = targetHasFiles, ppsspp = stick, pairs = chosen.associate { it.from to it.to }) }
            }
            if (failure != null) _state.update { s -> if (!asked()) s else s.copy(phase = Phase.FAILED, failure = failure) }
        }
    }

    /**
     * Back to Folders' panel from Summary or the delete's confirm: a measure in flight is dropped; nothing on disk
     * changes. The chosen target and folders stay while the app runs, measured again when the page opens.
     */
    fun close() {
        measuring?.cancel()
        if (_state.value.phase == Phase.CONFIRM_DELETE) scope.launch { lock.withLock { if (_state.value.phase == Phase.CONFIRM_DELETE) restore() } }
        _state.update { s -> if (s.phase in setOf(Phase.MEASURING, Phase.READY, Phase.FAILED) && s.roots.isEmpty() && !journalFile.exists()) State(target = s.target, kinds = s.kinds) else s }
    }

    /** The step stops after the file or step in hand; the page says so at once ([State.stopping]). */
    fun stop() { stopping = true; _state.update { it.copy(stopping = true) } }

    /**
     * Asks the service to run [action]. Ignored while another step runs or waits to: the page's buttons are
     * disabled from here on, as the phase is the working one at once.
     */
    fun request(context: Context, action: Action) {
        if (!queued.compareAndSet(false, true)) return
        // Copy, Continue, Use the new place, Go back and the delete's steps close RetroArch and ES-DE (by then people may play
        // from the new place), and Cancel once the paths moved: asked first ([com.brumeh.pocketbolts.ui.CloseGame]); a second
        // press while it asks is dropped by [queued].
        val closes = action in setOf(Action.RUN, Action.USE_NEW, Action.BACK, Action.PREPARE_DELETE, Action.DELETE_OLD) ||
            (action == Action.CANCEL && paths.stage != LibraryPaths.Stage.NONE)
        scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            if (closes && !com.brumeh.pocketbolts.ui.CloseGame.pass(app.shell)) {
                queued.set(false)
                return@launch
            }
            _state.update { it.copy(phase = action.phase, failure = null, cardOut = false, bad = emptyList()) }
            // A service Android refused to start must not leave every later step ignored.
            try { LibraryMoveService.start(context, action) } catch (e: RuntimeException) {
                queued.set(false)
                scope.launch { lock.withLock { restore() } }
            }
        }
    }

    /**
     * Runs [action] in this app-wide scope, so a service that is stopped does not cut it short (the copy
     * stops at the next file when asked). Whatever happens, the phase ends as the disk says.
     */
    fun launch(action: Action, progress: (Int) -> Unit): Job = scope.launch {
        lock.withLock {
            stopping = false
            _state.update { it.copy(stopping = false) }
            try {
                guarded {
                    // Before anything is read: without it files read as missing, and a delete or a cancel would
                    // drop the journal or the paths record over files it did not see.
                    app.retroArch.grantOwnStorage()
                    val m = LibraryMove(journalFile, present = { present() })
                    when (action) {
                        Action.RUN -> run(m, progress)
                        Action.USE_NEW -> switchNow(m)
                        Action.BACK -> goBack(m)
                        Action.DELETE_NEW -> deleteNew(m)
                        Action.CANCEL -> cancel(m)
                        Action.PREPARE_DELETE -> prepareDelete(m)
                        Action.DELETE_OLD -> show(m, steps(m).deleteOld(fat32(), { stopping }, blocked = { appCheck(m)?.blockers.orEmpty() }) { i, n -> _state.update { it.copy(done = i.toLong(), total = n.toLong()) } })
                    }
                }
            } finally {
                queued.set(false)
                _state.update { it.copy(stopping = false) }
                if (_state.value.working) restore()
            }
        }
    }

    /** [block]'s card out or error leaves the phase the disk gives, with the card's text or the error shown. */
    private suspend fun guarded(block: suspend () -> Unit) {
        var out = false
        val failure = com.brumeh.pocketbolts.attempt(app, "Move") { try { block() } catch (e: CardOut) { out = true } }
        if (out || failure != null) {
            restore()
            _state.update { it.copy(cardOut = out, failure = failure) }
        }
    }

    private fun steps(m: LibraryMove) = MoveSteps(m, paths, sink, ::pathFiles, ::closeFrontends) { app.retroArch.grantOwnStorage() }

    private fun onStep(step: MoveSteps.Step) = _state.update {
        it.copy(phase = when (step) {
            MoveSteps.Step.COPYING -> Phase.COPYING
            MoveSteps.Step.CHECKING -> Phase.CHECKING
            MoveSteps.Step.SWITCHING -> Phase.SWITCHING
            MoveSteps.Step.GOING_BACK -> Phase.GOING_BACK
        })
    }

    /** The copy and its check, then the switch. Also Continue: it finishes a stopped switch or a stopped way back. */
    private suspend fun run(m: LibraryMove, progress: (Int) -> Unit) {
        val s = _state.value
        if (!m.started) {
            val folders = current() ?: return restore()
            val target = s.target ?: return restore()
            // First: killed right after the start, Continue still knows the card and its file system.
            prefs.edit().putString(KEY_TARGET, target).putBoolean(KEY_BACK, false).putBoolean(KEY_FAT32, s.fat32).commit()
            m.start(pairs(folders, target, s.kinds - beside(folders)))
        }
        _state.update { it.copy(roots = m.pairs.associate { p -> p.from to p.to }) }
        val outcome = steps(m).copy(fat32(), { stopping }, ::onStep) { done, total, file ->
            _state.update { it.copy(done = done, total = total, file = file) }
            if (total > 0) progress((done * 100 / total).toInt())
        }
        show(m, outcome)
    }

    /** Read back: after a kill the measure is gone, and a FAT32 card still cannot take files over 4 GB. */
    private fun fat32() = prefs.getBoolean(KEY_FAT32, false)

    private suspend fun switchNow(m: LibraryMove) = show(m, steps(m).switch(fat32(), { stopping }, ::onStep))

    private suspend fun goBack(m: LibraryMove) = show(m, steps(m).back(::onStep))

    private suspend fun deleteNew(m: LibraryMove) = show(m, steps(m).deleteNew())

    private suspend fun cancel(m: LibraryMove) = show(m, steps(m).cancel())

    @androidx.annotation.VisibleForTesting internal fun show(m: LibraryMove, o: MoveSteps.Outcome) {
        fun n(l: List<MoveItem>) = l.map { name(m, it) }
        when (o) {
            // As the disk says: stopped in the delete's check, the paths are still at the new place (MOVED).
            MoveSteps.Outcome.Stopped -> restore()
            is MoveSteps.Outcome.Blocked -> _state.update { it.copy(phase = Phase.CONFIRM_DELETE, blockers = o.apps) }
            is MoveSteps.Outcome.Bad -> _state.update { it.copy(phase = Phase.FAILED, bad = n(o.items)) }
            is MoveSteps.Outcome.NotCopied -> _state.update { it.copy(phase = Phase.NOT_COPIED, notCopied = n(o.items)) }
            is MoveSteps.Outcome.Moved -> _state.update { it.copy(phase = Phase.MOVED, bothKept = n(o.bothKept), skipped = o.skipped.map { f -> f.name }) }
            is MoveSteps.Outcome.Back -> _state.update { it.copy(phase = Phase.BACK, notCopied = n(o.notBack), bothKept = n(o.bothKept), skipped = o.skipped.map { f -> f.name }) }
            is MoveSteps.Outcome.Ready -> Unit
            is MoveSteps.Outcome.Deleted -> {
                val old = m.pairs.map { it.from }.toSet()
                journalFile.delete()
                // ES-DE may still name them until it is picked again: the Emulators screen must not hand them out.
                prefs.edit().remove(KEY_TARGET).remove(KEY_BACK).remove(KEY_FAT32).putStringSet(KEY_OLD_ROOTS, old).commit()
                _state.update { State(deleted = o.files to o.bytes, notCopied = n(o.stays.keys.toList()), bothKept = n(o.bothKept)) }
            }
            is MoveSteps.Outcome.Over -> {
                journalFile.delete()
                prefs.edit().remove(KEY_TARGET).remove(KEY_BACK).remove(KEY_FAT32).commit()
                // Nothing moved: the place and the folders the person chose stay chosen.
                _state.update { State(target = it.target, kinds = it.kinds, notCopied = n(o.stay)) }
            }
        }
    }

    /**
     * Before the delete's confirm: newer files copied over, then which apps still use only the old place
     * (they block it), which ones Bolts cannot check, and what the old copy holds.
     */
    private suspend fun prepareDelete(m: LibraryMove) {
        val o = steps(m).prepareDelete(fat32(), { stopping })
        if (o !is MoveSteps.Outcome.Ready) return show(m, o)
        val check = appCheck(m) ?: return restore()
        // Only what the delete removes: files that stay (not copied, changed in both places) are not counted.
        val gone = m.toDelete()
        // Games: an emulator's options or settings file in a games folder is deleted with them but is not a game.
        val notGames = m.toDelete(LibraryMove::notAGame)
        val counts = m.pairs.indices.groupBy({ kindOf(m.pairs[it].to) }, { r ->
            (gone[r]?.first ?: 0) - if (kindOf(m.pairs[r].to) == Kind.ROMS) notGames[r]?.first ?: 0 else 0
        }).mapValues { (_, n) -> n.sum() }
        _state.update {
            it.copy(
                phase = Phase.CONFIRM_DELETE, roots = m.pairs.associate { p -> p.from to p.to },
                blockers = check.blockers, noShell = check.noShell, cantSee = check.cantSee,
                oldCounts = counts, oldBytes = gone.values.sumOf { g -> g.second }, oldFolders = m.deleteFolders(gone),
                kept = m.notCopied().size + o.bothKept.size, bothKept = o.bothKept.map { i -> name(m, i) },
            )
        }
    }

    /** The delete's confirm reads the apps again: after Set it up for me, back from an app, or Check again. */
    fun recheck() {
        scope.launch {
            lock.withLock {
                if (_state.value.phase != Phase.CONFIRM_DELETE) return@withLock
                val check = runCatching { app.retroArch.grantOwnStorage(); appCheck(LibraryMove(journalFile)) }.getOrNull() ?: return@withLock
                _state.update { s -> if (s.phase != Phase.CONFIRM_DELETE) s else s.copy(blockers = check.blockers, cantSee = check.cantSee, noShell = check.noShell) }
            }
        }
    }

    private data class AppCheck(val blockers: List<String>, val cantSee: List<String>, val noShell: Boolean)

    /**
     * Which apps still use only the old place. RetroArch's keys that name an old folder are written first,
     * with it closed (recorded for going back), so it blocks only when that fails.
     */
    private suspend fun appCheck(m: LibraryMove): AppCheck? {
        val roots = m.pairs.associate { it.from to it.to }
        val newRoms = current()?.roms ?: return null
        val oldRoms = roots.entries.firstOrNull { (_, n) -> newRoms == n || newRoms.startsWith("$n/") }?.let { (o, n) -> o + newRoms.removePrefix(n) } ?: newRoms
        val shell = app.shell.status.value.hasShell
        val dumpsys = if (shell) runCatching { app.shell.exec(Privilege.SHELL, "dumpsys activity permissions").output }.getOrNull() else null
        val apps = Standalone.entries.filter { installed(it.pkg) }
        val checked = apps.filter { it in GRANT_APPS }.map { MoveSteps.App(it.label, it.pkg, it.systems) }
        // Without a shell or RetroArch's folder grant its config cannot be read: said, not guessed.
        // Closed only when a key must be written: this also runs on coming back from RetroArch, with a game maybe still open.
        val cfg = runCatching {
            val c = sink.cfg()
            if (LibraryPaths.KEYS.none { k -> c[k]?.let { LibraryPaths.moved(it, roots) } != null }) c else { closeFrontends(); paths.fixKeys(sink); sink.cfg() }
        }.getOrNull()
        // PPSSPP by its memory stick: on the old place it waits for the person; not found, it is one Bolts cannot check.
        val stickMoves = if (Standalone.PPSSPP in apps) MoveSteps.ppssppMoves(ppssppStick(), roots) else null
        val blockers = MoveSteps.stillOnOld(cfg.orEmpty(), roots, oldRoms, newRoms, dumpsys, checked) +
            listOfNotNull(Standalone.PPSSPP.label.takeIf { !stickMoves.isNullOrEmpty() })
        val unseen = listOfNotNull("RetroArch".takeIf { cfg == null }, "ES-DE".takeIf { installed(RenamerViewModel.ESDE_PKG) }) +
            apps.filter { it !in GRANT_APPS && (it != Standalone.PPSSPP || stickMoves == null) }.map { it.label } + (if (dumpsys == null) checked.map { it.label } else emptyList())
        return AppCheck(blockers, unseen, dumpsys == null)
    }

    /**
     * Old folders that may still be named by ES-DE: those of a move switched to the new place, or of one
     * whose old copy was deleted. The Emulators screen then hands out the saved folder instead.
     */
    fun oldRoots(): Set<String> =
        (if (paths.stage == LibraryPaths.Stage.MOVED) paths.read()?.roots?.keys.orEmpty() else emptySet()) + prefs.getStringSet(KEY_OLD_ROOTS, emptySet()).orEmpty()

    /** Which of the four folders a pair's target is, by its place under the target folder. */
    private fun kindOf(to: String): Kind {
        val under = prefs.getString(KEY_TARGET, null)?.let { Folders.under(it) }
        return when (to) {
            under?.bios -> Kind.BIOS
            under?.saves -> Kind.SAVES
            under?.states -> Kind.STATES
            else -> Kind.ROMS
        }
    }

    private suspend fun ppssppStick(): String? = if (!installed(Standalone.PPSSPP.pkg)) null
        else runCatching { com.brumeh.pocketbolts.emulators.EmulatorSetup(app, app.shell, app.retroArch).ppssppStick() }.getOrNull()

    fun installed(pkg: String) = runCatching { app.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    /**
     * Saves (or states) at "default" that sit beside the games go with the games: RetroArch's own folder, kept as Bolts' folder,
     * is left out of the copy, so its key stays as it is and the folder is never deleted.
     */
    private suspend fun beside(folders: Folders): Set<Kind> {
        val cfg = sink.cfg()
        if (besideKinds(folders, cfg, mapOf("savefile_directory" to null, "savestate_directory" to null)).isEmpty()) return emptySet()
        return besideKinds(folders, cfg, kotlinx.coroutines.withContext(Dispatchers.IO) { Folders.besideGames(Folders.gamesFolders(app, cfg, folders.roms)) })
    }

    /** RetroArch's keys and Bolts' saved folders, for [LibraryPaths]. */
    private val sink = object : LibraryPaths.Sink {
        override suspend fun cfg() = RetroArchCfg.parse(app.retroArch.readConfig())
        override suspend fun writeKeys(keys: Map<String, String>) {
            if (keys.isEmpty()) return
            // RetroArch ignores a folder key whose folder is missing (an empty Saves is not copied) and saves beside the games.
            keys.values.filter { it.startsWith("/") }.forEach { File(it).mkdirs() }
            app.retroArch.applyConfig(keys)
        }
        override suspend fun moveCopies(roots: Map<String, String>) = app.retroArch.moveCopies(roots)
        override fun moveFolders(roots: Map<String, String>, back: Boolean) {
            val e = prefs.edit()
            for (k in listOf("roms", "bios", "saves", "states")) prefs.getString(k, null)?.let { v -> LibraryPaths.moved(v, roots)?.let { e.putString(k, it) } }
            check(e.putBoolean(KEY_BACK, back).commit()) { "folders not saved" }
        }
    }

    /**
     * Files that name games by path: RetroArch's playlists (history and favourites are in builtin/), Bolts'
     * caches and undo logs, and the rename log on each volume.
     */
    private suspend fun pathFiles(): List<File> {
        val cfg = sink.cfg()
        val playlists = File(cfg["playlist_directory"]?.takeIf { it.startsWith("/") } ?: "/storage/emulated/0/RetroArch/playlists")
        val lpl = playlists.walkTopDown().filter { it.isFile && it.name.endsWith(".lpl") }.toList()
        val own = listOf("ra-hashes.json", "duplicates-cache.json", "renamer-crc.json", "organizer-log.json", "last-import.json").map { File(files, it) }
        val renames = Folders.volumes(app).map { File(it.path, ".pocket-bolts-renames/log.json") }
        return lpl + own + renames
    }

    private suspend fun closeFrontends() {
        if (app.shell.status.value.hasShell) app.shell.exec(Privilege.SHELL, "am force-stop ${RetroArch.PKG}; am force-stop ${RenamerViewModel.ESDE_PKG}")
    }

    /** Both volumes still mounted: a card taken out must not read as an empty folder. */
    private fun present(): Boolean {
        val vols = Folders.volumes(app).map { it.path }
        return _state.value.roots.entries.flatMap { listOf(it.key, it.value) }.all { p ->
            vols.filter { p == it || p.startsWith("$it/") }.maxByOrNull { it.length }?.let { File(it).canRead() } ?: File(p).exists()
        }
    }

    private fun free(target: String): Long = runCatching { android.os.StatFs(target.let { t -> generateSequence(File(t)) { it.parentFile }.first { it.exists() }.path }).availableBytes }.getOrDefault(0)

    /**
     * Whether [target] is on a FAT32 card. Read through the shell (the move needs it anyway): the app's own
     * mount view may hide the card's real file system, which shows at /mnt/media_rw/<id> behind FUSE.
     */
    private suspend fun fat32(target: String): Boolean {
        val id = target.removePrefix("/storage/").substringBefore('/').takeIf { target.startsWith("/storage/") && it != "emulated" } ?: return false
        val mounts = runCatching { app.shell.exec(Privilege.SHELL, "cat /proc/mounts").output }.getOrDefault("")
        return isFat32(mounts, id)
    }

    private fun name(m: LibraryMove, i: MoveItem) = m.pairs.getOrNull(i.folder)?.let { "${it.from}/${i.path}".trimEnd('/') } ?: i.path

    companion object {
        private const val KEY_TARGET = "move_target"
        private const val KEY_BACK = "move_back"
        private const val KEY_FAT32 = "move_fat32"
        private const val KEY_OLD_ROOTS = "move_old_roots"

        /** After a step that [ran] on the open page: a result to read first (the old copy deleted, files left where they were). */
        fun resultFirst(ran: Boolean, s: State) = ran && s.phase == Phase.IDLE && (s.deleted != null || s.notCopied.isNotEmpty() || s.bothKept.isNotEmpty())

        /** The phase from what is on disk: the paths record's [stage], whether a copy's journal is there, the back flag. */
        fun phaseFor(stage: LibraryPaths.Stage, journal: Boolean, back: Boolean): Phase = when {
            // Going back not finished shows as moved: Go back finishes it.
            stage == LibraryPaths.Stage.MOVED || stage == LibraryPaths.Stage.UNDOING -> Phase.MOVED
            // Half switched: Continue finishes it, Cancel undoes it first.
            stage == LibraryPaths.Stage.SWITCHING -> Phase.STOPPED
            !journal -> Phase.IDLE
            back -> Phase.BACK
            else -> Phase.STOPPED
        }

        /**
         * The games folder to hand an emulator: ES-DE's ([esde], null when it is not on disk) unless it lies
         * under a folder a move left ([oldRoots]), then the saved one.
         */
        fun gamesFolder(esde: String?, saved: String?, oldRoots: Set<String>): String? =
            esde?.takeIf { e -> oldRoots.none { e == it || e.startsWith("$it/") } } ?: saved
        private val WORKING = setOf(Phase.COPYING, Phase.CHECKING, Phase.SWITCHING, Phase.GOING_BACK, Phase.DELETING, Phase.CANCELLING, Phase.PREPARING, Phase.DELETING_OLD)

        /** Standalones that take a games folder through a folder grant Bolts can read: checked before the delete. */
        val GRANT_APPS = setOf(Standalone.DOLPHIN, Standalone.SEEDLESSDS, Standalone.ARMSX1, Standalone.ARMSX2, Standalone.CEMU, Standalone.WATERMELONDS, Standalone.AZAHAR, Standalone.AZAHAR_RF, Standalone.JOEY64, Standalone.EDEN, Standalone.HAKUX)

        /**
         * Folders' rows differ from the folders RetroArch uses while the paths point at the new place: applying them
         * would point RetroArch back at the old copy, or at empty folders once it is deleted.
         */
        fun rowsStale(phase: Phase, rows: Folders?, saved: Folders?) = phase in setOf(Phase.MOVED, Phase.CONFIRM_DELETE) && rows != null && rows != saved

        /** Whether the card [id] is mounted as vfat in [mounts] (/proc/mounts). */
        fun isFat32(mounts: String, id: String) = mounts.lines().any { l -> l.split(' ').let { it.size > 2 && it[1] == "/mnt/media_rw/$id" && it[2] == "vfat" } }

        /**
         * The kinds whose saves sit beside the games ([counts]: [Folders.besideGames], null = holds files): Bolts' folder for it is
         * RetroArch's own and its key is "default" or empty. They are left out of [pairs], so the key stays and that folder is never
         * deleted; the saves beside the games go with the games.
         */
        fun besideKinds(folders: Folders, cfg: Map<String, String>, counts: Map<String, Int?>): Set<Kind> =
            mapOf(Kind.SAVES to ("savefile_directory" to folders.saves), Kind.STATES to ("savestate_directory" to folders.states))
                .filterValues { (k, own) -> own == Folders.DEFAULT_PLACES[k] && cfg[k]?.trim().let { it.isNullOrEmpty() || it == "default" } && (counts[k] ?: 1) > 0 }.keys

        /**
         * The copy's pairs: each ticked folder goes to its place under [target]; one inside another ticked
         * folder (saves kept in ROMs) keeps its place inside it, so it is copied once, with its parent.
         */
        fun pairs(folders: Folders, target: String, kinds: Set<Kind>): List<MovePair> {
            val new = Folders.under(target)
            val all = listOf(
                Triple(Kind.ROMS, folders.roms, new.roms), Triple(Kind.BIOS, folders.bios, new.bios),
                Triple(Kind.SAVES, folders.saves, new.saves), Triple(Kind.STATES, folders.states, new.states),
            ).filter { it.first in kinds && it.second.isNotEmpty() }
            val pairs = all.map { (kind, from, to) ->
                val outer = all.firstOrNull { (_, o, _) -> o != from && from.startsWith("$o/") }
                MovePair(from, outer?.let { it.third + from.removePrefix(it.second) } ?: to, check = kind != Kind.ROMS)
            }.distinctBy { it.from }
            return LibraryMove.fold(pairs)
        }
    }
}
