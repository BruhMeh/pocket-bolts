package com.brumeh.retrosetup.ui

import android.app.Application
import android.os.Environment
import android.view.WindowManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.retrosetup.RetroSetupApp
import com.brumeh.retrosetup.bios.Bios
import com.brumeh.retrosetup.bios.BiosScanner
import com.brumeh.retrosetup.bios.BiosState
import com.brumeh.retrosetup.bios.BiosStatus
import com.brumeh.retrosetup.device.DeviceTier
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.shaders.ShaderInstaller
import com.brumeh.retrosetup.shaders.ShaderOption
import com.brumeh.retrosetup.shaders.ShaderPlan
import com.brumeh.retrosetup.shaders.ShaderStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ExtrasUi(
    val style: ShaderStyle = ShaderStyle.BEST,
    /** Filter per system id. */
    val choice: Map<String, ShaderOption> = emptyMap(),
    val packsInstalled: Boolean = false,
    val shadersApplied: Boolean = false,
    val bios: List<BiosStatus> = emptyList(),
    val biosDir: String = "",
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
)

/** Shaders and BIOS: both read and write shared storage with the app's own all-files access. */
class ExtrasViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as RetroSetupApp).retroArch
    private val installer = ShaderInstaller(app, retroArch)
    private val scanner = BiosScanner(File(app.cacheDir, "bios"))
    private val prefs = app.getSharedPreferences("setup", 0)

    val tier = DeviceTier.current()

    /** Retro Crisis masks are tuned per resolution: the short side of the screen. */
    val screenHeight: Int = app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        .let { minOf(it.width(), it.height()) }

    private val _ui = MutableStateFlow(ExtrasUi())
    val ui: StateFlow<ExtrasUi> = _ui.asStateFlow()

    init {
        val style = runCatching { ShaderStyle.valueOf(prefs.getString(KEY_STYLE, null)!!) }.getOrDefault(ShaderStyle.BEST)
        val saved = Catalog.systems.associate { s ->
            s.id to (ShaderPlan.options(s, screenHeight).firstOrNull { it.id == prefs.getString("shader_${s.id}", null) }
                ?: ShaderPlan.pick(style, s, tier, screenHeight))
        }
        _ui.update {
            it.copy(
                style = style,
                choice = saved,
                packsInstalled = installer.packsInstalled(),
                shadersApplied = prefs.getBoolean(KEY_SHADERS, false),
                biosDir = biosDir(),
            )
        }
    }

    fun options(systemId: String) = ShaderPlan.options(Catalog.systems.first { it.id == systemId }, screenHeight)

    fun setStyle(style: ShaderStyle) = _ui.update { u ->
        u.copy(
            style = style,
            // Custom starts from what is on screen; the other styles fill every system.
            choice = if (style == ShaderStyle.CUSTOM) u.choice else Catalog.systems.associate { it.id to ShaderPlan.pick(style, it, tier, screenHeight) },
            shadersApplied = false,
        )
    }

    /** Custom: the next filter for [systemId], in the order of its options. */
    fun cycle(systemId: String) = _ui.update { u ->
        val opts = options(systemId)
        val next = opts[(opts.indexOf(u.choice[systemId]) + 1) % opts.size]
        u.copy(style = ShaderStyle.CUSTOM, choice = u.choice + (systemId to next), shadersApplied = false)
    }

    fun applyShaders() = run("Installing shaders") {
        if (!installer.packsInstalled()) installer.installPacks { label, p -> _ui.update { it.copy(busy = label, progress = p) } }
        _ui.update { it.copy(busy = "Writing presets", progress = null) }
        val u = _ui.value
        installer.apply(u.choice, tier)
        prefs.edit().putString(KEY_STYLE, u.style.name).putBoolean(KEY_SHADERS, true).apply {
            u.choice.forEach { (id, o) -> putString("shader_$id", o.id) }
        }.apply()
        _ui.update { it.copy(packsInstalled = true, shadersApplied = true) }
    }

    /** Looks for BIOS by content in the BIOS folder, Download and everything near the games. */
    fun scanBios() = run("Looking for BIOS files") { scan() }

    private suspend fun scan() {
        retroArch.grantOwnStorage()
        // The folder this app set up, else the one RetroArch already uses.
        val bios = prefs.getString("bios", null) ?: retroArch.cfgPath("system_directory") ?: biosDir()
        val root = File(bios).parent ?: bios
        val download = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
        val found = scanner.scan(listOf(bios, download, root))
        _ui.update { it.copy(biosDir = bios, bios = Bios.check(scanner.known(), found, bios)) }
    }

    /** Copies every BIOS found outside the BIOS folder into it, under the name cores expect. */
    fun copyBiosIn() = run("Copying BIOS files") {
        val u = _ui.value
        u.bios.filter { it.state == BiosState.FOUND_ELSEWHERE }.forEach { scanner.copyIn(it.source!!, u.biosDir, it.file!!) }
        scan()
    }

    private fun biosDir() = prefs.getString("bios", null) ?: "/storage/emulated/0/RetroArch/system"

    private fun run(label: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null) }
        viewModelScope.launch {
            val error = runCatching { block() }.exceptionOrNull()
            _ui.update { it.copy(busy = null, progress = null, error = error?.let { e -> e.message ?: e.toString() }) }
        }
    }

    private companion object {
        const val KEY_STYLE = "shader_style"
        const val KEY_SHADERS = "shaders_applied"
    }
}
