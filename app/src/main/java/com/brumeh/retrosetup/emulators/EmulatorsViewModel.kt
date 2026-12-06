package com.brumeh.retrosetup.emulators

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.RetroSetupApp
import com.brumeh.retrosetup.device.DeviceTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EmulatorsUi(
    /** versionName per emulator, null when not installed. */
    val versions: Map<Standalone, String?> = emptyMap(),
    /** Emulator used per system: a [Standalone] name or [RETROARCH]. */
    val preferred: Map<String, String> = emptyMap(),
    val configurable: Set<Standalone> = emptySet(),
    val biosDir: String? = null,
    val romsDir: String? = null,
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
    val done: String? = null,
)

const val RETROARCH = "RETROARCH"

class EmulatorsViewModel(app: Application) : AndroidViewModel(app) {
    private val retroSetup = app as RetroSetupApp
    private val setup = EmulatorSetup(app, retroSetup.shell, retroSetup.retroArch)
    private val prefs = app.getSharedPreferences("setup", 0)
    val tier = DeviceTier.current()

    private val _ui = MutableStateFlow(EmulatorsUi())
    val ui: StateFlow<EmulatorsUi> = _ui.asStateFlow()

    init {
        // Root shows up after the first access check: what can be configured follows it.
        viewModelScope.launch { retroSetup.shell.status.collect { refresh() } }
    }

    fun refresh() = _ui.update {
        it.copy(
            versions = Standalone.entries.associateWith(setup::version),
            // The main pick unless the user chose otherwise (RetroArch stays set up either way).
            preferred = Standalone.systems.associateWith { s -> prefs.getString("preferred_$s", null) ?: Standalone.forSystem(s, tier).firstOrNull()?.name ?: RETROARCH },
            configurable = Standalone.entries.filter(setup::canConfigure).toSet(),
            biosDir = prefs.getString("bios", null),
            romsDir = prefs.getString("roms", null),
        )
    }

    fun setPreferred(system: String, emulator: String) {
        prefs.edit().putString("preferred_$system", emulator).apply()
        refresh()
    }

    fun install(e: Standalone) = run(str(R.string.emu_installing, e.label)) {
        setup.install(e) { p -> _ui.update { it.copy(progress = p) } }
    }

    fun open(e: Standalone) = setup.open(e)

    fun openStore(e: Standalone) {
        if (!setup.openStore(e)) noBrowser(setup.storeUrl(e))
    }

    fun openBeta(e: Standalone) {
        val url = (e.source as? Source.Store)?.betaPage ?: return
        if (!setup.openUrl(url)) noBrowser(url)
    }

    /** Nothing here opens links: show the address to open on another device. */
    private fun noBrowser(url: String) = _ui.update { it.copy(error = null, done = str(R.string.emu_no_browser, url)) }

    fun applyRecommended(e: Standalone) = run(str(R.string.busy_applying)) {
        setup.applyRecommended(e, tier)
        _ui.update { it.copy(done = str(R.string.emu_applied, e.label)) }
    }

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private fun run(label: String, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = label, progress = null, error = null, done = null) }
        viewModelScope.launch {
            val error = runCatching { block() }.exceptionOrNull()
            _ui.update { it.copy(busy = null, progress = null, error = error?.let { e -> e.message ?: e.toString() }) }
            refresh()
        }
    }
}
