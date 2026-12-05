package com.brumeh.retrosetup.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.RetroSetupApp
import com.brumeh.retrosetup.device.DeviceTier
import com.brumeh.retrosetup.retroarch.BaseProfile
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.retroarch.RetroArchState
import com.brumeh.retrosetup.shell.BackendsStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUi(
    val access: BackendsStatus = BackendsStatus(),
    val retroArch: RetroArchState = RetroArchState(),
    /** What is running now ("Installing SameBoy (3/19)"), null when idle. */
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
    val coresDone: Boolean = false,
)

/**
 * The setup checklist: every row reads its state from the device, so a killed app picks up at the
 * first unfinished row.
 */
class SetupViewModel(app: Application) : AndroidViewModel(app) {
    private val shell = (app as RetroSetupApp).shell
    private val retroArch = (app as RetroSetupApp).retroArch
    private val prefs = app.getSharedPreferences("setup", 0)

    val tier = DeviceTier.current()

    /** One core per system for this device, each downloaded once. */
    val cores = Catalog.systems.map { it.coreFor(tier) }.distinctBy { it.lib }

    private val _ui = MutableStateFlow(SetupUi())
    val ui: StateFlow<SetupUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch { shell.shizuku.state.collect { refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            val access = shell.refresh()
            _ui.update {
                it.copy(
                    access = access,
                    retroArch = retroArch.probe(),
                    // shortcut: without root we cannot list RetroArch's private cores folder, so we
                    // remember our own installs; switch to QUERY_INSTALLED_CORES when stable has it.
                    coresDone = prefs.getBoolean(KEY_CORES, false),
                )
            }
        }
    }

    fun installRetroArch() = run("Downloading RetroArch") {
        retroArch.installStable { p ->
            _ui.update { it.copy(progress = p, busy = if (p == null) getApplication<RetroSetupApp>().getString(R.string.retroarch_installing) else "Downloading RetroArch") }
        }
    }

    fun firstRun() = run("Opening RetroArch once") { retroArch.firstRun() }

    fun installCores() = run("Installing cores") {
        cores.forEachIndexed { i, core ->
            _ui.update { it.copy(busy = "Installing ${core.name} (${i + 1}/${cores.size})", progress = i.toFloat() / cores.size) }
            retroArch.installCore(core)
        }
        prefs.edit().putBoolean(KEY_CORES, true).apply()
    }

    fun applyProfile() = run("Applying the profile") { retroArch.applyConfig(BaseProfile.settings + BaseProfile.hotkeys) }

    fun restoreConfig() = run("Restoring your config") { retroArch.restoreConfig() }

    fun installShizuku() = viewModelScope.launch { (getApplication<RetroSetupApp>()).shizukuInstaller.installLatest() }

    fun openShizuku() = getApplication<RetroSetupApp>().shizukuInstaller.openShizuku()

    fun requestShizukuPermission() = shell.shizuku.requestPermission()

    private fun run(label: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null) }
        viewModelScope.launch {
            val error = runCatching { block() }.exceptionOrNull()
            _ui.update { it.copy(busy = null, progress = null, error = error?.let { e -> e.message ?: e.toString() }) }
            refresh()
        }
    }

    private companion object {
        const val KEY_CORES = "cores_installed"
    }
}
