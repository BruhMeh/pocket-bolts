package com.brumeh.pocketbolts.achievements

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.emulators.EmulatorSetup
import com.brumeh.pocketbolts.emulators.Standalone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Per app, from its own files: [ON] signed in, [NOT_YET] off, [MISSING] no settings file. [STALE]:
 * this app turned it on, but the file now says off (the emulator's data was cleared or changed).
 */
enum class AchState { ON, NOT_YET, MISSING, STALE, SIGN_IN_INSIDE, FAILED }

/** One app that runs achievements: RetroArch ([emulator] null) or a standalone. */
data class AchTarget(val emulator: Standalone?, val state: AchState, val error: com.brumeh.pocketbolts.Failure? = null)

enum class AchPage { MAIN, LIST, GAME }

data class AchievementsUi(
    val login: RaLogin? = null,
    val hardcore: Boolean = false,
    /** The token was refused (expired after a year unused, or changed): sign in again. */
    val expired: Boolean = false,
    val targets: List<AchTarget> = emptyList(),
    val busy: String? = null,
    val error: com.brumeh.pocketbolts.Failure? = null,
    /** The busy line and the error show under My games (looking for games), else under the sign-in. */
    val inGames: Boolean = false,
    val hasWebKey: Boolean = false,
    /** Games on the device with achievements; null before the first look. */
    val myGames: List<MyGame>? = null,
    /** Games read so far / in all, while hashing. */
    val scan: Pair<Int, Int>? = null,
    /** Achievements' main screen, the My achievements list, or one game on its own page (narrow screens). */
    val page: AchPage = AchPage.MAIN,
    /** The game shown: in the pane beside the list (wide screens) or on its own page. */
    val open: MyGame? = null,
    /** The open game's achievements; null while they load or when loading failed ([gameError]). */
    val achievements: List<RaAchievement>? = null,
    val gameError: com.brumeh.pocketbolts.Failure? = null,
    /** The progress is being read again (the list shows the last numbers meanwhile). */
    val updating: Boolean = false,
    /** Reading the progress failed: the list shows the last look's numbers. */
    val progressError: com.brumeh.pocketbolts.Failure? = null,
    /** Not started unfolded; folded again on each visit. */
    val showNotStarted: Boolean = false,
    val proxyInstalled: Boolean = false,
    /** The game folders are set (Folders): looking for games needs them. */
    val hasRoms: Boolean = false,
)

/**
 * One RetroAchievements sign-in for every emulator: the password is traded once for the account's
 * token, which is kept sealed here and written to each emulator that takes a token.
 */
class AchievementsViewModel(app: Application) : AndroidViewModel(app) {
    private val bolts = app as PocketBoltsApp
    private val setup = EmulatorSetup(app, bolts.shell, bolts.retroArch)
    private val store = TokenStore(app)
    private val prefs = app.getSharedPreferences("achievements_applied", 0)
    private val userAgent = "PocketBolts/${BuildConfig.VERSION_NAME.substringBefore('-')} (Android ${Build.VERSION.RELEASE})"

    private val library = RaLibrary(java.io.File(app.filesDir, "ra-hashes.json"))
    private val cacheDir = java.io.File(app.cacheDir, "ra")

    private val _ui = MutableStateFlow(AchievementsUi(login = store.load(), hardcore = store.hardcore, hasWebKey = store.webKey != null))
    val ui: StateFlow<AchievementsUi> = _ui.asStateFlow()

    /** Lists the apps and, when signed in, checks the token is still good. */
    fun refresh() {
        _ui.update { it.copy(proxyInstalled = has(PROXY), hasRoms = getApplication<Application>().getSharedPreferences("setup", 0).getString("roms", null) != null) }
        viewModelScope.launch { val t = targets(); _ui.update { it.copy(targets = t) } }
        val login = _ui.value.login ?: return
        if (store.webKey != null && _ui.value.myGames == null) findGames()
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
        val was = store.hardcore
        store.hardcore = on
        _ui.update { it.copy(hardcore = on) }
        _ui.value.login?.let { l ->
            work(R.string.ach_applying) {
                try {
                    applyAll(l)
                } catch (e: CloseGameCancelled) {
                    // Not written to RetroArch: the switch must not say otherwise.
                    store.hardcore = was
                    _ui.update { it.copy(hardcore = was) }
                    throw e
                }
            }
        }
    }

    fun applyAgain() = _ui.value.login?.let { l -> work(R.string.ach_applying) { applyAll(l) } }

    fun signOut() = work(R.string.ach_signing_out) {
        applyAll(null)
        store.clear()
        store.webKey = null
        prefs.edit().clear().apply()
        val t = targets()
        games.clear()
        _ui.update { it.copy(login = null, expired = false, targets = t, hasWebKey = false, myGames = null, open = null, page = AchPage.MAIN) }
    }

    fun open(e: Standalone) = setup.open(e)

    /**
     * RAOfflineProxy (GPL, alpha): its newest GitHub release, installed like the emulators. It
     * points the emulators at itself when started and back when stopped, so this app leaves the
     * server address alone.
     */
    fun installProxy() = work(R.string.ach_proxy_installing) {
        withContext(Dispatchers.IO) {
            val release = com.brumeh.pocketbolts.shell.Github.newest(PROXY_REPO)
            val asset = release.assets.firstOrNull { it.name.endsWith(".apk", true) } ?: throw com.brumeh.pocketbolts.DownloadFailed()
            bolts.retroArch.installApk(asset.browser_download_url, "raofflineproxy.apk") { has(PROXY) }
        }
        _ui.update { it.copy(proxyInstalled = has(PROXY)) }
    }

    fun openProxy() {
        val app = getApplication<Application>()
        app.packageManager.getLaunchIntentForPackage(PROXY)?.let { app.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun has(pkg: String) = runCatching { getApplication<Application>().packageManager.getPackageInfo(pkg, 0) }.isSuccess

    fun setWebKey(key: String) {
        store.webKey = key.trim().ifEmpty { null }
        _ui.update { it.copy(hasWebKey = store.webKey != null) }
        if (store.webKey != null) findGames()
    }

    /** Hashes the games under ROMs (only new or changed files) and matches them with RetroAchievements. */
    fun findGames() = work(R.string.ach_looking_games, inGames = true) {
        val login = _ui.value.login ?: return@work
        val key = store.webKey ?: return@work
        val roms = getApplication<Application>().getSharedPreferences("setup", 0).getString("roms", null)
            ?: throw com.brumeh.pocketbolts.Told(getApplication<Application>().getString(R.string.ach_no_roms))
        bolts.retroArch.grantOwnStorage()
        val api = RaWebApi(key, userAgent, cacheDir)
        val mine = withContext(Dispatchers.IO) {
            val hashed = library.scan(roms) { i, n, _ -> _ui.update { it.copy(scan = i to n) } }
            if (BuildConfig.DEBUG) hashed.forEach { android.util.Log.d("RaHash", "${it.console} ${it.hash} ${it.path}") }
            val lists = hashed.map { it.console }.distinct().associateWith { c -> runCatching { api.games(c) }.getOrElse { if (it is RaRateLimited) throw it else emptyList() } }
            RaMatch.myGames(hashed, lists, api.progress(login.user))
        }
        _ui.update { it.copy(myGames = mine, scan = null) }
    }

    /** Each game's achievements, fetched once per visit of My achievements. */
    private val games = mutableMapOf<Int, List<RaAchievement>>()

    /** Opens My achievements: the progress is read again (one request per 500 games), no file is hashed. */
    fun openList() {
        games.clear()
        _ui.update { it.copy(page = AchPage.LIST, showNotStarted = false, updating = true, progressError = null) }
        val login = _ui.value.login ?: return
        val key = store.webKey ?: return
        viewModelScope.launch {
            var fresh: List<RaProgress>? = null
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Achievements") {
                fresh = withContext(Dispatchers.IO) { RaWebApi(key, userAgent, cacheDir).progress(login.user) }
            }
            _ui.update { u ->
                val progress = fresh
                u.copy(updating = false, progressError = failure, myGames = if (progress != null) u.myGames?.let { RaMatch.withProgress(it, progress) } else u.myGames)
            }
        }
    }

    fun closeList() = _ui.update { it.copy(page = AchPage.MAIN) }

    fun toggleNotStarted() = _ui.update { it.copy(showNotStarted = !it.showNotStarted) }

    /** Shows [g] beside the list (wide screens), or on its own page with [page]. */
    fun openGame(g: MyGame, page: Boolean = false) {
        if (page) _ui.update { it.copy(page = AchPage.GAME) }
        if (_ui.value.open?.game?.ID == g.game.ID && (_ui.value.achievements != null || _ui.value.gameError == null)) return
        _ui.update { it.copy(open = g, achievements = games[g.game.ID], gameError = null) }
        if (games.containsKey(g.game.ID)) return
        load(g)
    }

    /** From a game's own page back to the list. */
    fun closeGame() = _ui.update { it.copy(page = AchPage.LIST) }

    fun retryGame() { _ui.value.open?.let { _ui.update { u -> u.copy(gameError = null) }; load(it) } }

    private fun load(g: MyGame) {
        val login = _ui.value.login ?: return
        val key = store.webKey ?: return
        viewModelScope.launch {
            var list: List<RaAchievement>? = null
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Achievements") {
                list = withContext(Dispatchers.IO) { RaWebApi(key, userAgent, cacheDir).achievements(login.user, g.game.ID) }
            }
            list?.let { games[g.game.ID] = it }
            _ui.update { if (it.open?.game?.ID == g.game.ID) it.copy(achievements = list, gameError = failure) else it }
        }
    }

    /** Writes [login] (or signs out) everywhere; each app's result shows on its row. */
    private suspend fun applyAll(login: RaLogin?) {
        // Cancel: the sign-in is kept and Apply again writes it later; a sign-out stops before clearing anything.
        if (!com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<com.brumeh.pocketbolts.PocketBoltsApp>().shell)) throw CloseGameCancelled()
        val hardcore = store.hardcore
        val results = installed().map { e ->
            var inside = false
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Achievements") {
                if (e == null) bolts.retroArch.applyAccount(RaConfig.retroArch(login, hardcore))
                else inside = !setup.setAchievements(e, login, hardcore)
            }
            when {
                failure != null -> AchTarget(e, AchState.FAILED, failure)
                inside -> AchTarget(e, AchState.SIGN_IN_INSIDE)
                else -> AchTarget(e, AchState.ON)
            }
        }
        prefs.edit().clear().putStringSet(KEY_ON, results.filter { it.state == AchState.ON }.map { key(it.emulator) }.toSet()).apply()
        // What the files say now, keeping each failure's reason.
        val read = targets()
        _ui.update { it.copy(targets = read.map { t -> results.firstOrNull { r -> r.emulator == t.emulator && r.state == AchState.FAILED } ?: t }) }
    }

    /** Each app's state from its own files; what this app last applied only marks a file that changed since as [AchState.STALE]. */
    private suspend fun targets(): List<AchTarget> {
        val on = prefs.getStringSet(KEY_ON, emptySet()).orEmpty()
        return installed().map { e ->
            if (e != null && e !in TOKEN_APPS) return@map AchTarget(e, AchState.SIGN_IN_INSIDE)
            val applied = key(e) in on
            val file = try {
                if (e == null) RaConfig.fileState(bolts.retroArch.readAccount(), "cheevos_enable", "cheevos_token") else setup.achievementsState(e)
            } catch (_: com.brumeh.pocketbolts.shell.NoBackendException) {
                null // No shell to read with: only what was applied is known.
            }
            AchTarget(e, when (file) {
                RaFile.SIGNED_IN -> AchState.ON
                RaFile.OFF -> if (applied) AchState.STALE else AchState.NOT_YET
                RaFile.MISSING -> AchState.MISSING
                null -> if (applied) AchState.ON else AchState.NOT_YET
            })
        }
    }

    /** RetroArch (null) and the installed standalones that have achievements. */
    private fun installed(): List<Standalone?> {
        val pm = getApplication<Application>().packageManager
        fun has(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        val retroArch: List<Standalone?> = if (has(com.brumeh.pocketbolts.retroarch.RetroArch.PKG)) listOf(null) else emptyList()
        return retroArch + (TOKEN_APPS + INSIDE_APPS).filter { has(it.pkg) }
    }

    private fun key(e: Standalone?) = e?.name ?: "RETROARCH"

    private fun work(label: Int, inGames: Boolean = false, block: suspend () -> Unit) {
        if (_ui.value.busy != null) return
        _ui.update { it.copy(busy = getApplication<Application>().getString(label), error = null, inGames = inGames) }
        viewModelScope.launch {
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Achievements") { try { block() } catch (_: CloseGameCancelled) {} }
            _ui.update { it.copy(busy = null, scan = null, error = failure) }
        }
    }

    private companion object {
        const val KEY_ON = "on"
        const val PROXY = "com.raofflineproxy"
        const val PROXY_REPO = "misantronic/RAOfflineProxy"
        /** They read the token from a file we can write. */
        val TOKEN_APPS = listOf(Standalone.PPSSPP, Standalone.DOLPHIN, Standalone.ARMSX2)
        /** They keep it encrypted (or in private prefs): the user signs in inside them. */
        val INSIDE_APPS = listOf(Standalone.DUCKSTATION, Standalone.ARMSX1, Standalone.SEEDLESSDS, Standalone.WATERMELONDS)
    }
}

/** The close-the-game question was cancelled: the job ends with nothing written, and no error. */
private class CloseGameCancelled : Exception()
