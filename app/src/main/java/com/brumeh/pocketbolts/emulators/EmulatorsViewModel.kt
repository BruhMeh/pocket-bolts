package com.brumeh.pocketbolts.emulators

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.brumeh.pocketbolts.systems.picks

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

data class EmulatorsUi(
    /** versionName per emulator, null when not installed. */
    val versions: Map<Standalone, String?> = emptyMap(),
    /** Emulator used per system: a [Standalone] name or [RETROARCH]. */
    val preferred: Map<String, String> = emptyMap(),
    /** Our curated emulator (or RetroArch) per system. */
    val ours: Map<String, String> = emptyMap(),
    val configurable: Set<Standalone> = emptySet(),
    val biosDir: String? = null,
    val romsDir: String? = null,
    val busy: String? = null,
    /** The emulator [busy] is about: shown on its card, by the button that started it. */
    val busyFor: Standalone? = null,
    val progress: Float? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    val done: String? = null,
    /** The emulator [done] is about: shown on its card, not above every system's. */
    val doneFor: Standalone? = null,
    /** The emulator whose action [error] stopped: shown on its card, beside the button that failed. */
    val errorFor: Standalone? = null,
    /** Eden's prod.keys are somewhere on the device; null until looked for. */
    val edenKeys: Boolean? = null,
    /** Shizuku or root is up: the guided setup needs it. */
    val hasShell: Boolean = false,
    /** A guided setup that never ended had left the accessibility service on: turned off now, or still on. */
    val a11yLeft: com.brumeh.pocketbolts.automation.SetupAutomation.Cleanup? = null,
    val hasRoot: Boolean = false,
    /** Emulators with settings kept from before Bolts' first change; true when one of the files needs root. */
    val restorable: Map<Standalone, Boolean> = emptyMap(),
    /** RetroArch and the installed emulators, with the last checked versions. */
    val updates: List<UpdateRow> = emptyList(),
    /** When the sources were last asked (epoch ms, 0 = never). */
    val checkedAt: Long = 0,
    /** The last check failed (offline, rate limit): the cached versions stay, no dot. */
    val checkError: com.brumeh.pocketbolts.Failure? = null,
    /** Rows updated, and rows that failed, in the last update run. */
    val updated: Set<String> = emptySet(),
    val rowErrors: Map<String, com.brumeh.pocketbolts.Failure> = emptyMap(),
    /** "2 updated, 1 failed" after Update all. */
    val updateSummary: String? = null,
    val ps3: Ps3Fw = Ps3Fw(),
    /** This handheld's entry in the GPU drivers table, null when Bolts has no picks for it (or not read yet). */
    val gpu: GpuEntry? = null,
    /** The GL renderer Android reports, named on the GPU drivers page when the table has no entry. */
    val gpuRenderer: String? = null,
    /** Eden's custom driver ("" the system driver), null when it could not be read. */
    val edenDriver: String? = null,
    /** The installed apps and folders have been read once: until then the page claims nothing about them. */
    val loaded: Boolean = false,
) {
    /** Without the last action's result: a new action or choice starts clean. */
    fun cleared() = copy(error = null, errorFor = null, done = null, doneFor = null)

    /** Rows with a newer version: the count on the Updates tile and the rail dot. */
    val newerCount get() = if (checkError != null) 0 else updates.count { it.newer }
}

/**
 * ARMSX3's firmware: [found] where the guided setup looks; [wanted] is the opt-in download switch,
 * [size] Sony's answer, [free] bytes free in internal storage.
 */
data class Ps3Fw(
    val found: Boolean = true,
    val wanted: Boolean = false,
    val size: Long? = null,
    val free: Long = Long.MAX_VALUE,
    val downloading: Boolean = false,
    val error: com.brumeh.pocketbolts.Failure? = null,
) {
    val noSpace get() = free < Ps3Firmware.needs(size)
}

const val RETROARCH = "RETROARCH"

/**
 * The systems whose ES-DE label a guided setup of [e] may write: those where [e] is the pick. None when it runs from the
 * move page ([romsDir] given): a folder put back, no emulator chosen.
 */
internal fun guidedEsdeSystems(e: Standalone, p: com.brumeh.pocketbolts.systems.Picks, romsDir: String?): Set<String> =
    if (romsDir != null) emptySet() else e.systems.filter { p.emulator(it) == e.name }.toSet()

class EmulatorsViewModel(app: Application) : AndroidViewModel(app) {
    /** The system group open on the Emulators page (or its Updates pane). */
    var openGroup by androidx.compose.runtime.mutableIntStateOf(0)

    /** The emulator Setup's "Next: set up…" opened the page for: its card takes focus until another system opens or the page closes. */
    var next by androidx.compose.runtime.mutableStateOf<Standalone?>(null)

    fun showNext(e: Standalone) {
        openGroup = Standalone.groupOf(e, offerTier).coerceAtLeast(0)
        next = e
    }

    private val bolts = app as PocketBoltsApp
    private val setup = EmulatorSetup(app, bolts.shell, bolts.retroArch)
    private val prefs = app.getSharedPreferences("setup", 0)
    /** Last versions the sources gave (v_<id>, p_<id> = published ms) and when they were asked. */
    private val cache = app.getSharedPreferences("updates", 0)
    private var checking = false
    private fun picks(installed: (Standalone) -> Boolean = { setup.version(it) != null }) = getApplication<Application>().picks(installed)

    /** The power standalones are set up for (max takes high's values until measured). */
    val tier get() = picks().power.standalone

    /** Emulators are offered at the higher of the chip's and the chosen power, so a lower choice hides none. */
    val offerTier get() = picks().let { maxOf(it.chip, it.power) }.standalone

    private val _ui = MutableStateFlow(EmulatorsUi())
    val ui: StateFlow<EmulatorsUi> = _ui.asStateFlow()

    /** The GPU driver picks, assets/gpu_drivers.json. */
    val drivers: GpuDrivers = GpuDrivers.load(app)

    // Above init: its first refresh() runs before the properties below it are set.
    private val reads = com.brumeh.pocketbolts.LatestOnly()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val renderer = Gpu.renderer
            val gpu = drivers.match(Gpu.socNames(), renderer)
            _ui.update { it.copy(gpu = gpu, gpuRenderer = renderer) }
        }
        // Root shows up after the first access check: what can be configured follows it.
        viewModelScope.launch { bolts.shell.status.collect { refresh() } }
        // The same age as the Updates view: the summary tile is never older than what that view shows.
        checkUpdates(HOUR_MS)
    }

    fun refresh() {
        cleanUpA11y()
        viewModelScope.launch { reload() }
    }

    private fun cleanUpA11y() = viewModelScope.launch {
        com.brumeh.pocketbolts.automation.SetupAutomation.cleanUp(getApplication(), bolts.shell)?.let { c -> _ui.update { it.copy(a11yLeft = c) } }
    }

    /**
     * Reads the versions, picks and folders off the main thread (ES-DE's settings on a slow card held it for up to a minute),
     * then shows them. A later call wins over an earlier slow one, which is dropped.
     */
    private suspend fun reload() = reads.run({ kotlinx.coroutines.withContext(Dispatchers.IO) { readVersions() } }) { apply -> _ui.update(apply) }

    private fun readVersions(): (EmulatorsUi) -> EmulatorsUi {
        val versions = Standalone.entries.associateWith(setup::version)
        val installed = { e: Standalone -> versions[e] != null }
        val picks = picks(installed)
        // ES-DE hands each emulator a game inside its own games folder: the emulator needs a grant for that one.
        // After Move my library, until ES-DE is picked again, its folder is the old one: the saved folder instead.
        val roms = com.brumeh.pocketbolts.folders.MoveRunner.gamesFolder(
            com.brumeh.pocketbolts.retroarch.FrontendCores.esdeRoms(com.brumeh.pocketbolts.folders.Folders.volumes(getApplication()).map { v -> v.path }),
            prefs.getString("roms", null), bolts.mover.oldRoots(),
        )
        val configurable = Standalone.entries.filter(setup::canConfigure).toSet()
        val restorable = Standalone.entries.mapNotNull { e -> setup.keptFiles(e).takeIf { k -> k.isNotEmpty() }?.let { k -> e to k.any { f -> f.root } } }.toMap()
        val biosDir = prefs.getString("bios", null) ?: roms?.let(com.brumeh.pocketbolts.retroarch.FrontendCores::biosBeside)
        val updates = updateRows(versions)
        val checkedAt = cache.getLong("checked", 0)
        return { it.copy(
            versions = versions,
            // The user's choice, else what is installed, else the main pick (RetroArch stays set up either way).
            preferred = Standalone.systems.associateWith(picks::emulator),
            ours = Standalone.systems.associateWith(picks::ourEmulator),
            configurable = configurable,
            hasShell = bolts.shell.status.value.hasShell,
            hasRoot = bolts.shell.status.value.hasRoot,
            restorable = restorable,
            // Without Bolts' Folders, a BIOS folder beside the games folder (ES-DE's layout) stands in.
            biosDir = biosDir,
            romsDir = roms,
            updates = updates,
            checkedAt = checkedAt,
            loaded = true,
        ) }
    }

    private fun updateRows(versions: Map<Standalone, String?>): List<UpdateRow> {
        fun row(app: Standalone?, label: String, installed: String, installedAt: Long): UpdateRow {
            val id = app?.name ?: RETROARCH
            val latest = cache.getString("v_$id", null)?.let { Latest(it, cache.getLong("p_$id", 0).takeIf { p -> p > 0 }) }
            return Updates.row(app, label, installed, latest, installedAt)
        }
        val ra = bolts.retroArch.state()
        val raRow = when {
            ra.version != null -> row(null, "RetroArch", ra.version, 0)
            ra.playStoreBuild -> UpdateRow(null, "RetroArch", "", null, newer = false, store = true)
            else -> null
        }
        return listOfNotNull(raRow) + Standalone.entries.mapNotNull { e ->
            val v = versions[e] ?: return@mapNotNull null
            if (e.source is Source.Store) UpdateRow(e, e.label, v, null, newer = false, store = true) else row(e, e.label, v, setup.installedAt(e))
        }
    }

    /**
     * Asks each installed app's source for its newest version when the last check is older than
     * [maxAge]. Cached: GitHub allows 60 unauthenticated requests an hour and a check costs ~10.
     */
    fun checkUpdates(maxAge: Long) {
        if (checking || !com.brumeh.pocketbolts.Checks.mayAsk(System.currentTimeMillis(), cache.getLong("checked", 0), maxAge, cache.getLong(KEY_RETRY_AT, 0))) return
        checking = true
        val hadShell = bolts.shell.status.value.hasShell
        viewModelScope.launch {
            var error: Throwable? = null
            var stopped: Throwable? = null
            val rows = updateRows(Standalone.entries.associateWith(setup::version)).filter { !it.store }
            // A source gone is its own: the rest are still asked. No connection or GitHub's limit stop the check (the rest would fail too).
            for (r in rows) {
                val e = checkLatest(r.app) ?: continue
                error = error ?: e
                if (com.brumeh.pocketbolts.Checks.stops(e)) { stopped = e; break }
            }
            // Only a check that got its answers counts; a failed one (offline, GitHub's limit) asks again later, not every opening.
            val now = System.currentTimeMillis()
            cache.edit().apply {
                if (error == null) putLong("checked", now).remove(KEY_RETRY_AT) else putLong(KEY_RETRY_AT, com.brumeh.pocketbolts.Checks.retryAt(now, stopped ?: error))
            }.apply()
            checking = false
            _ui.update { it.copy(checkError = error?.let { e -> com.brumeh.pocketbolts.Failure.report(getApplication(), "Updates", e, hadShell) }) }
            refresh()
        }
    }

    /** Asks [app]'s source (null: RetroArch) for its newest version and caches it; what failed comes back. */
    private suspend fun checkLatest(app: Standalone?): Throwable? = try {
        val latest = withContext(Dispatchers.IO) {
            if (app == null) bolts.retroArch.latestVersion()?.let { Latest(it, null) } else setup.latest(app)
        }
        if (latest != null) cache.edit().putString("v_${app?.name ?: RETROARCH}", latest.version).putLong("p_${app?.name ?: RETROARCH}", latest.published ?: 0).apply()
        null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        e
    }

    /**
     * Updates [rows] one at a time, as each card's Update does (RetroArch as Setup installs it).
     * A failure stays on its row and the queue goes on.
     */
    fun updateRows(rows: List<UpdateRow>) = run(str(R.string.upd_running, 1, rows.size, rows.first().label)) {
        val done = mutableSetOf<String>()
        val failed = mutableMapOf<String, com.brumeh.pocketbolts.Failure>()
        _ui.update { it.copy(updated = emptySet(), rowErrors = emptyMap(), updateSummary = null) }
        rows.forEachIndexed { i, r ->
            _ui.update { it.copy(busy = str(R.string.upd_running, i + 1, rows.size, r.label), progress = null) }
            val onProgress = { p: Float? -> _ui.update { it.copy(progress = p) } }
            val f = com.brumeh.pocketbolts.attempt(getApplication(), "Updates") {
                if (r.app == null) bolts.retroArch.installStable(onProgress = onProgress) else setup.install(r.app, onProgress)
            }
            if (f == null) done += r.id else failed[r.id] = f
            reload()
            _ui.update { it.copy(updated = done.toSet(), rowErrors = failed.toMap()) }
        }
        if (rows.size > 1) _ui.update { it.copy(updateSummary = str(R.string.upd_summary, done.size, failed.size)) }
    }

    fun setPreferred(system: String, emulator: String) {
        picks().setEmulator(system, emulator)
        // A new choice: the last guide's or action's result line is about something else now.
        _ui.update { it.cleared() }
        refresh()
    }

    /** Looks for the PS3 firmware and, with the download on, asks Sony for its size. */
    /** Whether Eden's guided setup can start: it needs prod.keys somewhere on the device. */
    fun checkEdenKeys() = viewModelScope.launch {
        val app = getApplication<Application>()
        val found = withContext(Dispatchers.IO) {
            com.brumeh.pocketbolts.bios.EmulatorFiles.find(com.brumeh.pocketbolts.folders.Folders.volumes(app).map { it.path })[com.brumeh.pocketbolts.bios.EmuFileKind.SWITCH_PROD_KEYS] != null
        }
        _ui.update { it.copy(edenKeys = found) }
    }

    fun checkPs3() = viewModelScope.launch {
        val app = getApplication<Application>()
        val found = withContext(Dispatchers.IO) {
            com.brumeh.pocketbolts.bios.EmulatorFiles.find(com.brumeh.pocketbolts.folders.Folders.volumes(app).map { it.path })[com.brumeh.pocketbolts.bios.EmuFileKind.PS3_FIRMWARE] != null
        }
        val free = runCatching { android.os.StatFs(com.brumeh.pocketbolts.bios.EmulatorFiles.INTERNAL).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val wanted = prefs.getBoolean(KEY_PS3_DOWNLOAD, false)
        _ui.update { it.copy(ps3 = it.ps3.copy(found = found, wanted = wanted, free = free)) }
        if (!found && wanted && _ui.value.ps3.size == null) {
            val size = withContext(Dispatchers.IO) { runCatching { Ps3Firmware.size() }.getOrNull() }
            _ui.update { it.copy(ps3 = it.ps3.copy(size = size)) }
        }
    }

    /** The opt-in for Sony's download; turning it off deletes nothing. */
    fun setPs3Download(on: Boolean) {
        prefs.edit().putBoolean(KEY_PS3_DOWNLOAD, on).apply()
        _ui.update { it.copy(ps3 = it.ps3.copy(wanted = on, error = null)) }
        checkPs3()
    }

    fun getPs3Firmware() = run(str(R.string.ps3fw_progress)) {
        _ui.update { it.copy(ps3 = it.ps3.copy(downloading = true, error = null)) }
        val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Emulators") { fetchPs3() }
        _ui.update { it.copy(ps3 = it.ps3.copy(downloading = false, error = failure)) }
        checkPs3().join()
    }

    private suspend fun fetchPs3() = Ps3Firmware.fetch(getApplication(), bolts.shell) { p -> _ui.update { it.copy(progress = p) } }

    fun install(e: Standalone) = run(str(R.string.emu_installing, e.label), e) {
        setup.install(e) { p -> _ui.update { it.copy(progress = p) } }
        // Its Updates row gets a latest version now, not at the next hourly check. A failed check is not a failed install.
        if (e.source !is Source.Store) checkLatest(e)
    }

    fun open(e: Standalone) = setup.open(e)

    /** A stop reason in the person's language; a shape [com.brumeh.pocketbolts.automation.StopReasons] does not know: as written in English, else a plain line. */
    private fun stopReason(reason: String): String {
        com.brumeh.pocketbolts.automation.StopReasons.of(reason)?.let { (id, args) -> return str(id, *args.toTypedArray()) }
        return if (getApplication<Application>().resources.configuration.locales[0].language == "en") reason else str(R.string.emu_why_step)
    }

    /** On opening the GPU drivers page: which driver Eden uses, read from its config over the shell. Unreadable: no tag. */
    fun readDrivers() {
        viewModelScope.launch {
            val eden = if (_ui.value.versions[Standalone.EDEN] == null || !bolts.shell.status.value.hasShell) null else runCatching {
                bolts.shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "cat ${com.brumeh.pocketbolts.shell.sq(Eden.CONFIG)}")
                    .takeIf { it.ok }?.output?.let { GpuDrivers.edenDriver(it) ?: "" }
            }.getOrNull()
            _ui.update { it.copy(edenDriver = eden) }
        }
    }

    fun openStore(e: Standalone) {
        if (!setup.openStore(e)) noBrowser(setup.storeUrl(e))
    }

    fun openBeta(e: Standalone) {
        val url = (e.source as? Source.Store)?.betaPage ?: return
        if (!setup.openUrl(url)) noBrowser(url)
    }

    /** Nothing here opens links: show the address to open on another device. */
    private fun noBrowser(url: String) = _ui.update { it.copy(error = null, done = str(R.string.emu_no_browser, url), doneFor = null) }

    /** Another system opened: an emulator's "set up" line does not follow. */
    fun clearDone() = _ui.update { if (it.doneFor != null) it.copy(done = null, doneFor = null) else it }

    fun applyRecommended(e: Standalone) = run(str(R.string.busy_applying), e) {
        setup.applyRecommended(e, tier)
        setUpDone(e)
        _ui.update { it.copy(done = str(R.string.emu_applied, e.label), doneFor = e) }
    }

    /** Puts [e]'s settings back as they were before Bolts' first change; a failure leaves the kept copy for another try. */
    fun restoreSettings(e: Standalone) = run(str(R.string.busy_restoring), e) {
        val store = com.brumeh.pocketbolts.achievements.TokenStore(getApplication())
        try {
            setup.restoreSettings(e, store.load(), store.hardcore)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Exception) {
            val f = com.brumeh.pocketbolts.Failure.of(t)
            throw com.brumeh.pocketbolts.Told(str(R.string.emu_restore_failed, e.label, str(f.title, f.arg.orEmpty()).trimEnd('.')), t)
        }
        _ui.update { it.copy(done = str(R.string.emu_restored, e.label), doneFor = e) }
    }

    /**
     * An ARMSX app's first setup ([GUIDED]) done for the user behind the install cover: our
     * accessibility service (on only for this run) reads its pages and the folder picker and presses
     * the buttons. Any surprise stops it, and the written steps are still on the card.
     */
    /** [e] is set up: no longer the "We picked" card's next step. */
    private fun setUpDone(e: Standalone) {
        val todo = prefs.getString("standalones_todo", null) ?: return
        prefs.edit().putString("standalones_todo", todo.split(',').filter { it != e.name }.joinToString(",")).apply()
    }

    /** [romsDir]: the games folder to give it, when it must not be ES-DE's (after a move, before ES-DE is re-picked). */
    fun guidedSetup(e: Standalone, romsDir: String? = null) = run(str(R.string.emu_guided_running, e.label), e) {
        _ui.update { it.copy(a11yLeft = null) }
        val app = getApplication<Application>()
        val shell = bolts.shell
        val u = _ui.value
        // Only ARMSX1/2 are handed a BIOS folder; the rest need only the games folder.
        val biosDir = u.biosDir ?: if (e in NEEDS_BIOS) throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_need_folders)) else ""
        val roms = romsDir ?: u.romsDir ?: throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_need_folders))
        val games = roms + "/" + e.systems.first()
        // Before any look at the person's files: without all-files access (a fresh install) a full folder lists as empty,
        // and the BIOS, keys or firmware would be asked for although they are there.
        bolts.retroArch.grantOwnStorage()
        // The system picker can only pick a folder that exists.
        if (e !in OPTIONAL_GAMES) withContext(Dispatchers.IO) { java.io.File(games).mkdirs() }
        // ARMSX3 gets a plain path from ES-DE (all-files access), ARMSX1/2 a content URI.
        val gamesListed = (e == Standalone.ARMSX1 || e == Standalone.ARMSX2) && setup.armsxHasGames(e, games)
        val addGames = (e == Standalone.ARMSX1 || e == Standalone.ARMSX2) && !gamesListed
        // ARMSX2's setup scans BIOS/ps2, which the BIOS screen fills.
        if (e == Standalone.ARMSX2 && withContext(Dispatchers.IO) { noFiles(java.io.File(biosDir, com.brumeh.pocketbolts.bios.Bios.PS2_BIOS_DIR)) }) throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_need_ps2_bios))
        // ARMSX3 reads PS3UPDAT.PUP through its own file browser, from wherever it is on the device;
        // with the download switched on, a missing one comes from Sony first.
        val firmware = if (e != Standalone.ARMSX3) null else {
            withContext(Dispatchers.IO) {
                com.brumeh.pocketbolts.bios.EmulatorFiles.find(com.brumeh.pocketbolts.folders.Folders.volumes(app).map { it.path })[com.brumeh.pocketbolts.bios.EmuFileKind.PS3_FIRMWARE]
            } ?: if (!prefs.getBoolean(KEY_PS3_DOWNLOAD, false)) throw com.brumeh.pocketbolts.Told(str(R.string.ps3fw_need_off)) else {
                _ui.update { it.copy(busy = str(R.string.ps3fw_progress)) }
                fetchPs3().also { _ui.update { it.copy(busy = str(R.string.emu_guided_running, e.label), progress = null) } }
            }
        }
        // Eden takes the keys and the firmware zip from wherever they are on the device.
        val switchFiles = if (e != Standalone.EDEN) emptyMap() else withContext(Dispatchers.IO) {
            com.brumeh.pocketbolts.bios.EmulatorFiles.find(com.brumeh.pocketbolts.folders.Folders.volumes(app).map { it.path })
        }
        val keys = switchFiles[com.brumeh.pocketbolts.bios.EmuFileKind.SWITCH_PROD_KEYS]
        if (e == Standalone.EDEN && keys == null) throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_need_keys))
        when (e) {
            Standalone.ARMSX1, Standalone.ARMSX2 -> setup.prepareArmsx(e)
            Standalone.EDEN -> shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "pm grant ${e.pkg} android.permission.POST_NOTIFICATIONS")
            Standalone.XENDROID -> shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "appops set ${e.pkg} MANAGE_EXTERNAL_STORAGE allow")
            Standalone.ARMSX3 -> shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "appops set ${e.pkg} MANAGE_EXTERNAL_STORAGE allow")
            // Its data folder (the picker can only pick one that exists): the settings copy Bolts writes lives there.
            Standalone.JOEY64 -> shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "mkdir -p ${com.brumeh.pocketbolts.shell.sq(Joey64.DATA)}")
            // Its memory stick: the picker can't choose the storage root, and this way no new-folder dialog. Not when PPSSPP
            // already has one (set up before, the guide doesn't run): an empty folder would be left behind.
            Standalone.PPSSPP -> if (!setup.ppssppHasMemstick()) shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "mkdir -p $PPSSPP_MEMSTICK")
            // Granted up front so its wizard asks nothing; the user folder is the one its steps name.
            Standalone.AZAHAR, Standalone.AZAHAR_RF -> shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL,
                "appops set ${e.pkg} MANAGE_EXTERNAL_STORAGE allow; pm grant ${e.pkg} android.permission.POST_NOTIFICATIONS; mkdir -p ${azaharUser(e)}")
            else -> {}
        }
        shell.allowOverlay(app)
        // A run that stopped can leave the emulator on any screen, its folder picker included (which
        // hides the cover): both start fresh, so the guide meets the emulator's own first screen.
        val picker = app.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE), 0)?.activityInfo?.packageName
        shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, listOfNotNull(e.pkg, picker).joinToString("; ") { "am force-stop $it" })
        val cover = com.brumeh.pocketbolts.ui.InstallCover(app)
        try {
            // Inside the try: a cancel or a failure while it starts still turns it off.
            com.brumeh.pocketbolts.automation.SetupAutomation.enable(app, shell)
            val service = com.brumeh.pocketbolts.automation.SetupAutomation.instance ?: throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_no_service))
            cover.show()
            cover.update(str(R.string.emu_guided_step_start, e.label))
            val screen = com.brumeh.pocketbolts.automation.Screen(service)
            val onStep: (String) -> Unit = { s ->
                // ARMSX2 asks the person whether to copy their data to its new folder: the cover goes so they can read and answer.
                if (s == "copy") {
                    cover.hide()
                    android.widget.Toast.makeText(app, str(R.string.emu_guided_your_choice), android.widget.Toast.LENGTH_SHORT).show()
                } else cover.show()
                if (s != "copy") cover.update(str(when (s) {
                    "data" -> R.string.emu_guided_step_data
                    "bios" -> R.string.emu_guided_step_bios
                    "firmware" -> R.string.emu_guided_step_firmware
                    "switch_firmware" -> R.string.emu_guided_step_switch_firmware
                    "games" -> R.string.emu_guided_step_games
                    "driver" -> R.string.emu_guided_step_driver
                    "controls" -> R.string.emu_guided_step_controls
                    else -> R.string.emu_guided_step_finish
                }))
            }
            // The emulator was already as the guide would leave it: said in green, not as a stop.
            var already = false
            var firmwareRefused = false
            var joeyReports = false
            when (e) {
                Standalone.AZAHAR, Standalone.AZAHAR_RF -> com.brumeh.pocketbolts.automation.AzaharGuide(app, screen, onStep, e.pkg)
                    .run(azaharUser(e), "$roms/n3ds".takeIf { withContext(Dispatchers.IO) { java.io.File(it).isDirectory } }) {
                        com.brumeh.pocketbolts.automation.PadPress.press(shell, setup.eastButton())
                    }
                Standalone.CEMU -> com.brumeh.pocketbolts.automation.CemuGuide(app, screen, onStep).run(games)
                // Set up before, PPSSPP opens on its main screen, where the first tap would land on Load…:
                // nothing to guide, its settings are applied below and it says so in green, like the others.
                Standalone.PPSSPP -> if (setup.ppssppHasMemstick()) already = true else {
                    setup.ppssppForgetStaleStick(PPSSPP_MEMSTICK)
                    com.brumeh.pocketbolts.automation.PpssppGuide(app, screen, onStep, readFile = { f ->
                        shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "cat '${f.replace("'", "'\\''")}'").takeIf { it.ok }?.output
                    }, tap = { p ->
                        // The cover takes touches: it lets this one through to PPSSPP.
                        cover.passTouches(true)
                        try {
                            shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "input tap ${p.x} ${p.y}")
                            kotlinx.coroutines.delay(400)
                        } finally {
                            cover.passTouches(false)
                        }
                    }).run(PPSSPP_MEMSTICK, games)
                }
                // Without root its settings come in through its settings mirror.
                Standalone.WATERMELONDS -> already = !com.brumeh.pocketbolts.automation.WatermelonGuide(app, screen, onStep)
                    .run(games, if (setup.canConfigure(e)) null else ({ setup.writeWatermelonMirror(games, tier) }))
                Standalone.SEEDLESSDS -> com.brumeh.pocketbolts.automation.SeedlessGuide(app, screen, onStep).run(games)
                Standalone.HAKUX -> com.brumeh.pocketbolts.automation.HakuxGuide(app, screen, onStep).run(games)
                Standalone.XENDROID -> already = !com.brumeh.pocketbolts.automation.XenDroidGuide(app, screen, onStep).run(games)
                Standalone.JOEY64 -> {
                    val guide = com.brumeh.pocketbolts.automation.Joey64Guide(app, screen, onStep)
                    already = !guide.run(games, Joey64.DATA) { throw com.brumeh.pocketbolts.Told(str(R.string.emu_joey64_no_games, games)) }
                    joeyReports = guide.reportsLeftOn
                }
                Standalone.EDEN -> firmwareRefused = !com.brumeh.pocketbolts.automation.EdenGuide(app, screen, onStep)
                    .run(keys!!, switchFiles[com.brumeh.pocketbolts.bios.EmuFileKind.SWITCH_FIRMWARE], games.takeIf { withContext(Dispatchers.IO) { java.io.File(it).isDirectory } })
                Standalone.DOLPHIN -> com.brumeh.pocketbolts.automation.DolphinGuide(app, screen, onStep)
                    .run(withContext(Dispatchers.IO) { e.systems.map { "$roms/$it" }.filter { java.io.File(it).isDirectory } })
                else -> already = !com.brumeh.pocketbolts.automation.ArmsxGuide(app, screen, onStep).run(
                    e.pkg, games,
                    // Saves in a shared folder survive reinstalls (and ARMSX2's settings can be applied without root).
                    data = when (e) { Standalone.ARMSX1 -> Armsx1.DATA; Standalone.ARMSX2 -> Armsx2.DATA; else -> null },
                    bios = when (e) {
                        Standalone.ARMSX2 -> "$biosDir/" + com.brumeh.pocketbolts.bios.Bios.PS2_BIOS_DIR.trimEnd('/')
                        Standalone.ARMSX1 -> biosDir
                        else -> null
                    },
                    firmware = firmware,
                    addGames = addGames,
                    gamesListed = gamesListed,
                )
            }
            // WatermelonDS opened with a games folder set: ES-DE's games open only while it holds that
            // folder's grant. Missing (or another folder), the user adds it: its folder screen is not automated.
            if (already && e == Standalone.WATERMELONDS && setup.hasTreeGrant(e.pkg, games) == false) {
                throw com.brumeh.pocketbolts.automation.AlreadySetUp("WatermelonDS has no grant on $games")
            }
            // Then everything Bolts can set: its settings, pad and hotkeys. Leave the emulator first:
            // some write what was picked only when they stop (Cemu's game paths), and applying
            // the settings force-stops it.
            cover.update(str(R.string.emu_guided_step_finish))
            toFront(app)
            kotlinx.coroutines.delay(2_000)
            if (setup.canConfigure(e)) setup.applyRecommended(e, tier)
            // ARMSX3 without root has no backup screen: only the pad, as a profile it loads.
            else if (e == Standalone.ARMSX3) {
                if (setup.dropPadProfile(e)) com.brumeh.pocketbolts.automation.ArmsxPrefsRoute(app, screen).loadProfile(e.pkg, ArmsxPad.PROFILE)
            }
            // ARMSX1/2 without root: through the app's own backup and restore.
            else if (e in ARMSX) com.brumeh.pocketbolts.automation.ArmsxPrefsRoute(app, screen).run(e.pkg, DOWNLOADS, setup.armsxPrefs(e, tier))
            // Signed in to RetroAchievements in Bolts: a fresh (or cleared) emulator starts signed out.
            if (e == Standalone.DOLPHIN || e == Standalone.ARMSX2 || e == Standalone.PPSSPP) {
                val store = com.brumeh.pocketbolts.achievements.TokenStore(app)
                store.load()?.let { login -> runCatching { setup.setAchievements(e, login, store.hardcore) } }
            }
            setUpDone(e)
            // The person set this emulator up: ES-DE may open it for its systems where it is the pick, by the same rules as
            // Systems' Apply. Not from the move page (a folder put back, no emulator chosen). The setup is done either way.
            val p = picks()
            val mine = guidedEsdeSystems(e, p, romsDir)
            if (mine.isNotEmpty()) {
                runCatching { com.brumeh.pocketbolts.ui.writeEsdeLabels(app, bolts.retroArch, prefs, p, mine, only = mine) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; android.util.Log.w("Emulators", "ES-DE label after ${e.name}", it) }
            }
            // Its settings are in; reports are not off, which the person has to know (the steps say where).
            if (joeyReports) throw com.brumeh.pocketbolts.automation.GuidedSetupStopped("no 'Send reports' in Joey64")
            if (firmwareRefused) throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_firmware_refused, e.label))
            _ui.update { it.copy(done = when {
                already -> str(R.string.emu_guided_already, e.label)
                e == Standalone.ARMSX3 -> str(R.string.emu_guided_done_ps3)
                else -> str(R.string.emu_guided_done, e.label)
            }, doneFor = e) }
        } catch (stop: com.brumeh.pocketbolts.automation.AlreadySetUp) {
            throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_add_games, e.label, if (e == Standalone.AZAHAR || e == Standalone.AZAHAR_RF) "$roms/n3ds" else games))
        } catch (stop: com.brumeh.pocketbolts.automation.GuidedSetupStopped) {
            throw com.brumeh.pocketbolts.Told(str(R.string.emu_guided_stopped, inBrackets(stopReason(stop.message.orEmpty()))))
        } finally {
            cover.hide()
            // Also when the run is cancelled: a suspend call in a cancelled finally would throw before writing.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { com.brumeh.pocketbolts.automation.SetupAutomation.disable(app, shell) }
            toFront(app)
        }
    }

    private fun toFront(app: Application) {
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            app.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
    }

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    /** [on]: the emulator card the action belongs to, where its error shows. */
    private fun run(label: String, on: Standalone? = null, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.cleared().copy(busy = label, busyFor = on, progress = null) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Emulators", block)
            // Busy until the versions are read again: the card never shows the ones from before the action as its result.
            reload()
            _ui.update { it.copy(busy = null, busyFor = null, progress = null, error = failure, errorFor = on.takeIf { failure != null }) }
            cleanUpA11y()
        }
    }

    companion object {
        /** The ARMSX apps share one setup frontend. */
        private val ARMSX = setOf(Standalone.ARMSX1, Standalone.ARMSX2, Standalone.ARMSX3)
        /** Guides handed a BIOS folder. */
        val NEEDS_BIOS = setOf(Standalone.ARMSX1, Standalone.ARMSX2)
        /** Guides that skip a missing games folder; the others pick it, so it is created first. */
        private val OPTIONAL_GAMES = setOf(Standalone.EDEN, Standalone.DOLPHIN, Standalone.AZAHAR, Standalone.AZAHAR_RF)

        /** A stop reason put in brackets in a sentence: without its own final full stop, so it does not read "it.). Finish". */
        internal fun inBrackets(reason: String) = reason.trimEnd().removeSuffix(".")

        /** Nothing in [dir], or no [dir]: what the BIOS check stops on. */
        internal fun noFiles(dir: java.io.File) = dir.listFiles().isNullOrEmpty()

        /** Emulators whose first setup [guidedSetup] can do. */
        val GUIDED = ARMSX + Standalone.DOLPHIN + Standalone.AZAHAR + Standalone.AZAHAR_RF + Standalone.CEMU + Standalone.EDEN +
            Standalone.WATERMELONDS + Standalone.SEEDLESSDS + Standalone.HAKUX + Standalone.XENDROID + Standalone.PPSSPP + Standalone.JOEY64

        /** PPSSPP's memory stick, made for its guide and named in its steps. */
        const val PPSSPP_MEMSTICK = "/storage/emulated/0/PPSSPP"

        /** Azahar's user folder, made when it is installed and named in its steps. */
        const val AZAHAR_USER = "/storage/emulated/0/Azahar"

        /** The user folder of official Azahar or of Azahar RF, which never share one. */
        fun azaharUser(e: Standalone) = if (e == Standalone.AZAHAR_RF) AzaharRf.DATA else AZAHAR_USER

        /** Where the no-root route leaves the app's backup for a moment (Bolts reads and deletes it). */
        const val DOWNLOADS = "/storage/emulated/0/Download"

        const val HOUR_MS = 3_600_000L
        /** The user opted in to fetching the PS3 firmware from Sony (off by default). */
        const val KEY_PS3_DOWNLOAD = "ps3_firmware_download"
        /** After a failed update check: not before this time (epoch ms). */
        private const val KEY_RETRY_AT = "retry_at"
    }
}
