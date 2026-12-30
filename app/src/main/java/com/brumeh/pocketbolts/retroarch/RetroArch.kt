package com.brumeh.pocketbolts.retroarch

import android.content.Context
import com.brumeh.pocketbolts.controls.PadMapping
import com.brumeh.pocketbolts.controls.sameDevice
import com.brumeh.pocketbolts.shell.Apk
import com.brumeh.pocketbolts.shell.NoBackendException
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import com.brumeh.pocketbolts.shell.ownedLike
import com.brumeh.pocketbolts.shell.sq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class RetroArchState(
    /** versionName of com.retroarch.aarch64, null when not installed. */
    val version: String? = null,
    /** The Play Store build is installed: it cannot take sideloaded cores. */
    val playStoreBuild: Boolean = false,
    /** RetroArch ran once: its cores folder and retroarch.cfg exist. */
    val firstRunDone: Boolean = false,
    /** We changed retroarch.cfg and kept the original next to it. */
    val hasBackup: Boolean = false,
    /** Whether this build can install cores without root (stable declares CoreSideloadActivity). */
    val canSideload: Boolean = false,
)

/**
 * RetroArch (buildbot build, `com.retroarch.aarch64`) as seen through uid shell or root:
 * install, first run, cores and retroarch.cfg. All steps were measured on the Konkr Pocket Advance
 * with Shizuku only.
 */
class RetroArch(private val context: Context, private val shell: ShellManager) {

    /** Our own external files dir: we write it without permissions and uid shell can read it. */
    private val staging get() = File(context.getExternalFilesDir(null), "staging").apply { mkdirs() }

    fun state(): RetroArchState {
        val pm = context.packageManager
        val info = runCatching { pm.getPackageInfo(PKG, 0) }.getOrNull()
        val play = runCatching { pm.getPackageInfo(PLAY_PKG, 0) }.isSuccess
        val canSideload = info != null && runCatching {
            pm.getActivityInfo(android.content.ComponentName(PKG, SIDELOAD_ACTIVITY), 0).exported
        }.getOrDefault(false)
        return RetroArchState(version = info?.versionName, playStoreBuild = play, canSideload = canSideload)
    }

    /** RetroArch's files folder through a folder grant, when there is no shell. */
    val folder = RaFolder(context)

    /** What Bolts last wrote into RetroArch's files ([WrittenRecord]). */
    val written = WrittenRecords(File(context.filesDir, "written.json"))

    /** RetroArch's first install time: another install makes [written] stop counting. */
    private fun installTime() = runCatching { context.packageManager.getPackageInfo(PKG, 0).firstInstallTime }.getOrDefault(0L)

    /** Records [values] written into [target] (a path under the config folder, or [WrittenRecord.CFG]). */
    fun remember(target: String, values: Map<String, String>, whole: Boolean = false) = written.remember(target, values, installTime(), whole)

    /** The person's kept marks for this install of RetroArch: marks from another install no longer count. */
    fun kept(): Map<String, Set<String>> = written.load().takeIf { it.installTime == installTime() }?.kept.orEmpty()

    /** What [written] holds for this install, empty when nothing: an import's undo puts it back with the files ([restoreSnapshot]). */
    fun recordNow(): WrittenRecord = (written.load().takeIf { it.installTime == installTime() } ?: WrittenRecord(installTime())).withoutSignIns()

    /** [keys] of [target] are the person's from now on, for this install. */
    fun keep(target: String, keys: Set<String>) = written.keep(target, keys, installTime())

    /**
     * Writes only [values] into the file at [path] under the config folder (the rest of it stays as it is) and records
     * them; then their marks go. Use Bolts' values: Bolts' values back for kept keys, nothing else touched.
     */
    suspend fun writeKeys(path: String, values: Map<String, String>) {
        grantOwnStorage()
        val f = File(configDir(), path)
        withContext(Dispatchers.IO) {
            val now = f.takeIf { it.isFile }?.readText()
            writeSafely(f, RetroArchCfg.merge(now.orEmpty(), values).toByteArray(), theirs = path.endsWith(".cfg") && now != null && !Marks.ours(now))
            remember(path, values)
            written.unkeep(path, values.keys)
        }
    }

    /**
     * The record while it still describes this RetroArch, read against retroarch.cfg now. A config that cannot be read
     * says nothing about it: the record stays, for this install.
     */
    suspend fun record(): WrittenRecord {
        val cfg = try { RetroArchCfg.parse(readConfig()) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
        return withContext(Dispatchers.IO) { written.current(installTime(), cfg) }
    }

    private fun cfgRoute() = route(shell.status.value.hasShell, folder.refresh())

    /** Fills in what only a shell (or the folder grant) can see: files in RetroArch's Android/data folder. */
    suspend fun probe(): RetroArchState {
        val s = state()
        if (s.version == null) return s
        return when (cfgRoute()) {
            CfgRoute.SHELL -> {
                val r = shell.exec(Privilege.SHELL, "[ -f ${sq(CFG)} ] && echo cfg; { [ -f ${sq(BACKUP)} ] || [ -f ${sq(OLD_BACKUP)} ]; } && echo bak")
                s.copy(firstRunDone = "cfg" in r.output, hasBackup = "bak" in r.output)
            }
            CfgRoute.GRANT -> s.copy(firstRunDone = folder.exists(CFG_NAME), hasBackup = folder.exists(BACKUP_NAME) || folder.exists(OLD_BACKUP_NAME))
            CfgRoute.NONE -> s
        }
    }

    /** The newest stable version on the buildbot. Blocking: call off the main thread. */
    fun latestVersion(): String? = latestStable(Apk.get(STABLE_INDEX))

    /**
     * Downloads the newest stable APK from the buildbot and installs it; [nightly] takes the
     * nightly build instead, which no longer accepts cores without root (no CoreSideloadActivity).
     */
    suspend fun installStable(nightly: Boolean = false, onProgress: (Float?) -> Unit) = withContext(Dispatchers.IO) {
        val version = if (nightly) null else latestStable(Apk.get(STABLE_INDEX)) ?: throw com.brumeh.pocketbolts.DownloadFailed()
        val url = version?.let { "https://buildbot.libretro.com/stable/$it/android/RetroArch_aarch64.apk" } ?: NIGHTLY_APK
        installApk(url, "RetroArch_aarch64.apk", onProgress) { version != null && state().version?.startsWith(version) == true }
    }

    /** A file in our own external files dir: we write it without permissions and uid shell can read it. */
    fun stagingFile(name: String) = File(staging, name)

    /**
     * Downloads the APK at [url] (as [name] in the staging folder) and installs it through the shell.
     * pm reads the file as system_server, so it goes through /data/local/tmp. Play Protect may show
     * "Unsafe app blocked" for older targetSdks and pm then waits for the user, possibly past our
     * timeout: [installed] checks the package instead.
     */
    suspend fun installApk(url: String, name: String, onProgress: (Float?) -> Unit = {}, sha256: String? = null, installed: () -> Boolean) = withContext(Dispatchers.IO) {
        val apk = File(staging, name)
        val fetch = {
            Apk.download(url, apk, APK_TIMES, onProgress)
            // A file that is not the one the release published is never installed.
            if (sha256 != null && !Apk.sha256(apk).equals(sha256, ignoreCase = true)) throw com.brumeh.pocketbolts.InstallFailed("the download does not match the release's SHA-256")
        }
        val r = fetchAndInstall(apk, { shell.shellFor(Privilege.SHELL) != null }, fetch) {
            onProgress(null)
            shell.exec(
                Privilege.SHELL,
                "cp ${sq(apk.path)} $TMP/install.apk && pm install -r $TMP/install.apk; rm -f $TMP/install.apk",
                INSTALL_TIMEOUT_MS,
                timeoutOk = true,
            )
        }
        if (!r.output.contains("Success") && !installed()) {
            throw com.brumeh.pocketbolts.InstallFailed(if (r.timedOut) "the install was not confirmed in time" else r.output.ifBlank { "pm install failed" }.takeLast(300))
        }
    }

    /** Deletes APKs an install left behind: older versions kept a failed one, and a killed app still does. */
    fun clearStagedApks() = staging.listFiles().orEmpty().filter { it.extension == "apk" }.forEach { it.delete() }

    /**
     * Grants storage (so RetroArch never asks) and opens it once: that run creates the cores folder
     * and retroarch.cfg. Core sideloads fail before it.
     */
    suspend fun firstRun() {
        shell.exec(
            Privilege.SHELL,
            "pm grant $PKG android.permission.READ_EXTERNAL_STORAGE; " +
                "pm grant $PKG android.permission.WRITE_EXTERNAL_STORAGE; " +
                "appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow; " +
                "monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1",
        )
        repeat(30) {
            delay(1_000)
            if (shell.exec(Privilege.SHELL, "[ -f ${sq(CFG)} ]").ok) {
                // Let it finish writing before we stop it.
                delay(2_000)
                stop()
                return
            }
        }
        throw com.brumeh.pocketbolts.FirstRunTimeout()
    }

    /** Downloads [core] from the buildbot and puts it into RetroArch's private cores folder. */
    suspend fun installCore(core: Core) {
        val so = withContext(Dispatchers.IO) { downloadCore(core.lib) }
        try {
            // A root that still cannot enter another app's data dir (a stricter SELinux policy)
            // falls back to the sideload.
            val copied = shell.status.value.hasRoot && runCatching { copyAsRoot(so) }.isSuccess
            if (!copied) sideload(so)
        } finally {
            so.delete()
        }
    }

    /**
     * Merges [values] into retroarch.cfg; the first change keeps the original as [BACKUP]. Keys the person kept are left
     * as RetroArch has them, unless [taken] back: the person picked them on Bolts' own page, and their marks go. With
     * [overKept] they are written too and stay marked: a settings file the person loads is their own choice.
     */
    suspend fun applyConfig(values: Map<String, String>, taken: Set<String> = emptySet(), overKept: Boolean = false) {
        val kept = if (overKept) emptySet() else withContext(Dispatchers.IO) { kept()[WrittenRecord.CFG].orEmpty() } - taken
        applyConfigAll(values - kept)
        // Only once written: a press that failed leaves the marks.
        if (taken.isNotEmpty()) withContext(Dispatchers.IO) { written.unkeep(WrittenRecord.CFG, taken) }
    }

    private suspend fun applyConfigAll(values: Map<String, String>) {
        stop()
        val current = readConfig()
        val merged = RetroArchCfg.merge(current, values)
        if (cfgRoute() == CfgRoute.GRANT) {
            if (!folder.exists(BACKUP_NAME) && !folder.exists(OLD_BACKUP_NAME)) folder.write(BACKUP_NAME, current)
            if (!folder.write(CFG_NAME, merged)) throw NoBackendException(Privilege.SHELL)
            withContext(Dispatchers.IO) { remember(WrittenRecord.CFG, values) }
            return
        }
        val tmp = File(staging, "retroarch.cfg")
        withContext(Dispatchers.IO) { tmp.writeText(merged) }
        // Deleted even when the copy fails: retroarch.cfg may hold the sign-in token.
        val r = try { shell.exec(Privilege.SHELL, "[ -f ${sq(BACKUP)} ] || [ -f ${sq(OLD_BACKUP)} ] || cp ${sq(CFG)} ${sq(BACKUP)}; cp ${sq(tmp.path)} ${sq(CFG)}") } finally { tmp.delete() }
        check(r.ok) { r.output.takeLast(200) }
        withContext(Dispatchers.IO) { remember(WrittenRecord.CFG, values) }
    }

    /**
     * RetroArch's sign-in keys. Builds after 1.22 move them to retroarch-keychain.cfg, read after
     * retroarch.cfg (so an old value there would win): when that file exists it gets them too, in
     * plain text, which those builds read as written.
     */
    suspend fun applyAccount(values: Map<String, String>) {
        applyConfig(values)
        if (cfgRoute() == CfgRoute.GRANT) {
            val keychain = folder.read(KEYCHAIN_NAME) ?: return
            if (!folder.write(KEYCHAIN_NAME, RetroArchCfg.merge(keychain, values.filterKeys { it in SENSITIVE }))) throw NoBackendException(Privilege.SHELL)
            return
        }
        val read = shell.exec(Privilege.SHELL, "cat ${sq(KEYCHAIN)}")
        if (!read.ok) return
        val tmp = File(staging, "retroarch-keychain.cfg")
        withContext(Dispatchers.IO) { tmp.writeText(RetroArchCfg.merge(read.output, values.filterKeys { it in SENSITIVE })) }
        val r = try { shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(KEYCHAIN)}") } finally { tmp.delete() }
        check(r.ok) { r.output.takeLast(200) }
    }

    /** The sign-in keys as RetroArch reads them (the keychain after retroarch.cfg); null without retroarch.cfg. */
    suspend fun readAccount(): Map<String, String>? {
        if (cfgRoute() == CfgRoute.GRANT) {
            val cfg = folder.read(CFG_NAME) ?: return null
            return RetroArchCfg.parse(cfg) + folder.read(KEYCHAIN_NAME)?.let(RetroArchCfg::parse).orEmpty()
        }
        val cfg = shell.exec(Privilege.SHELL, "cat ${sq(CFG)}").takeIf { it.ok } ?: return null
        val keychain = shell.exec(Privilege.SHELL, "cat ${sq(KEYCHAIN)}").takeIf { it.ok }
        return RetroArchCfg.parse(cfg.output) + keychain?.output?.let(RetroArchCfg::parse).orEmpty()
    }

    /**
     * Lets this app read and write shared storage itself (shader packs, presets, BIOS files): uid
     * shell grants it, as it does for RetroArch. Thousands of shader files through the shell would
     * be far slower.
     */
    suspend fun grantOwnStorage() {
        if (android.os.Environment.isExternalStorageManager()) return
        val r = shell.exec(Privilege.SHELL, "appops set --uid ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
        if (!r.ok || !android.os.Environment.isExternalStorageManager()) throw com.brumeh.pocketbolts.NoFileAccess(r.output.takeLast(200))
    }

    /**
     * RetroArch's per-core config folder (presets, options), from retroarch.cfg. Read through the
     * shell: another app's Android/data stays closed even with all-files access.
     */
    suspend fun configDir(): String = cfgPath("rgui_config_directory") ?: "/storage/emulated/0/RetroArch/config"

    /** An absolute folder from retroarch.cfg, null when unset ("default") or unreadable. */
    suspend fun cfgPath(key: String): String? =
        RetroArchCfg.parse(runCatching { readConfig() }.getOrDefault(""))[key]?.takeIf { it.startsWith("/") }

    /** retroarch.cfg as text, through the shell, else the folder grant; neither is the access gate. */
    suspend fun readConfig(): String {
        when (cfgRoute()) {
            CfgRoute.GRANT -> return folder.read(CFG_NAME) ?: throw com.brumeh.pocketbolts.RetroArchNotOpened("no $CFG_NAME in the granted folder")
            CfgRoute.NONE -> throw NoBackendException(Privilege.SHELL)
            CfgRoute.SHELL -> Unit
        }
        val r = shell.exec(Privilege.SHELL, "cat ${sq(CFG)}")
        if (!r.ok) throw com.brumeh.pocketbolts.RetroArchNotOpened(r.output.takeLast(200))
        return r.output
    }

    /** Creates the game, BIOS, saves and states folders (uid shell can write SD cards, we cannot). */
    suspend fun createFolders(paths: List<String>) {
        val r = shell.exec(Privilege.SHELL, "mkdir -p " + paths.joinToString(" ") { sq(it) })
        check(r.ok) { r.output.takeLast(200) }
    }

    /**
     * Puts the official Android controller profiles plus ours for [mapping] in a folder on shared
     * storage and returns the cfg keys that point RetroArch at it (and the hotkeys).
     */
    suspend fun installAutoconfig(mapping: PadMapping): Map<String, String> =
        installAutoconfig(mapOf(mapping.fileName() to mapping.autoconfig())) + mapping.hotkeys()

    /**
     * Same, for any set of our own profiles (file name to text), in the shared autoconfig folder ([PadProfiles.install]):
     * the official profiles are added where missing, a person's profile is never deleted (one for the same pad as ours goes
     * aside), and our older profile for the same pad gives way. RetroArch's default folder is inside its private data,
     * which uid shell cannot write. Needs all-files access ([grantOwnStorage] throws without it).
     */
    suspend fun installAutoconfig(ours: Map<String, String>): Map<String, String> {
        grantOwnStorage()
        withContext(Dispatchers.IO) {
            val zip = File(staging, "autoconfig.zip")
            Apk.download(AUTOCONFIG_ZIP, zip) {}
            val official = try {
                ZipInputStream(zip.inputStream()).use { z ->
                    generateSequence { z.nextEntry }
                        .filter { it.name.startsWith("android/") && it.name.endsWith(".cfg") && '/' !in it.name.substringAfter('/') }
                        .associate { e -> e.name.substringAfter('/') to z.readBytes().decodeToString() }
                }
            } finally { zip.delete() }
            PadProfiles.install(File(AUTOCONFIG_DIR, "android"), official, ours)
        }
        return mapOf("joypad_autoconfig_dir" to AUTOCONFIG_DIR)
    }

    /** Our controller profiles in the shared autoconfig folder (file name to text). Needs all-files access. */
    fun ownAutoconfig(): Map<String, String> =
        File(AUTOCONFIG_DIR, "android").listFiles().orEmpty()
            .filter { it.name.endsWith(".cfg") && it.useLines { l -> Marks.isMarkLine(l.firstOrNull()) } }
            .associate { it.name to it.readText() }

    /**
     * Writes remap files (path relative to the remap folder → text, or null to remove ours) and
     * returns the cfg keys that make RetroArch load them.
     */
    suspend fun writeRemaps(files: Map<String, String?>): Map<String, String> {
        grantOwnStorage()
        val dir = cfgPath("input_remapping_directory") ?: "${configDir()}/remaps"
        withContext(Dispatchers.IO) {
            files.forEach { (path, text) -> writeOwnFile(File(dir, path), text) }
        }
        return mapOf("auto_remaps_enable" to "true")
    }

    /**
     * Writes per-core override files (path under the config folder to text). A user's own file in
     * the way is set aside first ([setAside]), and so is one of ours the person changed since ([writeOwnFile]'s keepEdits).
     * Each file is recorded once written.
     */
    suspend fun writeOverrides(files: Map<String, String>, replace: Set<String> = emptySet(), take: Boolean = false) {
        grantOwnStorage()
        val dir = configDir()
        val record = record().let { r -> if (take) r.copy(kept = r.kept - files.keys) else r }
        withContext(Dispatchers.IO) {
            KeepWrites.writeFiles(File(dir), files, record, replace) { path, set -> remember(path, set, whole = true) }
            // A page's own press ([take]): its files are written whole, so their marks go once written.
            if (take) files.keys.forEach { written.unkeep(it) }
        }
    }

    /**
     * Removes our override files at [paths] and puts back the user's newest own copy where ours went; one of ours the person
     * edited is copied first ([KeepWrites.removeFiles]).
     */
    suspend fun removeOverrides(paths: Collection<String>) {
        grantOwnStorage()
        val dir = configDir()
        withContext(Dispatchers.IO) {
            KeepWrites.removeFiles(File(dir), paths, written.load().files)
        }
    }

    /**
     * Moves the folder keys of the copies kept of retroarch.cfg (before the first change, before an import) by [roots]
     * (old to new), so putting one back after a library move keeps RetroArch on folders that exist.
     */
    suspend fun moveCopies(roots: Map<String, String>) {
        // .before-pocketbolts is the only copy of the person's first config: never cut in place. A copy that is not
        // there is skipped; one there but unreadable, or not written, is an error, and running the step again finishes it.
        for (name in listOf(BACKUP_NAME, OLD_BACKUP_NAME, SNAPSHOT_NAME)) {
            if (cfgRoute() == CfgRoute.GRANT) {
                val text = folder.readIfThere(name) ?: continue
                val moved = com.brumeh.pocketbolts.folders.LibraryPaths.movedCfg(text, roots) ?: continue
                // No swap through the grant: a failed write puts the old text back.
                if (!folder.write(name, moved)) {
                    folder.write(name, text)
                    throw NoBackendException(Privilege.SHELL)
                }
                continue
            }
            val path = CFG.removeSuffix(CFG_NAME) + name
            if (!shell.exec(Privilege.SHELL, "[ -e ${sq(path)} ]").ok) continue
            val read = shell.exec(Privilege.SHELL, "cat ${sq(path)}")
            check(read.ok) { "$name could not be read" }
            val moved = com.brumeh.pocketbolts.folders.LibraryPaths.movedCfg(read.output, roots) ?: continue
            val tmp = File(staging, name)
            withContext(Dispatchers.IO) { tmp.writeText(moved) }
            // Written beside it and checked, then moved over it in one step. Deleted even when that fails: the config may hold the sign-in token.
            val next = "$path.new"
            val r = try {
                shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(next)} && cmp -s ${sq(tmp.path)} ${sq(next)} && mv -f ${sq(next)} ${sq(path)}; r=\$?; rm -f ${sq(next)}; (exit \$r)")
            } finally { tmp.delete() }
            check(r.ok) { "$name not written: " + r.output.takeLast(200) }
        }
    }

    /** Puts back the retroarch.cfg the user had before our first change; what Bolts wrote no longer counts. */
    suspend fun restoreConfig() {
        stop()
        val r = shell.exec(Privilege.SHELL, "B=${sq(BACKUP)}; [ -f \"\$B\" ] || B=${sq(OLD_BACKUP)}; [ -f \"\$B\" ] && ${putBack("\"\$B\"")} && rm \"\$B\"")
        check(r.ok) { "no backup to restore" }
        written.drop()
    }

    /** Copies retroarch.cfg aside before an import, so the import alone can be undone. */
    suspend fun snapshotConfig() {
        stop()
        val r = shell.exec(Privilege.SHELL, "cp ${sq(CFG)} ${sq(SNAPSHOT)}")
        check(r.ok) { r.output.takeLast(200) }
    }

    /**
     * Puts back the copy [snapshotConfig] made, and from [record] ([recordNow] then; null: an older log) what it holds for
     * retroarch.cfg and for the config files among [filesBack], the paths already put back. The copy goes last, so a stop
     * half way can be tried again.
     */
    suspend fun restoreSnapshot(record: WrittenRecord?, filesBack: Set<String>) {
        stop()
        val r = shell.exec(Privilege.SHELL, "[ -f ${sq(SNAPSHOT)} ] && ${putBack(sq(SNAPSHOT))}")
        check(r.ok) { "no copy of retroarch.cfg from before the import" }
        if (record != null) {
            val dir = configDir()
            withContext(Dispatchers.IO) { written.putBack(record, installTime()) { it == WrittenRecord.CFG || File(dir, it).path in filesBack } }
        }
        shell.exec(Privilege.SHELL, "rm ${sq(SNAPSHOT)}")
    }

    /**
     * RetroArch rewrites retroarch.cfg on exit, so it must not run while we edit it. Without a
     * shell, Android may still end it in the background (it is behind this app then).
     */
    suspend fun stop() {
        if (shell.status.value.hasShell) shell.exec(Privilege.SHELL, "am force-stop $PKG")
        else context.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(PKG)
    }

    /**
     * The buildbot's system-files [zip] (one top folder, [folder]) into [systemDir], whole or not at
     * all: unpacked beside it first and moved in once complete.
     */
    suspend fun installSystemFiles(zip: String, folder: String, systemDir: File, onProgress: (Float?) -> Unit) {
        grantOwnStorage()
        withContext(Dispatchers.IO) {
            val file = File(staging, zip)
            val part = File(systemDir, ".$folder.part")
            try {
                Apk.download(Catalog.systemFilesUrl(zip), file, onProgress = onProgress)
                part.deleteRecursively()
                com.brumeh.pocketbolts.Space.ensure(systemDir, com.brumeh.pocketbolts.Space.unzipped(file) { File(part, it) })
                val base = part.apply { mkdirs() }.canonicalPath + File.separator
                ZipInputStream(file.inputStream().buffered()).use { z ->
                    generateSequence { z.nextEntry }.forEach { e ->
                        val out = File(part, e.name)
                        // Zip slip: never write outside the folder.
                        if (!out.canonicalPath.startsWith(base)) return@forEach
                        if (e.isDirectory) out.mkdirs() else { out.parentFile!!.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                    }
                }
                check(File(part, folder).renameTo(File(systemDir, folder))) { "$folder not in $zip" }
            } finally {
                file.delete()
                part.deleteRecursively()
            }
        }
    }

    private fun downloadCore(lib: String): File {
        val zip = File(staging, "$lib.zip")
        val so = File(staging, "${lib}_libretro_android.so")
        try {
            Apk.download(Catalog.coreUrl(lib), zip) {}
            // Three copies at once on the same storage: unpacked here, the sideload's copy in /data/local/tmp, RetroArch's cores folder.
            com.brumeh.pocketbolts.Space.ensure(staging, 3 * com.brumeh.pocketbolts.Space.unzipped(zip) { if (it == so.name) so else null }, reserve = true)
            ZipInputStream(zip.inputStream()).use { z ->
                generateSequence { z.nextEntry }.firstOrNull { it.name == so.name } ?: error("${so.name} not in the zip")
                so.outputStream().use { z.copyTo(it) }
            }
        } finally {
            zip.delete()
        }
        return so
    }

    /** The files in RetroArch's cores folder (its private data: root only); null when they can't be listed. */
    suspend fun installedCoreFiles(): Set<String>? {
        if (!shell.status.value.hasRoot) return null
        val r = runCatching { shell.exec(Privilege.ROOT, "d=/data/data/$PKG/cores; [ -d \$d ] && ls \$d || [ ! -e \$d ]") }.getOrNull() ?: return null
        return if (r.ok) r.output.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() else null
    }

    /** Whether the app [pkg] is installed, through the shell (every package is visible to it); null without a shell. */
    suspend fun packageInstalled(pkg: String): Boolean? {
        if (!shell.status.value.hasShell) return null
        val r = runCatching { shell.exec(Privilege.SHELL, "pm path ${sq(pkg)}") }.getOrNull() ?: return null
        // Not installed: no output and exit 1. Anything else that failed says nothing either way.
        return when { r.ok -> "package:" in r.output; r.output.isBlank() && !r.timedOut -> false; else -> null }
    }

    private suspend fun copyAsRoot(so: File) {
        // Owner and SELinux label (with the app's MLS categories, which restorecon leaves out) come
        // from RetroArch's own data dir, never hardcoded.
        val r = shell.exec(
            Privilege.ROOT,
            "d=/data/data/$PKG; [ -d \$d ] && mkdir -p \$d/cores && cp ${sq(so.path)} \$d/cores/ && " +
                "chown -R $(stat -c %u:%g \$d) \$d/cores && chmod 755 \$d/cores/${so.name} && chcon -R $(stat -c %C \$d) \$d/cores",
        )
        check(r.ok) { r.output.takeLast(200) }
    }

    /**
     * Stable RetroArch copies a core into its own folder when asked through its exported
     * CoreSideloadActivity, then opens with that core loaded: we wait for that and close it.
     */
    private suspend fun sideload(so: File) {
        val tmp = "$TMP/${so.name}"
        stop()
        val r = shell.exec(
            Privilege.SHELL,
            "cp ${sq(so.path)} $tmp && chmod 644 $tmp && " +
                "am start -W -n $PKG/$SIDELOAD_ACTIVITY -e LIBRETRO $tmp",
        )
        try {
            check(r.ok) { r.output.takeLast(200) }
            repeat(40) {
                delay(500)
                if (shell.exec(Privilege.SHELL, "dumpsys window | grep mCurrentFocus").output.contains(FUTURE_ACTIVITY)) return
            }
            error("RetroArch did not load ${so.name}")
        } finally {
            stop()
            shell.exec(Privilege.SHELL, "rm -f $tmp")
        }
    }

    companion object {
        /** An APK needs its size three times: the download, pm's copy in /data/local/tmp, the installed app. */
        const val APK_TIMES = 3
        const val PKG = "com.retroarch.aarch64"
        const val PLAY_PKG = "com.retroarch"
        const val SIDELOAD_ACTIVITY = "com.retroarch.browser.debug.CoreSideloadActivity"
        private const val FUTURE_ACTIVITY = "RetroActivityFuture"
        private val SENSITIVE = setOf("cheevos_username", "cheevos_password", "cheevos_token")
        const val CFG = "/storage/emulated/0/Android/data/$PKG/files/retroarch.cfg"
        const val KEYCHAIN = "/storage/emulated/0/Android/data/$PKG/files/retroarch-keychain.cfg"
        private const val CFG_NAME = "retroarch.cfg"
        private const val KEYCHAIN_NAME = "retroarch-keychain.cfg"
        private const val BACKUP_NAME = "retroarch.cfg" + Marks.KEEP
        private const val OLD_BACKUP_NAME = "retroarch.cfg" + Marks.OLD_KEEP

        /** How retroarch.cfg is reached: the shell first, then the folder grant, else not at all. */
        fun route(hasShell: Boolean, granted: Boolean) = when {
            hasShell -> CfgRoute.SHELL
            granted -> CfgRoute.GRANT
            else -> CfgRoute.NONE
        }
        const val BACKUP = CFG + Marks.KEEP
        /** The backup an install under the app's old name made: still restored. */
        const val OLD_BACKUP = CFG + Marks.OLD_KEEP
        private const val SNAPSHOT = "$CFG.before-import"
        private const val SNAPSHOT_NAME = "$CFG_NAME.before-import"

        /**
         * Copies [from] (quoted for sh) onto retroarch.cfg. A file there keeps its owner and mode; a
         * missing one would be created as shell or root, which RetroArch may not read, so it gets the
         * files folder's owner.
         */
        internal fun putBack(from: String) =
            "if [ -f ${sq(CFG)} ]; then cp $from ${sq(CFG)}; else cp $from ${sq(CFG)}${ownedLike(CFG.substringBeforeLast('/'), CFG)}; fi"
        private const val TMP = "/data/local/tmp"
        private const val NIGHTLY_APK = "https://buildbot.libretro.com/nightly/android/RetroArch_aarch64.apk"
        private const val STABLE_INDEX = "https://buildbot.libretro.com/stable/"
        private const val AUTOCONFIG_ZIP = "https://buildbot.libretro.com/assets/frontend/autoconfig.zip"
        const val AUTOCONFIG_DIR = "/storage/emulated/0/RetroArch/autoconfig"
        /** First line of the controller profiles we write (PadMapping.autoconfig). */
        const val OWN_MARK = Marks.MARK
        private const val INSTALL_TIMEOUT_MS = 600_000L

        /** [fetch] then [install] [apk], only with system access ([ready]); the file goes whatever happens. */
        internal suspend fun <T> fetchAndInstall(apk: File, ready: suspend () -> Boolean, fetch: () -> Unit, install: suspend () -> T): T {
            if (!ready()) throw NoBackendException(Privilege.SHELL)
            try {
                fetch()
                return install()
            } finally {
                apk.delete()
            }
        }

        /** Highest `x.y.z` linked from the buildbot's stable index page. */
        fun latestStable(indexHtml: String): String? =
            Regex("""href="/stable/(\d+)\.(\d+)\.(\d+)/"""").findAll(indexHtml)
                .map { m -> m.groupValues.drop(1).map(String::toInt) }
                .maxWithOrNull(compareBy<List<Int>>({ it[0] }, { it[1] }, { it[2] }))
                ?.joinToString(".")
    }
}

enum class CfgRoute { SHELL, GRANT, NONE }
