package com.brumeh.pocketbolts.ui

import com.brumeh.pocketbolts.systems.picks
import com.brumeh.pocketbolts.R
import android.app.Application
import android.os.Environment
import android.view.WindowManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.bios.Bios
import com.brumeh.pocketbolts.bios.BiosScanner
import com.brumeh.pocketbolts.bios.BiosState
import com.brumeh.pocketbolts.bios.BiosStatus
import com.brumeh.pocketbolts.device.DeviceTier
import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.GbPalette
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.shaders.ShaderInstaller
import com.brumeh.pocketbolts.shaders.ShaderOption
import com.brumeh.pocketbolts.shaders.ShaderPlan
import com.brumeh.pocketbolts.shaders.ShaderStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.brumeh.pocketbolts.bios.EmuFile
import com.brumeh.pocketbolts.bios.EmuFileKind
import com.brumeh.pocketbolts.bios.EmuFileState
import com.brumeh.pocketbolts.bios.EmulatorFiles
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ownedLike
import com.brumeh.pocketbolts.shell.sq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ExtrasUi(
    val style: ShaderStyle = ShaderStyle.BEST,
    /** Filter per system id. */
    val choice: Map<String, ShaderOption> = emptyMap(),
    val packsInstalled: Boolean = false,
    val shadersApplied: Boolean = false,
    val bios: List<BiosStatus> = emptyList(),
    /** Files standalone emulators need (keys, firmware, PS1 BIOS), for the emulators installed or files found. */
    val emuFiles: List<com.brumeh.pocketbolts.bios.EmuFile> = emptyList(),
    val biosDir: String = "",
    val aspect: Aspect = Aspect.FIT,
    /** Crop the overscan TVs hid (NES, SNES, Mega Drive, PlayStation cores). */
    val crop: Boolean = true,
    /** This panel in landscape, pixels: the Fit rule and the previews follow it. */
    val panel: Pair<Int, Int> = 1920 to 1080,
    val palette: GbPalette = GbPalette.DMG,
    val menu: MenuDriver = MenuDriver.OZONE,
    val menuTheme: Int = 1,
    val looksApplied: Boolean = false,
    /** The frame around games (null: Off). */
    val frame: com.brumeh.pocketbolts.looks.Frames.Style? = null,
    /** Console's SNES shell: "us" or "sfc". */
    val snesLook: String = "us",
    /** Systems where the person's own overlay stays, at the last apply. */
    val framesKept: Int = 0,
    /** The last apply could not draw the frames, so they were turned off. */
    val framesFailed: Boolean = false,
    /** This device's frame strength, from its panel. */
    val frameStrength: com.brumeh.pocketbolts.looks.Frames.Strength = com.brumeh.pocketbolts.looks.Frames.Strength.DISCREET,
    /** Cores Setup installed: whether SNES is there, and whether any frame fits. */
    val cores: Set<String> = emptySet(),
    val busy: String? = null,
    val progress: Float? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    /** The screen whose action failed: Filters, Looks and BIOS share this state. */
    val failedOn: String? = null,
)

/** Every system's filter for [style] at [tier]; Custom keeps the user's own [current] picks. */
internal fun stylePicks(style: ShaderStyle, current: Map<String, ShaderOption>, tier: com.brumeh.pocketbolts.retroarch.Tier, screenHeight: Int) =
    if (style == ShaderStyle.CUSTOM) current else Catalog.systems.associate { it.id to ShaderPlan.pick(style, it, tier, screenHeight) }

/** [u] with the looks last applied, from the setup preferences [saved] (defaults before any). */
internal fun savedLooks(u: ExtrasUi, saved: Map<String, *>) = com.brumeh.pocketbolts.retroarch.LooksPicks.saved(saved).let { p -> u.copy(
    aspect = p.aspect,
    crop = p.crop,
    palette = p.palette,
    menu = p.menu,
    menuTheme = p.theme,
    frame = (saved[ExtrasViewModel.KEY_FRAME] as? String)?.let { runCatching { com.brumeh.pocketbolts.looks.Frames.Style.valueOf(it) }.getOrNull() },
    snesLook = saved[ExtrasViewModel.KEY_SNES_LOOK] as? String ?: "us",
    framesKept = saved[ExtrasViewModel.KEY_FRAME_KEPT] as? Int ?: 0,
) }

/** Shaders and BIOS: both read and write shared storage with the app's own all-files access. */
class ExtrasViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val installer = ShaderInstaller(app, retroArch)
    private val scanner = BiosScanner(File(app.cacheDir, "bios"))
    private val prefs = app.getSharedPreferences("setup", 0)
    private val shell = (app as PocketBoltsApp).shell

    /** The device power in use (the chip's, or the one the user chose). */
    val tier get() = getApplication<Application>().picks().power

    /** The core [system] opens in, for drawing what it really draws. */
    fun coreLib(system: String) = getApplication<Application>().picks().core(Catalog.systems.first { it.id == system }).lib

    /** Retro Crisis masks are tuned per resolution: the short side of the screen. */
    val screenHeight: Int = app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        .let { minOf(it.width(), it.height()) }

    private val _ui = MutableStateFlow(ExtrasUi())
    val ui: StateFlow<ExtrasUi> = _ui.asStateFlow()

    // Kept in a field: preferences hold their listeners weakly.
    private val looksFlag = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        // A setup or the start-up check can clear it while this screen's state is cached.
        if (key == KEY_LOOKS) _ui.update { it.copy(looksApplied = p.getBoolean(KEY_LOOKS, false)) }
    }

    init {
        reload()
        prefs.registerOnSharedPreferenceChangeListener(looksFlag)
    }

    override fun onCleared() = prefs.unregisterOnSharedPreferenceChangeListener(looksFlag)

    /** Reads the saved choices again (after an import). */
    fun reload() {
        val style = runCatching { ShaderStyle.valueOf(prefs.getString(KEY_STYLE, null)!!) }.getOrDefault(ShaderStyle.BEST)
        // Only Custom keeps per-system picks: the other styles follow the current plan and power.
        val saved = Catalog.systems.associate { s ->
            s.id to (ShaderPlan.options(s, screenHeight, tier).firstOrNull { it.id == prefs.getString("shader_${s.id}", null) }
                ?.takeIf { style == ShaderStyle.CUSTOM } ?: ShaderPlan.pick(style, s, tier, screenHeight))
        }
        _ui.update {
            savedLooks(it, prefs.all).copy(
                style = style,
                choice = saved,
                shadersApplied = prefs.getBoolean(KEY_SHADERS, false),
                biosDir = biosDir(),
                panel = com.brumeh.pocketbolts.looks.ScreenFit.panel(getApplication()),
                looksApplied = prefs.getBoolean(KEY_LOOKS, false),
                frameStrength = com.brumeh.pocketbolts.looks.Frames.strength(com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(getApplication())?.panel),
                cores = installedCores(prefs, tier),
            )
        }
        // On shared storage, which can stall the main thread at a cold start: read in the background.
        viewModelScope.launch {
            val packs = withContext(kotlinx.coroutines.Dispatchers.IO) { installer.packsInstalled() }
            _ui.update { it.copy(packsInstalled = packs) }
        }
    }

    /**
     * Looks opened: the menu RetroArch has now (and its colours) shows as picked, so Use these looks keeps it. Nothing is
     * written. A config that can't be read, or a menu Looks doesn't offer: the saved pick stays; so does a pick made meanwhile
     * or not used yet. Before Looks was ever used the menu there is RetroArch's factory one, nobody's choice: ours is shown.
     */
    fun readMenu() = viewModelScope.launch {
        val before = _ui.value.let { it.menu to it.menuTheme }
        val saved = prefs.getString("menu_driver", null) ?: return@launch
        if (before != menuRead && before != startMenu(saved, prefs.getInt("menu_theme", 1))) return@launch
        val cfg = runCatching { withContext(kotlinx.coroutines.Dispatchers.IO) { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) } }.getOrNull() ?: return@launch
        val (menu, theme) = MenuDriver.inCfg(cfg) ?: return@launch
        _ui.update { u ->
            if (u.menu to u.menuTheme != before) u
            else u.copy(menu = menu, menuTheme = theme ?: u.menuTheme.coerceIn(menu.firstTheme, menu.themes.lastIndex)).also { menuRead = it.menu to it.menuTheme }
        }
    }

    /** What [readMenu] last showed: read again on the next visit, unlike a pick the person made. */
    private var menuRead: Pair<MenuDriver, Int>? = null
    private fun startMenu(saved: String, theme: Int) = (MenuDriver.entries.firstOrNull { it.name == saved } ?: MenuDriver.OZONE) to theme

    fun options(systemId: String) = ShaderPlan.options(Catalog.systems.first { it.id == systemId }, screenHeight, tier)

    fun setStyle(style: ShaderStyle) = _ui.update { u ->
        u.copy(
            style = style,
            // Custom starts from what is on screen; the other styles fill every system.
            choice = stylePicks(style, u.choice, tier, screenHeight),
            shadersApplied = false,
        )
    }

    /** Custom: the next filter for [systemId], in the order of its options. */
    fun cycle(systemId: String) = _ui.update { u ->
        val opts = options(systemId)
        val next = opts[(opts.indexOf(u.choice[systemId]) + 1) % opts.size]
        u.copy(style = ShaderStyle.CUSTOM, choice = u.choice + (systemId to next), shadersApplied = false)
    }

    fun applyShaders() = run(getApplication<Application>().getString(R.string.busy_installing_shaders), FILTERS) {
        if (!com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<com.brumeh.pocketbolts.PocketBoltsApp>().shell)) {
            // Nothing written: an earlier apply's result would read as this press's. The saved mark stays.
            _ui.update { it.copy(shadersApplied = false) }
            return@run
        }
        shadersNow(page = true) { label, p -> _ui.update { it.copy(busy = label, progress = p) } }
    }

    /** The filters on screen, without the busy wrapper: the Recommended setup calls it too. */
    suspend fun applyShadersNow(onProgress: (String, Float?) -> Unit) = shadersNow(false, onProgress)

    /** [page]: the Filters page's own press, which takes its keys back from the person's kept ones. */
    private suspend fun shadersNow(page: Boolean, onProgress: (String, Float?) -> Unit) {
        // The picks on screen were made at the power of that moment: a power changed since gets its own.
        val u = _ui.value.let { it.copy(choice = stylePicks(it.style, it.choice, tier, screenHeight)) }
        // Every file the chosen presets reference, not just a pack folder: an older pack lacks newer passes.
        installer.ensureFiles(ShaderPlan.files(u.choice, tier).values.filterNotNull().filter { it.endsWith(".slangp") }.toSet(), onProgress)
        onProgress(getApplication<Application>().getString(R.string.progress_writing_presets), null)
        installer.apply(u.choice, tier, page)
        prefs.edit().putString(KEY_STYLE, u.style.name).putBoolean(KEY_SHADERS, true).putInt(com.brumeh.pocketbolts.shaders.ShaderPlan.KEY_PLAN, com.brumeh.pocketbolts.shaders.ShaderPlan.PLAN).apply {
            u.choice.forEach { (id, o) -> putString("shader_$id", o.id) }
        }.apply()
        _ui.update { it.copy(choice = u.choice, packsInstalled = true, shadersApplied = true) }
    }

    fun setAspect(a: Aspect) = _ui.update { it.copy(aspect = a, looksApplied = false) }

    fun setCrop(on: Boolean) = _ui.update { it.copy(crop = on, looksApplied = false) }

    fun setPalette(p: GbPalette) = _ui.update { it.copy(palette = p, looksApplied = false) }

    fun setMenu(m: MenuDriver) = _ui.update { it.copy(menu = m, menuTheme = m.firstTheme, looksApplied = false) }

    fun nextMenuTheme() = _ui.update { it.copy(menuTheme = it.menu.nextTheme(it.menuTheme), looksApplied = false) }

    fun setFrame(f: com.brumeh.pocketbolts.looks.Frames.Style?) = _ui.update { it.copy(frame = f, looksApplied = false) }

    fun setSnesLook(look: String) = _ui.update { it.copy(snesLook = look, looksApplied = false) }

    /** Aspect and menu go to retroarch.cfg; the palette to the Game Boy folder's core options. */
    fun applyLooks() = run(getApplication<Application>().getString(R.string.busy_applying), LOOKS) {
        if (com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<com.brumeh.pocketbolts.PocketBoltsApp>().shell)) applyLooksNow()
        else _ui.update { it.copy(looksApplied = false) }
    }

    /**
     * Takes away the files Looks drew, as before Looks was ever applied: the per-system screen files (a person's own file
     * put back), the frames, the screen line in the core files, and the palette and crop options Bolts recorded while their
     * value is still Bolts' ([KeepWrites.takeOut]). A gb.opt goes only when nothing of the person's is left in it (every
     * option left is the core's own, as in its .opt). A person's own files and their kept settings stay. retroarch.cfg is
     * not touched.
     */
    suspend fun removeLooksNow() {
        retroArch.grantOwnStorage()
        val dir = File(retroArch.configDir())
        retroArch.removeOverrides(com.brumeh.pocketbolts.looks.ScreenFit.allPaths())
        withContext(Dispatchers.IO) { com.brumeh.pocketbolts.looks.Frames.off(dir) }
        val (w, h) = com.brumeh.pocketbolts.looks.ScreenFit.panel(getApplication())
        com.brumeh.pocketbolts.looks.ScreenFit.writeCoreLevel(
            dir, com.brumeh.pocketbolts.looks.ScreenFit.coreLevel(Aspect.FIT, w, h, true).mapValues { null }, retroArch.kept(), page = false,
            { retroArch.written.load().files[it] }, retroArch::remember,
        )
        withContext(Dispatchers.IO) {
            val record = retroArch.written.load()
            val kept = retroArch.kept()
            val cores = Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }
            for ((target, values) in record.files) {
                val f = File(dir, target)
                if (!f.isFile) continue
                val gb = target.endsWith("/gb.opt")
                val core = cores.firstOrNull { target == if (gb) "${it.configDir}/gb.opt" else "${it.configDir}/${it.configDir}.opt" } ?: continue
                val keys = if (gb) GbPalette.entries.flatMap { it.options(core.lib).keys }.toSet()
                    else com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(core.lib, true).keys + com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(core.lib, false).keys
                val (left, out) = com.brumeh.pocketbolts.retroarch.KeepWrites.takeOut(f.readText(), values, keys, kept[target].orEmpty())
                if (out.isEmpty()) continue
                // gb.opt stands in for the core's options in that folder: with only the core's own values left, it was ours.
                val coreOpt = File(f.parentFile, "${core.configDir}.opt").takeIf { it.isFile }?.let { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(it.readText()) }.orEmpty()
                if (gb && com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(left).all { (k, v) -> coreOpt[k]?.trim() == v.trim() }) f.delete() else f.writeText(left)
                retroArch.remember(target, values - out, whole = true)
            }
        }
    }

    /**
     * [saved]: the choices last applied, once there are any, not unapplied edits on screen. The setup
     * uses it to put Looks back after rewriting the profile.
     */
    suspend fun applyLooksNow(saved: Boolean = false) {
        val u = if (saved && prefs.contains("aspect")) savedLooks(_ui.value, prefs.all) else _ui.value
        retroArch.grantOwnStorage()
        // Use these looks (not saved yet) is the page's own press: every key it writes goes in, kept or not, and its marks
        // go; inside a setup a kept key stays as the person has it.
        val page = !saved
        val keptNow = retroArch.kept()
        // Each Game Boy core that has palettes (SameBoy, Gambatte): a frontend may launch either.
        for (core in Catalog.systems.first { it.id == "gb" }.cores(tier).filter { u.palette.options(it.lib).isNotEmpty() }) {
            val dir = File(retroArch.configDir(), core.configDir)
            val folderOpt = File(dir, "gb.opt")
            // RetroArch reads gb.opt instead of the core's global options for games in ROMs/gb: it starts from this folder's own
            // options if any, else the core's global ones, so the rest stays.
            val base = listOf(folderOpt, File(dir, "${core.configDir}.opt")).firstOrNull { it.exists() }?.readText()
            dir.mkdirs()
            val target = "${core.configDir}/gb.opt"
            val options = u.palette.options(core.lib).let { if (page) it else com.brumeh.pocketbolts.retroarch.KeepWrites.options(it, keptNow[target].orEmpty()) }
            folderOpt.writeText(com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge(base.orEmpty(), options))
            // Only the palette's own options: the rest of the file is the core's options as the person has them.
            retroArch.remember(target, options, whole = true)
            // Every mark there: another palette may be made of other keys.
            if (page) retroArch.written.unkeep(target)
        }
        // The overscan crop, as each core's own option (its global options file keeps the rest).
        val crop = Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }
            .associate { core -> "${core.configDir}/${core.configDir}.opt" to com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(core.lib, u.crop) }
            .filterValues { it.isNotEmpty() }
        com.brumeh.pocketbolts.retroarch.KeepWrites.writeOptions(File(retroArch.configDir()), crop, keptNow, page) { t, v -> retroArch.remember(t, v) }
            .takeIf { page }?.forEach { t -> retroArch.written.unkeep(t, crop.getValue(t).keys) }
        // Whole pixels per system, by the Fit rule on this panel: the old files go first.
        val (w, h) = com.brumeh.pocketbolts.looks.ScreenFit.panel(getApplication())
        retroArch.removeOverrides(com.brumeh.pocketbolts.looks.ScreenFit.allPaths())
        retroArch.writeOverrides(com.brumeh.pocketbolts.looks.ScreenFit.files(u.aspect, w, h, u.crop), take = page)
        com.brumeh.pocketbolts.looks.ScreenFit.writeCoreLevel(
            File(retroArch.configDir()), com.brumeh.pocketbolts.looks.ScreenFit.coreLevel(u.aspect, w, h, u.crop), keptNow, page,
            { retroArch.written.load().files[it] }, retroArch::remember,
        ).takeIf { page }?.forEach { retroArch.written.unkeep(it, setOf(com.brumeh.pocketbolts.looks.ScreenFit.KEY)) }
        // Frames live in those system files, just rewritten: drawn again for this shape, crop, cores and panel.
        val dir = File(retroArch.configDir())
        var frame = u.frame
        var kept = 0
        if (frame == null) withContext(Dispatchers.IO) { com.brumeh.pocketbolts.looks.Frames.off(dir) }
        // A frame that cannot be drawn (memory, storage full) turns frames off; the rest of Looks still applies.
        else try {
            val panel = com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(getApplication())?.panel
            kept = withContext(Dispatchers.IO) {
                com.brumeh.pocketbolts.looks.Frames.apply(
                    dir, frame, com.brumeh.pocketbolts.looks.Frames.strength(panel), u.aspect, u.crop, w, h, ::writePng, mapOf("snes" to u.snesLook),
                )
            }.ownOverlay.size
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            android.util.Log.w("Looks", "frames not drawn", e)
            withContext(Dispatchers.IO) { runCatching { com.brumeh.pocketbolts.looks.Frames.off(dir) } }
            frame = null
        }
        _ui.update { it.copy(frame = frame, framesKept = kept, framesFailed = u.frame != null && frame == null) }
        val looks = u.aspect.cfg() + u.menu.cfg(u.menuTheme)
        retroArch.applyConfig(looks, taken = if (page) looks.keys + MenuDriver.entries.map { it.themeKey } else emptySet())
        prefs.edit().putString("aspect", u.aspect.name).putBoolean(KEY_CROP, u.crop).putString("gb_palette", u.palette.name)
            .putString("menu_driver", u.menu.name).putInt("menu_theme", u.menuTheme).putBoolean(KEY_LOOKS, true)
            .putString(KEY_FRAME, frame?.name ?: OFF).putString(KEY_SNES_LOOK, u.snesLook).putInt(KEY_FRAME_KEPT, kept)
            .putInt(KEY_LOOKS_RUNS, prefs.getInt(KEY_LOOKS_RUNS, 0) + 1).apply()
        _ui.update { it.copy(aspect = u.aspect, crop = u.crop, palette = u.palette, menu = u.menu, menuTheme = u.menuTheme, looksApplied = true) }
    }

    /** Looks for BIOS by content in the BIOS folder, Download and everything near the games. */
    fun scanBios() = run(getApplication<Application>().getString(R.string.busy_looking_bios), BIOS) { scan() }

    private suspend fun scan() {
        retroArch.grantOwnStorage()
        // The folder this app set up, else the one RetroArch already uses.
        val bios = prefs.getString("bios", null) ?: retroArch.cfgPath("system_directory") ?: biosDir()
        val root = File(bios).parent ?: bios
        val download = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
        val found = scanner.scan(listOf(bios, download, root))
        val status = Bios.check(scanner.known(), found, bios)
        _ui.update { it.copy(biosDir = bios, bios = status) }
        val psx = status.firstOrNull { it.need.system == "psx" }?.let { st ->
            when (st.state) { BiosState.OK -> "$bios/${st.file}"; BiosState.FOUND_ELSEWHERE -> st.source; else -> null }
        }
        _ui.update { it.copy(emuFiles = emulatorFiles(psx)) }
    }

    private suspend fun emulatorFiles(psxBios: String?): List<EmuFile> {
        val roots = com.brumeh.pocketbolts.folders.Folders.volumes(getApplication()).map { it.path }
        val found = withContext(Dispatchers.IO) { EmulatorFiles.find(roots) }
        val pm = getApplication<Application>().packageManager
        fun installed(e: Standalone) = runCatching { pm.getPackageInfo(e.pkg, 0) }.isSuccess
        // shortcut: without a shell backend files count as ready; the copy then reports the error.
        suspend fun sh(cmd: String) = runCatching { shell.exec(Privilege.SHELL, cmd) }.getOrNull()
        return EmuFileKind.entries.flatMap { kind ->
            kind.emulators.mapNotNull { e ->
                val source = if (kind == EmuFileKind.PS1_BIOS) psxBios else found[kind]
                // A PUP already on internal storage is where ARMSX3 looks: no copy, show that one.
                val target = if (kind == EmuFileKind.PS3_FIRMWARE && source?.startsWith(EmulatorFiles.INTERNAL) == true) source
                    else source?.let { EmulatorFiles.target(kind, e, it.substringAfterLast('/')) }
                val state = when {
                    source == null -> EmuFileState.MISSING
                    !installed(e) -> EmuFileState.NOT_INSTALLED
                    kind == EmuFileKind.SWITCH_FIRMWARE ->
                        if (sh("ls ${sq(EmulatorFiles.dataDir(e) + "/nand/system/Contents/registered")} | grep -q nca")?.ok == true) EmuFileState.PLACED else EmuFileState.STEPS
                    kind == EmuFileKind.PS3_FIRMWARE -> if (source.startsWith(EmulatorFiles.INTERNAL)) EmuFileState.PLACED else EmuFileState.READY
                    sh("[ -d ${sq(EmulatorFiles.dataDir(e))} ]")?.ok == false -> EmuFileState.OPEN_FIRST
                    // Both emulators find the PS1 BIOS by content, under any name (DuckStation names it by hash).
                    kind == EmuFileKind.PS1_BIOS && sh("stat -c %s ${sq(target!!.substringBeforeLast('/'))}/* | grep -qx 524288")?.ok == true -> EmuFileState.PLACED
                    kind == EmuFileKind.WIIU_KEYS -> {
                        val have = sh("cat ${sq(target!!)}")?.takeIf { it.ok }?.output.orEmpty()
                        if (have.isNotEmpty() && EmulatorFiles.mergeKeys(have, withContext(Dispatchers.IO) { File(source).readText() }) == have) EmuFileState.PLACED else EmuFileState.READY
                    }
                    sh("cmp -s ${sq(source)} ${sq(target!!)}")?.ok == true -> EmuFileState.PLACED
                    else -> EmuFileState.READY
                }
                EmuFile(kind, e, state, source, target).takeIf { state != EmuFileState.MISSING || installed(e) }
            }
        }
    }

    /** Copies each ready file where its emulator reads it: Android/data through the shell, the PUP directly. */
    fun placeEmulatorFiles() = run(getApplication<Application>().getString(R.string.busy_copying_bios), BIOS) {
        for (f in _ui.value.emuFiles.filter { it.state == EmuFileState.READY }) {
            val src = f.source!!
            val dst = f.target!!
            when (f.kind) {
                EmuFileKind.PS3_FIRMWARE -> withContext(Dispatchers.IO) { File(src).copyTo(File(dst)) }
                EmuFileKind.WIIU_KEYS -> {
                    val have = shell.exec(Privilege.SHELL, "cat ${sq(dst)}").takeIf { it.ok }?.output.orEmpty()
                    val tmp = retroArch.stagingFile("keys.txt")
                    withContext(Dispatchers.IO) { tmp.writeText(EmulatorFiles.mergeKeys(have, File(src).readText())) }
                    val r = shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(dst)}${ownedLike(dst.substringBefore("/files/") + "/files", dst)}")
                    tmp.delete()
                    check(r.ok) { r.output.takeLast(200) }
                }
                else -> {
                    val r = shell.exec(Privilege.SHELL, "mkdir -p ${sq(dst.substringBeforeLast('/'))} && cat ${sq(src)} > ${sq(dst)}${ownedLike(dst.substringBefore("/files/") + "/files", dst)}")
                    check(r.ok) { r.output.takeLast(200) }
                }
            }
        }
        scan()
    }

    /** Copies every BIOS found outside the BIOS folder into it, under the name cores expect. */
    fun copyBiosIn() = run(getApplication<Application>().getString(R.string.busy_copying_bios), BIOS) {
        val u = _ui.value
        u.bios.filter { it.state == BiosState.FOUND_ELSEWHERE }.forEach { scanner.copyIn(it.source!!, u.biosDir, it.file!!) }
        scan()
    }

    private fun biosDir() = prefs.getString("bios", null) ?: "/storage/emulated/0/RetroArch/system"

    private fun run(label: String, screen: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), screen, block)
            _ui.update { it.copy(busy = null, progress = null, error = failure, failedOn = screen) }
        }
    }

    companion object {
        const val FILTERS = "Filters"
        const val LOOKS = "Looks"
        const val BIOS = "BIOS"
        private const val KEY_STYLE = "shader_style"
        private const val KEY_SHADERS = "shaders_applied"
        private const val KEY_LOOKS = "looks_applied"
        /** How many times Looks drew its files: an import's undo redraws them only when Looks ran after the import. */
        const val KEY_LOOKS_RUNS = "looks_runs"
        const val KEY_CROP = "crop_overscan"

        /** The frame style (Frames.Style), [OFF] once applied without one; absent before any apply. */
        const val KEY_FRAME = "frame_style"

        /** Frames off, written so an imported settings file says so (an absent key keeps this device's pick). */
        const val OFF = "OFF"

        /** Console's SNES shell, "us" (default) or "sfc"; kept across redraws. */
        const val KEY_SNES_LOOK = "frame_snes_look"

        /** How many systems kept the person's own overlay at the last apply. */
        const val KEY_FRAME_KEPT = "frame_kept"

        /** One frame picture from its rows, through a single bitmap. */
        private fun writePng(file: File, w: Int, h: Int, row: (Int, IntArray) -> Unit) {
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                val line = IntArray(w)
                for (y in 0 until h) { row(y, line); bmp.setPixels(line, 0, w, 0, y, w, 1) }
                file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bmp.recycle()
            }
        }
    }
}
