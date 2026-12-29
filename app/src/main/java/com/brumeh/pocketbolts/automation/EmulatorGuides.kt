package com.brumeh.pocketbolts.automation

import android.content.Context
import android.content.Intent
import com.brumeh.pocketbolts.emulators.Joey64
import kotlinx.coroutines.delay

/** One line per guide decision in logcat (tag BoltsGuide), to see where a run went. */
internal fun trace(msg: String) { android.util.Log.d("BoltsGuide", msg) }

/** Opens [pkg] from its launcher entry. */
internal fun launch(context: Context, pkg: String) {
    val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: throw GuidedSetupStopped("$pkg is not installed")
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Dolphin's first open: its usage statistics question answered No (Bolts never opts the user in),
 * then each game folder added with "Add Games" (button_add_directory) through the system picker,
 * closing the notice an empty folder brings up.
 * Read by view ids, so the device language does not matter.
 */
class DolphinGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(folders: List<String>) {
        launch(context, PKG)
        screen.wait(20_000) { screen.findId(ADD) ?: screen.findId("alertTitle") } ?: throw GuidedSetupStopped("Dolphin did not open")
        // The question comes a moment after the library shows: give it time.
        delay(2_500)
        for (folder in folders) {
            onStep("games")
            val add = screen.wait(10_000) { closeDialog() ?: screen.findId(ADD) } ?: throw GuidedSetupStopped("no 'Add Games' in Dolphin")
            screen.click(add)
            picker.pick(folder)
            // Dolphin scans the folder it was given before it shows the button again.
            delay(1_500)
        }
        // An empty last folder leaves its notice up: close it too.
        screen.wait(5_000) { closeDialog() ?: screen.findId(ADD) }
    }

    /**
     * A dialog over the library, when it is up: the usage statistics question (Yes/No) answered
     * No, and a notice with only OK closed, such as "No compatible files were found" after an
     * empty games folder (the folder is added all the same). Null so a wait goes on.
     */
    private fun closeDialog(): android.view.accessibility.AccessibilityNodeInfo? {
        (screen.findId("button2") ?: screen.findId("button1"))?.let(screen::click)
        return null
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val ADD = "button_add_directory"
    }
}

/**
 * Azahar's setup wizard: Get started, the permissions page passed (Bolts grants file and
 * notification access beforehand, so no warning asks to skip them), then the data folders page:
 * the user folder (required) and the games folder through the system picker, then on to the end.
 * Its buttons are named after their strings ("<pkg>:string/games"), so the language does not matter.
 * [pkg]: official Azahar, or a fork with the same wizard under its own package (Azahar RF).
 */
class AzaharGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit, private val pkg: String = PKG) {
    private val picker = FolderPicker(context, screen)

    /**
     * The wizard, then Auto-Map Controller (Options, Settings, Gamepad): its dialog waits for the
     * button in the east position, which tells it the layout; [pressEast] sends that key (Xbox
     * layout: BUTTON_B). An injected key has no device, so Azahar takes the D-pad as a hat, as on
     * AYANEO pads.
     */
    suspend fun run(user: String, games: String?, pressEast: (suspend () -> Unit)?) {
        wizard(user, games)
        if (pressEast != null) autoMap(pressEast)
    }

    private suspend fun autoMap(pressEast: suspend () -> Unit) {
        onStep("controls")
        val tx = AppTexts.resources(context, pkg, listOf("grid_menu_core_settings", "preferences_controls", "controller_auto_map"))
        screen.wait(10_000) { screen.findId("homeSettingsFragment") }?.let(screen::click) ?: throw GuidedSetupStopped("no Options in Azahar")
        for ((key, en) in listOf("grid_menu_core_settings" to "Settings", "preferences_controls" to "Gamepad", "controller_auto_map" to "Auto-Map Controller")) {
            val item = screen.wait(8_000) { screen.find(tx.t(key, en)) } ?: throw GuidedSetupStopped("no '${tx.t(key, en)}' in Azahar")
            screen.click(item)
            delay(900)
        }
        screen.wait(8_000) { screen.findId("image_face_buttons") } ?: throw GuidedSetupStopped("Azahar's Auto-Map did not open")
        pressEast()
        screen.wait(8_000) { if (screen.findId("image_face_buttons") != null) null else Unit } ?: throw GuidedSetupStopped("Azahar's Auto-Map took no button")
    }

    private suspend fun wizard(user: String, games: String?) {
        launch(context, pkg)
        screen.wait(20_000) { screen.findId("get_started") ?: screen.findId("button_next") } ?: throw AlreadySetUp("Azahar's setup did not show")
        var userDone = false
        var gamesDone = games == null
        var idle = 0
        repeat(30) {
            delay(900)
            when {
                screen.findId("get_started") != null -> screen.findId("get_started")?.let(screen::click)
                !userDone && screen.findId("select_citra_user_folder") != null -> {
                    onStep("data")
                    screen.click(screen.findId("select_citra_user_folder")!!)
                    picker.pick(user)
                    userDone = true
                }
                !gamesDone && screen.findId("games") != null && screen.findId("select_citra_user_folder") != null -> {
                    onStep("games")
                    screen.click(screen.findId("games")!!)
                    picker.pick(games!!)
                    gamesDone = true
                }
                // A warning about something it could not get (a permission): go on without it.
                screen.findId("alertTitle") != null -> screen.findId("button1")?.let(screen::click)
                screen.findId("button_next") != null -> screen.findId("button_next")?.let(screen::click)
                // The last page ("Done") has Continue instead of Next.
                screen.findId("text_continue") != null -> screen.findId("text_continue")?.let(screen::click)
                screen.findId("setup_root") == null -> if (++idle >= 4) return else return@repeat
            }
            idle = 0
        }
        throw GuidedSetupStopped("Azahar's setup did not finish")
    }

    private companion object {
        const val PKG = "org.azahar_emu.azahar"
    }
}

/**
 * Cemu's games folder: ⋮ (its only Button on the library screen), Settings, General settings,
 * Add game path, + (the last Button on Game paths), then the system picker. Cemu writes the path when it leaves the screen. Its menu
 * texts are English in its code (no translations), so they are matched as they are.
 */
class CemuGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(games: String) {
        launch(context, "info.cemu.cemu")
        screen.wait(20_000) { screen.find("Search games") } ?: throw GuidedSetupStopped("Cemu did not open")
        onStep("games")
        screen.findClass("android.widget.Button")?.let(screen::click) ?: throw GuidedSetupStopped("no menu in Cemu")
        for (item in listOf("Settings", "General settings", "Add game path")) {
            val node = screen.wait(8_000) { screen.find(item) } ?: throw GuidedSetupStopped("no '$item' in Cemu")
            screen.click(node)
            delay(900)
        }
        screen.wait(8_000) { screen.find("Game paths") } ?: throw GuidedSetupStopped("no 'Game paths' in Cemu")
        screen.findClass("android.widget.Button", last = true)?.let(screen::click) ?: throw GuidedSetupStopped("no + in Cemu")
        picker.pick(games)
        delay(1_000)
    }
}

/**
 * Eden's setup wizard (same family as Azahar's): notification access granted beforehand, then on its
 * data page the keys file, the firmware zip and the games folder through the system picker, each
 * result dialog closed, then on to the end. Buttons by their string names, so any language.
 */
class EdenGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    /** False when Eden refused the firmware zip; the rest is set up all the same. */
    suspend fun run(keys: String, firmware: String?, games: String?): Boolean {
        launch(context, PKG)
        screen.wait(20_000) { screen.findId("get_started") ?: screen.findId("button_next") } ?: throw GuidedSetupStopped("Eden's setup did not show (already set up?)")
        var keysDone = false
        var firmwareDone = firmware == null
        var firmwareOk = true
        var gamesDone = games == null
        var idle = 0
        repeat(40) {
            delay(900)
            trace("eden: keys=${screen.findId("keys") != null} next=${screen.findId("button_next") != null} alert=${screen.findId("alertTitle") != null} msg=${screen.findId("message") != null} setup=${screen.findId("setup_root") != null} start=${screen.findId("get_started") != null} on=${screen.packages()}")
            when {
                // A result ("keys installed", "firmware installed") or a warning: acknowledge it.
                screen.findId("alertTitle") != null || screen.findId("message") != null -> screen.findId("button1")?.let(screen::click)
                screen.findId("get_started") != null -> screen.findId("get_started")?.let(screen::click)
                !keysDone && screen.findId("keys") != null -> {
                    onStep("bios")
                    screen.click(screen.findId("keys")!!)
                    picker.open(keys)
                    keysDone = true
                }
                !firmwareDone && screen.findId("firmware") != null -> {
                    onStep("switch_firmware")
                    screen.click(screen.findId("firmware")!!)
                    picker.open(firmware!!)
                    val watch = EdenFirmwareWatch()
                    val result = screen.waitIn(PKG, "Eden", 5 * 60_000L) {
                        watch.look(dialog = screen.findId("progress_bar") != null || screen.findId("alertTitle") != null, ok = screen.findId("button1") != null)
                    }
                    trace("eden: firmware installed=$result")
                    firmwareOk = result != false
                    firmwareDone = true
                }
                !gamesDone && screen.findId("games") != null -> {
                    onStep("games")
                    screen.click(screen.findId("games")!!)
                    picker.pick(games!!)
                    gamesDone = true
                }
                screen.findId("button_next") != null -> screen.findId("button_next")?.let(screen::click)
                screen.findId("text_continue") != null -> screen.findId("text_continue")?.let(screen::click)
                screen.findId("setup_root") == null -> if (++idle >= 4) return firmwareOk else return@repeat
            }
            idle = 0
        }
        throw GuidedSetupStopped("Eden's setup did not finish")
    }

    private companion object {
        const val PKG = "dev.eden.eden_emulator"
    }
}

/**
 * Tells when Eden's firmware install ended, one look at the screen every 250 ms. Eden shows a
 * progress dialog with no button and closes it: a toast follows, or a dialog with OK when the zip
 * was refused. An install that failed on an error also ends in a toast, so it reads as installed.
 */
internal class EdenFirmwareWatch {
    private var seen = false
    private var quiet = 0

    /** True: ended. False: refused. Null: look again. */
    fun look(dialog: Boolean, ok: Boolean): Boolean? {
        if (ok) return false
        if (dialog) { seen = true; quiet = 0; return null }
        // 1 s without it, as the refusal opens just after the progress closes; 5 s if it never showed (a fast install).
        return if (++quiet >= if (seen) 4 else 20) true else null
    }
}

/**
 * WatermelonDS (melonDS): "Set ROM directory" (buttonAction) on its empty library, then the picker.
 * With [writeMirror] (no root) its settings come in through its settings mirror: Bolts writes
 * melonDualDS.opts into the ROM folder, then Settings, System, "Save internal config as a file"
 * finds it and asks to restore it: Restore. Texts from its own resources.
 */
class WatermelonGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    /** False when WatermelonDS opened with its ROM folder already set: nothing to pick. */
    suspend fun run(games: String, writeMirror: (suspend () -> Unit)?): Boolean {
        launch(context, PKG)
        val set = screen.wait(20_000) { screen.findId("buttonAction") }
        if (set == null) {
            if (PKG !in screen.packages()) throw GuidedSetupStopped("WatermelonDS did not open")
            trace("WatermelonDS has its ROM folder already")
        } else {
            onStep("games")
            screen.click(set)
            picker.pick(games)
            delay(1_000)
        }
        if (writeMirror != null) restoreMirror(writeMirror)
        return set != null
    }

    private suspend fun restoreMirror(writeMirror: suspend () -> Unit) {
        onStep("finish")
        writeMirror()
        val tx = AppTexts.resources(context, PKG, listOf("settings", "category_system", "save_internal_config_as_file", "abc_action_menu_overflow_description"))
        // Settings sits in the toolbar, or under its overflow menu.
        val settings = screen.wait(10_000) {
            screen.findId("action_settings") ?: screen.find(tx.t("settings", "Settings")) ?: run {
                screen.find(tx.t("abc_action_menu_overflow_description", "More options"))?.let(screen::click)
                null
            }
        } ?: throw GuidedSetupStopped("no Settings in WatermelonDS")
        screen.click(settings)
        val system = screen.wait(8_000) { screen.find(tx.t("category_system", "System")) } ?: throw GuidedSetupStopped("no System in WatermelonDS")
        screen.click(system)
        val mirror = screen.wait(8_000) { screen.find(tx.t("save_internal_config_as_file", "Save internal config as a file")) }
            ?: screen.findScrolling(tx.t("save_internal_config_as_file", "Save internal config as a file"), tries = 10)
            ?: throw GuidedSetupStopped("no 'Save internal config as a file' in WatermelonDS")
        screen.click(mirror)
        // "Previous settings detected": Restore (the positive button).
        val restore = screen.wait(8_000) { screen.findId("button1") } ?: throw GuidedSetupStopped("WatermelonDS did not offer the settings")
        screen.click(restore)
        delay(1_000)
    }

    private companion object {
        const val PKG = "me.magnum.melondualds"
    }
}

/**
 * SeedlessDS: "Add folder" in its library bar, then the system picker. Then its touch buttons, shown
 * over the game since 1.0.4: Settings, On-screen controls, "Hide all when a gamepad is connected".
 * Texts from its own resources.
 */
class SeedlessGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(games: String) {
        launch(context, PKG)
        val tx = AppTexts.resources(context, PKG, listOf("library_add_folder", "common_settings", "settings_on_screen_controls", "common_back") + HIDE_PRESSES.map { it.first })
        val addFolder = tx.t("library_add_folder", "Add folder")
        val add = screen.wait(20_000) { screen.find(addFolder) } ?: throw GuidedSetupStopped("no 'Add folder' in SeedlessDS")
        onStep("games")
        screen.click(add)
        picker.pick(games)
        delay(1_000)
        onStep("finish")
        hideTouchButtons(tx, addFolder)
    }

    private suspend fun hideTouchButtons(tx: AppTexts, addFolder: String) {
        val settings = tx.t("common_settings", "Settings")
        screen.wait(10_000) { screen.find(addFolder)?.let { screen.find(settings) } } ?: throw GuidedSetupStopped("no Settings in SeedlessDS")
        screen.click(settings)
        val controls = tx.t("settings_on_screen_controls", "On-screen controls")
        screen.wait(8_000) { screen.find(controls) } ?: screen.findScrolling(controls) ?: throw GuidedSetupStopped("no 'On-screen controls' in SeedlessDS")
        screen.click(controls)
        val (mapped, all) = HIDE_PRESSES.map { (key, en) -> tx.t(key, en) }
        screen.wait(8_000) { screen.find(all) } ?: throw GuidedSetupStopped("no 'Hide all when a gamepad is connected' in SeedlessDS")
        // Up to 1.0.3 the other switch is on another page, and this one is on by default.
        if (screen.findScrolling(mapped) != null) for (label in listOf(mapped, all)) {
            if (!screen.click(label)) throw GuidedSetupStopped("SeedlessDS did not take '$label'")
            // The second switch must see the first one's change.
            delay(1_000)
        } else trace("SeedlessDS hides its buttons by default")
        // It saves on the way out of Settings, not at each switch.
        val back = tx.t("common_back", "Back")
        repeat(2) {
            screen.click(back)
            delay(1_000)
        }
        screen.wait(8_000) { screen.find(addFolder) } ?: throw GuidedSetupStopped("SeedlessDS did not save its settings")
        delay(1_000)
    }

    internal companion object {
        const val PKG = "com.seedlessds.app"

        /**
         * The switches to press, in order (its string name, the English text). They show no on or off to
         * accessibility, so "Hide all" can't be read first. But each turns the other off: pressing "Hide
         * already-mapped" leaves "Hide all" off whatever it was, and the next press turns it on.
         * shortcut: holds while SeedlessDS keeps the two exclusive (1.0.4); recheck when that page changes.
         */
        val HIDE_PRESSES = listOf(
            "settings_hide_already_mapped_buttons" to "Hide already-mapped buttons and actions when a gamepad is connected",
            "settings_hide_when_a_gamepad_is_connected" to "Hide all when a gamepad is connected",
        )
    }
}

/**
 * Joey64's first run (Compose, so read by its own texts): Choose ROMs folder and the N64 folder, Use
 * this folder; Choose folder and its data folder, Continue once its data is there; Skip the import
 * from another emulator and RetroAchievements; Player 1 for the device's own pad when Joey64 takes it for a new controller;
 * Later to its own update question (Bolts updates it); No thanks to reports. Joey64 adds only a folder that
 * has N64 games: an empty one stops the run with [noGames].
 */
class Joey64Guide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    /** What is left for the person after the run, as a stop reason: Send reports still on, or a New controller window still open. */
    var left: String? = null
        private set

    /** False when Joey64 opened past its first run with nothing to answer; a New controller window or reports question left open is answered. */
    suspend fun run(games: String, data: String, noGames: () -> Nothing): Boolean {
        launch(context, Joey64.PKG)
        val tx = AppTexts.resources(context, Joey64.PKG, TEXTS.keys.toList())
        fun t(key: String) = tx.t(key, TEXTS.getValue(key))
        val first = screen.wait(20_000) { screen.find(t("firstrun_choose")) ?: newPad(::t) ?: screen.find(t("reports_no_thanks")) }
        val choose = screen.find(t("firstrun_choose"))
            ?: if (first != null || Joey64.PKG in screen.packages()) { trace("Joey64 was set up before"); return finish(::t, before = true) } else throw GuidedSetupStopped("Joey64 did not open")
        onStep("games")
        screen.click(choose)
        picker.pick(games)
        val use = screen.wait(20_000) { screen.find(t("firstrun_use")) ?: screen.find(t("firstrun_none")) } ?: throw GuidedSetupStopped("no '${t("firstrun_use")}' in Joey64")
        if (screen.find(t("firstrun_none")) != null) noGames()
        screen.click(use)
        onStep("data")
        val folder = screen.wait(10_000) { screen.find(t("datafolder_choose")) } ?: throw GuidedSetupStopped("no '${t("datafolder_choose")}' in Joey64")
        screen.click(folder)
        picker.pick(data)
        // Moving its data first, then the folder it uses.
        val next = screen.wait(60_000) { screen.find(t("datafolder_continue")) ?: screen.find(t("datafolder_failed_title")) }
            ?: throw GuidedSetupStopped("Joey64 did not take its data folder")
        if (screen.find(t("datafolder_failed_title")) != null) throw GuidedSetupStopped("Joey64 could not use $data")
        screen.click(next)
        onStep("finish")
        return finish(::t)
    }

    /** The New controller window's title, null when it is not open. */
    private fun newPad(t: (String) -> String) =
        t("connecting_card_title_new").substringBefore("%1${'$'}s").trim().takeIf { it.isNotEmpty() }?.let { screen.find(it, prefix = true) }

    /**
     * What Joey64 asks once its folders are set, answered until the library is left with nothing over it. [before]: it was
     * set up earlier, so only an open New controller window and reports question are answered, and its settings stay; false
     * when neither was there.
     */
    internal suspend fun finish(t: (String) -> String, before: Boolean = false): Boolean {
        // The import page, then RetroAchievements, each with Skip; then the reports question over the library, or the library with
        // no question (0.2.18.1 takes itself for a test build: reports start on and it never asks). By text, so the pressable one
        // is taken (its hint row also says Skip). A built-in pad that reports external (the Konkr Pocket Advance's) gets the New controller card over
        // the library: Player 1, since its Not now leaves a new pad with no player, and in a game a seen pad with none is unused.
        // Once only, and only if that row is there: a second card can be for a controller the person connected, and is left to them.
        // Up to 0.2.19 Player 1 closes the card; from 0.3.0 the card opens with a player chosen, whose row takes no press, and
        // its Done closes it.
        val player1 = t("controls_player_n").replace("%1${'$'}d", "1")
        // Set up before, the first look is enough: the library had its time to ask while the first run was waited for.
        var quiet = if (before) QUIET else 0
        var answered = false
        repeat(40) {
            delay(1_000)
            val pad = newPad(t) != null
            val question = screen.find(t("reports_no_thanks")) != null
            val skip = !before && (screen.find(t("import_skip")) != null || screen.find(t("ra_setup_skip")) != null)
            val library = before || screen.find(t("rail_settings")) != null
            val update = screen.find(t("update_available")) != null
            when (afterSkips(question, skip, library, quiet, pad, update)) {
                After.LATER -> later(t)
                After.PLAYER_1 -> {
                    if (!answered) answered = newPad(t)?.let { screen.clickInWindowOf(it, t("hint_done")) } == true || screen.click(player1)
                }
                After.ANSWER -> if (screen.click(t("reports_no_thanks"))) { delay(1_000); return true }
                After.SKIP -> if (!screen.click(t("import_skip"))) screen.click(t("ra_setup_skip"))
                After.NO_QUESTION -> { if (before) return answered; if (!reportsOff(t)) left = REPORTS_ON; return true }
                After.WAIT -> {}
            }
            quiet = if (library && !question && !skip && !pad && !update) quiet + 1 else 0
        }
        // Nothing known for the whole wait: its folders are set, so the settings are applied and the person told how to turn reports off.
        val open = newPad(t) != null
        trace(if (open) "Joey64: its New controller window is still open" else "Joey64: no reports question and no library seen")
        left = if (open) "Joey64's setup did not finish" else REPORTS_ON
        return true
    }

    /** Send reports off in Settings › About (from 0.3.0 Settings › General › About), by Joey64's own texts: its dialog's Off row, then the row reads "Off ›". */
    private suspend fun reportsOff(t: (String) -> String): Boolean {
        later(t)
        if (!screen.click(t("rail_settings"))) return false
        // The tab row scrolls sideways and About can be past its edge, out of the tree (1280 px wide): the row around a tab
        // shown first (Appearance, or Saves further right once Appearance has scrolled away) is scrolled until About shows.
        val tab = screen.wait(8_000) {
            screen.find(t("settings_tab_general")) ?: screen.find(t("settings_tab_about")) ?: run { screen.scrollAround(t("settings_tab_appearance")) || screen.scrollAround(t("settings_tab_saves")); null }
        } ?: return false
        // General (from 0.3.0, the first tab) has About as a row of its own list.
        val general = screen.find(t("settings_tab_general")) != null
        screen.click(tab)
        if (general) { screen.findScrolling(t("settings_page_about")); if (!screen.click(t("settings_page_about"))) return false }
        // Until About is up, the only scrollable is the tab row, already at its end, and a search there gives up at once. Its
        // tagline at its top says it is; then the row is searched for, scrolling, until 8 s have passed (below the fold at 640 px).
        screen.wait(8_000) { screen.find(t("about_tagline")) }
        val reports = t("about_row_send_reports")
        val until = android.os.SystemClock.uptimeMillis() + 8_000
        var row = screen.findScrolling(reports)
        while (row == null && android.os.SystemClock.uptimeMillis() < until) { delay(500); row = screen.findScrolling(reports) }
        screen.click(row ?: return false)
        val off = screen.wait(8_000) { screen.find(t("reports_off_detail")) } ?: return false
        screen.click(off)
        // The dialog stays open over the row, which keeps its place; read on the Send reports row itself.
        val shown = t("common_off") + " ›"
        return screen.wait(5_000) { screen.find(reports)?.let { screen.findInRow(it, shown) } } != null
    }

    /**
     * Joey64's update question (it looks over the network, so it can come late, over the library) answered Later: Bolts
     * updates Joey64 itself. Tied to the question's title, as "Later" alone is also a hint and a restart button.
     */
    private fun later(t: (String) -> String) {
        if (screen.find(t("update_available")) != null) screen.click(t("update_later"))
    }

    internal enum class After { LATER, PLAYER_1, ANSWER, SKIP, NO_QUESTION, WAIT }

    internal companion object {
        /** Seconds the library shows with no question before the guide takes it that none comes. */
        const val QUIET = 4
        private const val REPORTS_ON = "no 'Send reports' in Joey64"

        /**
         * What ends the wait after the data folder: Joey64's update question ([update]: Later, the wait goes on; the reports
         * question waits for it), the New controller card ([pad]: Player 1, the wait goes on), the reports
         * question (answer it), a Skip (press it), or the library shown [quiet] seconds in a row with none, [QUIET] at least (no
         * question: turn reports off in Settings). Not by Joey64's version number: the next release may ask again.
         */
        fun afterSkips(question: Boolean, skip: Boolean, library: Boolean, quiet: Int, pad: Boolean = false, update: Boolean = false): After = when {
            update -> After.LATER
            pad -> After.PLAYER_1
            question -> After.ANSWER
            skip -> After.SKIP
            library && quiet >= QUIET -> After.NO_QUESTION
            else -> After.WAIT
        }

        /** Its string names and English texts (strings.xml of 0.2.17, 0.2.18.1, 0.2.19 and 0.3.0; what fits all of them where they differ). */
        val TEXTS = mapOf(
            "firstrun_choose" to "Choose ROMs folder",
            "firstrun_use" to "Use this folder",
            "firstrun_none" to "No N64 games found",
            "datafolder_choose" to "Choose folder",
            "datafolder_continue" to "Continue",
            "datafolder_failed_title" to "Couldn't use that folder",
            "import_skip" to "Skip",
            "ra_setup_skip" to "Skip",
            "reports_no_thanks" to "No thanks",
            "connecting_card_title_new" to "New controller",
            "hint_done" to "Done",
            "controls_player_n" to "Player %1${'$'}d",
            "rail_settings" to "Settings",
            "settings_tab_appearance" to "Appearance",
            "settings_tab_saves" to "Saves",
            "settings_tab_about" to "About",
            "settings_tab_general" to "General",
            "settings_page_about" to "About",
            "about_tagline" to "N64 for Android",
            "about_row_send_reports" to "Send reports",
            "reports_off_detail" to "Joey64 sends nothing.",
            "common_off" to "Off",
            "update_available" to "Update available",
            "update_later" to "Later",
        )
    }
}

/** hakuX's welcome: Choose Games Folder (system picker), then Finish. English-only texts. */
class HakuxGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    private val picker = FolderPicker(context, screen)

    suspend fun run(games: String) {
        launch(context, "com.rfandango.haku_x")
        val choose = screen.wait(20_000) { screen.find("Choose Games Folder") } ?: throw AlreadySetUp("hakuX's welcome did not show")
        onStep("games")
        screen.click(choose)
        picker.pick(games)
        screen.wait(8_000) { screen.find("Finish") }?.let(screen::click) ?: throw GuidedSetupStopped("no 'Finish' in hakuX")
        delay(1_000)
    }
}

/**
 * XenDroid (all-files access granted by Bolts): its update notice closed, Set game folder, then
 * its own browser, which opens where it was last: on its volume list (no "Up") the volume's row,
 * else up or down folder by folder by the path it shows, then Use this folder. English-only texts.
 */
class XenDroidGuide(private val context: Context, private val screen: Screen, private val onStep: (String) -> Unit) {
    /** False when XenDroid opened with a game folder already set: nothing to pick. */
    suspend fun run(games: String): Boolean {
        launch(context, "xendroid.compose")
        val set = screen.wait(20_000) {
            screen.find("No updates available")?.let { screen.click("OK"); null } ?: screen.find("Set game folder")
        } ?: if ("xendroid.compose" in screen.packages()) { trace("XenDroid has a game folder already"); return false }
            else throw GuidedSetupStopped("XenDroid did not open")
        onStep("games")
        screen.click(set)
        val volume = java.io.File(games).let { f -> generateSequence(f) { it.parentFile }.firstOrNull { it.parent == "/storage" || it.path == INTERNAL } }
            ?: throw GuidedSetupStopped("no volume for $games")
        // Its volume list, or a folder (with Up).
        screen.wait(10_000) { screen.find(volume.path) ?: screen.find("Up") } ?: throw GuidedSetupStopped("XenDroid's browser did not open")
        repeat(40) {
            // Its online update check can answer late, over the browser.
            if (screen.find("No updates available") != null) {
                screen.click("OK")
                delay(800)
                return@repeat
            }
            val here = if (screen.find("Up") == null) null else screen.findWhere { it.startsWith("/storage") }?.text?.toString()
            trace("xendroid: at $here")
            when {
                // On the volume list only the row's Open button takes a click; neither the list nor
                // Up on screen means it is between two folders: look again.
                here == null -> screen.find(volume.path)?.let { row ->
                    screen.click(screen.findInRow(row, "Open") ?: throw GuidedSetupStopped("no 'Open' in XenDroid"))
                }
                here == games -> {
                    if (!screen.click("Use this folder")) throw GuidedSetupStopped("no 'Use this folder' in XenDroid")
                    delay(1_500)
                    return true
                }
                games.startsWith("$here/") -> {
                    val next = games.removePrefix("$here/").substringBefore('/')
                    screen.click(screen.findScrolling(next, tries = 40) ?: throw GuidedSetupStopped("no folder '$next' in XenDroid"))
                }
                else -> screen.click(screen.find("Up")!!)
            }
            delay(1_200)
        }
        throw GuidedSetupStopped("could not reach $games in XenDroid")
    }

    private companion object {
        const val INTERNAL = "/storage/emulated/0"
    }
}

/**
 * Where PPSSPP's own buttons are on screen. Its screens are drawn in GL, with no accessibility
 * nodes, so the guide taps them through the shell. PPSSPP lays out in its own dp, 1 dp =
 * densityDpi / 240 px (android/jni/app-android.cpp), in landscape at its default UI scale. Its
 * two-pane dialogs (welcome, memory stick) put a 350 dp settings column flush right (OK first);
 * the main screen a 320 dp action column 12 dp from the right (Exit last), and Browse… sits in the
 * left column's first row. Heights measured on a 1240x1080, 360 dpi screen (1.5 px per dp).
 * [ui]: PPSSPP's "UI size adjustment" as a multiplier ([uiScale]); the welcome and memory stick
 * screens always have the default, 1.
 * shortcut: assumes no display cutout insets; recheck after PPSSPP layout changes.
 */
object PpssppLayout {
    data class Point(val x: Int, val y: Int)

    private fun px(dp: Int, dpi: Int, ui: Float) = (dp * dpi / 240f * ui).let { kotlin.math.floor(it + 0.5f).toInt() }
    private fun fromRight(w: Int, dpi: Int, ui: Float, xDp: Int, yDp: Int) = Point(w - px(xDp, dpi, ui), px(yDp, dpi, ui))

    /** "Welcome to PPSSPP!": OK, with "Create or Choose a PSP folder" already chosen. [w]: the landscape width in px. */
    fun welcomeOk(w: Int, dpi: Int) = fromRight(w, dpi, 1f, 175, 118)

    /** "Memory Stick folder": OK. */
    fun memstickOk(w: Int, dpi: Int) = fromRight(w, dpi, 1f, 175, 140)

    /** Main screen, Games tab: Browse…. */
    fun browse(dpi: Int, ui: Float = 1f) = Point(px(260, dpi, ui), px(136, dpi, ui))

    /** Main screen: Exit, or null when its column is taller than the [h] px screen (Exit scrolled out of view). */
    fun exit(w: Int, h: Int, dpi: Int, ui: Float = 1f) = fromRight(w, dpi, ui, 172, 455).takeIf { px(455 + 32, dpi, ui) <= h }

    /**
     * The UI scale an existing ppsspp.ini sets ([ini]: its text, null when there is none): [General]
     * UIScaleFactor, -8..8, as PPSSPP turns it into a multiplier (Core/Config.cpp: 2^(factor/8); 0 = off,
     * Android's default). Null when the value can't be read or is out of range: the guide does not guess.
     */
    fun uiScale(ini: String?): Float? {
        val raw = ini?.let { com.brumeh.pocketbolts.emulators.Ini.section(it, "General")["UIScaleFactor"] } ?: return 1f
        val factor = raw.trim().toIntOrNull()?.takeIf { it in -8..8 } ?: return null
        return Math.pow(2.0, factor / 8.0).toFloat()
    }
}

/**
 * Taps (by [tap]) until [done], checking it for [settleMs] after each tap, at most [tries] taps. Stops
 * tapping once [stillThere] is false: the screen moved on, and another tap could land on the next one.
 */
internal suspend fun retap(tries: Int, settleMs: Long, tap: suspend () -> Unit, stillThere: suspend () -> Boolean, done: suspend () -> Boolean): Boolean {
    repeat(tries) {
        tap()
        val end = System.currentTimeMillis() + settleMs
        while (true) {
            if (done()) return true
            if (System.currentTimeMillis() >= end) break
            delay(250)
        }
        if (!stillThere()) return done()
    }
    return false
}

/**
 * PPSSPP's first start: the welcome screen's OK, the system folder picker to the memory stick (a
 * folder made beforehand: the picker can't choose the storage root), the memory stick's OK, then
 * Browse… and the picker to the games folder. PPSSPP's own buttons are tapped by [tap] at
 * [PpssppLayout]'s places; the pickers are driven by node. It ends with PPSSPP's Exit: PPSSPP
 * writes its ini (with the games folder) only then, and a force stop would lose the folder.
 * PPSSPP's window shows seconds before its UI takes touches (it loads its fonts first), so each tap
 * is repeated until its effect shows, and only while PPSSPP is still on the screen it was meant for.
 */
class PpssppGuide(
    private val context: Context,
    private val screen: Screen,
    private val onStep: (String) -> Unit,
    private val tap: suspend (PpssppLayout.Point) -> Unit,
    /** A file's text, null when it is not there. */
    private val readFile: suspend (String) -> String?,
) {
    private suspend fun fileExists(path: String) = readFile(path) != null

    private val picker = FolderPicker(context, screen)

    suspend fun run(memstick: String, games: String) {
        val (w, h) = landscapeSize()
        val dpi = context.resources.displayMetrics.densityDpi
        trace("ppsspp ${w}x$h dpi $dpi")
        // An ini left in the memory stick folder by an earlier install is read when the stick is chosen,
        // with its UI size: the main screen's buttons move by it.
        val ini = "$memstick/PSP/SYSTEM/ppsspp.ini"
        val existing = readFile(ini)
        val ui = PpssppLayout.uiScale(existing) ?: throw GuidedSetupStopped("PPSSPP's earlier settings in $ini set a UI size this guide can't read")
        val exit = PpssppLayout.exit(w, h, dpi, ui) ?: throw GuidedSetupStopped("PPSSPP's Exit is out of view on this screen")
        launch(context, PKG)
        onStep("data")
        onTop("PPSSPP did not open")
        // Welcome OK opens the system picker; until then the welcome screen is still up, so a repeat is safe.
        if (!retap(7, 2_000, { tap(PpssppLayout.welcomeOk(w, dpi)) }, ::ppssppOnTop, ::pickerOnTop)) throw GuidedSetupStopped("PPSSPP's welcome screen took no tap")
        picker.pick(memstick)
        onTop("PPSSPP did not come back from the memory stick")
        // This OK switches PPSSPP to the stick and saves its ini there. Once it did, the main screen is up
        // and a repeat would land on Load…: repeated only while that ini is missing. An ini already in the
        // folder (an earlier install) can't tell, so then it is one tap.
        if (existing != null) {
            tap(PpssppLayout.memstickOk(w, dpi))
            delay(3_000)
        } else if (!retap(3, 10_000, { tap(PpssppLayout.memstickOk(w, dpi)) }, ::ppssppOnTop) { fileExists(ini) }) {
            throw GuidedSetupStopped("PPSSPP's memory stick screen took no tap")
        }
        onStep("games")
        onTop("PPSSPP's main screen did not show")
        if (!retap(7, 2_000, { tap(PpssppLayout.browse(dpi, ui)) }, ::ppssppOnTop, ::pickerOnTop)) throw GuidedSetupStopped("PPSSPP's Browse… took no tap")
        picker.pick(games)
        onTop("PPSSPP did not come back from the games folder")
        if (!retap(5, 3_000, { tap(exit) }, ::ppssppOnTop) { !ppssppOnTop() }) throw GuidedSetupStopped("PPSSPP did not exit")
    }

    private fun top() = screen.packages().firstOrNull()
    private suspend fun ppssppOnTop() = top() == PKG
    /** Another app's window over PPSSPP: the system folder picker it opened. */
    private suspend fun pickerOnTop() = top().let { it != null && it != PKG }

    /** PPSSPP's window on top (its GL screens have no nodes to wait for). */
    private suspend fun onTop(failure: String) {
        screen.wait(20_000) { top()?.takeIf { it == PKG } } ?: throw GuidedSetupStopped(failure)
    }

    /** The default display's size in px, long side first (PPSSPP runs in landscape). */
    private fun landscapeSize(): Pair<Int, Int> {
        val p = android.graphics.Point()
        @Suppress("DEPRECATION")
        context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(p)
        return maxOf(p.x, p.y) to minOf(p.x, p.y)
    }

    companion object {
        const val PKG = "org.ppsspp.ppsspp"
    }
}
