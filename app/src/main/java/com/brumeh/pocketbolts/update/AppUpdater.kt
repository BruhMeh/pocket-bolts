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
    data class Installing(val release: Release) : UpdateState
    /**
     * [offline]: GitHub could not be reached. [rejected]: the file was not a newer Pocket Bolts with
     * this install's signature. Either way the UI says it plainly.
     */
    data class Failed(
        val release: Release,
        val reason: String,
        val offline: Boolean = false,
        val rejected: Boolean = false,
    ) : UpdateState
}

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

    /** When GitHub last answered (epoch ms, 0 = never): About says "up to date" after one. */
    private val _checkedAt = MutableStateFlow(prefs.getLong(KEY_CHECKED_AT, 0))
    val checkedAt: StateFlow<Long> = _checkedAt.asStateFlow()

    private val apkFile get() = File(context.cacheDir, "update/pocketbolts.apk")

    /**
     * Asks GitHub at most every few hours; [force] (About's "Check for updates") asks now. Debug
     * builds ask only when forced: no network call of their own.
     */
    suspend fun check(force: Boolean = false) {
        if (BuildConfig.DEBUG && !force) return
        if (_state.value !is UpdateState.None && _state.value !is UpdateState.Available) return
        val last = prefs.getLong(KEY_CHECKED_AT, 0)
        if (!force && System.currentTimeMillis() - last < CHECK_EVERY_MS) return
        val release = runCatching { withContext(Dispatchers.IO) { parseLatest(Apk.get(LATEST_API)) } }
            .getOrElse { return } // offline: try again next time
        val now = System.currentTimeMillis()
        prefs.edit {
            putLong(KEY_CHECKED_AT, now)
            val newer = release?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
            if (newer != null) putString(KEY_RELEASE, json.encodeToString(Release.serializer(), newer)) else remove(KEY_RELEASE)
        }
        _checkedAt.value = now
        _state.value = cached()?.let { UpdateState.Available(it) } ?: UpdateState.None
    }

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
                Apk.download(release.apk, apkFile) { _state.value = UpdateState.Downloading(release, it) }
            }
            if (!verify(apkFile)) {
                apkFile.delete()
                _state.value = UpdateState.Failed(release, "", rejected = true)
                return
            }
            _state.value = UpdateState.Installing(release)
            // Android kills this process to replace the app; the package-replaced broadcast reopens it.
            prefs.edit(commit = true) { putBoolean(KEY_REOPEN, true) }
            allowInstalls()
            withContext(Dispatchers.IO) { Apk.installWithSession(context, apkFile, TARGET, quiet = true) }
        } catch (e: java.io.IOException) {
            _state.value = UpdateState.Failed(release, e.message ?: e.toString(), offline = true)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release, e.message ?: e.toString())
        }
    }

    /**
     * Without "Install unknown apps" for this app, Android stops at a Settings screen and drops the
     * install. With Shizuku or root it is one app op.
     */
    private suspend fun allowInstalls() {
        if (context.packageManager.canRequestPackageInstalls() || !shell.status.value.hasShell) return
        runCatching { shell.exec(Privilege.SHELL, "appops set ${context.packageName} REQUEST_INSTALL_PACKAGES allow") }
    }

    /** The installer's answer when it did not replace the app (cancelled or failed). */
    internal fun onSessionResult(status: Int, message: String?) {
        prefs.edit { remove(KEY_REOPEN) }
        val release = cached() ?: return
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.None
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Available(release)
            else -> UpdateState.Failed(release, message ?: "install failed ($status)")
        }
    }

    /** After the update replaced the app: open it again if the user started the update here. */
    fun onReplaced() {
        apkFile.delete()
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
        private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
        private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_RELEASE = "release"
        private const val KEY_REOPEN = "reopen"

        /**
         * A downloaded APK may replace this install only if it is the same package, a higher version
         * code, and signed by exactly this install's certificates (an install with none accepts nothing).
         */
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
