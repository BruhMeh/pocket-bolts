package com.brumeh.retrosetup.emulators

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.brumeh.retrosetup.retroarch.RetroArch
import com.brumeh.retrosetup.retroarch.Tier
import com.brumeh.retrosetup.shell.Apk
import com.brumeh.retrosetup.shell.Github
import com.brumeh.retrosetup.shell.Privilege
import com.brumeh.retrosetup.shell.ShellManager
import com.brumeh.retrosetup.shell.sq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installs, opens and configures standalone emulators. */
class EmulatorSetup(private val context: Context, private val shell: ShellManager, private val retroArch: RetroArch) {

    /** versionName, or null when not installed. */
    fun version(e: Standalone): String? =
        runCatching { context.packageManager.getPackageInfo(e.pkg, 0).versionName }.getOrNull()

    /** Newest GitHub release, through the shell like RetroArch (no installer prompt with root). */
    suspend fun install(e: Standalone, onProgress: (Float?) -> Unit) {
        val src = e.source as? Source.GitHub ?: error("${e.label} installs from its store page")
        withContext(Dispatchers.IO) {
            val release = Github.latest(src.repo)
            val asset = release.assets.firstOrNull { src.asset.matches(it.name) } ?: error("no APK in ${src.repo} ${release.tag_name}")
            val apk = retroArch.stagingFile("${e.name.lowercase()}.apk")
            Apk.download(asset.browser_download_url, apk, onProgress)
            onProgress(null)
            retroArch.installApk(apk) { version(e) != null }
        }
    }

    fun open(e: Standalone) {
        context.packageManager.getLaunchIntentForPackage(e.pkg)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Google Play's page for the emulator, in the store app when there is one. False when nothing can open it. */
    fun openStore(e: Standalone): Boolean {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${e.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(market) }.isSuccess || openUrl(storeUrl(e))
    }

    fun storeUrl(e: Standalone) = "https://play.google.com/store/apps/details?id=${e.pkg}"

    /** False when no app opens web links (handhelds often ship without a browser). */
    fun openUrl(url: String): Boolean =
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    /** Whether the emulator can take recommended settings from us: they live in its private data. */
    fun canConfigure(e: Standalone) = e == Standalone.ARMSX1 && shell.status.value.hasRoot

    /**
     * Writes ARMSX1's recommended video settings. They live in its private data, so this needs real
     * root, and the files exist only after ARMSX1's own first setup.
     */
    suspend fun applyRecommended(e: Standalone, tier: Tier) {
        check(e == Standalone.ARMSX1) { "only ARMSX1 takes settings from a file yet" }
        val dir = "/data/data/${e.pkg}/files"
        shell.exec(Privilege.SHELL, "am force-stop ${e.pkg}")
        for (name in Armsx1.SETTINGS_FILES) {
            val path = "$dir/$name"
            val read = shell.exec(Privilege.ROOT, "cat ${sq(path)}")
            check(read.ok && read.output.isNotBlank()) { "open ${e.label} once and finish its setup first" }
            val tmp = retroArch.stagingFile(name)
            withContext(Dispatchers.IO) { tmp.writeText(Armsx1.apply(read.output, Armsx1.recommended(tier))) }
            // cat into the file keeps its owner, mode and SELinux label.
            val w = shell.exec(Privilege.ROOT, "cat ${sq(tmp.path)} > ${sq(path)}")
            tmp.delete()
            check(w.ok) { w.output.takeLast(200) }
        }
    }
}
