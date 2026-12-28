package com.brumeh.pocketbolts.ui

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.retroarch.Core
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.device.DeviceTier
import com.brumeh.pocketbolts.folders.Folders
import com.brumeh.pocketbolts.folders.Volume
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.systems.picks
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.RetroArchState
import com.brumeh.pocketbolts.shell.BackendsStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUi(
    val access: BackendsStatus = BackendsStatus(),
    /** RetroArch loads the automatic state, left on by an older setup: Setup's notice asks to turn it off. */
    val autoLoadOn: Boolean = false,
    /** [coresDone] has been worked out (ES-DE's game lists read, which takes long on big libraries). */
    val coresChecked: Boolean = false,
    val retroArch: RetroArchState = RetroArchState(),
    /** What is running now ("Installing SameBoy (3/19)"), null when idle. */
    val busy: String? = null,
    val progress: Float? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    val coresDone: Boolean = false,
    val volumes: List<Volume> = emptyList(),
    val folders: Folders? = null,
    val foldersApplied: Boolean = false,
    /** The folders RetroArch uses now that the next write would replace, asked about in Setup ([KeepAsk.setup]) or Folders. */
    val keepAsk: KeepAsk? = null,
    /** The settings RetroArch has now that a press would replace, asked about before anything is written. */
    val settingsAsk: SettingsAsk? = null,
    /** Settings the person kept: Bolts leaves them as RetroArch has them. */
    val keptSettings: Int = 0,
    /** After Use Bolts' values: how many settings got Bolts' values back. */
    val valuesBack: Int? = null,
    /** Earlier saves or states are still in RetroArch's own folder after "Use the new folders": said in Folders while there, in Setup once. */
    val leftNote: Boolean = false,
    val leftNoteSetup: Boolean = false,
    /** RetroArch's own saves and states folders (keys) that hold files or cannot be listed: the kept note speaks only of those. */
    val ownHolds: Set<String> = emptySet(),
    /** The person's games folder RetroArch keeps using (kept at the folders question, still in retroarch.cfg); null when none. */
    val romsKept: String? = null,
    val controlsSaved: Boolean = false,
    val profileApplied: Boolean = false,
    val shadersApplied: Boolean = false,
    val looksApplied: Boolean = false,
    /** The first refresh has read the device. */
    val loaded: Boolean = false,
    /** The user chose to go step by step: no Recommended card. */
    val manual: Boolean = false,
    /** What the setup picked, in words, for the "We picked" card. */
    val picks: List<String> = emptyList(),
    /** A picked standalone to open once and set up in Emulators: the "We picked" card's next step. */
    val standaloneTodo: com.brumeh.pocketbolts.emulators.Standalone? = null,
    /** The pad profile was set by the two-press check (and not saved by the user since). */
    val padAuto: Boolean = false,
    /** The two-press check of this run, while it asks and until the run ends. */
    val padCheck: PadCheckUi? = null,
) {
    /** Every step the Recommended setup does by itself is done. */
    val autoDone get() = access.hasShell && retroArch.version != null && retroArch.firstRunDone && coresDone &&
        foldersApplied && profileApplied && shadersApplied && looksApplied
}

/** The two-press check on Setup's card: which button it asks for, and how it ended. */
data class PadCheckUi(
    val step: Int = 0,
    /** The last press was another button. */
    val wrong: Boolean = false,
    val outcome: com.brumeh.pocketbolts.controls.PadCheck.Outcome? = null,
    /** The model's short name, for "Buttons set for this …". */
    val model: String = "",
    /** Body shape for the drawing. */
    val form: String? = null,
    val leftStick: Boolean = true,
    val rightStick: Boolean = true,
)

/**
 * The setup checklist: every row reads its state from the device, so a killed app picks up at the
 * first unfinished row.
 */
class SetupViewModel(app: Application) : AndroidViewModel(app) {
    private val shell = (app as PocketBoltsApp).shell
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val emulators = com.brumeh.pocketbolts.emulators.EmulatorSetup(app, shell, retroArch)
    private val prefs = app.getSharedPreferences("setup", 0)

    /** The user's picks over our curation, read fresh: the Systems page changes them. */
    fun systemPicks() = getApplication<Application>().picks { emulators.version(it) != null }

    /** The device power in use: the chip's, or the one the user chose. */
    val tier get() = systemPicks().power

    /** The cores of every system that is set up (its picked core first), each downloaded once. */
    val cores get() = systemPicks().cores()

    /** [cores] plus any core ES-DE on this device was set to launch for a system that is on. */
    private fun coresToInstall(): List<Core> {
        val app = getApplication<Application>()
        val chosen = runCatching {
            val labels = app.assets.open("esde_cores.json").bufferedReader().use { it.readText() }
            val volumes = com.brumeh.pocketbolts.folders.Folders.volumes(app).map { it.path }
            com.brumeh.pocketbolts.retroarch.FrontendCores.esdeFolders(volumes).flatMap { dir ->
                com.brumeh.pocketbolts.retroarch.FrontendCores.cores(com.brumeh.pocketbolts.retroarch.FrontendCores.esdeChoices(dir), labels).toList()
            }
        }.getOrDefault(emptyList())
        return systemPicks().cores(chosen)
    }

    private val _ui = MutableStateFlow(SetupUi())
    val ui: StateFlow<SetupUi> = _ui.asStateFlow()

    // Kept in a field: preferences hold their listeners weakly. A move, its way back or its cancel rewrites
    // the saved folders: the rows follow, so applying them cannot point RetroArch back at the old ones.
    private val foldersMoved = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("roms", "bios", "saves", "states")) savedFolders()?.let { f -> _ui.update { it.copy(folders = f) } }
    }

    init {
        viewModelScope.launch { shell.shizuku.state.collect { refresh() } }
        prefs.registerOnSharedPreferenceChangeListener(foldersMoved)
    }

    override fun onCleared() = prefs.unregisterOnSharedPreferenceChangeListener(foldersMoved)

    fun refresh() {
        checkLeft()
        // Filters written by an older plan (Retro Crisis on Beetle PSX HW) are open again, so the next setup rewrites them.
        if (prefs.getBoolean("shaders_applied", false) && prefs.getInt(com.brumeh.pocketbolts.shaders.ShaderPlan.KEY_PLAN, 1) < com.brumeh.pocketbolts.shaders.ShaderPlan.PLAN) {
            prefs.edit().putBoolean("shaders_applied", false).apply()
        }
        // Set up before the picks existed: that setup used today's picks.
        if (prefs.getString(KEY_PICKS, null) == null && prefs.getBoolean(KEY_PROFILE, false)) prefs.edit().putString(KEY_PICKS, signature(systemPicks())).apply()
        // From before the choices were noted: what the Systems page holds now counts as applied, not as a new press.
        if (prefs.getString(KEY_CHOSEN, null) == null && prefs.getString(KEY_PICKS, null) != null) prefs.edit().putString(KEY_CHOSEN, systemPicks().choices()).apply()
        viewModelScope.launch {
            val access = shell.refresh()
            checkLooksOnce()
            _ui.update {
                it.copy(
                    access = access,
                    retroArch = retroArch.probe(),
                    // shortcut: without root we cannot list RetroArch's private cores folder, so we
                    // remember our own installs; switch to QUERY_INSTALLED_CORES when stable has it.
                    volumes = Folders.volumes(getApplication()),
                    folders = it.folders ?: savedFolders() ?: Folders.volumes(getApplication()).lastOrNull()?.let { v -> Folders.under(v.path) },
                    foldersApplied = prefs.getBoolean(KEY_FOLDERS, false),
                    controlsSaved = prefs.getBoolean("controls_saved", false),
                    padAuto = !prefs.getBoolean("controls_saved", false) && prefs.getString(com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO, null) != null,
                    profileApplied = prefs.getBoolean(KEY_PROFILE, false),
                    shadersApplied = prefs.getBoolean("shaders_applied", false),
                    looksApplied = prefs.getBoolean("looks_applied", false),
                    manual = prefs.getBoolean(KEY_MANUAL, false),
                    loaded = true,
                    picks = picks(),
                    // The first picked standalone still to open and set up, installed and still picked.
                    standaloneTodo = prefs.getString(KEY_STANDALONE_TODO, null).orEmpty().split(',')
                        .mapNotNull { n -> com.brumeh.pocketbolts.emulators.Standalone.entries.firstOrNull { it.name == n } }
                        .firstOrNull { emulators.version(it) != null && it in systemPicks().standalones() },
                )
            }
            // Needs the access just read: at a cold start the shell status is still empty before this.
            getApplication<PocketBoltsApp>().updater.removeLeftover()
            // After the page has its state: the whole config is a slow read through some shells. Through the shell or the folder
            // grant; a config that cannot be read shows no notice.
            val cfg = runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) }.getOrNull()
            val autoLoadOn = com.brumeh.pocketbolts.retroarch.AutoLoad.notice(
                prefs.getBoolean(KEY_PROFILE, false), cfg, prefs.getBoolean(com.brumeh.pocketbolts.retroarch.AutoLoad.KEEP, false),
            )
            // Shown before the next read, which can take a minute.
            _ui.update { it.copy(autoLoadOn = autoLoadOn) }
            // ES-DE's game lists, off the main thread: on a big library they take a minute and more.
            val coresDone = missingCores().isEmpty()
            _ui.update { it.copy(coresDone = coresDone, coresChecked = true) }
        }
    }

    /** Turns RetroArch's automatic state off, load and save: those two keys alone, taken back if the person kept them. */
    fun autoLoadOff() = run(str(R.string.busy_applying_profile)) {
        if (!closeGameFirst()) return@run
        retroArch.applyConfig(com.brumeh.pocketbolts.retroarch.AutoLoad.KEYS.associateWith { "false" }, taken = com.brumeh.pocketbolts.retroarch.AutoLoad.KEYS.toSet())
    }

    /** Keeps the automatic state on: remembered, and later writes of the profile and imports leave both keys alone. */
    fun keepAutoLoad() {
        prefs.edit().putBoolean(com.brumeh.pocketbolts.retroarch.AutoLoad.KEEP, true).apply()
        _ui.update { it.copy(autoLoadOn = false) }
    }

    fun installRetroArch(nightly: Boolean = false) = run(getApplication<Application>().getString(R.string.busy_dl_retroarch)) {
        retroArch.installStable(nightly) { p ->
            _ui.update { it.copy(progress = p, busy = if (p == null) getApplication<PocketBoltsApp>().getString(R.string.retroarch_installing) else str(R.string.busy_dl_retroarch)) }
        }
    }

    fun firstRun() = run(str(R.string.busy_first_run)) { retroArch.firstRun() }

    // A copy with root leaves RetroArch alone, but one that fails falls back to the sideload, which closes it: asked either way.
    fun installCores() = run(str(R.string.busy_installing_cores)) { if (closeGameFirst()) installCoresNow() }

    private suspend fun installCoresNow() {
        val app = getApplication<PocketBoltsApp>()
        // The sideload brings RetroArch up once per core: a cover hides it. Its overlay permission
        // comes through the shell; without it the cover stays hidden and nothing else changes.
        shell.allowOverlay(app)
        val cover = InstallCover(app).apply { show() }
        try {
            val cores = missingCores()
            cores.forEachIndexed { i, core ->
                val label = str(R.string.busy_installing_core, core.name, i + 1, cores.size)
                _ui.update { it.copy(busy = label, progress = i.toFloat() / cores.size) }
                cover.update(label)
                retroArch.installCore(core)
                prefs.edit().putStringSet(KEY_CORE_SET, installedCores() + core.lib).apply()
            }
        } finally {
            cover.hide()
        }
        // New cores need their filters and Game Boy palettes too: those steps run again.
        prefs.edit().putBoolean(KEY_CORES, true).putBoolean("shaders_applied", false).putBoolean("looks_applied", false).apply()
    }

    private fun installedCores(): Set<String> = installedCores(prefs, tier)

    /** Data files installed cores of systems that are on need beside them (ScummVM's engine data and themes); skipped while their folder is there. */
    private suspend fun installSystemFilesNow(step: (String, Float?) -> Unit) {
        val dir = (prefs.getString("bios", null) ?: retroArch.cfgPath("system_directory"))?.let { java.io.File(it) } ?: return
        retroArch.grantOwnStorage()
        for ((lib, files) in systemPicks().systemFiles()) {
            val (zip, folder) = files
            if (lib !in installedCores() || java.io.File(dir, folder).isDirectory) continue
            val name = Catalog.systems.flatMap { it.cores(tier) }.first { it.lib == lib }.name
            retroArch.installSystemFiles(zip, folder, dir) { p -> step(str(R.string.busy_system_files, name), p) }
        }
    }

    /** Reads ES-DE's game lists ([coresToInstall]): off the main thread. */
    private suspend fun missingCores(): List<Core> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        installedCores().let { done -> coresToInstall().filter { it.lib !in done } }
    }

    fun applyProfile() = run(str(R.string.busy_applying_profile)) { if (closeGameFirst()) applyProfileNow() }

    /** [com.brumeh.pocketbolts.ui.CloseGame]: last before a job that closes RetroArch, after its own questions. */
    private suspend fun closeGameFirst() = com.brumeh.pocketbolts.ui.CloseGame.pass(shell)

    private suspend fun applyProfileNow() {
        retroArch.grantOwnStorage() // counting the saves below needs it
        val cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig())
        // Player 1 for the built-in pad: a device that a button set to Back makes can't take it by being pressed first.
        val reserved = com.brumeh.pocketbolts.retroarch.PadReservation.builtIn(
            runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(getApplication()) }.getOrNull() != null,
            com.brumeh.pocketbolts.controls.connectedPads(),
        )
        val reservation = com.brumeh.pocketbolts.retroarch.PadReservation.values(reserved, cfg, retroArch.record().files[com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG].orEmpty())
        val profile = com.brumeh.pocketbolts.retroarch.AutoLoad.respect(
            BaseProfile.forTier(tier) + com.brumeh.pocketbolts.retroarch.RefreshRate.measure(getApplication()) + reservation,
            prefs.getBoolean(com.brumeh.pocketbolts.retroarch.AutoLoad.KEEP, false), cfg,
        )
        // Saves already in a folder keep the sorting RetroArch files them by (read after the folders step, so the folder chosen).
        retroArch.applyConfig(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.brumeh.pocketbolts.retroarch.SortKeys.respect(profile, cfg) { Folders.countFiles(it) }
        })
        // The core files also carry Looks' screen line: it stays when the tuning is rewritten.
        val dir = retroArch.configDir()
        retroArch.writeOverrides(com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, tier).mapValues { (path, text) ->
            val old = java.io.File(dir, path).takeIf { it.isFile }?.readText()?.takeIf(com.brumeh.pocketbolts.retroarch.Marks::ours)
            com.brumeh.pocketbolts.looks.ScreenFit.keepScreen(old, text)
        }, replace = replaceNext)
        writeCoreOptions()

        prefs.edit().putBoolean(KEY_PROFILE, true).apply()
    }

    /**
     * Once: an older profile, rerun by a setup after Looks, wrote whole pixels and the Ozone menu over
     * the saved shape and menu. If retroarch.cfg still shows that, Looks becomes a step to apply again
     * (nothing is written here). Checked only once, since the same values may be set by hand later;
     * a config that cannot be read is tried at the next start.
     */
    private suspend fun checkLooksOnce() {
        if (prefs.getBoolean(KEY_LOOKS_CHECKED, false)) return
        if (prefs.getBoolean("looks_applied", false)) {
            val cfg = runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) }.getOrNull() ?: return
            if (looksOverwritten(cfg, prefs.getString("aspect", null), prefs.getString("menu_driver", null))) prefs.edit().putBoolean("looks_applied", false).apply()
        }
        prefs.edit().putBoolean(KEY_LOOKS_CHECKED, true).apply()
    }

    /** SD card by default when there is one: that is where most people keep games. */
    fun chooseVolume(v: Volume) = _ui.update { it.copy(folders = Folders.under(v.path), foldersApplied = false) }

    fun changeFolder(f: Folders) = _ui.update { it.copy(folders = f, foldersApplied = false) }

    /** Creates the folders and points RetroArch at them, after asking about folders it would replace ([askFirst]). */
    fun applyFolders() = run(str(R.string.busy_creating_folders)) {
        if (!askFirst(setup = false) { kept -> if (closeGameFirst()) applyFoldersNow(kept) }) { if (closeGameFirst()) applyFoldersNow(emptyMap()) }
    }

    private var afterAnswer: (suspend (Map<String, String>) -> Unit)? = null

    /**
     * Before anything is written: the folders RetroArch uses now that writing ours would replace ([Folders.keepRows]).
     * None: false, the caller goes on. Some: they are asked about ([SetupUi.keepAsk]) and [then] runs with the kept ones
     * (key to the place RetroArch uses) once answered; B or leaving the page runs nothing. A cfg that cannot be read: none.
     */
    private suspend fun askFirst(setup: Boolean, then: suspend (Map<String, String>) -> Unit): Boolean {
        val rows = keepRowsNow()
        if (rows.isEmpty()) return false
        afterAnswer = then
        _ui.update { it.copy(keepAsk = KeepAsk(rows, setup)) }
        return true
    }

    /**
     * [Folders.keepRows] for the folders on screen. No retroarch.cfg yet (RetroArch installed again): every key reads unset, so
     * saves and states left in RetroArch's own folder are still found. A cfg that cannot be read otherwise: nothing to ask.
     */
    private suspend fun keepRowsNow(): List<Folders.KeepRow> {
        val f = _ui.value.folders ?: return emptyList()
        val cfg = try {
            com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig())
        } catch (e: com.brumeh.pocketbolts.RetroArchNotOpened) {
            emptyMap()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return emptyList()
        }
        // Counting files needs it: on a first setup nothing has asked for it yet, and an empty folder would be asked about.
        runCatching { retroArch.grantOwnStorage() }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // Saves at "default" from a frontend sit beside the games: the games folders RetroArch, Bolts and this page name.
            val games = Folders.gamesFolders(getApplication(), cfg, f.roms)
            val defaults = Folders.DEFAULT_PLACES.keys.any { cfg[it]?.trim().let { v -> v.isNullOrEmpty() || v == "default" } }
            f.keepRows(cfg, savedFolders(), prefs.getString(KEY_ROMS_KEPT, null), if (defaults) Folders.besideGames(games) else emptyMap()) { Folders.countFiles(it) }
        }
    }

    /** The question's answer: [keep] the listed folders, or use the new ones for all four. */
    fun answerKeep(keep: Boolean) {
        val ask = _ui.value.keepAsk ?: return
        val then = afterAnswer ?: return
        clearKeepAsk()
        val kept = if (keep) ask.rows.associate { it.key to it.now } else emptyMap()
        // Use the new folders: a ROMs folder kept at an earlier question goes too.
        if (!keep) prefs.edit().remove(KEY_ROMS_KEPT).apply()
        if (!keep && ask.rows.any { it.key in Folders.DEFAULT_PLACES && it.now == Folders.DEFAULT_PLACES[it.key] && it.files != 0 })
            prefs.edit().putBoolean(KEY_LEFT, true).putBoolean(KEY_LEFT_SETUP, true).apply()
        run(str(if (ask.setup) R.string.busy_setting_up else R.string.busy_creating_folders)) { then(kept) }
    }

    /** B, leaving the page, or a folder changed on it: the question goes and nothing is written. */
    fun clearKeepAsk() {
        afterAnswer = null
        _ui.update { it.copy(keepAsk = null) }
    }

    /**
     * Writes the folders: [kept] keys stay in retroarch.cfg as they are, and kept BIOS, saves and states become Bolts'
     * folders too (Backup, BIOS copy and Move follow them); a kept ROMs value is remembered, Bolts' games folder stays new.
     */
    private suspend fun applyFoldersNow(answered: Map<String, String>) {
        // A ROMs folder kept before stays kept on every apply (Create folders, Set up everything, new picks) until Use the new folders.
        val cfgRoms = try {
            com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig())[Folders.ROMS_KEY]
        } catch (e: com.brumeh.pocketbolts.RetroArchNotOpened) { null }
        val kept = Folders.withKeptRoms(answered, prefs.getString(KEY_ROMS_KEPT, null), cfgRoms)
        val f = _ui.value.folders?.keeping(kept) ?: return
        val p = systemPicks()
        retroArch.createFolders(f.toCreate(p.systems().filter(p::enabled)))
        retroArch.applyConfig(f.retroArchKeys() - kept.keys)
        prefs.edit().putString("roms", f.roms).putString("bios", f.bios).putString("saves", f.saves)
            .putString("states", f.states).putBoolean(KEY_FOLDERS, true)
            .apply { kept[Folders.ROMS_KEY]?.let { putString(KEY_ROMS_KEPT, it) } ?: remove(KEY_ROMS_KEPT) }.apply()
        // Kept saves may sit only beside the games: the kept note follows what RetroArch's folder holds.
        checkOwn()
    }

    /** Folders: whether RetroArch's own folder still holds the earlier saves or states the left note speaks of (a listing, off the main thread). */
    fun checkLeft() = viewModelScope.launch {
        checkOwn()
        if (!prefs.getBoolean(KEY_LEFT, false)) return@launch
        val left = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Folders.DEFAULT_PLACES.values.any { (Folders.countFiles(it) ?: 1) > 0 } }
        if (!left) prefs.edit().remove(KEY_LEFT).remove(KEY_LEFT_SETUP).apply()
        _ui.update { it.copy(leftNote = left, leftNoteSetup = left && prefs.getBoolean(KEY_LEFT_SETUP, false)) }
    }

    /** Setup said the left note once. */
    fun leftNoteSeen() = prefs.edit().remove(KEY_LEFT_SETUP).apply()

    /** Which of RetroArch's own saves and states folders hold files ([SetupUi.ownHolds]), a listing off the main thread. */
    private suspend fun checkOwn() {
        val holds = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Folders.DEFAULT_PLACES.filterValues { (Folders.countFiles(it) ?: 1) > 0 }.keys }
        // The same condition the next apply keeps it by.
        val romsKept = prefs.getString(KEY_ROMS_KEPT, null)?.let { kept ->
            val cfgRoms = runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig())[Folders.ROMS_KEY] }.getOrNull()
            Folders.withKeptRoms(emptyMap(), kept, cfgRoms)[Folders.ROMS_KEY]
        }
        _ui.update { it.copy(ownHolds = holds, romsKept = romsKept) }
    }

    private fun savedFolders(): Folders? {
        val roms = prefs.getString("roms", null) ?: return null
        return Folders(roms, prefs.getString("bios", "")!!, prefs.getString("saves", "")!!, prefs.getString("states", "")!!)
    }

    fun chooseManually() {
        prefs.edit().putBoolean(KEY_MANUAL, true).apply()
        _ui.update { it.copy(manual = true) }
    }

    /**
     * The Recommended setup: every unfinished step in order, with this device's picks (SD card
     * when there is one, filters by chip power, default looks). Controls and BIOS need the user,
     * so the "We picked" card sends them there after. [shaders] and [looks] come from the extras
     * screen, which owns those choices.
     */
    fun recommended(shaders: suspend ((String, Float?) -> Unit) -> Unit, looks: suspend () -> Unit) = run(str(R.string.busy_setting_up)) {
        val go: suspend (Map<String, String>) -> Unit = go@{ kept ->
            // Once for the whole run, after the folders question.
            if (!closeGameFirst()) return@go
            // After an update or a Systems change its steps are marked done, but what moved is written again.
            redo(prefs.getString(KEY_PICKS, null) != null && (picksPending() || curationChanges().isNotEmpty()))
            setUp(shaders, looks, kept)
        }
        // Asked first, only when the run will write the folders, and for settings it would replace; nothing runs before the answer.
        val changes = settingsChanges(redoing(prefs.getString(KEY_PICKS, null) != null && (picksPending() || curationChanges().isNotEmpty())))
        if (changes.isEmpty()) {
            if (prefs.getBoolean(KEY_FOLDERS, false) || !askFirst(setup = true, go)) go(emptyMap())
            return@run
        }
        val rows = if (prefs.getBoolean(KEY_FOLDERS, false)) emptyList() else keepRowsNow()
        // One question for both: Keep these keeps the folders and the settings, Use Bolts' takes the new folders and Bolts' settings.
        askSettings(SettingsAsk(changes, setup = true, folders = rows.takeIf { it.isNotEmpty() }?.let { KeepAsk(it, true) })) { keep ->
            val kept = if (keep) rows.associate { it.key to it.now } else emptyMap()
            if (!keep && rows.isNotEmpty()) keptFoldersGone(rows)
            go(kept)
        }
    }

    private var afterSettings: (suspend (Boolean) -> Unit)? = null

    /** Core files of the person's where a listed key takes Bolts' value ("path|key"): the next profile write's. */
    private var replaceNext: Set<String> = emptySet()

    internal fun askSettings(ask: SettingsAsk, then: suspend (Boolean) -> Unit) {
        afterSettings = then
        _ui.update { it.copy(settingsAsk = ask) }
    }

    /**
     * The answer: [keep] marks every listed setting as the person's (Bolts no longer writes it), else Bolts' values go in,
     * also into the person's own core files. Then the press runs.
     */
    fun answerSettings(keep: Boolean) {
        val ask = _ui.value.settingsAsk ?: return
        val then = afterSettings ?: return
        clearSettingsAsk()
        run(str(R.string.busy_setting_up)) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (keep) ask.changes.groupBy { it.file }.forEach { (file, cs) -> retroArch.keep(file, cs.flatMap { c -> realKeys(c.key) }.toSet()) }
            }
            replaceNext = if (keep) emptySet() else ask.changes.map { "${it.file}|${it.key}" }.toSet()
            try { then(keep) } finally { replaceNext = emptySet() }
            refreshKeptNow()
        }
    }

    /** B, or leaving the page: nothing written, nothing marked. */
    fun clearSettingsAsk() {
        afterSettings = null
        _ui.update { it.copy(settingsAsk = null) }
    }

    /** Use the new folders at the joint question: as [answerKeep] does for them. */
    private fun keptFoldersGone(rows: List<Folders.KeepRow>) {
        prefs.edit().remove(KEY_ROMS_KEPT).apply()
        if (rows.any { it.key in Folders.DEFAULT_PLACES && it.now == Folders.DEFAULT_PLACES[it.key] && it.files != 0 })
            prefs.edit().putBoolean(KEY_LEFT, true).putBoolean(KEY_LEFT_SETUP, true).apply()
    }

    /** The done flags a run clears ([stepsToRedo]) when [changed]: which of its writes happen. */
    private fun redoing(changed: Boolean): Pair<Boolean, Boolean> {
        val powerChanged = prefs.getString(KEY_PICKS, null)?.substringBefore('|') != systemPicks().power.name
        val keys = stepsToRedo(changed, powerChanged)
        return (!prefs.getBoolean(KEY_PROFILE, false) || KEY_PROFILE in keys) to (!prefs.getBoolean("looks_applied", false) || "looks_applied" in keys)
    }

    /** Looks' screen shape is two keys in retroarch.cfg, shown and kept as one setting. */
    private fun realKeys(key: String) = if (key == com.brumeh.pocketbolts.retroarch.SettingNames.LOOKS_SHAPE) SHAPE_KEYS else setOf(key)

    private fun shapeOf(values: Map<String, String>): String? {
        val ratio = values["aspect_ratio_index"]?.trim() ?: return null
        val whole = values["video_scale_integer"]?.trim() ?: return null
        return com.brumeh.pocketbolts.looks.Aspect.entries.firstOrNull { it.cfg() == mapOf("aspect_ratio_index" to ratio, "video_scale_integer" to whole) }?.name ?: "$ratio · $whole"
    }

    /** [values] with Looks' screen shape as one key, when both of its keys are there. */
    private fun withShape(values: Map<String, String>) = shapeOf(values)?.let { values + (com.brumeh.pocketbolts.retroarch.SettingNames.LOOKS_SHAPE to it) } ?: values

    /**
     * What a run would replace of what someone chose ([com.brumeh.pocketbolts.retroarch.KeepCheck]): the profile and the core
     * files when [redo]'s first is on, Looks' menu and screen shape when its second is. A config that cannot be read: nothing.
     */
    private suspend fun settingsChanges(redo: Pair<Boolean, Boolean>): List<com.brumeh.pocketbolts.retroarch.KeepCheck.Changed> {
        val (profile, looks) = redo
        if (!profile && !looks) return emptyList()
        val cfg = try { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return emptyList()
        }
        runCatching { retroArch.grantOwnStorage() }
        val dir = runCatching { retroArch.configDir() }.getOrNull()
        val CFG = com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG
        val shape = com.brumeh.pocketbolts.retroarch.SettingNames.LOOKS_SHAPE
        val aspect = com.brumeh.pocketbolts.looks.Aspect.saved(prefs.getString("aspect", null))
        val menu = com.brumeh.pocketbolts.looks.MenuDriver.entries.firstOrNull { it.name == prefs.getString("menu_driver", null) } ?: com.brumeh.pocketbolts.looks.MenuDriver.OZONE
        val looksValues = mapOf(shape to aspect.name, "menu_driver" to menu.id)
        // Read on the main thread, as the profile's write reads it.
        val measured = com.brumeh.pocketbolts.retroarch.RefreshRate.measure(getApplication())
        val profileTier = tier
        val profileCores = cores
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val writes = planned(cfg, profile, measured, profileTier, profileCores)
            if (looks) writes[CFG] = writes[CFG].orEmpty() + looksValues
            val now = { file: String ->
                if (file == CFG) withShape(cfg)
                else dir?.let { java.io.File(it, file) }?.takeIf { it.isFile }?.let { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(it.readText()) }
            }
            val r = retroArch.record()
            val record = r.copy(
                files = r.files + (CFG to withShape(r.files[CFG].orEmpty())),
                kept = r.kept + (CFG to r.kept[CFG].orEmpty().let { k -> if (k.containsAll(SHAPE_KEYS)) k + shape else k }),
            ).takeIf { r.files.isNotEmpty() || r.kept.isNotEmpty() }
            val rebuilt = if (record == null) com.brumeh.pocketbolts.retroarch.KeepCheck.rebuilt(prefs.getString(KEY_PICKS, null), looksValues, cfg) else null
            com.brumeh.pocketbolts.retroarch.KeepCheck.changes(writes, now, record, rebuilt, com.brumeh.pocketbolts.retroarch.SettingNames.NAMES.keys)
        }
    }

    /** What the profile writes, per file (retroarch.cfg, each core's .cfg and .opt), with retroarch.cfg as it is [cfg]. */
    private fun planned(cfg: Map<String, String>, profile: Boolean, measured: Map<String, String>, tier: Tier, cores: List<com.brumeh.pocketbolts.retroarch.Core>): MutableMap<String, Map<String, String>> {
        val writes = mutableMapOf<String, Map<String, String>>()
        if (!profile) return writes
        val p = com.brumeh.pocketbolts.retroarch.AutoLoad.respect(BaseProfile.forTier(tier) + measured, prefs.getBoolean(com.brumeh.pocketbolts.retroarch.AutoLoad.KEEP, false), cfg)
        writes[com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG] = com.brumeh.pocketbolts.retroarch.SortKeys.respect(p, cfg) { Folders.countFiles(it) }
        com.brumeh.pocketbolts.retroarch.CoreTuning.files(cores, tier).forEach { (path, text) -> writes[path] = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(text) }
        cores.forEach { c -> com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions[c.lib]?.let { writes["${c.configDir}/${c.configDir}.opt"] = it } }
        return writes
    }

    fun refreshKept() = viewModelScope.launch { refreshKeptNow() }

    private suspend fun refreshKeptNow() {
        val kept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { retroArch.kept() }
        _ui.update { it.copy(keptSettings = keptCount(kept)) }
    }

    /** How many settings the person kept (Looks' screen shape counted once), for Systems' line. */
    private fun keptCount(kept: Map<String, Set<String>>) =
        kept.entries.sumOf { (_, keys) -> keys.size - if (keys.containsAll(SHAPE_KEYS)) 1 else 0 }

    /**
     * Use Bolts' values: every kept setting gets Bolts' value back and is Bolts' again, with no question (the person's own
     * press). Only the kept keys are written, each in its own file: what changed since, nobody was asked about, stays.
     */
    fun useBoltsValues() = run(str(R.string.busy_applying_profile)) {
        if (!closeGameFirst()) return@run
        val kept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { retroArch.kept() }
        val cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig())
        val CFG = com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG
        // Looks' values only once Looks was applied: never its defaults over a menu nobody set here.
        val looks = if (prefs.getBoolean("looks_applied", false)) {
            val aspect = com.brumeh.pocketbolts.looks.Aspect.saved(prefs.getString("aspect", null))
            val menu = com.brumeh.pocketbolts.looks.MenuDriver.entries.firstOrNull { it.name == prefs.getString("menu_driver", null) } ?: com.brumeh.pocketbolts.looks.MenuDriver.OZONE
            aspect.cfg() + menu.cfg(prefs.getInt("menu_theme", 1))
        } else emptyMap()
        val measured = com.brumeh.pocketbolts.retroarch.RefreshRate.measure(getApplication())
        val profileTier = tier
        val profileCores = cores
        val writes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            planned(cfg, true, measured, profileTier, profileCores).also { it[CFG] = it[CFG].orEmpty() + looks }
        }
        val back = com.brumeh.pocketbolts.retroarch.KeepWrites.boltsValues(writes, kept)
        back.forEach { (file, values) ->
            if (file == CFG) retroArch.applyConfig(values, taken = values.keys) else retroArch.writeKeys(file, values)
        }
        // Kept keys with nothing to write now (a core no longer picked, Looks never applied) are Bolts' again too: the next
        // write that has them sets them. Only what was written counts for the line.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { retroArch.written.unkeep() }
        refreshKeptNow()
        val n = keptCount(back.mapValues { it.value.keys })
        _ui.update { it.copy(valuesBack = n.takeIf { it > 0 }) }
    }

    /** Clears the done flags [stepsToRedo] names, so the setup that follows writes them again. */
    private fun redo(changed: Boolean) {
        val powerChanged = prefs.getString(KEY_PICKS, null)?.substringBefore('|') != systemPicks().power.name
        val keys = stepsToRedo(changed, powerChanged)
        prefs.edit().apply { keys.forEach { putBoolean(it, false) } }.apply()
    }

    /** ES-DE's chosen emulators; [pressed]: systems whose standalone the person just applied (see the shared function). */
    private suspend fun writeEsdeLabels(pressed: Set<String> = emptySet()) =
        writeEsdeLabels(getApplication(), retroArch, prefs, systemPicks(), pressed)

    /** What the picks were at the last setup: "Apply changes" shows only when they differ. */
    private fun signature(p: com.brumeh.pocketbolts.systems.Picks) = buildString {
        append(p.power)
        p.systems().forEach { s ->
            append('|').append(s).append(':').append(p.emulator(s)).append(',').append(p.enabled(s))
            Catalog.systems.firstOrNull { it.id == s }?.let { append(',').append(p.core(it).lib) }
        }
    }

    /** The picks changed since the last setup or apply. */
    fun picksPending() = prefs.getString(KEY_PICKS, null) != signature(systemPicks())

    /**
     * Sets up what the Systems page changed: the setup runs again, with the profile and per-core
     * tuning rewritten and, when the power changed, the filters and looks too.
     */
    fun applyPicks(shaders: suspend ((String, Float?) -> Unit) -> Unit, looks: suspend () -> Unit) = run(str(R.string.busy_setting_up)) {
        if (!closeGameFirst()) return@run
        // No place for the folders question here: a folder step that would ask is left undone, for Setup's own button.
        val asks = applyLeavesFolders(prefs.getBoolean(KEY_FOLDERS, false), keepRowsNow())
        val go: suspend () -> Unit = {
            redo(true)
            setUp(shaders, looks, emptyMap(), skipFolders = asks)
        }
        // Settings the person changed that this would replace: asked first, nothing written before the answer.
        val changes = settingsChanges(redoing(true))
        if (changes.isEmpty()) go() else askSettings(SettingsAsk(changes, setup = false)) { go() }
    }

    private suspend fun setUp(shaders: suspend ((String, Float?) -> Unit) -> Unit, looks: suspend () -> Unit, kept: Map<String, String>, skipFolders: Boolean = false) {
        if (!_ui.value.access.hasShell) throw com.brumeh.pocketbolts.Told(str(R.string.recommended_needs_access))
        fun step(label: String, p: Float? = null) = _ui.update { it.copy(busy = label, progress = p) }
        // The only moment the run needs the user: first, before any download.
        val pad = padCheck()
        var ra = retroArch.probe()
        if (ra.version == null) {
            retroArch.installStable { p -> step(if (p == null) getApplication<PocketBoltsApp>().getString(R.string.retroarch_installing) else str(R.string.busy_dl_retroarch), p) }
            ra = retroArch.probe()
        }
        if (!ra.firstRunDone) { step(str(R.string.busy_first_run)); retroArch.firstRun() }
        // With the RetroArch files, before the standalones read the profile (EmulatorSetup.ownProfile).
        pad?.let { step(str(R.string.busy_applying)); writeCheckedPad(it) }
        if (missingCores().isNotEmpty()) installCoresNow()
        installSystemFilesNow(::step)
        // A standalone's ES-DE label only for a pick the person changed and applied now (never on a first setup or an update).
        writeEsdeLabels(changedSince(prefs.getString(KEY_CHOSEN, null), systemPicks().choices()))
        if (!prefs.getBoolean(KEY_FOLDERS, false)) { if (!skipFolders) { step(str(R.string.busy_creating_folders)); applyFoldersNow(kept) } }
        // Systems turned on or new in this version since: their games folders.
        else _ui.value.folders?.let { f -> val p = systemPicks(); retroArch.createFolders(f.toCreate(p.systems().filter(p::enabled))) }
        if (!prefs.getBoolean(KEY_PROFILE, false)) { step(str(R.string.busy_recommended_settings)); applyProfileNow() }
        if (!prefs.getBoolean("shaders_applied", false)) shaders { label, p -> step(label, p) }
        if (!prefs.getBoolean("looks_applied", false)) { step(str(R.string.busy_applying_looks)); looks() }
        // The standalones we (or the user) picked: installed, and set up where this app can write
        // their settings. Store-only apps and guided first setups stay on Emulators.
        // An app just installed (or never opened) has no settings yet: it is the next step, not a failure.
        val todo = mutableListOf<String>()
        for (e in systemPicks().standalones()) {
            if (e.source is com.brumeh.pocketbolts.emulators.Source.Store) continue
            if (emulators.version(e) == null) {
                step(str(R.string.emu_installing, e.label))
                emulators.install(e) { p -> step(str(R.string.emu_installing, e.label), p) }
            }
            if (emulators.version(e) != null && emulators.canConfigure(e)) {
                step(str(R.string.busy_applying))
                try {
                    emulators.applyRecommended(e, tier.standalone)
                } catch (x: Exception) {
                    if (x is kotlinx.coroutines.CancellationException || !com.brumeh.pocketbolts.needsFirstOpen(x)) throw x
                    todo += e.name
                }
            } else if (e in setOf(com.brumeh.pocketbolts.emulators.Standalone.ARMSX1, com.brumeh.pocketbolts.emulators.Standalone.ARMSX2, com.brumeh.pocketbolts.emulators.Standalone.ARMSX3) && emulators.version(e) != null) {
                // Without root ARMSX's settings wait for its guided route on Emulators, but its "Bolts" pad
                // profile is a shared-storage file: refreshed now, so it follows a new Controls profile.
                runCatching { emulators.dropPadProfile(e) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
        }
        prefs.edit().putString(KEY_STANDALONE_TODO, todo.joinToString(",")).apply()
        // An app this one installed as our pick, no longer ours, stops counting as the user's choice.
        systemPicks().holdOverFormerPicks()
        prefs.edit().putString(KEY_PICKS, signature(systemPicks())).putString(KEY_CHOSEN, systemPicks().choices()).putString(KEY_CURATION, kotlinx.serialization.json.Json.encodeToString(curationNow(systemPicks()))).apply()
    }

    /** What Setup's notice lists: a new system that starts off is only marked on Systems. */
    fun noticeChanges(): List<com.brumeh.pocketbolts.systems.CurationChange> =
        systemPicks().let { p -> curationChanges().filterNot { it.added && !p.enabled(it.system) } }

    /** What our curation changed since the last setup, for systems the user left on our picks; none before the first setup. */
    fun curationChanges(): List<com.brumeh.pocketbolts.systems.CurationChange> {
        if (!prefs.getBoolean(KEY_PROFILE, false) && prefs.getString(KEY_PICKS, null) == null) return emptyList()
        val p = systemPicks()
        val old = prefs.getString(KEY_CURATION, null)?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
            // Set up before this was kept: that setup had today's curation.
            ?: return emptyList<com.brumeh.pocketbolts.systems.CurationChange>().also { prefs.edit().putString(KEY_CURATION, kotlinx.serialization.json.Json.encodeToString(curationNow(p))).apply() }
        // Another power was chosen since: the page's "Apply changes" covers that, not this notice.
        if (old[POWER_KEY] != p.power.name) return emptyList()
        return com.brumeh.pocketbolts.systems.Picks.curationChanges(old - POWER_KEY, p.curation(), p::changed) + screenChanges(p)
    }

    /**
     * Looks applied as "Original" (whole pixels everywhere), now Fit: the systems on RetroArch that
     * Fit draws at full height on this panel get new screen settings, through the same notice.
     */
    private fun screenChanges(p: com.brumeh.pocketbolts.systems.Picks): List<com.brumeh.pocketbolts.systems.CurationChange> {
        if (prefs.getString("aspect", null) != OLD_ASPECT || !prefs.getBoolean("looks_applied", false)) return emptyList()
        val (w, h) = com.brumeh.pocketbolts.looks.ScreenFit.panel(getApplication())
        val crop = prefs.getBoolean(ExtrasViewModel.KEY_CROP, true)
        return Catalog.systems
            .filter { p.enabled(it.id) && p.emulator(it.id) == com.brumeh.pocketbolts.emulators.RETROARCH && com.brumeh.pocketbolts.looks.ScreenFit.integer(it.id, w, h, crop, p.core(it).lib) == null }
            .map { it.id }
            .map { com.brumeh.pocketbolts.systems.CurationChange(it, com.brumeh.pocketbolts.emulators.RETROARCH, com.brumeh.pocketbolts.emulators.RETROARCH) }
    }

    private fun curationNow(p: com.brumeh.pocketbolts.systems.Picks) = p.curation() + (POWER_KEY to p.power.name)

    private fun picks(): List<String> =
        listOfNotNull(
            getApplication<PocketBoltsApp>().resources.getQuantityString(R.plurals.picks_cores, cores.size, cores.size, str(tierLabel(tier))),
            prefs.getString("roms", null)?.let { str(R.string.picks_games, it) },
            prefs.getString("shader_style", null)?.let { st ->
                // Best falls back to Light on weak chips (ShaderPlan.pick).
                val style = runCatching { com.brumeh.pocketbolts.shaders.ShaderStyle.valueOf(st) }.getOrNull()
                when {
                    style == null -> null
                    style == com.brumeh.pocketbolts.shaders.ShaderStyle.BEST && tier == com.brumeh.pocketbolts.retroarch.Tier.LOW -> str(R.string.picks_filters_light)
                    else -> str(R.string.picks_filters, str(style.label).lowercase())
                }
            },
            prefs.getString("menu_driver", null)?.let { m ->
                val menu = runCatching { com.brumeh.pocketbolts.looks.MenuDriver.valueOf(m).label }.getOrDefault(m)
                val aspect = com.brumeh.pocketbolts.looks.Aspect.saved(prefs.getString("aspect", null)).label
                str(R.string.picks_menu, menu, str(aspect).lowercase())
            },
            // Emulators a system keeps as its default because they were already installed.
            com.brumeh.pocketbolts.emulators.Standalone.kept(tier.standalone, { s -> prefs.getString("preferred_$s", null) }) { e -> emulators.version(e) != null }
                .takeIf { it.isNotEmpty() }
                ?.joinToString(", ") { (g, e) -> str(R.string.picks_kept_item, e.label, g.joinToString(" / ") { id -> Catalog.systems.firstOrNull { it.id == id }?.name ?: com.brumeh.pocketbolts.emulators.Standalone.SYSTEM_NAMES[id] ?: id }) }
                ?.let { str(R.string.picks_kept, it) },
        )


    private fun str(id: Int, vararg args: Any): String = getApplication<PocketBoltsApp>().getString(id, *args)

    fun restoreConfig() = run(str(R.string.busy_restoring)) {
        if (!closeGameFirst()) return@run
        // Before the old retroarch.cfg comes back: the override folder is read from the one Bolts wrote,
        // where its files are (the user's old cfg may name another folder, or none).
        val dir = java.io.File(retroArch.configDir())
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.brumeh.pocketbolts.looks.Frames.off(dir) }
        retroArch.removeOverrides(ownOverrides())
        removeCropOptions()
        retroArch.restoreConfig()
        // The folders and controls lived in that config: their steps are open again.
        prefs.edit().putBoolean(KEY_FOLDERS, false).putBoolean("controls_saved", false).remove(com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO)
            .putBoolean(KEY_PROFILE, false).putBoolean("shaders_applied", false).putBoolean("looks_applied", false).apply()
    }

    private var check: com.brumeh.pocketbolts.controls.PadCheck? = null
    private var checkPad: com.brumeh.pocketbolts.controls.Pad? = null
    /** 0, 1: the button asked for; 2: ended. Each change restarts the 20 s wait. */
    private val checkStep = MutableStateFlow(-1)
    private var moving = false

    /**
     * The two-press check, when it applies: a recognised model with a layout for the pad connected
     * now, and no profile saved by the user or set by an earlier check. Returns the profile to write.
     */
    private suspend fun padCheck(): com.brumeh.pocketbolts.controls.PadMapping? {
        val app = getApplication<Application>()
        if (prefs.getBoolean("controls_saved", false) || prefs.getString(com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO, null) != null) return null
        val device = runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(app) }.getOrNull() ?: return null
        val found = com.brumeh.pocketbolts.controls.connectedPads().firstOrNull() ?: return null
        val pad = device.sticks?.let(found::withSticks) ?: found
        // Unconfirmed layouts (one unit read so far) only in debug builds, for testing the check.
        val layouts = com.brumeh.pocketbolts.controls.PadLayouts.candidates(device.id, pad, com.brumeh.pocketbolts.BuildConfig.DEBUG)
        if (layouts.isEmpty() || userProfile(pad)) return null
        val c = com.brumeh.pocketbolts.controls.PadCheck(layouts)
        checkPad = pad
        moving = false
        check = c
        checkStep.value = 0
        _ui.update { it.copy(padCheck = PadCheckUi(model = com.brumeh.pocketbolts.controls.PadLayouts.shortName(device.name), form = device.form, leftStick = pad.leftStick, rightStick = pad.rightStick)) }
        try {
            while (c.outcome == null) {
                val s = checkStep.value
                if (kotlinx.coroutines.withTimeoutOrNull(PRESS_WAIT) { checkStep.first { it != s } } == null) c.timeOut()
            }
        } finally {
            check = null
        }
        _ui.update { it.copy(padCheck = it.padCheck?.copy(outcome = c.outcome, wrong = false)) }
        return (c.outcome as? com.brumeh.pocketbolts.controls.PadCheck.Outcome.Matched)?.layout?.mapping(pad)
    }

    /** A profile of ours for [pad] that the user saved (not set by the check): never written over. */
    private suspend fun userProfile(pad: com.brumeh.pocketbolts.controls.Pad): Boolean = runCatching {
        retroArch.grantOwnStorage()
        val here = com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge("", mapOf("input_device" to pad.name, "input_vendor_id" to "${pad.vendorId}", "input_product_id" to "${pad.productId}"))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { retroArch.ownAutoconfig().values }
            .any { com.brumeh.pocketbolts.controls.sameDevice(it, here) && !com.brumeh.pocketbolts.controls.PadMapping.isAuto(it) }
    }.getOrDefault(true)

    /** Written where Controls saves it, with the same remaps and no touch overlay. */
    private suspend fun writeCheckedPad(m: com.brumeh.pocketbolts.controls.PadMapping) {
        val remaps = retroArch.writeRemaps(com.brumeh.pocketbolts.controls.Remaps.files(m.leftStick, tier))
        retroArch.applyConfig(retroArch.installAutoconfig(m) + remaps + mapOf("input_overlay_enable" to "false"))
        prefs.edit().putString(com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO, m.model).apply()
    }

    /** Key events from the activity: while the check asks, every key of the pad is its. */
    fun onPadKey(e: android.view.KeyEvent): Boolean {
        val c = check ?: return false
        if (e.deviceId != checkPad?.id) return false
        if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) feedCheck(c, c.onKey(e.keyCode))
        return true
    }

    /** D-pad hat, sticks and triggers: a move away from rest is a wrong press. */
    fun onPadMotion(e: android.view.MotionEvent): Boolean {
        val c = check ?: return false
        if (e.deviceId != checkPad?.id) return false
        val active = MOTION_AXES.any { kotlin.math.abs(e.getAxisValue(it)) > 0.5f }
        if (active && !moving) feedCheck(c, c.onWrong())
        moving = active
        return true
    }

    /** The touch Skip on the card. */
    fun skipCheck() {
        val c = check ?: return
        c.skip()
        feedCheck(c, com.brumeh.pocketbolts.controls.PadCheck.Feedback.DONE)
    }

    private fun feedCheck(c: com.brumeh.pocketbolts.controls.PadCheck, f: com.brumeh.pocketbolts.controls.PadCheck.Feedback) {
        if (f == com.brumeh.pocketbolts.controls.PadCheck.Feedback.NONE) return
        _ui.update { it.copy(padCheck = it.padCheck?.copy(step = c.step, wrong = f == com.brumeh.pocketbolts.controls.PadCheck.Feedback.WRONG)) }
        checkStep.value = if (c.outcome != null) 2 else c.step
    }

    /** Looks' overscan lines out of each core's options file (the file goes when only they were in it). */
    private suspend fun removeCropOptions() {
        val dir = retroArch.configDir()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            for (core in Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }) {
                val opt = java.io.File(java.io.File(dir, core.configDir), "${core.configDir}.opt").takeIf { it.isFile } ?: continue
                // Looks' overscan lines and the profile's core options.
                val ours = com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(core.lib, true).keys + com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(core.lib, false).keys +
                    com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions[core.lib].orEmpty().keys
                val rest = com.brumeh.pocketbolts.retroarch.RetroArchCfg.without(opt.readText(), ours)
                if (rest == null) opt.delete() else opt.writeText(rest)
            }
        }
    }

    /** The profile's core options (CoreTuning.coreOptions) into each core's options file; the rest of it stays. */
    private suspend fun writeCoreOptions() {
        retroArch.grantOwnStorage()
        val dir = retroArch.configDir()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            for (core in Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }) {
                val options = com.brumeh.pocketbolts.retroarch.CoreTuning.coreOptions[core.lib] ?: continue
                val target = "${core.configDir}/${core.configDir}.opt"
                val write = com.brumeh.pocketbolts.retroarch.KeepWrites.options(options, retroArch.kept()[target].orEmpty())
                val opt = java.io.File(java.io.File(dir, core.configDir), "${core.configDir}.opt")
                opt.parentFile?.mkdirs()
                opt.writeText(com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge(if (opt.isFile) opt.readText() else "", write))
                retroArch.remember(target, write)
            }
        }
    }

    /** Every override file Bolts can write: the per-core tuning and the per-system screen files. */
    private fun ownOverrides(): Set<String> =
        com.brumeh.pocketbolts.retroarch.CoreTuning.files(Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }, tier).keys +
            com.brumeh.pocketbolts.looks.ScreenFit.allPaths()

    fun installShizuku() = viewModelScope.launch { (getApplication<PocketBoltsApp>()).shizukuInstaller.installLatest() }

    /** Shizuku's download and install, for the Access step. */
    val shizukuSetup get() = getApplication<PocketBoltsApp>().shizukuInstaller.state

    /** Only the access backends: the Access step looks again every second and a half. */
    fun refreshAccess() {
        viewModelScope.launch { val access = shell.refresh(); _ui.update { it.copy(access = access) } }
    }

    /** Writes the one-line starter AYANEO's Root Script runs to start Shizuku as root; its path, or null. */
    fun saveRootStarter(): String? = getApplication<PocketBoltsApp>().shizukuInstaller.starterCommand()
        ?.let { com.brumeh.pocketbolts.shell.RootStarter.saveToDownloads(getApplication(), it) }

    fun openShizuku() = getApplication<PocketBoltsApp>().shizukuInstaller.openShizuku()

    fun requestShizukuPermission() = shell.shizuku.requestPermission()

    private fun run(label: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Setup", block)
            _ui.update { it.copy(busy = null, progress = null, error = failure, padCheck = null) }
            refresh()
        }
    }

    private companion object {
        val SHAPE_KEYS = setOf("aspect_ratio_index", "video_scale_integer")

        const val PRESS_WAIT = 20_000L
        val MOTION_AXES = intArrayOf(
            android.view.MotionEvent.AXIS_X, android.view.MotionEvent.AXIS_Y, android.view.MotionEvent.AXIS_Z, android.view.MotionEvent.AXIS_RZ,
            android.view.MotionEvent.AXIS_HAT_X, android.view.MotionEvent.AXIS_HAT_Y, android.view.MotionEvent.AXIS_LTRIGGER,
            android.view.MotionEvent.AXIS_RTRIGGER, android.view.MotionEvent.AXIS_BRAKE, android.view.MotionEvent.AXIS_GAS,
        )
        const val KEY_FOLDERS = "folders_applied"
        /** RetroArch's ROMs folder value kept at the folders question: not asked again while RetroArch has it. */
        const val KEY_ROMS_KEPT = Folders.ROMS_KEPT
        const val KEY_LEFT = "folders_left"
        const val KEY_LEFT_SETUP = "folders_left_setup"
        const val KEY_PROFILE = "profile_applied"
        const val KEY_LOOKS_CHECKED = "looks_profile_checked"
        const val KEY_MANUAL = "setup_manual"
        const val KEY_PICKS = "picks_applied"
        const val KEY_STANDALONE_TODO = "standalones_todo"
        const val KEY_CURATION = com.brumeh.pocketbolts.systems.Picks.CURATION
        const val POWER_KEY = "_power"
        /** The screen shape saved before Fit existed (whole pixels everywhere). */
        const val OLD_ASPECT = "ORIGINAL"
    }
}

/**
 * The done flags a setup clears first when picks or our curation [changed] since the last one: the
 * profile (per-core tuning) and Looks with it, whose screen lines sit beside the tuning and which
 * puts back a screen or menu an older profile overwrote; filters too when the power changed. None
 * when nothing changed.
 */
internal fun stepsToRedo(changed: Boolean, powerChanged: Boolean): Set<String> =
    if (!changed) emptySet()
    else setOfNotNull("profile_applied", "looks_applied", "shaders_applied".takeIf { powerChanged })

/**
 * retroarch.cfg [cfg] holds what an older profile wrote over Looks: whole pixels on while the saved
 * shape ([aspect], a saved name) is not Sharp pixels, or Ozone while another menu ([menu]) is saved.
 */
internal fun looksOverwritten(cfg: Map<String, String>, aspect: String?, menu: String?): Boolean =
    (cfg[com.brumeh.pocketbolts.looks.ScreenFit.KEY] == "true" && com.brumeh.pocketbolts.looks.Aspect.saved(aspect) != com.brumeh.pocketbolts.looks.Aspect.SHARP) ||
        (cfg["menu_driver"] == "ozone" && menu != null && menu != com.brumeh.pocketbolts.looks.MenuDriver.OZONE.name)

/** Chip power in words. */
fun tierLabel(t: com.brumeh.pocketbolts.retroarch.Tier) = when (t) {
    com.brumeh.pocketbolts.retroarch.Tier.LOW -> R.string.tier_low
    com.brumeh.pocketbolts.retroarch.Tier.MID -> R.string.tier_mid
    com.brumeh.pocketbolts.retroarch.Tier.HIGH -> R.string.tier_high
    com.brumeh.pocketbolts.retroarch.Tier.MAX -> R.string.tier_max
}

private const val KEY_CORES = "cores_installed"
private const val KEY_CORE_SET = "cores_installed_set"

/**
 * Cores this app installed, from the setup preferences. Before it kept the list, it installed one core per
 * system (this device's pick), so an older install counts those.
 */
internal fun installedCores(prefs: android.content.SharedPreferences, tier: Tier): Set<String> = prefs.getStringSet(KEY_CORE_SET, null)?.toSet()
    ?: if (prefs.getBoolean(KEY_CORES, false)) Catalog.systems.map { it.coreFor(tier).lib }.toSet() else emptySet()

/** Systems' Apply: with the folders not written yet ([foldersDone] false) and something to ask ([rows]), its folder step is left for Setup. */
internal fun applyLeavesFolders(foldersDone: Boolean, rows: List<Folders.KeepRow>) = !foldersDone && rows.isNotEmpty()

/** The folders question: [rows] to keep or replace, raised by Set up everything ([setup]) or by Create folders. */
data class KeepAsk(val rows: List<Folders.KeepRow>, val setup: Boolean)

/** Settings a press would replace ([changes]); [setup]: Set up everything (with its folders question, [folders], when both list something). */
data class SettingsAsk(val changes: List<com.brumeh.pocketbolts.retroarch.KeepCheck.Changed>, val setup: Boolean, val folders: KeepAsk? = null)

/**
 * Makes ES-DE open each system's picked emulator where it would open another (FrontendCores.esdeChoice), in each ES-DE
 * data folder. RetroArch picks: when ES-DE has no choice for the system and our core is not its default, or when the
 * person picked the system here. A standalone pick gets ES-DE's label for it only for the systems in [pressed] (chosen
 * on the Systems page and applied, or its Set it up for me), and only when nothing of the person's goes out of sight
 * ([com.brumeh.pocketbolts.retroarch.EsdeStandalones.mayOpen]). A choice made in ES-DE itself stays. The label Bolts
 * wrote and the one before it are remembered, so a system that leaves the emulator gets its earlier label back.
 * [only]: these systems and nothing else (a guided setup), standalone labels only.
 */
internal suspend fun writeEsdeLabels(
    app: Application, retroArch: com.brumeh.pocketbolts.retroarch.RetroArch, prefs: android.content.SharedPreferences,
    p: com.brumeh.pocketbolts.systems.Picks, pressed: Set<String>, only: Set<String>? = null,
) {
    runCatching { retroArch.grantOwnStorage() }.onFailure { return }
    val labels = app.assets.open("esde_cores.json").bufferedReader().use { it.readText() }
    val volumes = Folders.volumes(app).map { it.path }
    val asked = pressed.filter { s -> p.enabled(s) && com.brumeh.pocketbolts.retroarch.EsdeStandalones.label(s, p.emulator(s)) != null }
    // What the rule reads, only when a press asks for it: RetroArch's cores, its config, the default apps.
    val facts = if (asked.isEmpty()) EsdeFacts(null, null, emptyMap()) else EsdeFacts(
        retroArch.installedCoreFiles(),
        runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) }.getOrNull(),
        asked.flatMap { com.brumeh.pocketbolts.retroarch.EsdeStandalones.DEFAULTS[it]?.packages.orEmpty() }.distinct().associateWith { retroArch.packageInstalled(it) },
    )
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        writeEsdeLabels(com.brumeh.pocketbolts.retroarch.FrontendCores.esdeFolders(volumes), labels, prefs, p, pressed, only, facts)
    }
}

/** What the standalone rule reads from the device: RetroArch's cores folder, its config, the default apps (null: can't tell). */
internal class EsdeFacts(val coreFiles: Set<String>?, val cfg: Map<String, String>?, val installed: Map<String, Boolean?>)

/** [writeEsdeLabels] on the ES-DE data [folders], with ES-DE's core [labels] and the device's [facts]. */
internal fun writeEsdeLabels(
    folders: List<java.io.File>, labels: String, prefs: android.content.SharedPreferences, p: com.brumeh.pocketbolts.systems.Picks,
    pressed: Set<String>, only: Set<String>?, facts: EsdeFacts,
) {
    val es = com.brumeh.pocketbolts.retroarch.EsdeStandalones
    val fc = com.brumeh.pocketbolts.retroarch.FrontendCores
    val standalones = pressed.filter { s -> p.enabled(s) && es.label(s, p.emulator(s)) != null }.toSet()
    val known = p.systems().toSet()
    val cfg = facts.cfg
    val saveFolders = cfg?.let { listOf(it["savefile_directory"], it["savestate_directory"]) } ?: listOf(null)
    val inContent = cfg != null && listOf("savefiles_in_content_dir", "savestates_in_content_dir").any { cfg[it]?.trim() == "true" }
    esdeKeysPerFolder(folders, prefs)
    for (dir in folders) {
        val choices = fc.esdeChoices(dir)
        val label = esdeLabelKey(dir)
        val before = esdeBeforeKey(dir)
        fun allowed(system: String) = system in standalones &&
            es.mayOpen(system, es.custom(dir, system), facts.installed::get, facts.coreFiles) { es.saves(system, saveFolders, known, inContent) }
        fun step(system: String, wanted: String?, isDefault: Boolean, userPick: Boolean) = fc.esdeChoice(
            current = choices[system], written = prefs.getString(label + system, null), before = prefs.getString(before + system, null),
            wanted = wanted, wantedIsDefault = isDefault, userPick = userPick,
        )
        fun write(system: String, step: com.brumeh.pocketbolts.retroarch.FrontendCores.EsdeChoice) {
            val f = java.io.File(dir, "gamelists/$system/gamelist.xml")
            runCatching {
                val done = when (step.label) {
                    null -> true
                    "" -> fc.writeGamelist(f) { it?.let(fc::withoutLabel) }
                    else -> { f.parentFile!!.mkdirs(); fc.writeGamelist(f) { fc.withLabel(it, step.label) } }
                }
                // A file ES-DE could not read is left as it is: nothing to remember either.
                if (!done) return@runCatching
                prefs.edit().apply {
                    if (step.written == null) remove(label + system) else putString(label + system, step.written)
                    if (step.before == null) remove(before + system) else putString(before + system, step.before)
                }.commit()
            }.onFailure { android.util.Log.w("Bolts", "ES-DE label for $system", it) }
        }
        for (s in Catalog.systems) {
            if (only != null && s.id !in only) continue
            val emulator = p.emulator(s.id)
            val onRetroArch = p.enabled(s.id) && emulator == com.brumeh.pocketbolts.emulators.RETROARCH
            val standalone = es.label(s.id, emulator).takeIf { p.enabled(s.id) && !onRetroArch }
            when {
                // A choice made in ES-DE stays (userPick false): only an empty choice, or ours, is replaced.
                standalone != null && allowed(s.id) -> write(s.id, step(s.id, standalone, false, false))
                // A guided setup touches nothing else.
                only != null -> Unit
                // Our label for this standalone stays until the person picks something else.
                standalone != null && prefs.getString(label + s.id, null) == standalone -> Unit
                else -> {
                    val lib = p.core(s).lib
                    write(s.id, step(s.id, fc.label(s.id, lib, labels).takeIf { onRetroArch }, fc.isDefault(s.id, lib, labels), p.changed(s.id)))
                }
            }
        }
        // Systems RetroArch doesn't run in Bolts (PS2, GameCube, Wii, 3DS, Xbox).
        for (s in es.LABELS.keys - Catalog.systems.map { it.id }.toSet()) {
            if (only != null && s !in only) continue
            val wanted = es.label(s, p.emulator(s)).takeIf { p.enabled(s) }
            val written = prefs.getString(label + s, null)
            when {
                allowed(s) -> write(s, step(s, wanted, false, false))
                // Left the emulator Bolts wrote (another pick, or the system off): what was there before comes back.
                only == null && written != null && wanted != written -> write(s, step(s, null, false, false))
            }
        }
    }
}

/**
 * Systems whose entry in [now] differs from the last setup's [old] (both [com.brumeh.pocketbolts.systems.Picks.choices]);
 * none before a first setup. A system not in [old] (more power, or new in this version) had nothing chosen.
 */
internal fun changedSince(old: String?, now: String): Set<String> {
    old ?: return emptySet()
    fun parts(sig: String) = sig.split('|').drop(1).associate { it.substringBefore(':') to it.substringAfter(':') }
    val before = parts(old)
    return parts(now).filter { (s, v) -> (before[s] ?: NOTHING_CHOSEN) != v }.keys
}

/** A system's [com.brumeh.pocketbolts.systems.Picks.choices] entry with no emulator and no on/off chosen. */
private const val NOTHING_CHOSEN = ","

/** The ES-DE data folder [dir]'s own keys: its path hashed, so no card's id is kept in them. */
private fun esdeFolderId(dir: java.io.File) =
    java.security.MessageDigest.getInstance("SHA-256").digest(dir.absolutePath.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
internal fun esdeLabelKey(dir: java.io.File) = "esde_f_label_${esdeFolderId(dir)}_"
internal fun esdeBeforeKey(dir: java.io.File) = "esde_f_before_${esdeFolderId(dir)}_"

/**
 * Bolts remembered one label per system for every ES-DE folder until now: each folder whose label for a system is still
 * that one takes it, with the label before it, as its own; a folder with another label, or none, takes nothing. Then the
 * old keys go. Two folders holding that label take the same "before", which may be right for only one of them: which one
 * was lost already. With no ES-DE folder found (a card out), the old keys wait.
 */
internal fun esdeKeysPerFolder(folders: List<java.io.File>, prefs: android.content.SharedPreferences) {
    if (folders.isEmpty()) return
    val old = prefs.all.keys.filter { it.startsWith(KEY_ESDE) }.map { it.removePrefix(KEY_ESDE) }
    if (old.isEmpty()) return
    val choices = folders.associateWith { com.brumeh.pocketbolts.retroarch.FrontendCores.esdeChoices(it) }
    val e = prefs.edit()
    for (system in old) {
        val written = prefs.getString(KEY_ESDE + system, null)
        val before = prefs.getString(KEY_ESDE_BEFORE + system, null)
        for (dir in folders) if (written != null && choices.getValue(dir)[system] == written) {
            e.putString(esdeLabelKey(dir) + system, written)
            if (before != null) e.putString(esdeBeforeKey(dir) + system, before)
        }
        e.remove(KEY_ESDE + system).remove(KEY_ESDE_BEFORE + system)
    }
    e.commit()
}

/** [com.brumeh.pocketbolts.systems.Picks.choices] at the last setup. */
private const val KEY_CHOSEN = "picks_chosen"
private const val KEY_ESDE = "esde_label_"
private const val KEY_ESDE_BEFORE = "esde_before_"
