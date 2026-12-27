package com.brumeh.pocketbolts.emulators

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.brumeh.pocketbolts.achievements.RaConfig
import com.brumeh.pocketbolts.achievements.RaFile
import com.brumeh.pocketbolts.achievements.RaLogin
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.shell.Apk
import com.brumeh.pocketbolts.shell.Github
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import com.brumeh.pocketbolts.shell.ownedLike
import com.brumeh.pocketbolts.shell.sq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installs, opens and configures standalone emulators. */
class EmulatorSetup(private val context: Context, private val shell: ShellManager, private val retroArch: RetroArch) {

    /** versionName, or null when not installed. */
    fun version(e: Standalone): String? =
        runCatching { context.packageManager.getPackageInfo(e.pkg, 0).versionName }.getOrNull()

    /** When the installed build was installed or last updated (epoch ms). */
    fun installedAt(e: Standalone): Long =
        runCatching { context.packageManager.getPackageInfo(e.pkg, 0).lastUpdateTime }.getOrDefault(0L)

    /**
     * What [install] would fetch now, as a version. Null for store apps and for apps on a pinned
     * release ([Updates.PINNED]: nothing newer to offer). Blocking: call off the main thread.
     */
    fun latest(e: Standalone): Latest? = when (val src = e.source) {
        is Source.GitHub -> when {
            e in Updates.PINNED -> null
            // Tags are commit hashes: a different stable tag, published after this install, is newer.
            src.scan -> Github.stable(src.repo, src.pick).let { Updates.of(it.tag_name, it.published_at) }
            else -> Updates.fromJson(Github.api(src.repo, Github.LATEST))
        }
        is Source.Feed -> Apk.get(src.url).let { body ->
            if (e == Standalone.PPSSPP) src.pick(body)?.let(Updates::ppssppVersion)?.let { Latest(it, null) } else Updates.fromJson(body)
        }
        is Source.Store -> null
    }

    /** Newest GitHub release (Cemu: its pinned one), through the shell like RetroArch (no installer prompt with root). */
    suspend fun install(e: Standalone, onProgress: (Float?) -> Unit) {
        withContext(Dispatchers.IO) {
            var sha256: String? = null
            val url = when (val src = e.source) {
                is Source.GitHub -> {
                    val release = when {
                        e == Standalone.CEMU -> Github.tagged(src.repo, Cemu.release(dualScreen()))
                        src.scan -> Github.stable(src.repo, src.pick)
                        else -> Github.latest(src.repo)
                    }
                    val name = src.pick(release.assets.map { it.name }) ?: throw com.brumeh.pocketbolts.DownloadFailed()
                    val asset = release.assets.first { it.name == name }
                    sha256 = asset.sha256
                    asset.browser_download_url
                }
                is Source.Feed -> src.pick(Apk.get(src.url)) ?: throw com.brumeh.pocketbolts.DownloadFailed()
                is Source.Store -> error("${e.label} installs from its store page")
            }
            retroArch.installApk(url, "${e.name.lowercase()}.apk", onProgress, sha256) { version(e) != null }
            // Azahar, ARMSX3 and XenDroid ask for all-files access in their first setup; the
            // shell can grant it. Azahar's steps point to an Azahar user folder, made here.
            if (e in ALL_FILES) shell.exec(Privilege.SHELL, "appops set ${e.pkg} MANAGE_EXTERNAL_STORAGE allow")
            if (e == Standalone.ARMSX1 || e == Standalone.ARMSX2) prepareArmsx(e)
            if (e == Standalone.AZAHAR) shell.exec(Privilege.SHELL, "mkdir -p /storage/emulated/0/Azahar")
            if (e == Standalone.AZAHAR_RF) {
                shell.exec(Privilege.SHELL, "mkdir -p ${sq(AzaharRf.DATA)}")
                addToEsde(e, AzaharRf.ESDE)
            }
            if (e == Standalone.JOEY64) {
                shell.exec(Privilege.SHELL, "mkdir -p ${sq(Joey64.DATA)}")
                addToEsde(e, Joey64.ESDE)
            }
        }
    }

    /** [entry] in ES-DE's custom systems; a failure only means ES-DE does not list [e]. */
    private suspend fun addToEsde(e: Standalone, entry: EsdeCustom) =
        runCatching { addToEsde(entry) }.onFailure { android.util.Log.w("Bolts", "${e.label} not added to ES-DE", it) }

    /** [entry] in ES-DE's custom systems, in every ES-DE data folder on the device; files already holding it stay as they are. */
    private suspend fun addToEsde(entry: EsdeCustom) {
        retroArch.grantOwnStorage()
        withContext(Dispatchers.IO) {
            val volumes = com.brumeh.pocketbolts.folders.Folders.volumes(context).map { it.path }
            for (dir in com.brumeh.pocketbolts.retroarch.FrontendCores.esdeFolders(volumes)) {
                val custom = java.io.File(dir, "custom_systems").apply { mkdirs() }
                for ((name, change) in listOf("es_find_rules.xml" to entry::rules, "es_systems.xml" to entry::systems)) {
                    val f = java.io.File(custom, name)
                    change(f.takeIf { it.isFile }?.readText())?.let { f.writeText(it) }
                }
            }
        }
    }

    /**
     * Joey64's settings: through the settings copy in its data folder when it has one (no root
     * needed), else with root in its private files. Neither: its data folder is still to be picked.
     */
    private suspend fun joey64Settings(e: Standalone) {
        val grants = shell.exec(Privilege.SHELL, "dumpsys activity permissions").takeIf { it.ok }?.output
        val zip = Joey64.zipCandidates(grants?.let { UriGrants.persistedTrees(it, e.pkg) }.orEmpty())
            .firstOrNull { shell.exec(Privilege.SHELL, "[ -f ${sq(it)} ]").ok }
        if (zip != null) {
            retroArch.grantOwnStorage()
            val changed = withContext(Dispatchers.IO) { Joey64.settingsZip(java.io.File(zip).readBytes()) } ?: return
            keep(e, zip, root = false)
            val tmp = retroArch.stagingFile("joey64-settings.zip")
            withContext(Dispatchers.IO) { tmp.writeBytes(changed) }
            val w = try { shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(zip)}") } finally { tmp.delete() }
            check(w.ok) { w.output.takeLast(200) }
            return
        }
        if (!shell.status.value.hasRoot) throw com.brumeh.pocketbolts.Told(context.getString(com.brumeh.pocketbolts.R.string.emu_joey64_need_data))
        val files = "/data/data/${e.pkg}/files"
        if (!shell.exec(Privilege.ROOT, "[ -d ${sq(files)} ]").ok) throw com.brumeh.pocketbolts.NeverOpened(e.label)
        // Folders it has not made yet get the owner and label of its files folder.
        for (dir in listOf("$files/controls", "$files/controls/touch")) {
            shell.exec(Privilege.ROOT, "[ -d ${sq(dir)} ] || { mkdir ${sq(dir)} && chown $(stat -c %u:%g ${sq(files)}) ${sq(dir)} && chmod 700 ${sq(dir)} && chcon $(ls -dZ ${sq(files)} | cut -d' ' -f1) ${sq(dir)}; }")
        }
        for ((entry, values) in Joey64.SETTINGS) rewriteAsRoot(e, "/data/data/${e.pkg}/$entry", create = true) { Joey64.json(it, values) }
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
    fun canConfigure(e: Standalone) =
        (e in ROOT_CONFIGURABLE && shell.status.value.hasRoot) || (e in SHELL_CONFIGURABLE && shell.status.value.hasShell)

    /**
     * Writes ARMSX1's recommended video settings. They live in its private data, so this needs real
     * root, and the files exist only after ARMSX1's own first setup.
     */
    suspend fun applyRecommended(e: Standalone, tier: Tier) {
        // A running emulator writes its settings back on exit.
        shell.exec(Privilege.SHELL, "am force-stop ${e.pkg}")
        val data = "/data/data/${e.pkg}"
        when (e) {
            Standalone.ARMSX1 -> {
                Armsx1.SETTINGS_FILES.forEach { name -> rewriteAsRoot(e, "$data/files/$name") { Armsx1.apply(it, Armsx1.recommended(tier) + Armsx1.BOOT_ANALOG) } }
                rewriteAsRoot(e, "$data/${ArmsxTouch.PREFS}", change = armsxPrefs(e, tier))
            }
            Standalone.ARMSX3 -> rewriteAsRoot(e, "$data/${ArmsxTouch.PREFS}", change = armsxPrefs(e, tier))
            Standalone.ARMSX2 ->
                if (shell.status.value.hasRoot) rewriteAsRoot(e, "$data/${Armsx2.PREFS}", change = armsxPrefs(e, tier))
                else prepareArmsx(e)
            Standalone.DOLPHIN -> {
                for ((file, values) in Dolphin.recommended(tier)) rewriteShared(e, "${Dolphin.CONFIG}/$file") { Ini.merge(it, values) }
                // GameCube pad 1 from the controller profile saved in Controls, when there is one.
                ownProfile()?.let { profile ->
                    rewriteShared(e, "${Dolphin.CONFIG}/GCPadNew.ini") { Ini.merge(it, mapOf("GCPad1" to Dolphin.gcPad(profile))) }
                }
            }
            Standalone.WATERMELONDS -> rewriteAsRoot(e, "$data/${WatermelonDs.PREFS}") { WatermelonDs.apply(it, WatermelonDs.recommended(tier, dualScreen())) }
            Standalone.CEMU -> {
                if (!shell.exec(Privilege.SHELL, "[ -d ${Cemu.FILES}/controllerProfiles ]").ok) throw com.brumeh.pocketbolts.NeverOpened(e.label)
                val profile = ownProfile()
                val pad = com.brumeh.pocketbolts.controls.connectedPads().firstOrNull()
                val descriptor = pad?.let { android.view.InputDevice.getDevice(it.id)?.descriptor }
                if (profile != null && pad != null && descriptor != null) {
                    rewriteShared(e, "${Cemu.FILES}/controllerProfiles/controller0.xml") { Cemu.gamePadProfile(descriptor, pad.name, profile) }
                }
                if (dualScreen() && shell.status.value.hasRoot) rewriteAsRoot(e, "$data/${Cemu.APP_SETTINGS}", create = true, change = Cemu::dualScreen)
            }
            Standalone.EDEN -> {
                rewriteShared(e, Eden.CONFIG) { Ini.merge(it, Eden.recommended(tier)) }
                val profile = ownProfile()
                val pad = com.brumeh.pocketbolts.controls.connectedPads().firstOrNull()
                if (profile != null && pad != null) {
                    rewriteShared(e, Eden.CONFIG) { Ini.merge(it, mapOf("Controls" to Eden.player1(pad.vendorId, pad.productId, pad.name, profile))) }
                }
            }
            Standalone.PPSSPP -> {
                val config = ppssppConfig() ?: throw com.brumeh.pocketbolts.NeverOpened(e.label)
                rewriteShared(e, config) { Ini.merge(it, Ppsspp.recommended(tier)) }
                // Hotkeys go in controls.ini beside it, only once PPSSPP has written that file.
                val controls = config.substringBeforeLast('/') + "/controls.ini"
                val now = shell.exec(Privilege.SHELL, "cat ${sq(controls)}").takeIf { it.ok }?.output.orEmpty()
                controlsPad()?.let { (profile, hotkey, combos) -> Ppsspp.hotkeys(now, profile, hotkey, combos) }
                    ?.let { values -> rewriteShared(e, controls) { Ini.merge(it, values) } }
            }
            Standalone.AZAHAR -> {
                val config = Azahar.official(shell.exec(Privilege.SHELL, Azahar.FIND_CONFIG).output.lines())
                    ?: throw com.brumeh.pocketbolts.NeverOpened(e.label)
                val hotkeys = azaharHotkeys()
                rewriteShared(e, config) { Ini.merge(Ini.merge(it, Azahar.recommended(tier, dualScreen(), azaharOrientation())), hotkeys) }
                // The touch overlay and swap switches are in its private prefs: only with root.
                if (shell.status.value.hasRoot) rewriteAsRoot(e, "$data/${Azahar.PREFS}", change = Azahar::prefs)
            }
            // Official Azahar's settings, in RF's own user folder and prefs.
            Standalone.AZAHAR_RF -> {
                addToEsde(e, AzaharRf.ESDE)
                if (!shell.exec(Privilege.SHELL, "[ -f ${sq(AzaharRf.CONFIG)} ]").ok) throw com.brumeh.pocketbolts.NeverOpened(e.label)
                val hotkeys = azaharHotkeys()
                rewriteShared(e, AzaharRf.CONFIG) { Ini.merge(Ini.merge(it, Azahar.recommended(tier, dualScreen(), azaharOrientation(), vulkanOnMid = true)), hotkeys) }
                if (shell.status.value.hasRoot) rewriteAsRoot(e, "$data/${AzaharRf.PREFS}", change = Azahar::prefs)
            }
            Standalone.JOEY64 -> {
                // ES-DE may have come after Joey64's install.
                addToEsde(e, Joey64.ESDE)
                joey64Settings(e)
            }
            else -> error("${e.label} does not take settings from a file yet")
        }
    }

    /** Two-screen bodies (Pocket DS): the DS/3DS bottom screen goes to the second display. */
    /** Makes [Armsx1.DATA] or [Armsx2.DATA] ready to be [e]'s "Custom folder": the folder and the all-files access that choice asks for. */
    suspend fun prepareArmsx(e: Standalone) {
        shell.exec(Privilege.SHELL, "appops set ${e.pkg} MANAGE_EXTERNAL_STORAGE allow")
        retroArch.grantOwnStorage()
        withContext(Dispatchers.IO) { java.io.File(if (e == Standalone.ARMSX1) Armsx1.DATA else Armsx2.DATA).mkdirs() }
    }

    /**
     * Turns RetroAchievements on (or off, with a null [login]) in [e] with the account's token.
     * False when [e] keeps its token encrypted and the user signs in inside it.
     */
    suspend fun setAchievements(e: Standalone, login: RaLogin?, hardcore: Boolean): Boolean {
        shell.exec(Privilege.SHELL, "am force-stop ${e.pkg}")
        when (e) {
            Standalone.DOLPHIN -> rewriteShared(e, DOLPHIN_RA) { Ini.merge(it, RaConfig.dolphin(login, hardcore)) }
            Standalone.ARMSX2 -> rewriteShared(e, armsx2Ra()) { Ini.merge(it, RaConfig.armsx2(login)) }
            Standalone.PPSSPP -> {
                val config = ppssppConfig() ?: throw com.brumeh.pocketbolts.NeverOpened(e.label)
                rewriteShared(e, config) { Ini.merge(it, RaConfig.ppsspp(login, hardcore)) }
                // The token file is read whole: no newline after it.
                val path = ppssppToken(config)
                val tokenFile = sq(path)
                keep(e, path, root = false)
                // Through a staging file: a command line is logged when it fails, and the token must not be.
                val tmp = retroArch.stagingFile("ra-token")
                try {
                    if (login != null) withContext(Dispatchers.IO) { tmp.writeText(login.token) }
                    val r = shell.exec(Privilege.SHELL, if (login == null) "rm -f $tokenFile" else "cat ${sq(tmp.path)} > $tokenFile${ownedLike(path.substringBefore("/files/") + "/files", path)}")
                    check(r.ok) { r.output.takeLast(200) }
                } finally {
                    tmp.delete()
                }
            }
            else -> return false
        }
        return true
    }

    /**
     * What [e]'s own files say about achievements, read where [setAchievements] writes them; null
     * when [e] keeps its sign-in to itself. Only the token's presence is looked at.
     */
    suspend fun achievementsState(e: Standalone): RaFile? {
        if (e != Standalone.DOLPHIN && e != Standalone.ARMSX2 && e != Standalone.PPSSPP) return null
        // A data clear removes the emulator's own folder but not a Custom folder it was pointed at,
        // which the cleared emulator no longer reads: missing, whatever is left there.
        if (!shell.exec(Privilege.SHELL, "[ -d ${sq(com.brumeh.pocketbolts.bios.EmulatorFiles.dataDir(e))} ]").ok) return RaFile.MISSING
        suspend fun section(path: String) = shell.exec(Privilege.SHELL, "cat ${sq(path)}").takeIf { it.ok }?.output?.let { Ini.section(it, "Achievements") }
        return when (e) {
            Standalone.DOLPHIN -> RaConfig.fileState(section(DOLPHIN_RA), "Enabled", "ApiToken")
            Standalone.ARMSX2 -> RaConfig.fileState(section(armsx2Ra()), "Enabled", "Token")
            else -> {
                val config = ppssppConfig() ?: return RaFile.MISSING
                val token = shell.exec(Privilege.SHELL, "cat ${sq(ppssppToken(config))}").takeIf { it.ok }?.output.orEmpty()
                RaConfig.fileState(section(config)?.plus("token" to token), "AchievementsEnable", "token")
            }
        }
    }

    /**
     * PPSSPP was given a memory stick: the ini of the one it uses exists (PPSSPP writes it as soon as
     * the stick is chosen). Without one it opens on its welcome screen.
     */
    suspend fun ppssppHasMemstick(): Boolean = ppssppConfig() != null

    /**
     * With root: PPSSPP's memory stick choice that would make it open past its welcome screen ([Ppsspp.staleStick]), where
     * the guide's taps land elsewhere. PPSSPP is stopped and the choice set aside (memstick_dir.txt.before-pocketbolts, numbered
     * after the first, never replaced): with no choice PPSSPP asks for a stick again, and the guide picks [ours].
     */
    suspend fun ppssppForgetStaleStick(ours: String) {
        if (!shell.status.value.hasRoot) return
        val choice = shell.exec(Privilege.ROOT, "cat ${sq(Ppsspp.MEMSTICK_FILE)}").takeIf { it.ok }?.output ?: return
        val stale = Ppsspp.staleStick(choice, ours) { shell.exec(Privilege.ROOT, "[ -d ${sq(it)} ]").ok } ?: return
        com.brumeh.pocketbolts.automation.trace("ppsspp: memory stick choice $stale set aside")
        val keep = com.brumeh.pocketbolts.retroarch.Marks.KEEP
        shell.exec(Privilege.ROOT, "am force-stop ${Standalone.PPSSPP.pkg}; f=${sq(Ppsspp.MEMSTICK_FILE)}; k=\"${'$'}f$keep\"; i=1; " +
            "while [ -e \"${'$'}k\" ]; do i=${'$'}((i+1)); k=\"${'$'}f$keep-${'$'}i\"; done; mv \"${'$'}f\" \"${'$'}k\"")
    }

    /** ARMSX2's achievements.ini: in our prepared Custom folder when it uses it, else its internal one. */
    // shortcut: a folder picked elsewhere is not found.
    private fun armsx2Ra(): String =
        (if (java.io.File(Armsx2.DATA, "PCSX2-Android.ini").exists()) Armsx2.DATA else com.brumeh.pocketbolts.bios.EmulatorFiles.dataDir(Standalone.ARMSX2)) + "/achievements.ini"

    /**
     * The ppsspp.ini of the memory stick PPSSPP uses now; null before its first start (an old stick
     * left on an SD card does not count). With root, PPSSPP's own memstick_dir.txt decides: every
     * choice at its welcome screen writes it ("Skip for now" too, as a plain path); without it only
     * the app-storage stick counts. Without root, [Ppsspp.pick].
     */
    private suspend fun ppssppConfig(): String? {
        suspend fun exists(path: String) = shell.exec(Privilege.SHELL, "[ -f ${sq(path)} ]").ok
        if (shell.status.value.hasRoot) {
            val dir = shell.exec(Privilege.ROOT, "cat ${sq(Ppsspp.MEMSTICK_FILE)}")
            val ini = if (dir.ok) Ppsspp.memstickIni(dir.output) else Ppsspp.APP_INI
            return ini?.takeIf { exists(it) }
        }
        val grants = shell.exec(Privilege.SHELL, "dumpsys activity permissions").takeIf { it.ok }?.output
        val granted = grants?.let { UriGrants.persistedTrees(it, Standalone.PPSSPP.pkg) }.orEmpty()
        // The granted folders too: a memory stick two levels down (<card>/Saves/PPSSPP) is outside the usual places.
        val found = Ppsspp.found(shell.exec(Privilege.SHELL, Ppsspp.findConfig(granted)).output)
        return Ppsspp.pick(found, granted)
    }

    /** The folder of PPSSPP's memory stick (its saves and states), as [ppssppConfig] finds it; null when not found. */
    suspend fun ppssppStick(): String? = ppssppConfig()?.substringBefore("/PSP/SYSTEM/")

    private fun ppssppToken(config: String) = config.substringBeforeLast('/') + "/" + RaConfig.PPSSPP_TOKEN_FILE

    /**
     * WatermelonDS without root: its recommended settings as the settings mirror in its ROM folder
     * [games], for the guided setup to restore (turning on "Save internal config as a file" offers it).
     */
    suspend fun writeWatermelonMirror(games: String, tier: Tier) {
        val tmp = retroArch.stagingFile(WatermelonDs.MIRROR)
        withContext(Dispatchers.IO) { tmp.writeText(WatermelonDs.mirror(WatermelonDs.recommended(tier, dualScreen()))) }
        val path = "$games/${WatermelonDs.MIRROR}"
        val r = shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(path)}")
        tmp.delete()
        check(r.ok) { r.output.takeLast(200) }
    }

    private fun azaharOrientation(): String? = runCatching {
        val display = context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val size = context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
        Azahar.orientation(display.rotation, size.width() > size.height())
    }.getOrNull()

    private fun dualScreen() = runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(context)?.form == "dual" }.getOrDefault(false)

    /** Our controller profile for the pad in use (or the only one we have), from the Controls step. */
    private suspend fun ownProfile(): String? {
        retroArch.grantOwnStorage()
        val profiles = withContext(Dispatchers.IO) { retroArch.ownAutoconfig().values }
        val pad = com.brumeh.pocketbolts.controls.connectedPads().firstOrNull()
        return profiles.firstOrNull { p ->
            pad != null && com.brumeh.pocketbolts.controls.sameDevice(
                com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge("", mapOf("input_device" to pad.name, "input_vendor_id" to "${pad.vendorId}", "input_product_id" to "${pad.productId}")), p,
            )
        } ?: profiles.singleOrNull()
    }

    /**
     * What Bolts sets in an ARMSX app's prefs (shared_prefs/ARMSX2.xml): the Controls pad and its
     * hotkeys, the touch controls hidden, and ARMSX2's recommended settings (ARMSX3's video stays at
     * its defaults until measured; ARMSX1's lives in settings.toml). Also drops the pad profile.
     */
    suspend fun armsxPrefs(e: Standalone, tier: Tier): (String) -> String {
        val pad = controlsPad()
        dropPadProfile(e, pad?.first)
        val crt = if (e == Standalone.ARMSX1) armsx1Crt(tier) else null
        return { x ->
            val recommended = if (e == Standalone.ARMSX2) Armsx2.applyToPrefs(x, Armsx2.recommended(tier)) else x
            // Prefs without config.global yet keep everything else; the chain waits for the next run.
            val base = crt?.let { preset -> runCatching { Armsx1.shaderChain(recommended, preset) }.getOrDefault(recommended) } ?: recommended
            ArmsxTouch.hide(pad?.let { (profile, hotkey, combos) -> ArmsxPad.apply(base, profile, hotkey, combos) } ?: base)
        }
    }

    /**
     * On high and max chips ARMSX1 runs Retro Crisis for PS1, as RetroArch does: the preset for this
     * screen and only the files it needs are copied from RetroArch's shaders (the packs downloaded
     * first if missing) into ARMSX1's shaders folder, its Custom folder when it uses one. Returns the
     * preset's absolute path there, or null (below high, or the files could not be put there).
     */
    private suspend fun armsx1Crt(tier: Tier): String? {
        if (tier < Tier.HIGH) return null
        return runCatching {
            val bounds = context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
            val psx = com.brumeh.pocketbolts.retroarch.Catalog.systems.first { it.id == "psx" }
            val preset = com.brumeh.pocketbolts.shaders.ShaderPlan.options(psx, minOf(bounds.width(), bounds.height()), tier).first { it.id == "rc" }.preset!!
            com.brumeh.pocketbolts.shaders.ShaderInstaller(context, retroArch).ensureFiles(listOf(preset)) { _, _ -> }
            val from = com.brumeh.pocketbolts.shaders.ShaderPlan.ROOT
            val files = withContext(Dispatchers.IO) {
                check(java.io.File(from, preset).isFile) { "no $preset" }
                com.brumeh.pocketbolts.shaders.SlangFiles.needed(preset) { java.io.File(from, it).takeIf(java.io.File::isFile)?.readText() }
                    .filter { java.io.File(from, it).isFile }
            }
            val root = Armsx1.DATA.takeIf { shell.exec(Privilege.SHELL, "[ -d ${sq(it)} ]").ok } ?: com.brumeh.pocketbolts.bios.EmulatorFiles.dataDir(Standalone.ARMSX1)
            val dest = "$root/shaders"
            val dirs = files.map { "$dest/" + it.substringBeforeLast('/', "") }.distinct()
            val copy = "mkdir -p ${dirs.joinToString(" ") { sq(it) }} && " + files.joinToString(" && ") { "cp ${sq("$from/$it")} ${sq("$dest/$it")}" }
            val r = shell.exec(Privilege.SHELL, copy)
            check(r.ok) { r.output.takeLast(200) }
            "$dest/$preset"
        }.onFailure { android.util.Log.w("Bolts", "ARMSX1 CRT not set up", it) }.getOrNull()
    }

    /** The keycode of the east (RetroPad A) button in the Controls profile; BUTTON_B (Xbox layout) without one. */
    suspend fun eastButton(): Int = ownProfile()?.let { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(it)["input_a_btn"]?.toIntOrNull() }
        ?: android.view.KeyEvent.KEYCODE_BUTTON_B

    /** Azahar's (and Azahar RF's) hotkey lines for the Controls pad; none without one. */
    private suspend fun azaharHotkeys(): Map<String, Map<String, String>> =
        controlsPad()?.let { (profile, hotkey, combos) -> Azahar.hotkeys(profile, hotkey, combos) }.orEmpty()

    /** The Controls profile, the hotkey button set there (retroarch.cfg; null = Select) and the combos retroarch.cfg holds. */
    private suspend fun controlsPad(): Triple<String, Int?, com.brumeh.pocketbolts.controls.Combos>? {
        val profile = ownProfile() ?: return null
        val cfg = runCatching { com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(retroArch.readConfig()) }.getOrDefault(emptyMap())
        val combos = com.brumeh.pocketbolts.controls.Hotkeys.fromCfg(cfg, com.brumeh.pocketbolts.controls.Hotkeys.binds(profile))
        return Triple(profile, cfg["input_enable_hotkey_btn"]?.toIntOrNull(), combos)
    }

    /**
     * Drops the Controls pad as a "Bolts" profile in [e]'s inputprofiles folder (its Custom folder
     * when it uses one): ARMSX lists it under its Pad tab's profiles. Without root this is the
     * only way in, as the live mapping is in its private prefs. False when there is no Controls pad.
     */
    suspend fun dropPadProfile(e: Standalone, profile: String? = null): Boolean {
        val autoconfig = profile ?: ownProfile() ?: return false
        val custom = when (e) { Standalone.ARMSX1 -> Armsx1.DATA; Standalone.ARMSX2 -> Armsx2.DATA; else -> null }
        val root = custom?.takeIf { shell.exec(Privilege.SHELL, "[ -d ${sq(it)} ]").ok } ?: com.brumeh.pocketbolts.bios.EmulatorFiles.dataDir(e)
        // Never opened: its files folder is not there, and one made by uid shell would not be its own.
        if (!shell.exec(Privilege.SHELL, "[ -d ${sq(root)} ]").ok) throw com.brumeh.pocketbolts.NeverOpened(e.label)
        shell.exec(Privilege.SHELL, "mkdir -p ${sq("$root/inputprofiles")}")
        rewriteShared(e, "$root/inputprofiles/${ArmsxPad.PROFILE}.pad.json") { ArmsxPad.profile(ArmsxPad.PROFILE, autoconfig) }
        return true
    }

    /** Same as [rewriteAsRoot] for a file uid shell may write (an emulator's Android/data, mode 660). */
    private suspend fun rewriteShared(e: Standalone, path: String, change: (String) -> String) {
        if (!shell.exec(Privilege.SHELL, "[ -d ${sq(path.substringBeforeLast('/'))} ]").ok) throw com.brumeh.pocketbolts.NeverOpened(e.label)
        keep(e, path, root = false)
        val read = shell.exec(Privilege.SHELL, "cat ${sq(path)}")
        val tmp = retroArch.stagingFile(path.substringAfterLast('/'))
        withContext(Dispatchers.IO) { tmp.writeText(change(if (read.ok) read.output else "")) }
        // A new file (Cemu's controller profile) must stay readable by the emulator.
        val owner = if (read.ok) "" else ownedLike(path.substringBefore("/files/") + "/files", path)
        // Deleted even when the write fails: the text may hold a sign-in token.
        val w = try { shell.exec(Privilege.SHELL, "cat ${sq(tmp.path)} > ${sq(path)}$owner") } finally { tmp.delete() }
        check(w.ok) { w.output.takeLast(200) }
    }

    /**
     * Whether ARMSX1/2 can open games in [games]: listed in its romsDirs and, for a folder it reads
     * through a grant, still holding that grant. Without root this is unknown, so false.
     */
    suspend fun armsxHasGames(e: Standalone, games: String): Boolean {
        if (!shell.status.value.hasRoot) return false
        val read = shell.exec(Privilege.ROOT, "cat ${sq("/data/data/${e.pkg}/${ArmsxTouch.PREFS}")}")
        if (!read.ok) return false
        val asTree = ArmsxFolders.listedAsTree(read.output, games) ?: return false
        return !asTree || hasTreeGrant(e.pkg, games) == true
    }

    /** Whether [pkg] holds a persisted folder grant reaching [folder]; null when it cannot be read (no shell). */
    suspend fun hasTreeGrant(pkg: String, folder: String): Boolean? {
        val id = ArmsxFolders.treeId(folder) ?: return null
        if (!shell.status.value.hasShell) return null
        val r = runCatching { shell.exec(Privilege.SHELL, "dumpsys activity permissions") }.getOrNull() ?: return null
        if (!r.ok) return null
        return UriGrants.covers(UriGrants.persistedTrees(r.output, pkg), id)
    }

    /**
     * Reads [path] as root, changes it and writes it back; `cat >` keeps owner, mode and SELinux
     * label. With [create], a missing file starts empty and gets its folder's owner and label.
     */
    private suspend fun rewriteAsRoot(e: Standalone, path: String, create: Boolean = false, change: (String) -> String) {
        val read = shell.exec(Privilege.ROOT, "cat ${sq(path)}")
        if (!create && !(read.ok && read.output.isNotBlank())) throw com.brumeh.pocketbolts.NeverOpened(e.label)
        keep(e, path, root = true)
        val tmp = retroArch.stagingFile(path.substringAfterLast('/'))
        withContext(Dispatchers.IO) { tmp.writeText(change(if (read.ok) read.output else "")) }
        val owner = if (read.ok) "" else com.brumeh.pocketbolts.shell.ownedLikePrivate(path)
        val w = try { shell.exec(Privilege.ROOT, "cat ${sq(tmp.path)} > ${sq(path)}$owner") } finally { tmp.delete() }
        check(w.ok) { w.output.takeLast(200) }
    }

    private val kept = KeptSettings(
        java.io.File(context.getExternalFilesDir(null), "kept").path,
        ShellFileOps(shell),
        load = { context.getSharedPreferences(KEPT, 0).getString(it, null) },
        save = { k, v -> context.getSharedPreferences(KEPT, 0).edit().apply { if (v == null) remove(k) else putString(k, v) }.apply() },
    )

    /** Off while a restore signs in to RetroAchievements again: that file was just put back as the user had it. */
    private var keeping = true

    /** The emulator's first install time: changes only when it is installed again, not on an update. */
    private fun firstInstalled(e: Standalone): Long =
        runCatching { context.packageManager.getPackageInfo(e.pkg, 0).firstInstallTime }.getOrDefault(0L)

    private suspend fun keep(e: Standalone, path: String, root: Boolean) {
        if (keeping) kept.keep(e.name, firstInstalled(e), path, root)
    }

    /** The files of [e] kept from before Bolts' first change; empty when there is nothing to put back. */
    fun keptFiles(e: Standalone): List<KeptFile> = if (version(e) == null) emptyList() else kept.files(e.name, firstInstalled(e))

    /**
     * Puts [e]'s settings files back as they were before Bolts' first change, all or none, with [e]
     * closed first (it writes its settings on exit). Then, with a [login], signs [e] in to
     * RetroAchievements again, as the rest of the app expects while Bolts is signed in.
     */
    suspend fun restoreSettings(e: Standalone, login: RaLogin?, hardcore: Boolean) {
        shell.exec(Privilege.SHELL, "am force-stop ${e.pkg}")
        kept.restore(e.name, firstInstalled(e))
        if (login == null) return
        keeping = false
        try {
            setAchievements(e, login, hardcore)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (_: Exception) {
            // The settings are back; signing in again is the Achievements page's to retry.
        } finally {
            keeping = true
        }
    }

    private companion object {
        const val KEPT = "kept_settings"

        /** Emulators whose settings we can write (in their private data, so with root). */
        val ROOT_CONFIGURABLE = setOf(Standalone.ARMSX1, Standalone.ARMSX2, Standalone.ARMSX3, Standalone.WATERMELONDS)

        val ARMSX = setOf(Standalone.ARMSX1, Standalone.ARMSX2, Standalone.ARMSX3)

        val ALL_FILES = setOf(Standalone.AZAHAR, Standalone.AZAHAR_RF, Standalone.ARMSX3, Standalone.XENDROID)
        const val DOLPHIN_RA = "${Dolphin.CONFIG}/RetroAchievements.ini"

        /** Their settings sit in Android/data with group access: uid shell (Shizuku) is enough. */
        val SHELL_CONFIGURABLE = setOf(Standalone.DOLPHIN, Standalone.AZAHAR, Standalone.AZAHAR_RF, Standalone.CEMU, Standalone.EDEN, Standalone.PPSSPP, Standalone.JOEY64)
    }
}

/** [KeptFileOps] through the shell: `cat` copies byte for byte and keeps an existing file's owner, mode and label. */
private class ShellFileOps(private val shell: ShellManager) : KeptFileOps {
    private fun p(root: Boolean) = if (root) Privilege.ROOT else Privilege.SHELL

    override suspend fun exists(path: String, root: Boolean) = shell.exec(p(root), "[ -f ${sq(path)} ]").ok

    override suspend fun copy(from: String, to: String, root: Boolean, own: Boolean): Boolean {
        val cmd = if (!own) "mkdir -p ${sq(to.substringBeforeLast('/'))} && cat ${sq(from)} > ${sq(to)}" else {
            // Gone since (deleted by hand): made again with what the folder's app can read.
            val owner = if (root) com.brumeh.pocketbolts.shell.ownedLikePrivate(to) else ownedLike(to.substringBefore("/files/") + "/files", to)
            "if [ -f ${sq(to)} ]; then cat ${sq(from)} > ${sq(to)}; else cat ${sq(from)} > ${sq(to)}$owner; fi"
        }
        return shell.exec(p(root), cmd).ok
    }

    override suspend fun delete(path: String, root: Boolean) = shell.exec(p(root), "rm -f ${sq(path)}").ok
}
