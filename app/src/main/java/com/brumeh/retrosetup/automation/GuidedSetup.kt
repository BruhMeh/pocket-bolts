package com.brumeh.retrosetup.automation

import android.content.Context
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings
import kotlinx.coroutines.delay

/** A step of a guided setup failed: the user finishes it by hand with the written steps. */
class GuidedSetupStopped(step: String) : Exception(step)

/**
 * The system folder picker (DocumentsUI, ACTION_OPEN_DOCUMENT_TREE), driven by its texts: open the
 * roots drawer, pick the volume, walk the folders, "Use this folder", "Allow".
 */
class FolderPicker(private val context: Context, private val screen: Screen) {
    /** Names the picker may show for the volume holding [path] (best first), and the folders below it. */
    fun target(path: String): Pair<List<String>, List<String>> {
        val volume = context.getSystemService(StorageManager::class.java).storageVolumes
            .filter { v -> v.directory?.path?.let { path.startsWith(it) } == true }
            .maxByOrNull { it.directory!!.path.length } ?: error("no volume for $path")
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

    suspend fun pick(path: String) {
        val (roots, folders) = target(path)
        screen.wait { screen.find("Use this folder") ?: screen.find("Show roots") } ?: throw GuidedSetupStopped("folder picker did not open")
        screen.click("Show roots")
        delay(600)
        // Exactly one of the names, or a shown name the device name ends with ("AYANEO Pocket AIR Mini").
        // Only in the drawer's list (roots_list): the path bar may show the same volume name.
        val root = screen.wait(8_000) {
            roots.firstNotNullOfOrNull { screen.findIn("roots_list", it) }
                ?: screen.findWhereIn("roots_list") { l -> roots.any { it.endsWith(l, ignoreCase = true) && l.length >= 3 } }
        }
        root?.let(screen::click) ?: throw GuidedSetupStopped("no '${roots.first()}' in the folder picker")
        delay(900)
        for (folder in folders) {
            // Only the folder list (dir_list): the path bar holds the parents' names too.
            // A big folder (ROMs on an SD card) takes a moment to list.
            screen.wait(6_000) { screen.findIn("dir_list", folder) ?: screen.findWhereIn("dir_list") { true } }
            val node = screen.findInScrolling("dir_list", folder) ?: throw GuidedSetupStopped("no folder '$folder'")
            screen.click(node)
            delay(900)
        }
        screen.wait(8_000) { screen.find("Use this folder") }?.let(screen::click) ?: throw GuidedSetupStopped("no 'Use this folder'")
        screen.wait(8_000) { screen.find("Allow") }?.let(screen::click) ?: throw GuidedSetupStopped("no 'Allow'")
        screen.wait(8_000) { if (screen.has("Use this folder")) null else Unit }
        delay(800)
    }
}

/**
 * The first setup of ARMSX1, ARMSX2 or ARMSX3 (one shared frontend), done for the user: data in
 * [data] (its "Custom folder"; null keeps Internal), the BIOS from the folder [bios], ARMSX3's
 * firmware from the file [firmware], games from [games], the GPU driver it offers. Texts are the
 * apps' English ones (their I18n.kt); a page that does not look as expected stops the run with
 * [GuidedSetupStopped].
 */
class ArmsxGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(pkg: String, games: String, data: String? = null, bios: String? = null, firmware: String? = null) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: throw GuidedSetupStopped("$pkg is not installed")
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        screen.wait(20_000) { screen.find("Next") ?: screen.find("Let's Go") } ?: throw GuidedSetupStopped("the setup did not show (already set up?)")
        var dataDone = false
        var biosDone = false
        var gamesDone = false
        var driverDone = false
        repeat(40) {
            delay(900)
            // An error dialog (a folder or file it could not use): stop, the user takes over.
            screen.findWhere { l -> BIOS_ERRORS.any { l.startsWith(it) } }?.let { screen.click("OK"); throw GuidedSetupStopped("no usable BIOS in $bios") }
            screen.findWhere { l -> "could not be installed" in l || l.startsWith("The emulator core did not load") }?.let { screen.click("OK"); throw GuidedSetupStopped("the firmware did not install") }
            when {
                screen.has("Restart now") -> screen.click("Restart now")
                // The welcome page lists the steps by name ("App Data Folder"...): just go on.
                screen.has("Welcome to", prefix = true) -> screen.click("Next")
                screen.has("Let's Go") -> {
                    onStep("finish")
                    screen.click("Let's Go")
                    screen.wait(20_000) { if (screen.has("Let's Go") || screen.has("Next")) null else Unit }
                    return
                }
                screen.has("App Data Folder") && !dataDone -> {
                    if (data != null) {
                        onStep("data")
                        val custom = screen.findScrolling("Custom folder") ?: throw GuidedSetupStopped("no 'Custom folder'")
                        screen.click(custom)
                        picker.pick(data)
                    }
                    dataDone = true
                    screen.click("Next")
                }
                screen.has("Select your BIOS") && bios != null && !biosDone -> {
                    onStep("bios")
                    if (!screen.has("BIOS selected")) {
                        (screen.find("Select BIOS") ?: screen.find("Pick BIOS Folder"))?.let(screen::click) ?: throw GuidedSetupStopped("no BIOS button")
                        picker.pick(bios)
                        screen.wait(15_000) { screen.find("Use Selected BIOS") ?: screen.find("BIOS selected") ?: screen.find("BIOS files ready", prefix = true) }
                        // ARMSX2 asks to confirm the one it suggests; ARMSX1 just takes it.
                        screen.click("Use Selected BIOS")
                    }
                    biosDone = true
                    delay(600)
                    screen.click("Next")
                }
                screen.has("Install PS3 firmware") && firmware != null && !biosDone -> {
                    onStep("firmware")
                    if (!screen.has("Firmware installed")) {
                        // The page title says the same: press the card that can be pressed.
                        if (!screen.click("Install PS3 firmware")) throw GuidedSetupStopped("no firmware button")
                        browseTo(firmware)
                        // Unpacking the PUP and compiling the system modules takes minutes.
                        screen.wait(15 * 60_000L) { screen.find("Firmware installed") ?: screen.findWhere { "could not be installed" in it } }
                        if (!screen.has("Firmware installed")) throw GuidedSetupStopped("the firmware did not install")
                    }
                    biosDone = true
                    screen.click("Next")
                }
                screen.has("Select ROMs folder") && !gamesDone -> {
                    onStep("games")
                    (screen.find("Add Folder") ?: screen.find("Pick ROMs Folder") ?: screen.find("Select Folder"))?.let(screen::click) ?: throw GuidedSetupStopped("no games folder button")
                    picker.pick(games)
                    gamesDone = true
                    delay(800)
                    screen.click("Next")
                }
                screen.has("GPU driver") && !driverDone -> {
                    onStep("driver")
                    if (screen.click("Download and install")) {
                        // Installed, or it could not be fetched: either way setup goes on.
                        screen.wait(180_000) { screen.find("Installed.", prefix = true) ?: screen.find("Couldn't", prefix = true) ?: screen.find("The download didn't", prefix = true) }
                    }
                    driverDone = true
                    screen.click("Next")
                }
                screen.has("Next") -> screen.click("Next")
                else -> return
            }
        }
        throw GuidedSetupStopped("setup did not finish")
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

    private companion object {
        const val INTERNAL = "/storage/emulated/0"
        val BIOS_ERRORS = listOf("No PlayStation 2 BIOS files", "No valid PS2 BIOS", "No recognized PS1 BIOS", "The selected file is not a valid PlayStation")
    }
}
