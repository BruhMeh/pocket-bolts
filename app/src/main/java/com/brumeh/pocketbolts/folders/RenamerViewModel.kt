package com.brumeh.pocketbolts.folders

import android.app.Application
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipFile

/** One recognized game whose name changes: its plan, whether it is ticked, and a note for SeedlessDS. */
data class RenameGame(val path: String, val system: String, val newFile: String, val plan: GamePlan, val selected: Boolean, val seedlessPrefs: Boolean = false)

data class RenamerUi(
    val open: Boolean = false,
    val scanning: Boolean = false,
    /** 0 listing, 1 recognizing, 2 finding saves and settings. */
    val step: Int = 0,
    val listed: Int = 0,
    val checked: Int = 0,
    /** Null until a scan finished; after a run, the games it skipped. */
    val games: List<RenameGame>? = null,
    val alreadyRight: Int = 0,
    val notRecognized: Int = 0,
    /** The tile open on the page: null the Summary, else a console. */
    val tile: String? = null,
    val running: Boolean = false,
    val runIndex: Int = 0,
    val runTotal: Int = 0,
    val runName: String = "",
    val done: String? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    /** Games in Bolts' rename logs, for Put the old names back on Folders. */
    val logged: Int = 0,
    val undoBusy: Boolean = false,
    val undoDone: String? = null,
    val undoError: com.brumeh.pocketbolts.Failure? = null,
)

/** Rename games: database names for recognized cartridge games, and everything that follows them. */
class RenamerViewModel(app: Application) : AndroidViewModel(app) {
    private val bolts = app as PocketBoltsApp
    private val names = GameNames { runCatching { app.assets.open(it) }.getOrNull() }
    private val _ui = MutableStateFlow(RenamerUi())
    val ui: StateFlow<RenamerUi> = _ui.asStateFlow()
    private var job: Job? = null
    @Volatile private var stopping = false

    /** The page just closed: Folders gives focus back to Look for names. */
    var backToPanel = false

    private val context get() = getApplication<Application>()
    private fun volumes() = Folders.volumes(context).map { it.path }
    private fun logs() = volumes().map(::RenameLog)
    private fun logFor(path: String) = volumes().filter { path.startsWith("$it/") }.maxByOrNull { it.length }?.let(::RenameLog)

    val hasShell get() = bolts.shell.status.value.hasShell

    fun consoles(games: List<RenameGame>): List<Pair<String, List<Int>>> =
        games.indices.groupBy { games[it].system }.toList().sortedBy { DuplicatesViewModel.systemName(it.first).lowercase() }

    fun refreshLog() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { logs().sumOf { it.entries().size } }.getOrDefault(0) }
            _ui.update { it.copy(logged = n) }
        }
    }

    /** Where RetroArch keeps what follows a game, from retroarch.cfg; without it, the folders Bolts set. */
    private suspend fun followDirs(folders: Folders): FollowDirs {
        val cfg = runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(bolts.retroArch.readConfig()) }.getOrNull()
        fun abs(key: String) = cfg?.get(key)?.takeIf { it.startsWith("/") }
        // A key missing from a config read: RetroArch's own default (sorting by game folder off, by core on). Unread: both looked at.
        fun on(key: String, default: Boolean) = cfg?.let { c -> c[key]?.let { it == "true" } ?: default } ?: true
        val base = "/storage/emulated/0/RetroArch"
        val config = abs("rgui_config_directory") ?: "$base/config"
        val playlists = abs("playlist_directory") ?: "$base/playlists"
        val vols = volumes()
        return FollowDirs(
            // "default" in retroarch.cfg: saves beside the game, which the plan always looks at.
            saves = if (cfg != null) abs("savefile_directory") else folders.saves,
            savesByContent = on("sort_savefiles_by_content_enable", false), savesByCore = on("sort_savefiles_enable", true),
            states = if (cfg != null) abs("savestate_directory") else folders.states,
            statesByContent = on("sort_savestates_by_content_enable", false), statesByCore = on("sort_savestates_enable", true),
            config = config,
            remaps = abs("input_remapping_directory") ?: "$config/remaps",
            cheats = abs("cheat_database_path") ?: "$base/cheats",
            playlists = playlists,
            thumbnails = abs("thumbnails_directory") ?: "$base/thumbnails",
            // ES-DE's settings on shared storage: off the main thread, a slow card can hold the read for a minute.
            esde = withContext(Dispatchers.IO) { com.brumeh.pocketbolts.retroarch.FrontendCores.esdeFolders(vols).firstOrNull()?.invariantSeparatorsPath },
            esdeRoms = withContext(Dispatchers.IO) { com.brumeh.pocketbolts.retroarch.FrontendCores.esdeRoms(vols) },
        )
    }

    @Serializable
    private data class Crc(val size: Long, val modified: Long, val crc: Int)

    private val crcFile get() = File(context.filesDir, "renamer-crc.json")
    private val crcSerializer = MapSerializer(String.serializer(), Crc.serializer())

    fun scan(folders: Folders) {
        if (job?.isActive == true || _ui.value.undoBusy) return
        _ui.update { RenamerUi(open = true, scanning = true, logged = it.logged) }
        job = viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(context, "Renamer") {
                bolts.retroArch.grantOwnStorage()
                val dirs = followDirs(folders)
                val seedless = context.packageManager.getLaunchIntentForPackage(com.brumeh.pocketbolts.emulators.Standalone.SEEDLESSDS.pkg) != null
                val result = withContext(Dispatchers.IO) {
                    val found = RomMover(File(context.filesDir, "organizer-log.json"))
                        .scan(listOf(folders.roms), emptySet(), includeConsoleFolders = true, skipNames = emptySet()) { n -> _ui.update { it.copy(listed = n) } }.found
                    _ui.update { it.copy(listed = found.size, step = 1) }
                    val cache = runCatching { Json.decodeFromString(crcSerializer, crcFile.readText()) }.getOrDefault(emptyMap()).toMutableMap()
                    var right = 0
                    var unknown = 0
                    val named = mutableListOf<Triple<Found, String, String>>()
                    try {
                        found.forEachIndexed { i, f ->
                            currentCoroutineContext().ensureActive()
                            _ui.update { it.copy(checked = i + 1) }
                            val system = f.system
                            // Discs and arcade have no table: left alone, not counted as unknown.
                            if (system == null || names.table(system) == null || f.parts.isNotEmpty() || File(f.path).isDirectory) return@forEachIndexed
                            val name = identify(system, File(f.path), cache)
                            if (name == null) { unknown++; return@forEachIndexed }
                            val newFile = Renamer.target(f.path.substringAfterLast('/'), name)
                            if (newFile == f.path.substringAfterLast('/')) right++ else named += Triple(f, system, newFile)
                        }
                    } finally {
                        runCatching { crcFile.writeText(Json.encodeToString(crcSerializer, cache)) }
                    }
                    _ui.update { it.copy(step = 2) }
                    val index = RenameIndex(dirs)
                    val games = named.map { (f, system, newFile) ->
                        val file = File(f.path)
                        val base = file.nameWithoutExtension
                        val shared = file.parentFile?.listFiles()?.any { it != file && it.isFile && it.nameWithoutExtension == base && it.extension != file.extension && Organizer.UNIQUE.containsKey(it.extension.lowercase()) } == true
                        val plan = Renamer.plan(f.path, newFile, dirs, shared, index = index)
                        RenameGame(f.path, system, newFile, plan, selected = plan.taken == null, seedlessPrefs = seedless && system == "nds")
                    }.sortedBy { it.newFile.lowercase() }
                    Triple(games, right, unknown)
                }
                _ui.update { it.copy(games = result.first, alreadyRight = result.second, notRecognized = result.third, tile = null) }
            }
            _ui.update { it.copy(scanning = false, error = failure) }
        }
    }

    /** The release in [file]: a zip by its only entry (CRC from its directory), else the file's CRC, cached by path, size and date. */
    private fun identify(system: String, file: File, cache: MutableMap<String, Crc>): GameName? {
        if (file.extension.equals("zip", true)) return runCatching {
            ZipFile(file).use { z ->
                val e = z.entries().asSequence().filterNot { it.isDirectory }.toList().singleOrNull() ?: return null
                names.identify(system, e.size, e.crc.toInt()) { z.getInputStream(e) }
            }
        }.getOrNull()
        val key = file.invariantSeparatorsPath
        val crc = cache[key]?.takeIf { it.size == file.length() && it.modified == file.lastModified() }?.crc
            ?: runCatching { file.inputStream().use { GameNames.crc32(it, 0, false) } }.getOrNull()?.also { cache[key] = Crc(file.length(), file.lastModified(), it) }
            ?: return null
        return runCatching { names.identify(system, file.length(), crc) { file.inputStream() } }.getOrNull()
    }

    fun close() {
        if (_ui.value.running) return
        job?.cancel()
        backToPanel = true
        _ui.update { it.copy(open = false, scanning = false) }
    }

    fun openTile(console: String?) = _ui.update { it.copy(tile = console) }

    fun toggle(i: Int) = _ui.update { u ->
        u.copy(games = u.games?.mapIndexed { j, g -> if (j == i && g.plan.taken == null) g.copy(selected = !g.selected) else g })
    }

    /** "All N games": ticks the console's games, or clears them when all are ticked. */
    fun toggleAll(system: String) = _ui.update { u ->
        val mine = u.games.orEmpty().filter { it.system == system && it.plan.taken == null }
        val on = !mine.all { it.selected }
        u.copy(games = u.games?.map { g -> if (g.system == system && g.plan.taken == null) g.copy(selected = on) else g })
    }

    /** RetroArch and ES-DE write the old names back while running: closed first when Bolts can. */
    private suspend fun closeFrontends() {
        if (hasShell) bolts.shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "am force-stop ${com.brumeh.pocketbolts.retroarch.RetroArch.PKG}; am force-stop $ESDE_PKG")
    }

    fun rename(folders: Folders) {
        val u = _ui.value
        val chosen = u.games.orEmpty().filter { it.selected }
        if (u.running || chosen.isEmpty()) return
        stopping = false
        _ui.update { it.copy(running = true, runIndex = 0, runTotal = chosen.size, done = null, error = null) }
        viewModelScope.launch {
            var renamed = 0
            val skipped = mutableListOf<RenameGame>()
            val failure = com.brumeh.pocketbolts.attempt(context, "Renamer") {
                bolts.retroArch.grantOwnStorage()
                closeFrontends()
                val dirs = followDirs(folders)
                withContext(Dispatchers.IO) {
                    val index = RenameIndex(dirs)
                    chosen.forEachIndexed { i, g ->
                        if (stopping) { skipped += g.copy(selected = false); return@forEachIndexed }
                        _ui.update { it.copy(runIndex = i + 1, runName = g.newFile.substringBeforeLast('.')) }
                        // Planned again: files may have changed since the scan.
                        val plan = Renamer.plan(g.path, g.newFile, dirs, g.plan.follows.any { it.copy }, index = index)
                        val log = logFor(g.path)
                        if (plan.taken == null && log != null && Renamer.run(plan, log.backups) == Renamer.Outcome.DONE) {
                            log.add(RenameLog.Entry(g.path, plan.rom.to, plan.follows.any { it.copy }))
                            renamed++
                        } else skipped += g.copy(plan = plan, selected = false)
                    }
                }
            }
            val done = context.getString(R.string.ren_done, renamed, skipped.size)
            _ui.update { it.copy(running = false, games = skipped, done = done, error = failure, tile = null) }
            refreshLog()
        }
    }

    fun stopRun() { stopping = true }

    fun putBack(folders: Folders) {
        if (_ui.value.undoBusy || _ui.value.running) return
        _ui.update { it.copy(undoBusy = true, undoDone = null, undoError = null) }
        viewModelScope.launch {
            var text: String? = null
            val failure = com.brumeh.pocketbolts.attempt(context, "Renamer") {
                bolts.retroArch.grantOwnStorage()
                closeFrontends()
                val dirs = followDirs(folders)
                val (back, left) = withContext(Dispatchers.IO) { logs().map { it.putBack(dirs) }.fold(0 to 0) { a, b -> (a.first + b.first) to (a.second + b.second) } }
                text = context.getString(R.string.ren_undo_done, back, left)
            }
            _ui.update { it.copy(undoBusy = false, undoDone = text, undoError = failure) }
            refreshLog()
        }
    }

    companion object {
        const val ESDE_PKG = "org.es_de.frontend"
    }
}
