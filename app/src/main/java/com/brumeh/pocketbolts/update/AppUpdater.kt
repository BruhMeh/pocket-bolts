package com.brumeh.pocketbolts.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.content.edit
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.MainActivity
import com.brumeh.pocketbolts.shell.Apk
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float?) : UpdateState
    /** [reopens]: Android lets the app start itself again after the update (overlay permission). */
    data class Installing(val release: Release, val reopens: Boolean) : UpdateState
    /**
     * [offline]: GitHub could not be reached. [rejected]: the file was not a newer Pocket Bolts with
     * this install's signature. Either way the UI says it plainly.
     */
    data class Failed(
        val release: Release,
        val reason: String,
        val offline: Boolean = false,
        val rejected: Boolean = false,
        /** Bytes of free space missing: nothing was downloaded. */
        val missing: Long? = null,
    ) : UpdateState
}

/** What a check found: a newer version, this one is the newest, or it did not ask (too soon, debug, busy). */
enum class CheckResult { NEWER, CURRENT, SKIPPED }

/** A newer Pocket Bolts on GitHub: its version, release page and APK. */
@Serializable
data class Release(val version: String, val page: String, val apk: String)

/**
 * Finds a newer release of Pocket Bolts on GitHub and installs it in place. The APK must be this
 * package, signed with the certificate this install is signed with, and a higher version code, so
 * a tampered or older file is never installed (Android would also refuse another signer).
 */
class AppUpdater(private val context: Context, private val shell: ShellManager) {
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(cached()?.let { UpdateState.Available(it) } ?: UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    // Our external files folder: uid shell can read it for pm.
    private val apkFile get() = File(context.getExternalFilesDir(null) ?: context.cacheDir, "update/pocketbolts.apk")

    /**
     * Asks GitHub at most every few hours, quietly: a failure waits for the next time. [force]
     * (About's "Check for updates") asks now and throws when it could not ask, so the user is told.
     * Debug builds ask only when forced: no network call of their own.
     */
    suspend fun check(force: Boolean = false): CheckResult {
        if (BuildConfig.DEBUG && !force) return CheckResult.SKIPPED
        if (_state.value !is UpdateState.None && _state.value !is UpdateState.Available) return CheckResult.SKIPPED
        val now = System.currentTimeMillis()
        // Automatic checks: every CHECK_EVERY_MS (6 hours) after an answer; after a failure not at every opening (Checks.retryAt).
        if (!force && !com.brumeh.pocketbolts.Checks.mayAsk(now, prefs.getLong(KEY_CHECKED_AT, 0), CHECK_EVERY_MS, prefs.getLong(KEY_RETRY_AT, 0))) return CheckResult.SKIPPED
        val release = try {
            withContext(Dispatchers.IO) { parseLatest(latest()) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            prefs.edit { putLong(KEY_RETRY_AT, com.brumeh.pocketbolts.Checks.retryAt(now, e)) }
            if (force) throw e else return CheckResult.SKIPPED
        }
        val newer = release?.takeIf { outcome(it, BuildConfig.VERSION_NAME) == CheckResult.NEWER }
        prefs.edit {
            putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            remove(KEY_RETRY_AT)
            if (newer != null) putString(KEY_RELEASE, json.encodeToString(Release.serializer(), newer)) else remove(KEY_RELEASE)
        }
        _state.value = cached()?.let { UpdateState.Available(it) } ?: UpdateState.None
        return outcome(release, BuildConfig.VERSION_NAME)
    }

    /**
     * GitHub's latest release as JSON. A debug build reads [TEST_RELEASE] in its own files folder
     * instead when it is there (the same JSON, pushed with adb), so a test can show the update card.
     */
    private fun latest(): String =
        (if (BuildConfig.DEBUG) File(context.getExternalFilesDir(null), TEST_RELEASE).takeIf { it.isFile }?.readText() else null)
            ?: com.brumeh.pocketbolts.shell.Github.api(REPO, com.brumeh.pocketbolts.shell.Github.LATEST)

    suspend fun install() {
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            else -> return
        }
        try {
            _state.value = UpdateState.Downloading(release, null)
            withContext(Dispatchers.IO) {
                apkFile.delete()
                Apk.download(release.apk, apkFile, com.brumeh.pocketbolts.retroarch.RetroArch.APK_TIMES) { _state.value = UpdateState.Downloading(release, it) }
            }
            if (!verify(apkFile)) {
                apkFile.delete()
                _state.value = UpdateState.Failed(release, "", rejected = true)
                return
            }
            // Before the commit: the package-replaced broadcast may start the app only with this permission.
            _state.value = UpdateState.Installing(release, shell.allowOverlay(context))
            // Android kills this process to replace the app; the package-replaced broadcast reopens it.
            prefs.edit(commit = true) { putBoolean(KEY_REOPEN, true) }
            if (shell.status.value.hasShell) installWithShell()
            else withContext(Dispatchers.IO) { Apk.installWithSession(context, apkFile, TARGET, quiet = true) }
        } catch (e: com.brumeh.pocketbolts.NotEnoughSpace) {
            _state.value = UpdateState.Failed(release, "", missing = e.missing)
        } catch (e: java.io.IOException) {
            _state.value = UpdateState.Failed(release, e.message ?: e.toString(), offline = true)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release, e.message ?: e.toString())
        }
    }

    /**
     * With Shizuku or root, pm installs it: no "Install unknown apps" for this app and no prompt.
     * Granting that app op instead made Android 11 kill this app before the install started. On
     * success Android replaces (and so ends) this process; the package-replaced broadcast reopens it.
     */
    private suspend fun installWithShell() {
        val r = shell.exec(Privilege.SHELL, pmInstall(apkFile.path), INSTALL_TIMEOUT_MS, timeoutOk = true)
        if (r.output.contains("Success")) return
        prefs.edit { remove(KEY_REOPEN) }
        throw com.brumeh.pocketbolts.InstallFailed(if (r.timedOut) "the install was not confirmed in time" else r.output.ifBlank { "pm install failed" }.takeLast(300))
    }

    /**
     * The installer's answer. Success comes in about when Android replaces the app, before the
     * package-replaced broadcast: the reopen mark stays for [onReplaced]. Cancelled or failed, it goes.
     */
    internal fun onSessionResult(status: Int, message: String?) {
        if (!keepsReopen(status)) prefs.edit { remove(KEY_REOPEN) }
        val release = cached() ?: return
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.None
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Available(release)
            else -> UpdateState.Failed(release, message ?: "install failed ($status)")
        }
    }

    private var leftoverGone = false

    /**
     * Removes pm's copy of the update in /data/local/tmp: with Shizuku the shell that installed it can
     * end with the replaced app before its rm runs. That one file, once per run with system access,
     * never while an update installs. Called after the shell status is read (Setup's refresh).
     */
    suspend fun removeLeftover() {
        if (leftoverGone || !shell.status.value.hasShell || _state.value is UpdateState.Installing) return
        leftoverGone = true
        runCatching { shell.exec(Privilege.SHELL, REMOVE_LEFTOVER) }
    }

    /** After the update replaced the app: open it again if the user started the update here. */
    fun onReplaced() {
        apkFile.delete()
        // Where versions before this one kept it.
        File(context.cacheDir, "update").deleteRecursively()
        prefs.edit { remove(KEY_RELEASE) }
        if (!prefs.getBoolean(KEY_REOPEN, false)) return
        prefs.edit { remove(KEY_REOPEN) }
        // Allowed from the background when the overlay permission is granted; else the user opens it.
        runCatching { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun cached(): Release? = prefs.getString(KEY_RELEASE, null)
        ?.let { runCatching { json.decodeFromString(Release.serializer(), it) }.getOrNull() }
        ?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }

    private fun verify(apk: File): Boolean {
        val info = Apk.archiveInfo(context, apk) ?: return false
        @Suppress("DEPRECATION")
        val own = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        return acceptable(info.packageName, info.longVersionCode, Apk.signers(info), context.packageName, own.longVersionCode, Apk.signers(own))
    }

    companion object {
        const val TARGET = "pocketbolts"
        /** The GitHub repository releases come from ("owner/name"). */
        const val REPO = "BruhMeh/pocket-bolts"
        private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_RETRY_AT = "retry_at"
        private const val KEY_RELEASE = "release"
        private const val KEY_REOPEN = "reopen"
        private const val INSTALL_TIMEOUT_MS = 600_000L
        private const val TMP_APK = "/data/local/tmp/pocketbolts-update.apk"
        internal const val REMOVE_LEFTOVER = "rm -f $TMP_APK"

        /** pm reads the APK as system_server, which cannot open our folder: it goes through /data/local/tmp. */
        internal fun pmInstall(apk: String) =
            "cp ${com.brumeh.pocketbolts.shell.sq(apk)} $TMP_APK && pm install -r $TMP_APK; r=$?; rm -f $TMP_APK; (exit ${'$'}r)"

        /** Whether an install result leaves the reopen mark for the package-replaced broadcast: only success. */
        fun keepsReopen(status: Int) = status == PackageInstaller.STATUS_SUCCESS

        /** Debug builds only: a releases/latest JSON in Android/data/<package>/files/ used instead of GitHub. */
        const val TEST_RELEASE = "update-test.json"

        /**
         * A downloaded APK may replace this install only if it is the same package, a higher version
         * code, and signed by exactly this install's certificates (an install with none accepts nothing).
         */
        /** What the latest [release] (null: none with an APK) means for an install of [current]. */
        fun outcome(release: Release?, current: String): CheckResult =
            if (release != null && isNewer(release.version, current)) CheckResult.NEWER else CheckResult.CURRENT

        fun acceptable(pkg: String, versionCode: Long, signers: Set<String>, ownPkg: String, ownVersionCode: Long, ownSigners: Set<String>): Boolean =
            pkg == ownPkg && versionCode > ownVersionCode && ownSigners.isNotEmpty() && signers == ownSigners

        @Serializable
        private data class GhRelease(
            val tag_name: String,
            val html_url: String,
            val draft: Boolean = false,
            val prerelease: Boolean = false,
            val assets: List<GhAsset> = emptyList(),
        )

        @Serializable
        private data class GhAsset(val name: String, val browser_download_url: String)

        private val ghJson = Json { ignoreUnknownKeys = true }

        /** The latest release and its APK (`PocketBolts-X.Y.Z-release.apk`); null without one. */
        fun parseLatest(body: String): Release? {
            val r = ghJson.decodeFromString(GhRelease.serializer(), body)
            if (r.draft || r.prerelease) return null
            val apk = r.assets.firstOrNull {
                it.name.endsWith(".apk") && !it.name.contains("debug") && it.browser_download_url.startsWith("https://github.com/")
            } ?: return null
            return Release(r.tag_name.removePrefix("v"), r.html_url, apk.browser_download_url)
        }

        /** `0.10.0` > `0.9.10` > `0.9.9`; a suffix (`-debug`) is ignored, anything unreadable is not newer. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String): List<Int>? =
                v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }
            val a = parts(candidate) ?: return false
            val b = parts(current) ?: return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
