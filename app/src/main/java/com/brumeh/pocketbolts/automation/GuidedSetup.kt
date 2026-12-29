package com.brumeh.pocketbolts.automation

import android.content.Context
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings
import kotlinx.coroutines.delay

/** A step of a guided setup failed: the user finishes it by hand with the written steps. */
open class GuidedSetupStopped(step: String) : Exception(step)

/**
 * A stop reason ([GuidedSetupStopped]'s English text, also for the log) as a sentence in the person's language: its string
 * and the names it carries (app names, and button labels as that app writes them); null when no shape fits.
 */
object StopReasons {
    private val shapes: List<Pair<Regex, Int>> = listOf(
        Regex("^(.+) closed or left the screen$") to com.brumeh.pocketbolts.R.string.emu_why_closed,
        Regex("^(.+) is not installed$") to com.brumeh.pocketbolts.R.string.emu_why_not_installed,
        Regex("^(?:file|folder|save) picker did not open$") to com.brumeh.pocketbolts.R.string.emu_why_picker,
        Regex("^the firmware did not install$") to com.brumeh.pocketbolts.R.string.emu_why_firmware,
        Regex("^(\\S+)'s setup did not finish$") to com.brumeh.pocketbolts.R.string.emu_why_setup_app,
        Regex("^(?:the )?setup did not finish$") to com.brumeh.pocketbolts.R.string.emu_why_setup,
        // Did not show: the useful part is that it may be set up already.
        Regex("^(\\S+)'s (?:setup|welcome) did not show.*$") to com.brumeh.pocketbolts.R.string.emu_why_not_shown_app,
        Regex("^(?:the )?setup did not show.*$") to com.brumeh.pocketbolts.R.string.emu_why_not_shown,
        // What the person can act on keeps its folder, file or path.
        Regex("^no folder '(.+)'(?: in XenDroid)?$") to com.brumeh.pocketbolts.R.string.emu_why_folder_missing,
        Regex("^no '(.+)' in (?:the folder picker|ARMSX3's file browser)$") to com.brumeh.pocketbolts.R.string.emu_why_folder_missing,
        Regex("^could not reach (.+?)(?: in XenDroid)?$") to com.brumeh.pocketbolts.R.string.emu_why_folder_missing,
        Regex("^no volume for (.+)$") to com.brumeh.pocketbolts.R.string.emu_why_folder_missing,
        Regex("^no file '(.+)'$") to com.brumeh.pocketbolts.R.string.emu_why_file_missing,
        Regex("^no usable BIOS in (.+)$") to com.brumeh.pocketbolts.R.string.emu_why_bios_unusable,
        Regex("^(\\S+) could not use (.+)$") to com.brumeh.pocketbolts.R.string.emu_why_could_not_use,
        Regex("^no '(.+)' in (\\S+)$") to com.brumeh.pocketbolts.R.string.emu_why_missing_in,
        // The app's own label without quotes: "no Settings in SeedlessDS", "no + in Cemu".
        Regex("^no ([A-Z+]\\S*) in (\\S+)$") to com.brumeh.pocketbolts.R.string.emu_why_missing_in,
        Regex("^no '(.+)'$") to com.brumeh.pocketbolts.R.string.emu_why_missing,
        Regex("^(\\S+) did not open$") to com.brumeh.pocketbolts.R.string.emu_why_not_open,
        Regex("^(\\S+) did not take '(.+)'$") to com.brumeh.pocketbolts.R.string.emu_why_not_taken,
        Regex("^(\\S+) kept its data folder$") to com.brumeh.pocketbolts.R.string.emu_why_kept_folder,
    )

    fun of(reason: String): Pair<Int, List<String>>? =
        shapes.firstNotNullOfOrNull { (re, id) -> re.matchEntire(reason)?.let { id to it.groupValues.drop(1) } }
}

/** The emulator was set up before, so its first-run pages (and their games folder step) did not show. */
class AlreadySetUp(step: String) : GuidedSetupStopped(step)

/**
 * The system folder picker (DocumentsUI, ACTION_OPEN_DOCUMENT_TREE), driven by its texts: open the
 * roots drawer, pick the volume, walk the folders, "Use this folder", "Allow".
 */
class FolderPicker(private val context: Context, private val screen: Screen) {
    // Its buttons in the device language.
    private val tx = AppTexts.picker(context)
    private val showRoots = tx.t("drawer_open", "Show roots")
    private val useFolder = tx.t("open_tree_button", "Use this folder")
    private val allow = tx.t("allow", "Allow")
    private val save = tx.t("menu_save", "Save")

    /** Names the picker may show for the volume holding [path] (best first), and the folders below it. */
    fun target(path: String): Pair<List<String>, List<String>> {
        val volume = volumeOf(path)
        // An SD card shows by its label; internal storage by a device name that differs per ROM
        // (the Pocket Air Mini: "Pocket AIR Mini", while device_name is "GT78-VN").
        val names = if (!volume.isPrimary) listOf(volume.getDescription(context)) else listOfNotNull(
            volume.getDescription(context),
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME),
            // Readable only up to targetSdk 31: Android 13 throws for it.
            runCatching { Settings.Secure.getString(context.contentResolver, "bluetooth_name") }.getOrNull(),
            android.os.Build.MODEL, "Internal storage", "Internal shared storage",
        )
        val rest = path.removePrefix(volume.directory!!.path).trim('/').split('/').filter { it.isNotEmpty() }
        return names to rest
    }

    private fun volumeOf(path: String) = context.getSystemService(StorageManager::class.java).storageVolumes
        .filter { v -> v.directory?.path?.let { path.startsWith(it) } == true }
        .maxByOrNull { it.directory!!.path.length } ?: error("no volume for $path")

    /**
     * Internal storage under a name [target] doesn't know (the KPA's picker says "Pocket Advance"):
     * the drawer root whose folder list holds "Android". SD cards are skipped by their label, and
     * rows showing a size (free space) are tried first. Leaves that root open; false when none is.
     */
    private suspend fun openPrimaryByContent(): Boolean {
        val sdCards = context.getSystemService(StorageManager::class.java).storageVolumes.filter { !it.isPrimary }.map { it.getDescription(context) }
        // The drawer is open for the first row; each miss closes it (a hidden drawer can still be in the tree).
        for ((i, name) in probeOrder(screen.rowsIn("roots_list"), sdCards).withIndex()) {
            if (i > 0) { screen.click(showRoots); delay(600) }
            val row = screen.wait(3_000) { screen.findIn("roots_list", name) } ?: continue
            screen.click(row)
            delay(900)
            if (screen.wait(2_500) { screen.findIn("dir_list", ANDROID) } != null || screen.findInScrolling("dir_list", ANDROID, tries = 6) != null) return true
        }
        return false
    }

    companion object {
        /** The folder only internal storage's root holds (an SD card's is skipped by its label). */
        private const val ANDROID = "Android"

        /**
         * The drawer roots to try for internal storage, by title: [rows] holds each row's labels,
         * title first. Rows with a digit beside the title (a storage root's "25 GB free") come first;
         * the [skip] titles (SD cards) never.
         */
        fun probeOrder(rows: List<List<String>>, skip: Collection<String>): List<String> =
            rows.filter { it.first() !in skip }.sortedBy { r -> if (r.drop(1).any { l -> l.any(Char::isDigit) }) 0 else 1 }.map { it.first() }.distinct()
    }

    /** A folder for the app that opened the picker: walks to [path], "Use this folder", "Allow". */
    suspend fun pick(path: String) {
        screen.wait { screen.find(useFolder) ?: screen.find(showRoots) } ?: throw GuidedSetupStopped("folder picker did not open")
        walk(path)
        screen.wait(8_000) { screen.find(useFolder) }?.let(screen::click) ?: throw GuidedSetupStopped("no 'Use this folder'")
        screen.wait(8_000) { screen.find(allow) }?.let(screen::click) ?: throw GuidedSetupStopped("no 'Allow'")
        screen.wait(8_000) { if (screen.has(useFolder)) null else Unit }
        delay(800)
    }

    /** A new file (ACTION_CREATE_DOCUMENT) saved in the folder [dir] under the name the app proposed. */
    suspend fun save(dir: String) {
        screen.wait { screen.find(showRoots) } ?: throw GuidedSetupStopped("save picker did not open")
        walk(dir)
        if (!screen.click(save)) throw GuidedSetupStopped("no 'Save'")
        screen.wait(8_000) { if (screen.has(showRoots)) null else Unit }
    }

    /** An existing file (ACTION_OPEN_DOCUMENT) at [path]. */
    suspend fun open(path: String) {
        screen.wait { screen.find(showRoots) } ?: throw GuidedSetupStopped("file picker did not open")
        walk(path.substringBeforeLast('/'))
        val name = path.substringAfterLast('/')
        val node = screen.findInScrolling("dir_list", name) ?: throw GuidedSetupStopped("no file '$name'")
        screen.click(node)
        screen.wait(8_000) { if (screen.has(showRoots)) null else Unit }
    }

    /** From the roots drawer to the volume holding [path], then folder by folder down to it. */
    private suspend fun walk(path: String) {
        val (roots, folders) = target(path)
        screen.click(showRoots)
        delay(600)
        // Exactly one of the names, or a shown name the device name ends with ("AYANEO Pocket AIR Mini").
        // Only in the drawer's list (roots_list): the path bar may show the same volume name.
        val root = screen.wait(8_000) {
            roots.firstNotNullOfOrNull { screen.findIn("roots_list", it) }
                ?: screen.findWhereIn("roots_list") { l -> roots.any { it.endsWith(l, ignoreCase = true) && l.length >= 3 } }
        }
        if (root != null) { screen.click(root); delay(900) }
        else if (!(volumeOf(path).isPrimary && openPrimaryByContent())) throw GuidedSetupStopped("no '${roots.first()}' in the folder picker")
        for (folder in folders) {
            // Only the folder list (dir_list): the path bar holds the parents' names too.
            // A big folder (ROMs on an SD card) takes a moment to list.
            screen.wait(6_000) { screen.findIn("dir_list", folder) ?: screen.findWhereIn("dir_list") { true } }
            val node = screen.findInScrolling("dir_list", folder) ?: throw GuidedSetupStopped("no folder '$folder'")
            screen.click(node)
            delay(900)
        }
    }
}

/**
 * ARMSX2's GPU driver offer, shown once per app version after an update over its library (it waits on the network, so
 * it comes late, and hides what is under it). "Not now": the driver in use is the person's to change. True when it was
 * up. Only that offer has the "In use now" line; the first setup's own driver page does not.
 */
internal fun Screen.declineDriverOffer(tx: AppTexts): Boolean {
    val current = tx.pattern(ArmsxPrefsRoute.OFFER_CURRENT.first, ArmsxPrefsRoute.OFFER_CURRENT.second)
    if (findWhere(current::matches) == null) return false
    click(tx.t(ArmsxPrefsRoute.OFFER_NOT_NOW.first, ArmsxPrefsRoute.OFFER_NOT_NOW.second))
    return true
}

/** An ARMSX library's menu button (☰). A library left scrolled down is scrolled back one step toward it per call. */
internal fun Screen.armsxMenu(tx: AppTexts): android.view.accessibility.AccessibilityNodeInfo? =
    find(tx.t("games.overflow.openNavigation", "Open navigation")) ?: run { scroll(back = true); null }

/**
 * Opens an ARMSX library's drawer and returns its Settings entry ("App Settings" on ARMSX3), null when it never shows.
 * Nothing is scrolled while the drawer is shut (but back up to the menu button): a list scrolled then is the library,
 * and its menu button goes off screen. The driver offer is declined while waiting, as it can take a press.
 */
internal suspend fun Screen.openArmsxDrawer(tx: AppTexts): android.view.accessibility.AccessibilityNodeInfo? {
    val names = listOf(tx.t("action.settings", "Settings"), tx.t("action.appSettings", "App Settings"))
    fun entry() = names.firstNotNullOfOrNull { find(it) }
    return ArmsxGuide.drawerEntry(
        shown = ::entry,
        press = { wait(5_000) { declineDriverOffer(tx); armsxMenu(tx) }?.let(::click) },
        await = { wait(5_000) { declineDriverOffer(tx); entry() } },
    )
}

/**
 * Changes an ARMSX app's private prefs (shared_prefs/ARMSX2.xml) without root, through its own
 * Settings › App backup: "Back up app data" into [folder], [edit] the prefs inside the zip, then
 * "Restore app data" from a zip holding just those prefs and the backup's manifest (restore
 * replaces only the files it carries, then restarts the app). Both zips are deleted afterwards.
 */
class ArmsxPrefsRoute(private val context: Context, private val screen: Screen) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(pkg: String, folder: String, edit: (String) -> String) {
        val tx = AppTexts.armsx(context, pkg)
        val saved = tx.pattern("app.backup.exported", "Backup saved: %s.")
        val failed = tx.pattern("app.backup.failed", "Backup failed: %s")
        val dir = java.io.File(folder)
        val before = dir.listFiles().orEmpty().map { it.name }.toSet()
        settings(pkg, tx)
        val export = screen.findScrolling(tx.t("app.backup.export", "Back up app data"), tries = 15) { screen.declineDriverOffer(tx) } ?: throw GuidedSetupStopped("no 'Back up app data'")
        screen.click(export)
        picker.save(folder)
        // The zip is written in the background: wait for its "Backup saved" status.
        screen.wait(60_000) { screen.findWhere(saved::matches) ?: screen.findWhere(failed::matches) }
        val backup = dir.listFiles().orEmpty().filter { it.name !in before && it.name.endsWith(".zip") }.maxByOrNull { it.lastModified() }
            ?: throw GuidedSetupStopped("the backup was not saved")
        val ours = java.io.File(dir, "Bolts-$pkg.zip")
        try {
            restoreZip(backup, ours, edit)
            restore(pkg, tx) { picker.open(ours.path) }
        } finally {
            com.brumeh.pocketbolts.retroarch.deleteShared(context, backup, ours)
        }
    }

    /** Presses "Restore app data", has [pick] choose the zip, and waits until the restore went through; stops when it did not. */
    internal suspend fun restore(pkg: String, tx: AppTexts, pick: suspend () -> Unit) {
        val failed = tx.pattern("app.backup.failed", "Backup failed: %s")
        val restored = tx.pattern("app.backup.imported", "Restored %s. Restarting…")
        val restore = screen.findScrolling(tx.t("app.backup.import", "Restore app data"), tries = 15) { screen.declineDriverOffer(tx) } ?: throw GuidedSetupStopped("no 'Restore app data'")
        // From the row itself: right after the save picker closes, the app's window may not be listed yet.
        val window = restore.windowId
        screen.click(restore)
        pick()
        // The app sets "Restored … Restarting" and quits in the same step, so the text is seldom drawn:
        // a new window of the app (its restart) is the sign the restore went through.
        fun outcome() = when {
            screen.findWhere(failed::matches) != null -> FAILED
            screen.findWhere(restored::matches) != null -> RESTORED
            screen.window(pkg).let { it != null && it != window } -> RESTORED
            else -> null
        }
        // ARMSX2 3.0.6 and later ask first, with a title the same as the Restore row: press the confirm button.
        val asks = tx.pattern(ASKS.first, ASKS.second)
        var end = screen.wait(30_000) { outcome() ?: ASKED.takeIf { screen.findWhere(asks::matches) != null } }
        if (end == ASKED) {
            val confirm = tx.t(CONFIRM.first, CONFIRM.second)
            if (!screen.click(confirm)) throw GuidedSetupStopped("no '$confirm'")
            end = screen.wait(30_000) { outcome() }
        }
        if (end == FAILED) throw GuidedSetupStopped("the restore failed")
        // ARMSX1 can quit after a good restore without coming back up: only an app still on screen has not finished.
        if (end == null && screen.window(pkg) != null) throw GuidedSetupStopped("the restore did not finish")
        delay(4_000)
    }

    /**
     * For an app with no backup rows (ARMSX3 1.7): picks the pad profile [profile], already in its
     * inputprofiles folder, under Settings › Controls › Mapping Profiles; picking one applies it.
     */
    suspend fun loadProfile(pkg: String, profile: String) {
        val tx = AppTexts.armsx(context, pkg)
        settings(pkg, tx)
        val tab = screen.wait(10_000) { screen.find(tx.t("tab.controls", "Controls")) } ?: throw GuidedSetupStopped("no 'Controls'")
        screen.click(tab)
        delay(1_000)
        val section = screen.findScrolling(tx.t("pad.section.padProfiles", "Mapping Profiles"), tries = 15) ?: throw GuidedSetupStopped("no 'Mapping Profiles'")
        screen.click(section)
        delay(800)
        val row = screen.findScrolling(profile, tries = 10) ?: throw GuidedSetupStopped("no '$profile' profile")
        screen.click(row)
        delay(1_000)
    }

    /** The app's Settings, App tab (where the backup rows are). */
    private suspend fun settings(pkg: String, tx: AppTexts) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: throw GuidedSetupStopped("$pkg is not installed")
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        screen.wait(20_000) { screen.declineDriverOffer(tx); screen.armsxMenu(tx) } ?: throw GuidedSetupStopped("no navigation menu")
        // Right after its first setup the app may still be busy (library scan) and miss the first tap: three tries.
        screen.click(screen.openArmsxDrawer(tx) ?: throw GuidedSetupStopped("no 'Settings'"))
        delay(1_200)
    }

    companion object {
        private const val PREFS = "prefs/ARMSX2.xml"
        private const val MANIFEST = "armsx2-backup.json"
        private const val FAILED = "failed"
        private const val RESTORED = "restored"
        private const val ASKED = "asked"

        /** ARMSX2's restore question and its confirm button (keys and English texts from its I18n.kt; the question's first sentence). */
        val ASKS = "library.restoreConfirmLocalBody" to "The archive contains %d validated files."
        val CONFIRM = "action.import" to "Import"

        /** The driver offer's "In use now: <driver>" line (only that offer has it) and its decline button. */
        val OFFER_CURRENT = "driverOffer.current" to "In use now: %s"
        val OFFER_NOT_NOW = "driverOffer.notNow" to "Not now"

        /**
         * Writes to [to] a restore zip with [backup]'s prefs after [edit], and its manifest: ARMSX2 3.0.6
         * refuses a zip without one. ARMSX1 and ARMSX2 3.0.5 write it too; a backup with none (older builds)
         * gives a zip without it.
         */
        internal fun restoreZip(backup: java.io.File, to: java.io.File, edit: (String) -> String) {
            java.util.zip.ZipFile(backup).use { z ->
                val prefs = z.getEntry(PREFS)?.let { e -> z.getInputStream(e).reader().readText() } ?: throw GuidedSetupStopped("no prefs in the backup")
                val manifest = z.getEntry(MANIFEST)?.let { e -> z.getInputStream(e).readBytes() }
                java.util.zip.ZipOutputStream(to.outputStream()).use { out ->
                    if (manifest != null) {
                        out.putNextEntry(java.util.zip.ZipEntry(MANIFEST))
                        out.write(manifest)
                        out.closeEntry()
                    }
                    out.putNextEntry(java.util.zip.ZipEntry(PREFS))
                    out.write(edit(prefs).toByteArray())
                    out.closeEntry()
                }
            }
        }
    }
}

/**
 * The first setup of ARMSX1, ARMSX2 or ARMSX3 (one shared frontend), done for the user: data in
 * [data] (its "Custom folder"; null keeps Internal), the BIOS from the folder [bios], ARMSX3's
 * firmware from the file [firmware], games from [games], the GPU driver it offers. Pages are read by
 * the app's own texts in the device language ([AppTexts.armsx], keys from its I18n.kt); a page that
 * does not look as expected stops the run with [GuidedSetupStopped]. Already set up, it opens the
 * pages again only for [addGames] (the games folder may lack a grant), through ☰ › "Setup / Change
 * Folders" (or Settings › App, where older builds keep it): then just that page acts.
 * [gamesListed]: its prefs already list [games] with a working grant (read as root), so its library
 * counts as set up even when it says it has no folders.
 * Returns false when it found the emulator already set up and changed nothing.
 */
class ArmsxGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(pkg: String, games: String, data: String? = null, bios: String? = null, firmware: String? = null, addGames: Boolean = false, gamesListed: Boolean = false): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: throw GuidedSetupStopped("$pkg is not installed")
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val tx = AppTexts.armsx(context, pkg)
        val next = tx.t("setup.button.next", "Next")
        val letsGo = tx.t("setup.button.letsGo", "Let's Go")
        val ok = tx.t("action.ok", "OK")
        // "Welcome to ARMSX1 setup!": the part before the app's name (English lives in its code).
        val welcome = tx.t("setup.welcome.heading", "Welcome to").substringBefore("ARMSX").trim().ifEmpty { "Welcome to" }
        val appData = tx.t("setup.step.appData.title", "App Data Folder")
        val biosPage = tx.t("setup.page.bios.title", "Select your BIOS")
        val biosSelected = tx.t("setup.status.biosSelected", "BIOS selected")
        val useBios = tx.t("setup.bios.useSelected", "Use Selected BIOS")
        val firmwarePage = tx.t("setup.page.bios.title", "Install PS3 firmware")
        val firmwareDone = tx.t("setup.status.installed", "Firmware installed")
        val romsPage = tx.t("setup.page.roms.title", "Select ROMs folder")
        val driverPage = tx.t("setup.page.driver.title", "GPU driver")
        val driverDone = listOf(tx.t("setup.driver.installed", "Installed."), tx.t("setup.driver.failed", "The download didn't"), "Couldn't")
        val biosErrors = BIOS_ERRORS + tx.t("setup.bios.error.noneFound", "No valid PS2 BIOS")
        fun shown() = screen.find(next) ?: screen.find(letsGo) ?: screen.armsxMenu(tx)
        screen.wait(20_000) { screen.declineDriverOffer(tx); shown() } ?: throw GuidedSetupStopped("the setup did not show")
        // The library's texts are read below: not while the driver offer hides them.
        if (screen.declineDriverOffer(tx)) screen.wait(5_000) { shown() }
        var again = false
        if (screen.find(next) == null && screen.find(letsGo) == null) {
            // Set up before but with no games folder: its "Setup" button opens the same pages again.
            again = !screen.has(tx.t("games.empty.noFolders.title", "No ROMs folders configured"))
            // Set up before (by the user or an earlier run) and the folder is granted: only its settings are left to apply.
            if (again && !addGames) { trace("$pkg already set up"); return false }
            // "No ROMs folders configured" also shows while its games cache is empty (right after a setup,
            // until its own refresh): the folder is in its prefs, so the pages would change nothing.
            if (gamesListed) { trace("$pkg already set up, games cache empty"); return false }
            val setupRow = tx.t("games.overflow.setup", "Setup / Change Folders")
            suspend fun pages() = screen.wait(10_000) { screen.declineDriverOffer(tx); screen.find(next) ?: screen.find(letsGo) } != null
            if (again) reopenSetup(tx) else screen.click(tx.t("games.toolbar.setup", "Setup"))
            // A press the driver offer took is made once more: the row again where it still shows, else from the drawer.
            if (!pages()) {
                if (!again) screen.click(tx.t("games.toolbar.setup", "Setup"))
                else screen.findWhere { setupRow in it }?.let(screen::click) ?: reopenSetup(tx)
                // The pages could not be reached: the user adds the folder by hand.
                if (!pages()) throw AlreadySetUp("the setup did not show")
            }
        }
        // Pages opened again keep their data folder and driver: only the games folder is added.
        var dataDone = again
        var biosDone = false
        var gamesDone = false
        var driverSet = again
        // Seconds in a row with no page we know: the setup is gone (a page changing, a driver
        // installing, a slow device, all show nothing for a moment).
        var idle = 0
        repeat(80) {
            delay(900)
            // An error dialog (a folder or file it could not use): stop, the user takes over.
            screen.findWhere { l -> biosErrors.any { l.startsWith(it) } }?.let { screen.click(ok); throw GuidedSetupStopped("no usable BIOS in $bios") }
            when {
                // Over the library, before the pages show or after they close: not a page gone.
                screen.declineDriverOffer(tx) -> {}
                screen.has(tx.t("setup.restart.now", "Restart now")) -> screen.click(tx.t("setup.restart.now", "Restart now"))
                // The welcome page lists the steps by name ("App Data Folder"...): just go on.
                screen.findWhere { it.startsWith(welcome) } != null -> screen.click(next)
                screen.has(letsGo) -> {
                    onStep("finish")
                    screen.click(letsGo)
                    // ARMSX2 (3.0.5 and later) asks first when the folder picked is not the one in use and that one holds
                    // data. Its copy keeps the old folder but moves files that differ in the new one aside; skipping leaves
                    // the old data out of sight. Neither is the guide's to choose: the person answers, then it goes on.
                    val copyAsk = tx.t(COPY_ASK.first, COPY_ASK.second)
                    val working = tx.t(COPY_WORKING.first, COPY_WORKING.second)
                    screen.wait(20_000) { if (screen.has(copyAsk)) Unit else if (screen.has(letsGo) || screen.has(next)) null else Unit }
                    if (screen.has(copyAsk)) {
                        onStep("copy")
                        screen.wait(30 * 60_000L) { if (screen.has(copyAsk) || screen.has(working)) null else Unit }
                        // Cancelled, unanswered, or an error it shows (no space, a conflict): the folder stays as it was.
                        if (screen.has(letsGo) || screen.has(copyAsk)) throw GuidedSetupStopped("ARMSX2 kept its data folder")
                        onStep("finish")
                    }
                    return true
                }
                screen.has(appData) && !dataDone -> {
                    if (data != null) {
                        onStep("data")
                        val custom = screen.findScrolling(tx.t("setup.storageChooser.customShort", "Custom folder")) ?: throw GuidedSetupStopped("no 'Custom folder'")
                        screen.click(custom)
                        picker.pick(data)
                    }
                    dataDone = true
                    screen.click(next)
                }
                screen.has(biosPage) && bios != null && !biosDone -> {
                    onStep("bios")
                    if (!screen.has(biosSelected)) {
                        (screen.find(tx.t("setup.bios.selectTitle", "Select BIOS")) ?: screen.find(tx.t("setup.button.pickBiosFolder", "Pick BIOS Folder")))?.let(screen::click)
                            ?: throw GuidedSetupStopped("no BIOS button")
                        picker.pick(bios)
                        val several = tx.t("setup.bios.multipleFound", "BIOS files ready")
                        screen.wait(15_000) { screen.find(useBios) ?: screen.find(biosSelected) ?: screen.findWhere { several in it } }
                        // ARMSX2 asks to confirm the one it suggests; ARMSX1 just takes it.
                        screen.click(useBios)
                    }
                    biosDone = true
                    delay(600)
                    screen.click(next)
                }
                firmware != null && screen.has(firmwarePage) && !biosDone -> {
                    onStep("firmware")
                    if (!screen.has(firmwareDone)) {
                        // The page title says the same: press the card that can be pressed.
                        if (!screen.click(tx.t("setup.bios.selectTitle", "Install PS3 firmware"))) throw GuidedSetupStopped("no firmware button")
                        browseTo(firmware)
                        // Unpacking the PUP and compiling the system modules takes minutes. Every failure (bad file,
                        // core not loaded, CPU not supported) is a dialog, and only that dialog has an OK here.
                        screen.waitIn(pkg, "ARMSX3", 15 * 60_000L) { screen.find(firmwareDone) ?: screen.find(ok) }
                        if (!screen.has(firmwareDone)) { screen.click(ok); throw GuidedSetupStopped("the firmware did not install") }
                    }
                    biosDone = true
                    screen.click(next)
                }
                screen.has(romsPage) && !gamesDone -> {
                    onStep("games")
                    // Listed already ("disk / ROMs/ps3") from an earlier run: nothing to add.
                    // shortcut: matches the folder's last two path parts, enough for Bolts' ROMs/<system>.
                    val listed = games.trimEnd('/').split('/').takeLast(2).joinToString("/")
                    if (screen.findWhere { it.endsWith(" / $listed") } == null) {
                        listOf(tx.t("setup.button.addFolder", "Add Folder"), tx.t("setup.button.pickRomsFolder", "Pick ROMs Folder"),
                            tx.t("setup.button.selectFolder", "Select Folder"), tx.t("setup.button.addAnotherFolder", "Add Another Folder"))
                            .firstNotNullOfOrNull { screen.find(it) }?.let(screen::click) ?: throw GuidedSetupStopped("no games folder button")
                        picker.pick(games)
                    }
                    gamesDone = true
                    delay(800)
                    screen.click(next)
                }
                screen.has(driverPage) && !driverSet -> {
                    onStep("driver")
                    if (screen.click(tx.t("setup.driver.download", "Download and install"))) {
                        // Installed, or it could not be fetched: either way setup goes on.
                        screen.wait(180_000) { screen.findWhere { l -> driverDone.any { l.startsWith(it) } } }
                    }
                    driverSet = true
                    screen.click(next)
                }
                screen.has(next) -> screen.click(next)
                else -> if (++idle >= 6) return true else return@repeat
            }
            idle = 0
        }
        throw GuidedSetupStopped("setup did not finish")
    }

    /** With games folders set, the toolbar has no "Setup": the drawer (☰) has it, or Settings › App. */
    private suspend fun reopenSetup(tx: AppTexts) {
        val setup = tx.t("games.overflow.setup", "Setup / Change Folders")
        val offer = { screen.declineDriverOffer(tx); Unit }
        suspend fun row() = screen.findScrolling(setup, each = offer) ?: screen.findWhere { setup in it }
        // Scrolled only once the drawer shows its entry: the list is then the drawer, not the library behind.
        screen.openArmsxDrawer(tx) ?: throw AlreadySetUp("no '$setup' in the menu")
        row()?.let { screen.click(it); return }
        // From the open drawer to Settings › App; a press the offer took is made once more.
        val app = (1..2).firstNotNullOfOrNull {
            screen.openArmsxDrawer(tx)?.let(screen::click)
            screen.wait(8_000) { offer(); screen.find(tx.t("tab.app", "App")) }
        } ?: throw AlreadySetUp("no '$setup' in the menu")
        screen.click(app)
        delay(800)
        screen.click(row() ?: throw AlreadySetUp("no '$setup' in Settings"))
    }

    /**
     * ARMSX3's own file browser (it opens in Downloads): up with "..", or a volume button where ".."
     * stops, then down folder by folder to [path], which it installs when pressed.
     */
    private suspend fun browseTo(path: String) {
        val volume = if (path.startsWith(INTERNAL)) INTERNAL else path.split('/').take(3).joinToString("/")
        val target = path.substringBeforeLast('/')
        repeat(20) {
            val here = screen.wait(8_000) { screen.findWhere { it.startsWith("/storage/") } }?.text?.toString()
                ?: throw GuidedSetupStopped("ARMSX3's file browser did not open")
            val next = when {
                here == target -> path.substringAfterLast('/')
                target.startsWith("$here/") -> target.removePrefix("$here/").substringBefore('/')
                screen.has("..") -> ".."
                else -> if (volume == INTERNAL) "Internal" else volume.substringAfterLast('/')
            }
            val node = screen.findScrolling(next, tries = 30) ?: throw GuidedSetupStopped("no '$next' in ARMSX3's file browser")
            screen.click(node)
            if (next == path.substringAfterLast('/')) return
            screen.wait(5_000) { screen.findWhere { it.startsWith("/storage/") && it != here } }
        }
        throw GuidedSetupStopped("could not reach $path")
    }

    companion object {
        private const val INTERNAL = "/storage/emulated/0"

        /**
         * A drawer's entry: [shown] when the drawer is open already, else up to three times [press] its menu button and
         * [await] the entry (a busy library or the driver offer can take a press).
         */
        internal suspend fun <T : Any> drawerEntry(shown: () -> T?, press: suspend () -> Unit, await: suspend () -> T?): T? {
            repeat(3) {
                shown()?.let { return it }
                press()
                await()?.let { return it }
            }
            return null
        }

        private val BIOS_ERRORS = listOf("No PlayStation 2 BIOS files", "No valid PS2 BIOS", "No recognized PS1 BIOS", "The selected file is not a valid PlayStation")

        /** ARMSX2's question before it changes its data folder (key and English text from its I18n.kt). */
        internal val COPY_ASK = "setup.copy.title" to "Copy your data to the new folder?"
        internal val COPY_WORKING = "setup.copy.working" to "Preparing the new data folder…"
    }
}
