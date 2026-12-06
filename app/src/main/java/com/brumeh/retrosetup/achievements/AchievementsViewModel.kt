package com.brumeh.retrosetup.achievements

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.retrosetup.BuildConfig
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.RetroSetupApp
import com.brumeh.retrosetup.emulators.EmulatorSetup
import com.brumeh.retrosetup.emulators.Standalone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AchState { ON, NOT_YET, SIGN_IN_INSIDE, FAILED }

/** One app that runs achievements: RetroArch ([emulator] null) or a standalone. */
data class AchTarget(val emulator: Standalone?, val state: AchState, val error: String? = null)

data class AchievementsUi(
    val login: RaLogin? = null,
    val hardcore: Boolean = false,
    /** The token was refused (expired after a year unused, or changed): sign in again. */
    val expired: Boolean = false,
    val targets: List<AchTarget> = emptyList(),
    val busy: String? = null,
    val error: String? = null,
)

/**
 * One RetroAchievements sign-in for every emulator: the password is traded once for the account's
 * token, which is kept sealed here and written to each emulator that takes a token.
 */
class AchievementsViewModel(app: Application) : AndroidViewModel(app) {
    private val bolts = app as RetroSetupApp
    private val setup = EmulatorSetup(app, bolts.shell, bolts.retroArch)
    private val store = TokenStore(app)
    private val prefs = app.getSharedPreferences("achievements_applied", 0)
    private val userAgent = "PocketBolts/${BuildConfig.VERSION_NAME.substringBefore('-')} (Android ${Build.VERSION.RELEASE})"

    private val _ui = MutableStateFlow(AchievementsUi(login = store.load(), hardcore = store.hardcore))
    val ui: StateFlow<AchievementsUi> = _ui.asStateFlow()

    /** Lists the apps and, when signed in, checks the token is still good. */
    fun refresh() {
        _ui.update { it.copy(targets = targets()) }
        val login = _ui.value.login ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { RaApi.login(login.user, userAgent, token = login.token) }
            r.onSuccess { fresh -> store.save(fresh); _ui.update { it.copy(login = fresh, expired = false) } }
            // No connection says nothing about the token: only a refusal does.
            r.onFailure { e -> if (e is RaRejected) _ui.update { it.copy(expired = true) } }
        }
    }

    fun signIn(user: String, password: String) = work(R.string.ach_signing_in) {
        val login = withContext(Dispatchers.IO) { RaApi.login(user.trim(), userAgent, password = password) }.getOrThrow()
        store.save(login)
        _ui.update { it.copy(login = login, expired = false) }
        applyAll(login)
    }

    fun setHardcore(on: Boolean) {
        store.hardcore = on
        _ui.update { it.copy(hardcore = on) }
        _ui.value.login?.let { l -> work(R.string.ach_applying) { applyAll(l) } }
    }

    fun applyAgain() = _ui.value.login?.let { l -> work(R.string.ach_applying) { applyAll(l) } }

    fun signOut() = work(R.string.ach_signing_out) {
        applyAll(null)
        store.clear()
        prefs.edit().clear().apply()
        _ui.update { it.copy(login = null, expired = false, targets = targets()) }
    }

    fun open(e: Standalone) = setup.open(e)

    /** Writes [login] (or signs out) everywhere; each app's result shows on its row. */
    private suspend fun applyAll(login: RaLogin?) {
        val hardcore = store.hardcore
        val results = installed().map { e ->
            val r = runCatching {
                if (e == null) bolts.retroArch.applyAccount(RaConfig.retroArch(login, hardcore))
                else if (!setup.setAchievements(e, login, hardcore)) return@map AchTarget(e, AchState.SIGN_IN_INSIDE)
            }
            r.fold({ AchTarget(e, AchState.ON) }, { AchTarget(e, AchState.FAILED, it.message) })
        }
        prefs.edit().clear().putStringSet(KEY_ON, results.filter { it.state == AchState.ON }.map { key(it.emulator) }.toSet()).apply()
        _ui.update { it.copy(targets = if (login == null) targets() else results) }
    }

    private fun targets(): List<AchTarget> {
        val on = prefs.getStringSet(KEY_ON, emptySet()).orEmpty()
        return installed().map { e ->
            when {
                e != null && e !in TOKEN_APPS -> AchTarget(e, AchState.SIGN_IN_INSIDE)
                key(e) in on -> AchTarget(e, AchState.ON)
                else -> AchTarget(e, AchState.NOT_YET)
            }
        }
    }

    /** RetroArch (null) and the installed standalones that have achievements. */
    private fun installed(): List<Standalone?> {
        val pm = getApplication<Application>().packageManager
        fun has(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        val retroArch: List<Standalone?> = if (has(com.brumeh.retrosetup.retroarch.RetroArch.PKG)) listOf(null) else emptyList()
        return retroArch + (TOKEN_APPS + INSIDE_APPS).filter { has(it.pkg) }
    }

    private fun key(e: Standalone?) = e?.name ?: "RETROARCH"

    private fun work(label: Int, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = getApplication<Application>().getString(label), error = null) }
        viewModelScope.launch {
            val e = runCatching { block() }.exceptionOrNull()
            _ui.update { it.copy(busy = null, error = e?.message) }
        }
    }

    private companion object {
        const val KEY_ON = "on"
        /** They read the token from a file we can write. */
        val TOKEN_APPS = listOf(Standalone.PPSSPP, Standalone.DOLPHIN, Standalone.FLYCAST, Standalone.ARMSX2)
        /** They keep it encrypted (or in private prefs): the user signs in inside them. */
        val INSIDE_APPS = listOf(Standalone.DUCKSTATION, Standalone.ARMSX1, Standalone.SEEDLESSDS, Standalone.WATERMELONDS)
    }
}
