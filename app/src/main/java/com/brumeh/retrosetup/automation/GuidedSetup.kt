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
            Settings.Secure.getString(context.contentResolver, "bluetooth_name"),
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
 * ARMSX2's first setup, done for the user: data in [data] (its "Custom folder"), BIOS from [bios],
 * games from [games], the GPU driver it offers. Texts are ARMSX2's English ones (its I18n.kt);
 * any page that does not look as expected stops the run with [GuidedSetupStopped].
 */
class Armsx2Guide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(data: String, bios: String, games: String) {
        val launch = context.packageManager.getLaunchIntentForPackage("com.armsx2") ?: throw GuidedSetupStopped("ARMSX2 is not installed")
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        screen.wait(20_000) { screen.find("Next") ?: screen.find("Let's Go") } ?: throw GuidedSetupStopped("ARMSX2's setup did not show (already set up?)")
        var dataDone = false
        var biosDone = false
        var gamesDone = false
        var driverDone = false
        repeat(40) {
            delay(900)
            // An error dialog from ARMSX2 (a folder it could not use): stop, the user takes over.
            screen.find("No PlayStation 2 BIOS files", prefix = true)?.let { screen.click("OK"); throw GuidedSetupStopped("no PS2 BIOS in $bios") }
            screen.find("No valid PS2 BIOS", prefix = true)?.let { screen.click("OK"); throw GuidedSetupStopped("no PS2 BIOS in $bios") }
            when {
                screen.has("Restart now") -> screen.click("Restart now")
                // The welcome page lists the steps by name ("App Data Folder"...): just go on.
                screen.has("Welcome to ARMSX2 setup!") -> screen.click("Next")
                screen.has("Let's Go") -> {
                    onStep("Let's Go")
                    screen.click("Let's Go")
                    screen.wait(20_000) { if (screen.has("Let's Go") || screen.has("Next")) null else Unit }
                    return
                }
                screen.has("App Data Folder") && !dataDone -> {
                    onStep("data")
                    val custom = screen.findScrolling("Custom folder") ?: throw GuidedSetupStopped("no 'Custom folder'")
                    screen.click(custom)
                    picker.pick(data)
                    dataDone = true
                    screen.click("Next")
                }
                screen.has("Select your BIOS") && !biosDone -> {
                    onStep("bios")
                    (screen.find("Select BIOS") ?: screen.find("Pick BIOS Folder"))?.let(screen::click) ?: throw GuidedSetupStopped("no BIOS button")
                    picker.pick(bios)
                    screen.wait(15_000) { screen.find("Use Selected BIOS") ?: screen.find("BIOS selected") ?: screen.find("BIOS files ready", prefix = true) }
                    screen.click("Use Selected BIOS")
                    biosDone = true
                    delay(600)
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
}
