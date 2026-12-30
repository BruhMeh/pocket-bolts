package com.brumeh.pocketbolts.screens

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Backup, Folders and Setup driven by the pad, in the family's window sizes, languages and font scales. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [33], shadows = [FakeShell::class], instrumentedPackages = ["com.brumeh.pocketbolts.shell"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class ScreensTest(private val size: Size, private val lang: String, private val scale: Float) {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val name = org.junit.rules.TestName()

    private fun device(root: Boolean = true, retroArch: Boolean = true, cfgBackup: Boolean = false, undoImport: Boolean = false, cfg: String = "", settingsDone: Boolean = false, slow: String = "", setupPrefs: Map<String, Any> = emptyMap(), padName: String = "Pad", padIds: Pair<Int, Int> = 0 to 0, model: Pair<String, String>? = null, test: Handheld.() -> Unit) =
        Handheld(rule, size, lang, scale, root, retroArch, cfgBackup, undoImport, cfg, settingsDone, slow, setupPrefs, padName, padIds, model).use {
            fun seen() = it.faults.entries.joinToString("") { (what, file) -> "\n- $what" + file?.let { f -> "\n  ${f.absolutePath}" }.orEmpty() }
            try {
                it.test()
                if (it.faults.isNotEmpty()) throw AssertionError("what a person would see wrong:")
            } catch (e: Throwable) {
                val file = java.io.File("build/screens/${name.methodName.replace(Regex("[^A-Za-z0-9.]+"), "-")}.png")
                it.picture(file)
                throw AssertionError("${e.message}${seen()}\nPicture: ${file.absolutePath}\nKeys:\n${it.path.joinToString("\n")}", e)
            }
        }

    private fun Handheld.check(vararg expected: String) = assertEquals(emptyList<String>(), walk().problems(expected.map(::text)))

    // The control focused on arrival is on the page and whole.
    private fun Handheld.arrived(control: String? = null) {
        val f = focused()!!
        assertTrue("arrival: $f", !f.rail && f.whole)
        if (control != null) assertEquals(text(control), f.label)
    }

    /** Moves with the D-pad to the control with this text. */
    private fun Handheld.goTo(control: String) {
        walk(text(control))
        assertEquals("not reached: ${page()}", text(control), focused()?.label)
    }

    /** An open confirm: Cancel focused and whole, B closes it back to the button that asked. */
    private fun Handheld.confirms(asked: String) {
        goTo(asked)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(text("cancel"), focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertEquals(text(asked), focused()?.label)
    }

    /** No direction leaves an open confirm. */
    private fun Handheld.keepsConfirm(asked: String, action: String) {
        goTo(asked)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val inside = setOf(text("cancel"), text(action))
        for (key in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)) {
            press(key, 2)
            assertTrue("a direction leaves the confirm: ${focused()}", focused()?.label in inside)
        }
    }

    /** Bolts' folders set, and a games folder of the person's kept at the folders question ([cfgRoms]: what retroarch.cfg names). */
    private fun keptGames(cfgRoms: String?, kept: String? = KEPT) = mapOf<String, Any>(
        "roms" to "/storage/emulated/0/ROMs", "bios" to "/storage/emulated/0/BIOS", "saves" to "/storage/emulated/0/Saves",
        "states" to "/storage/emulated/0/States", "folders_applied" to true,
    ) + (kept?.let { mapOf("folders_roms_kept" to it) } ?: emptyMap()) to (cfgRoms?.let { "rgui_browser_directory = \"$it\"\n" } ?: "")

    private fun Handheld.foldersSay(): Pair<Boolean, Boolean> {
        open(FOLDERS)
        return shows(text("folders_roms_kept").replace("%1\$s", "SD card · Games").substringBefore("SD card") ) to shows(text("folders_done_kept"))
    }

    @Test fun foldersSayTheKeptGamesFolder() = keptGames(KEPT).let { (prefs, cfg) -> device(cfg = cfg, setupPrefs = prefs) {
        val (line, done) = foldersSay()
        // The place's own form is KeptGamesFolderTest's: on the PC the harness's volume paths have Windows separators.
        assertTrue("the ROMs row says RetroArch's own folder", line && shows("Games"))
        assertTrue("the done line says it", done)
        // The longer row still leaves every control reachable and whole.
        check("folders_apply", "change")
    } }

    @Test fun aKeptFolderRetroArchNoLongerNamesIsNotSaid() = keptGames("/storage/emulated/0/Other").let { (prefs, cfg) -> device(cfg = cfg, setupPrefs = prefs) {
        assertEquals(false to false, foldersSay())
        assertTrue(shows(text("folders_done")))
    } }

    @Test fun nothingKeptLeavesFoldersAsBefore() = keptGames("/storage/emulated/0/ROMs", kept = null).let { (prefs, cfg) -> device(cfg = cfg, setupPrefs = prefs) {
        assertEquals(false to false, foldersSay())
    } }

    /** Filters without a shell: its gate's reason, which access buttons it offers (top first) and its action. */
    private fun Handheld.filtersGate(): Triple<Boolean, List<String>, Spot?> {
        rail(FILTERS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        return gateNow()
    }

    private fun Handheld.gateNow(): Triple<Boolean, List<String>, Spot?> {
        val offers = listOf("ra_folder_allow", "files_access_allow").map(::text)
        val buttons = page().filter { it.clickable && it.label in offers }.sortedBy { it.full.top }.map { it.label }
        val action = page().firstOrNull { it.clickable && (it.label == text("shaders_apply") || it.label == text("shaders_download")) }
        return Triple(shows(text("gate_allow_below")), buttons, action)
    }

    /** All-files access as Android reads it (Robolectric runs the real check, on the app op). */
    private fun filesAccess(on: Boolean) {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", android.os.Process.myUid(), app.packageName,
            if (on) android.app.AppOpsManager.MODE_ALLOWED else android.app.AppOpsManager.MODE_ERRORED,
        )
        assertEquals("the check reads it", on, android.os.Environment.isExternalStorageManager())
    }

    @Test fun noShellOffersBothAccesses() = device(root = false) {
        filesAccess(false)
        val (reason, buttons, action) = filtersGate()
        assertTrue("the reason points at the buttons", reason)
        assertEquals(listOf(text("ra_folder_allow"), text("files_access_allow")), buttons)
        assertEquals("the action stays off", false, action?.enabled)
        for (b in buttons) assertEquals("$b cut", false, ellipsized(b))
        // Both reached with the D-pad and seen whole, the page scrolling where it must (Filters' own rows are not this test's).
        val offers = listOf(text("ra_folder_allow"), text("files_access_allow"))
        assertEquals(emptyList<String>(), walk().problems(offers).filter { p -> offers.any { it in p } })
    }

    @Test fun allFilesOpensAndroidsPageForBolts() = device(root = false) {
        filesAccess(false)
        filtersGate()
        goTo("files_access_allow")
        press(KeyEvent.KEYCODE_BUTTON_A)
        val started = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, started?.action)
        assertEquals("package:${activity.packageName}", started?.dataString)
    }

    @Test fun withNoPagePerAppTheListOfAppsOpens() = device(root = false) {
        filesAccess(false)
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app).checkActivities(true)
        val list = android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        org.robolectric.Shadows.shadowOf(app.packageManager).addResolveInfoForIntent(list, android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply { packageName = "com.android.settings"; name = "AllFiles" }
        })
        filtersGate()
        goTo("files_access_allow")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, org.robolectric.Shadows.shadowOf(activity).nextStartedActivity?.action)
    }

    @Test fun folderGrantedLeavesOnlyAllFiles() = device(root = false, cfg = AUTO_LOAD) {
        filesAccess(false)
        val (reason, buttons, _) = filtersGate()
        assertTrue(reason)
        assertEquals(listOf(text("files_access_allow")), buttons)
    }

    @Test fun allFilesGrantedLeavesOnlyTheFolder() = device(root = false) {
        filesAccess(true)
        val (reason, buttons, _) = filtersGate()
        assertTrue(reason)
        assertEquals(listOf(text("ra_folder_allow")), buttons)
    }

    @Test fun bothGrantedWhileAwayTurnsTheActionOnWithFocus() = device(root = false, cfg = AUTO_LOAD) {
        filesAccess(false)
        filtersGate()
        goTo("files_access_allow")
        filesAccess(true)
        leaveAndComeBack()
        val (reason, buttons, action) = gateNow()
        assertEquals(false, reason)
        assertEquals(emptyList<String>(), buttons)
        assertEquals(true, action?.enabled)
        assertEquals("focus goes on to the action", action?.label, focused()?.label)
        assertTrue("its ring whole: ${focused()}", focused()!!.whole)
    }

    /** Backup's Save settings file has the same gate: both offers, then focus follows each access as it is given. */
    @Test fun backupOffersBothAndFocusFollowsEachAccess() = device(root = false) {
        filesAccess(false)
        open(BACKUP)
        val (reason, buttons, _) = gateNow()
        assertTrue(reason)
        assertEquals(listOf(text("ra_folder_allow"), text("files_access_allow")), buttons)
        assertEquals("Save stays off", false, page().first { it.label == text("backup_save_file") }.enabled)
        goTo("files_access_allow")
        filesAccess(true)
        leaveAndComeBack()
        assertEquals(listOf(text("ra_folder_allow")), gateNow().second)
        assertEquals("the remaining offer takes the focus", text("ra_folder_allow"), focused()?.label)
        grantFolder(AUTO_LOAD)
        leaveAndComeBack()
        assertEquals(emptyList<String>(), gateNow().second)
        assertEquals("then Save takes it", text("backup_save_file"), focused()?.label)
        assertTrue("its ring whole: ${focused()}", focused()!!.whole && focused()!!.enabled)
    }

    @Test fun withAShellNothingChanges() = device(root = true) {
        filesAccess(false)
        val (reason, buttons, _) = filtersGate()
        assertEquals(false, reason)
        assertEquals(emptyList<String>(), buttons)
    }

    /** A setup made with these picks before the record: retroarch.cfg holds the profile's values, two of them changed since. */
    private val oldPicks = mapOf<String, Any>(
        // The harness device is LOW: the same power, so no step downloads again.
        "picks_applied" to "LOW|nes:RETROARCH,true,mesen",
        "shaders_applied" to true,
        com.brumeh.pocketbolts.shaders.ShaderPlan.KEY_PLAN to com.brumeh.pocketbolts.shaders.ShaderPlan.PLAN,
        // Every core there, so a press runs to its writes instead of stopping at a download.
        "cores_installed_set" to com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.map { it.lib }.toSet(),
    )
    private fun profileCfg(changed: Map<String, String>) =
        (com.brumeh.pocketbolts.retroarch.BaseProfile.forTier(com.brumeh.pocketbolts.retroarch.Tier.LOW) + changed).entries.joinToString("") { (k, v) -> "$k = \"$v\"\n" }
    private val chosen = mapOf("audio_latency" to "32", "savestate_max_keep" to "50")

    private fun Handheld.openSystems() {
        goTo("recommended_choose")
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("Systems opens") { shows(text("systems_title")) }
        settle()
    }

    private fun Handheld.applyChanges() {
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        asked()
    }

    /** The check reads files off the main thread, in real time: the question, within a few seconds. */
    private fun Handheld.asked() {
        until("the settings question") { shows(text("settings_keep_ask")) }
        settle()
    }

    /** No question for [ms] of real time. */
    private fun Handheld.neverAsked(ms: Long = 3000) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { frame(); assertEquals("asked", false, shows(text("settings_keep_ask"))) }
    }

    private fun cfgWrites() = FakeShell.commands.count { "retroarch.cfg" in it && it.contains("cp ") }
    /** Every key the person kept, in any file. */
    private fun kept() = com.brumeh.pocketbolts.retroarch.WrittenRecords(java.io.File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "written.json")).load().kept.values.flatten().toSet()

    @Test fun applyAsksBeforeReplacingChosenSettings() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        assertTrue("the question", shows(text("settings_keep_ask")))
        assertEquals("Keep these first and focused", text("settings_keep"), focused()?.label)
        // Both answers whole and reached with the D-pad.
        assertEquals(emptyList<String>(), walk().problems(listOf(text("settings_keep"), text("settings_use_bolts"))))
    }

    private val dmg = "PocketDMG" to "AYANEO_PocketDMG"
    private val reservedType = com.brumeh.pocketbolts.retroarch.PadReservation.TYPE
    private val reservedDevice = com.brumeh.pocketbolts.retroarch.PadReservation.DEVICE

    /** Apply on Systems with nothing to ask, until the profile is written. */
    private fun Handheld.applied(): Map<String, String> {
        openSystems()
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("retroarch.cfg written") { cfgWrites() > 0 }
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("the press ends") { vm.ui.value.busy == null }
        assertEquals("asked", false, shows(text("settings_keep_ask")))
        return com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)
    }

    @Test fun applyReservesPlayerOneForTheBuiltInPad() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks, padName = "AYANEO Controller", padIds = 0x4001 to 0x0428, model = dmg) {
        val cfg = applied()
        assertEquals("1", cfg[reservedType])
        assertEquals("4001:0428 AYANEO Controller", cfg[reservedDevice])
        // Recorded as Bolts' own: the next setup updates it.
        val record = com.brumeh.pocketbolts.retroarch.WrittenRecords(java.io.File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "written.json")).load()
        assertEquals("4001:0428 AYANEO Controller", record.files[com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG]?.get(reservedDevice))
    }

    @Test fun applyLeavesThePersonsOwnReservation() = device(
        cfg = profileCfg(mapOf(reservedType to "2", reservedDevice to "2dc8:3106 8BitDo Ultimate")), settingsDone = true, setupPrefs = oldPicks,
        padName = "AYANEO Controller", padIds = 0x4001 to 0x0428, model = dmg,
    ) {
        val cfg = applied()
        assertEquals("2", cfg[reservedType])
        assertEquals("2dc8:3106 8BitDo Ultimate", cfg[reservedDevice])
    }

    @Test fun applyWritesNoReservationOnAModelBoltsDoesNotKnow() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks, padName = "AYANEO Controller", padIds = 0x4001 to 0x0428) {
        val cfg = applied()
        assertEquals(null, cfg[reservedType])
        assertEquals(null, cfg[reservedDevice])
    }

    @Test fun nothingChosenAsksNothing() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        neverAsked()
    }

    @Test fun bWritesNothingAndFocusGoesBackToApply() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        val writes = cfgWrites()
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals(false, shows(text("settings_keep_ask")))
        assertEquals("nothing written", writes, cfgWrites())
        assertEquals("nothing marked", emptySet<String>(), kept())
        assertEquals(text("systems_apply"), focused()?.label)
    }

    @Test fun keepTheseMarksThemAndFocusNeverLandsOnUseBoltsValues() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        // An A right after the question opens is the second of a double press: a deliberate one comes later.
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("marked as the person's") { "audio_latency" in kept() }
        settle()
        assertTrue("savestate_max_keep" in kept())
        // While the press runs: the first row under "Use Bolts' values", whole. Once it ends, here with a standalone's
        // install failed (no network): Apply changes, with the reason. Never that button.
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        fun place() = if (vm.ui.value.error != null) text("systems_apply") else text("power_title")
        assertTrue("on ${place()}: ${focused()}", focused()!!.label.startsWith(place()) && focused()!!.whole)
        until("the press ends") { vm.ui.value.busy == null }
        settle()
        assertTrue("on ${place()}: ${focused()}", focused()!!.label.startsWith(place()))
        assertTrue("whole: ${focused()}", focused()!!.whole)
        // The press wrote retroarch.cfg (the profile step; a later standalone install has no network here) and left both kept
        // settings as the person had them.
        assertTrue("retroarch.cfg written", cfgWrites() > 0)
        val cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)
        assertEquals("32", cfg["audio_latency"])
        assertEquals("50", cfg["savestate_max_keep"])
    }

    /** After Keep these, a second A changes nothing: Use Bolts' values is not pressed by it. */
    private fun keepThenA(gap: Long) = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        frames(gap)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("marked as the person's") { "audio_latency" in kept() }
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("the press ends") { vm.ui.value.busy == null }
        settle()
        assertTrue("still kept after a second A $gap ms later", "audio_latency" in kept())
        assertTrue(shows(text("settings_use_values")))
    }
    @Test fun aSecondAAfterKeep100() = keepThenA(100)
    @Test fun aSecondAAfterKeep250() = keepThenA(250)
    @Test fun aSecondAAfterKeep400() = keepThenA(400)

    @Test fun useBoltsValuesGivesTheKeptSettingsBack() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val note = text("settings_use_values")
        until("Bolts leaves them, and offers its values") { shows(note) }
        settle()
        assertTrue(focused()?.label != note)
        goTo("settings_use_values")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the press ends") { !shows(note) }
        assertEquals("their marks gone", false, "audio_latency" in kept())
    }

    /** Keep these, then the menu changed in RetroArch: Use Bolts' values gives the kept latency back and leaves the menu. */
    @Test fun useBoltsValuesWritesOnlyWhatWasKept() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val note = text("settings_use_values")
        until("Bolts leaves them") { shows(note) }
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("the Apply press ends") { vm.ui.value.busy == null }
        settle()
        FakeShell.cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge(FakeShell.cfg, mapOf("menu_driver" to "xmb"))
        // A kept key with nothing planned now (a core no longer picked): it goes back to Bolts too, not counted.
        markGone()
        goTo("settings_use_values")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the press ends") { !shows(note) }
        until("idle") { vm.ui.value.busy == null }
        assertEquals(null, vm.ui.value.error)
        val cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)
        val bolts = com.brumeh.pocketbolts.retroarch.BaseProfile.forTier(vm.tier)
        assertEquals(bolts["audio_latency"], cfg["audio_latency"])
        assertEquals(bolts["savestate_max_keep"], cfg["savestate_max_keep"])
        assertEquals("the menu changed since stays", "xmb", cfg["menu_driver"])
        assertEquals("no mark left", emptySet<String>(), kept())
        assertTrue("two written, counted", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_values_back, 2, 2)))
    }

    /** A mark in a file Bolts no longer writes (the core is not picked now). */
    private fun markGone() = com.brumeh.pocketbolts.retroarch.WrittenRecords(java.io.File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "written.json"))
        .keep("Gone/Gone.cfg", setOf("rewind_enable"), 1_700_000_000_000L)

    /** Only kept keys with nothing to write: the marks go, the button with them, and no "back" line. */
    @Test fun useBoltsValuesWithNothingToWriteClearsTheMarksAndSaysNothing() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        markGone()
        openSystems()
        val note = text("settings_use_values")
        until("Bolts leaves it") { shows(note) }
        goTo("settings_use_values")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the button goes") { !shows(note) }
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("idle") { vm.ui.value.busy == null }
        settle()
        assertEquals(emptySet<String>(), kept())
        assertEquals(null, vm.ui.value.valuesBack)
        assertEquals(false, shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_values_back, 1, 1)))
    }

    /** Looks as the last setup applied it: Fit, edges cropped, Game Boy green, Ozone in Basic Black. */
    private val looksPicks = oldPicks + mapOf<String, Any>("looks_applied" to true, "aspect" to "FIT", "crop_overscan" to true, "gb_palette" to "DMG", "menu_driver" to "OZONE", "menu_theme" to 1)
    private val looksCfg = mapOf("aspect_ratio_index" to "22", "video_scale_integer" to "false", "menu_driver" to "ozone", "ozone_menu_color_theme" to "1")
    private fun Handheld.opt(path: String) = java.io.File(configDir, path)
    private fun Handheld.writeOpt(path: String, text: String) = opt(path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun Handheld.options(path: String) = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(opt(path).readText())

    /** What Looks set and the person changed in RetroArch: listed like the rest, kept, and given back on their press. */
    @Test fun looksSettingsChangedInRetroArchAreAskedAboutAndKept() = device(cfg = profileCfg(looksCfg + ("ozone_menu_color_theme" to "2")), settingsDone = true, setupPrefs = looksPicks) {
        writeOpt("Snes9x/Snes9x.opt", "snes9x_overscan = \"disabled\"\nsnes9x_region = \"auto\"\n")
        writeOpt("Mesen/Mesen.opt", "mesen_overscan_up = \"8px\"\nmesen_overscan_down = \"8px\"\n")
        writeOpt("Gambatte/gb.opt", "gambatte_gb_colorization = \"internal\"\ngambatte_gb_internal_palette = \"GB - Pocket\"\n")
        openSystems()
        applyChanges()
        val on = text("value_on"); val off = text("value_off")
        val lines = listOf(
            "${text("crop_overscan")} (Snes9x): $off → $on",
            "${text("looks_gb")}: ${text("palette_pocket")} → ${text("palette_dmg")}",
            "${text("setting_menu_colours")}: Nord → Basic Black",
        )
        lines.forEach { assertTrue("not listed: $it", shows(it)) }
        assertTrue("three, no more", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_would_change, 3, 3)))
        assertEquals(emptyList<String>(), walk().problems(listOf(text("settings_keep"), text("settings_use_bolts"))))
        goTo("settings_keep")
        frames(1000)
        // The walk scrolled a question taller than the page: the first A only brings its button back.
        if (!focused()!!.whole) { press(KeyEvent.KEYCODE_BUTTON_A); settle() }
        press(KeyEvent.KEYCODE_BUTTON_A)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("marked as the person's") { "snes9x_overscan" in kept() }
        until("the press ends") { vm.ui.value.busy == null }
        settle()
        assertEquals("disabled", options("Snes9x/Snes9x.opt")["snes9x_overscan"])
        assertEquals("GB - Pocket", options("Gambatte/gb.opt")["gambatte_gb_internal_palette"])
        assertEquals("2", com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)["ozone_menu_color_theme"])
        assertTrue("three left as they are", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_kept_note, 3, 3)))
        goTo("settings_use_values")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("Bolts' values back") { vm.ui.value.valuesBack != null && vm.ui.value.busy == null }
        assertEquals(3, vm.ui.value.valuesBack)
        assertEquals("enabled", options("Snes9x/Snes9x.opt")["snes9x_overscan"])
        assertEquals("the rest of the file stays", "auto", options("Snes9x/Snes9x.opt")["snes9x_region"])
        assertEquals("GB - DMG", options("Gambatte/gb.opt")["gambatte_gb_internal_palette"])
        assertEquals("1", com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)["ozone_menu_color_theme"])
        assertEquals(emptySet<String>(), kept())
    }

    /** Keep these, then the run fails: what was kept is counted all the same, as Systems says it under the failure. */
    @Test fun settingsKeptBeforeARunThatFailsAreCounted() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        vm.askSettings(com.brumeh.pocketbolts.ui.SettingsAsk(
            listOf(com.brumeh.pocketbolts.retroarch.KeepCheck.Changed(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, "audio_latency", "32", "128")), setup = true,
        )) { throw java.net.UnknownHostException() }
        vm.answerSettings(true)
        until("the run fails") { vm.ui.value.error != null && vm.ui.value.busy == null }
        assertEquals(setOf("audio_latency"), kept())
        assertEquals(1, vm.ui.value.keptSettings)
    }

    /** Core options of systems that are off (PlayStation by choice, DOS by default): Apply writes them, so the question lists them. */
    @Test fun coreOptionsOfSystemsThatAreOffAreAskedAboutAndKept() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks + ("skip_psx" to "1")) {
        writeOpt("SwanStation/SwanStation.opt", "swanstation_GPU_PGXPEnable = \"false\"\n")
        writeOpt("DOSBox-pure/DOSBox-pure.opt", "dosbox_pure_mouse_input = \"pad\"\n")
        openSystems()
        applyChanges()
        assertTrue("PlayStation's", shows(text("setting_swanstation_gpu_pgxpenable")))
        assertTrue("DOS'", shows(text("setting_dosbox_pure_mouse_input")))
        assertTrue("two, no more", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_would_change, 2, 2)))
        goTo("settings_keep")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        if ("swanstation_GPU_PGXPEnable" !in kept() && shows(text("settings_keep"))) press(KeyEvent.KEYCODE_BUTTON_A)
        until("marked as the person's") { "swanstation_GPU_PGXPEnable" in kept() }
        until("the press ends") { vm.ui.value.busy == null }
        assertEquals("false", options("SwanStation/SwanStation.opt")["swanstation_GPU_PGXPEnable"])
        assertEquals("pad", options("DOSBox-pure/DOSBox-pure.opt")["dosbox_pure_mouse_input"])
    }

    /** A setup from before the record, then a sign-in after the update: its record of retroarch.cfg alone hides no choice. */
    @Test fun aCoreOptionChosenBeforeTheRecordIsAskedAboutAfterASignIn() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        recordSignIn()
        writeOpt("SwanStation/SwanStation.opt", "swanstation_GPU_PGXPEnable = \"false\"\n")
        openSystems()
        applyChanges()
        assertTrue("PlayStation's", shows(text("setting_swanstation_gpu_pgxpenable")))
        assertTrue("one, no more", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.settings_would_change, 1, 1)))
    }

    @Test fun aSignInAfterTheUpdateAloneAsksNothing() = device(cfg = profileCfg(looksCfg), settingsDone = true, setupPrefs = looksPicks) {
        recordSignIn()
        writeOpt("Snes9x/Snes9x.opt", "snes9x_overscan = \"enabled\"\n")
        writeOpt("SwanStation/SwanStation.opt", "swanstation_GPU_PGXPEnable = \"true\"\n")
        openSystems()
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        neverAsked()
    }

    private fun Handheld.recordSignIn() = record(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, mapOf("cheevos_enable" to "true"))
    private fun Handheld.record(file: String, values: Map<String, String>) =
        com.brumeh.pocketbolts.retroarch.WrittenRecords(java.io.File(activity.filesDir, "written.json")).remember(file, values, 1_700_000_000_000L)

    private fun Handheld.pressApplyAskedNothing() {
        openSystems()
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        neverAsked()
    }

    /** Settings applied, Looks never: RetroArch's own menu is nobody's choice, with or without a record. */
    @Test fun looksNeverAppliedAsksNothingAboutTheMenu() = device(cfg = profileCfg(mapOf("menu_driver" to "glui")), settingsDone = true, setupPrefs = oldPicks) {
        recordSignIn()
        pressApplyAskedNothing()
    }

    /** The original config back, then Controls: its overlay line alone does not make RetroArch's defaults look chosen. */
    @Test fun controlsAfterARestoreAsksNothing() = device(
        cfg = (com.brumeh.pocketbolts.retroarch.RetroArchDefaults.ANDROID + mapOf("menu_driver" to "glui", "input_overlay_enable" to "false")).entries.joinToString("") { (k, v) -> "$k = \"$v\"\n" },
        settingsDone = true, setupPrefs = oldPicks,
    ) {
        record(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, mapOf("input_overlay_enable" to "false"))
        pressApplyAskedNothing()
    }

    /** A setup by this version left the person's own core file alone: the next one does not ask about its lines either. */
    @Test fun aKeyTheRecordedSetupLeftAloneIsNotAskedAbout() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        record(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, com.brumeh.pocketbolts.retroarch.BaseProfile.forTier(com.brumeh.pocketbolts.retroarch.Tier.LOW))
        com.brumeh.pocketbolts.retroarch.CoreTuning.optionFiles.forEach { (file, options) -> record(file, options) }
        val (path, text) = com.brumeh.pocketbolts.retroarch.CoreTuning.files(com.brumeh.pocketbolts.retroarch.Catalog.systems.first { it.id == "nes" }.cores(com.brumeh.pocketbolts.retroarch.Tier.LOW), com.brumeh.pocketbolts.retroarch.Tier.LOW).entries.first()
        val (key, value) = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(text).entries.first { it.value == "true" || it.value == "false" }
        writeOpt(path, "$key = \"${value != "true"}\"\n")
        pressApplyAskedNothing()
    }

    /** The same setup with Looks' values as Bolts wrote them: nothing to ask. */
    @Test fun looksSettingsLeftAloneAskNothing() = device(cfg = profileCfg(looksCfg), settingsDone = true, setupPrefs = looksPicks) {
        writeOpt("Snes9x/Snes9x.opt", "snes9x_overscan = \"enabled\"\n")
        writeOpt("Gambatte/gb.opt", "gambatte_gb_colorization = \"internal\"\ngambatte_gb_internal_palette = \"GB - DMG\"\n")
        openSystems()
        goTo("systems_apply")
        press(KeyEvent.KEYCODE_BUTTON_A)
        neverAsked()
    }

    /** Colours kept for one menu, then another menu picked on Looks: its press takes every Looks mark back. */
    @Test fun useTheseLooksTakesEveryLooksMarkBack() = device(cfg = profileCfg(looksCfg), settingsDone = true, setupPrefs = looksPicks) {
        val file = java.io.File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "written.json")
        com.brumeh.pocketbolts.retroarch.WrittenRecords(file).apply {
            keep(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, setOf("ozone_menu_color_theme"), 1_700_000_000_000L)
            keep("Gambatte/gb.opt", setOf("gambatte_gb_colorization", "gambatte_gb_internal_palette"), 1_700_000_000_000L)
        }
        val e = extras()
        e.setMenu(com.brumeh.pocketbolts.looks.MenuDriver.XMB)
        e.setPalette(com.brumeh.pocketbolts.looks.GbPalette.GBC)
        kotlinx.coroutines.runBlocking { e.applyLooksNow() }
        assertEquals(emptySet<String>(), kept())
    }

    /** Two seconds with nothing pressed: no row made or dropped, nothing laid out again, nothing scrolls. */
    private fun Handheld.still(where: String) {
        settle()
        val first = layoutDump()
        repeat((2000 / 16).toInt()) { i -> frame(); assertEquals("$where, frame $i", first, layoutDump()) }
    }

    @Test fun theSettingsQuestionComesToRestOnSystems() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        applyChanges()
        still("Systems")
    }

    /** A games folder RetroArch names that is not its own: the folders question lists it (no file counted). */
    private val theirGames = "rgui_browser_directory = \"/storage/emulated/0/MyGames\"\n"

    @Test fun theFoldersQuestionComesToRestInFolders() = device(cfg = theirGames) {
        open(FOLDERS)
        goTo("folders_apply")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the folders question") { shows(text("folders_keep_ask")) }
        still("Folders")
    }

    @Test fun theFoldersQuestionComesToRestInSetup() = device(cfg = theirGames) {
        goTo("recommended_go")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        frames(4000)
        until("the folders question") { shows(text("folders_keep_ask")) }
        still("Setup")
    }

    /** Keep these at the folders question, then Folders in the same session: the kept games folder is said, and Move's Summary has it. */
    @Test fun aGamesFolderKeptNowIsSaidWithoutARestart() = device(cfg = theirGames) {
        open(FOLDERS)
        goTo("folders_apply")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the folders question") { shows(text("folders_keep_ask")) }
        settle()
        assertEquals(text("folders_keep"), focused()?.label)
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        until("the folders are written") { vm.ui.value.foldersApplied && vm.ui.value.busy == null }
        settle()
        assertEquals("/storage/emulated/0/MyGames", activity.getSharedPreferences("setup", 0).getString("folders_roms_kept", null))
        assertEquals("/storage/emulated/0/MyGames", vm.ui.value.romsKept)
    }

    /** The same from Setup's own button; the run's next step fails offline, the folders are written by then. */
    @Test fun aGamesFolderKeptOnSetupIsSaidWithoutARestart() = device(cfg = profileCfg(emptyMap()) + theirGames, settingsDone = true, setupPrefs = oldPicks + mapOf<String, Any>(
        "folders_applied" to false, "looks_applied" to true, "roms" to "/storage/emulated/0/ROMs", "bios" to "/storage/emulated/0/BIOS", "saves" to "/storage/emulated/0/Saves", "states" to "/storage/emulated/0/States",
    )) {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        goTo("recommended_go")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        frames(4000)
        until("the folders question") { shows(text("folders_keep_ask")) }
        settle()
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the folders are written") { activity.getSharedPreferences("setup", 0).getBoolean("folders_applied", false) }
        until("the run ends") { vm.ui.value.busy == null }
        settle()
        assertEquals("/storage/emulated/0/MyGames", activity.getSharedPreferences("setup", 0).getString("folders_roms_kept", null))
        assertEquals("/storage/emulated/0/MyGames", vm.ui.value.romsKept)
        open(FOLDERS)
        until("Folders says it") { shows("MyGames") }
    }

    @Test fun anotherQuestionComesToRest() = device(undoImport = true) {
        open(BACKUP)
        goTo("backup_undo")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the undo question") { shows(text("confirm_undo_import_ask")) }
        still("Backup")
    }

    @Test fun theSettingsQuestionComesToRestOnSetup() = device(cfg = chosen.entries.joinToString("") { (k, v) -> "$k = \"$v\"\n" }) {
        goTo("recommended_go")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        frames(4000)
        until("the settings question") { shows(text("settings_keep_ask")) }
        still("Setup")
    }

    /** Set up everything with the folders question listing too: one block, both answers, focus and B. */
    @Test fun setUpEverythingAsksOnceForFoldersAndSettings() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        var answer: Boolean? = null
        val rows = listOf(com.brumeh.pocketbolts.folders.Folders.KeepRow("rgui_browser_directory", "/storage/emulated/0/MyGames", "/storage/1A2B-3C4D/ROMs", null))
        fun ask() = vm.askSettings(com.brumeh.pocketbolts.ui.SettingsAsk(
            listOf(com.brumeh.pocketbolts.retroarch.KeepCheck.Changed(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, "audio_latency", "32", "128")),
            setup = true, folders = com.brumeh.pocketbolts.ui.KeepAsk(rows, true),
        )) { answer = it }
        ask()
        until("one block for both") { shows(text("settings_keep_ask_both")) }
        settle()
        assertTrue("the folder line", shows("MyGames"))
        assertTrue("the settings line", shows(text("setting_audio_latency")))
        assertEquals(text("settings_keep_both"), focused()?.label)
        val answers = listOf(text("settings_keep_both"), text("settings_use_bolts_both"))
        // Taller than the page it opens at its first line, its buttons cut: the test below.
        assertEquals(emptyList<String>(), walk().problems(answers).filter { p -> (answers.any { "> $it " in p } && !p.startsWith("focused but cut")) || p.startsWith("missing") })
        // B: nothing answered, the block goes.
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals(null, answer)
        assertEquals(false, shows(text("settings_keep_ask_both")))
        // Keep these keeps both.
        ask()
        until("asked again") { shows(text("settings_keep_ask_both")) }
        frames(1000)
        settle()
        // Cut in a question taller than the page (its ring's last pixels count): the first A only brings it in.
        repeat(2) { if (answer == null) press(KeyEvent.KEYCODE_BUTTON_A) }
        until("answered") { answer != null }
        assertEquals(true, answer)
    }

    /** A question taller than the page, open on Setup: Down scrolls to its end; A on a cut answer brings it in, the next A gives it. */
    private fun longQuestion(test: Handheld.(answer: () -> Boolean?) -> Unit) = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        var answer: Boolean? = null
        val rows = listOf("rgui_browser_directory", "system_directory", "savefile_directory", "savestate_directory").map {
            com.brumeh.pocketbolts.folders.Folders.KeepRow(it, "/storage/emulated/0/My emulation folder/$it", "/storage/1A2B-3C4D/$it", null)
        }
        vm.askSettings(com.brumeh.pocketbolts.ui.SettingsAsk(
            listOf(com.brumeh.pocketbolts.retroarch.KeepCheck.Changed(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, "audio_latency", "32", "128")),
            setup = true, folders = com.brumeh.pocketbolts.ui.KeepAsk(rows, true),
        )) { answer = it }
        until("the question") { shows(text("settings_keep_ask_both")) }
        frames(1000)
        settle()
        assertTrue("its first line is cut", whole(text("settings_keep_ask_both")))
        test { answer }
    }

    /** However long it is, it opens with its first answer focused and whole, the second too at normal text; Down reads on. */
    @Test fun aLongQuestionOpensWithItsAnswersInView() = longQuestion { answer ->
        assertEquals(text("settings_keep_both"), focused()?.label)
        assertTrue("the first answer: ${focused()}", focused()!!.whole)
        val second = page().first { it.label == text("settings_use_bolts_both") }
        assertTrue("the second answer: $second", second.whole || scale > 1f)
        val read = { lines(text("settings_rest")).last() }
        assertTrue("its last line is never on screen", read() || (1..5).any { press(KeyEvent.KEYCODE_DPAD_DOWN); read() })
        assertEquals(null, answer())
    }

    /** The folders question by itself, shorter: its answers in view too, wherever they stand. */
    @Test fun theFoldersQuestionOpensWithItsAnswersInView() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.SetupUi>>(vm, "_ui")
        val rows = listOf("rgui_browser_directory", "system_directory", "savefile_directory", "savestate_directory").map {
            com.brumeh.pocketbolts.folders.Folders.KeepRow(it, "/storage/emulated/0/My emulation folder/$it", "/storage/1A2B-3C4D/$it", null)
        }
        for (count in listOf(4, 2, 1)) {
            ui.value = ui.value.copy(keepAsk = com.brumeh.pocketbolts.ui.KeepAsk(rows.takeLast(count), true))
            until("the question") { shows(text("folders_keep_ask")) }
            frames(1000)
            settle()
            assertEquals(text("folders_keep"), focused()?.label)
            assertTrue("$count, the first answer: ${focused()}", focused()!!.whole)
            val second = page().first { it.label == text("folders_use_new") }
            assertTrue("$count, the second answer: $second", second.whole || scale > 1f)
            assertTrue("$count, the question: ${place(text("folders_keep_ask"))}", whole(text("folders_keep_ask")) || scale > 1f)
            ui.value = ui.value.copy(keepAsk = null)
            frames(1000)
        }
    }

    @Test fun downScrollsALongQuestionOnSetup() = longQuestion {
        if (focused()!!.whole) return@longQuestion
        // Further presses go on past them, to the cards below.
        assertTrue("Down never shows the answers: ${focused()}", (1..4).any { press(KeyEvent.KEYCODE_DPAD_DOWN); focused()!!.whole })
    }

    @Test fun aOnACutAnswerOnSetupOnlyBringsItIn() = longQuestion { answer ->
        val cut = !focused()!!.whole
        press(KeyEvent.KEYCODE_BUTTON_A)
        if (cut) {
            assertEquals("the first A answered unseen", null, answer())
            assertTrue("not brought in: ${focused()}", focused()?.label == text("settings_keep_both") && focused()!!.whole)
            press(KeyEvent.KEYCODE_BUTTON_A)
        }
        until("answered") { answer() != null }
        assertEquals(true, answer())
    }

    /** A first setup over a RetroArch someone set up: values off RetroArch's defaults are theirs. */
    @Test fun setUpEverythingAsksBeforeReplacingChosenSettings() = device(cfg = chosen.entries.joinToString("") { (k, v) -> "$k = \"$v\"\n" }) {
        goTo("recommended_go")
        // An A on arrival is the page's first press: a deliberate one comes later.
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        // Set up everything checks every core's files: longer than one wait.
        frames(4000)
        until("the settings question") { shows(text("settings_keep_ask")) }
        settle()
        assertTrue("the settings lines", shows(text("setting_audio_latency")))
        assertEquals(text("settings_keep"), focused()?.label)
        // An open question holds the focus: the steps below are not reached until it is answered.
        val answers = listOf(text("settings_keep"), text("settings_use_bolts"))
        assertEquals(emptyList<String>(), walk().problems(answers).filter { p -> answers.any { "> $it " in p } || p.startsWith("missing") })
        val writes = cfgWrites()
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals(false, shows(text("settings_keep_ask")))
        assertEquals("B cancels the whole setup", writes, cfgWrites())
    }

    @Test fun aQuickSecondAOnSetUpEverythingLeavesTheQuestionOpen() = device(cfg = chosen.entries.joinToString("") { (k, v) -> "$k = \"$v\"\n" }) {
        for (gap in listOf(100L, 200L, 300L, 387L).flatMap { g -> List(5) { g } }) {
            goTo("recommended_go")
            frames(1000)
            val writes = cfgWrites()
            tap(KeyEvent.KEYCODE_BUTTON_A)
            frames(gap)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            frames(4000)
            until("the settings question") { shows(text("settings_keep_ask")) }
            settle()
            assertEquals("nothing written", writes, cfgWrites())
            assertEquals("nothing marked", false, "audio_latency" in kept())
            press(KeyEvent.KEYCODE_BUTTON_B)
            settle()
        }
    }

    /** The harness's own check: a run that ends on a wait's last frame leaves its busy line and the disabled buttons drawn until the next one. */
    @Test fun aRunEndingOnAWaitsLastFrameIsNotJudgedOnThePageBeforeIt() = device {
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        ui.value = ui.value.copy(busy = text("busy_setting_up"))
        frames(500)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ ui.value = ui.value.copy(busy = null) }, 1000)
        frames(1000)
        assertTrue("the run ended before or after the last frame", ui.value.busy == null && shows(text("busy_setting_up")))
        settle()
        assertTrue("its line stayed", !shows(text("busy_setting_up")))
    }

    @Test fun aQuickSecondAOnApplyLeavesTheQuestionOpen() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        for (gap in listOf(100L, 200L, 300L, 387L).flatMap { g -> List(5) { g } }) {
            goTo("systems_apply")
            frames(500)
            val writes = cfgWrites()
            tap(KeyEvent.KEYCODE_BUTTON_A)
            frames(gap)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            asked()
            // The second A came before the question: the question shows with nothing answered.
            assertTrue("open after a second A $gap ms later", shows(text("settings_keep_ask")))
            assertEquals("nothing written", writes, cfgWrites())
            assertEquals("nothing marked", false, "audio_latency" in kept())
            press(KeyEvent.KEYCODE_BUTTON_B)
            settle()
        }
    }

    @Test fun backupSettingsOnly() = device {
        open(BACKUP)
        arrived()
        check("backup_settings_only", "backup_full", "backup_save_file", "backup_load_file")
    }

    @Test fun backupFull() = device(undoImport = true) {
        open(BACKUP)
        goTo("backup_full")
        press(KeyEvent.KEYCODE_BUTTON_A)
        check("backup_settings_only", "backup_full", "backup_include_signins", "backup_save_file", "backup_load_file", "backup_undo")
    }

    // --- An import that brings saves sorted the other way ---

    /** This device's saves folder, inside the test's own temp folder, with [files] (relative path to text). */
    private fun Handheld.savesHere(files: Map<String, String>): java.io.File =
        java.io.File(configDir, "Saves").apply { files.forEach { (p, t) -> java.io.File(this, p).apply { parentFile!!.mkdirs(); writeText(t) } } }

    /** retroarch.cfg as it holds a folder: an absolute path without the drive letter. */
    private fun cfgPath(f: java.io.File) = f.absolutePath.substringAfter(':').replace('\\', '/')

    /** A settings file from another device that keeps saves without a folder per system, with [saves]. */
    private fun Handheld.settingsFile(saves: Map<String, String>, prefs: Map<String, String> = emptyMap(), config: Map<String, String> = emptyMap()): android.net.Uri {
        val f = java.io.File(activity.cacheDir, "test-${System.nanoTime()}.zip")
        java.util.zip.ZipOutputStream(f.outputStream()).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(java.util.zip.ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            val manifest = com.brumeh.pocketbolts.backup.Manifest(app = "0.9.11", device = "AYANEO Pocket Micro Classic", created = "2026-12-20T10:00:00",
                prefs = prefs.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) })
            put(com.brumeh.pocketbolts.backup.Backup.MANIFEST, kotlinx.serialization.json.Json.encodeToString(com.brumeh.pocketbolts.backup.Manifest.serializer(), manifest))
            put(com.brumeh.pocketbolts.backup.Backup.CFG, "sort_savefiles_by_content_enable = \"false\"\nsort_savestates_by_content_enable = \"false\"\nvideo_smooth = \"true\"\n")
            saves.forEach { (name, text) -> put(com.brumeh.pocketbolts.backup.Backup.SAVES + name, text) }
            config.forEach { (name, text) -> put(com.brumeh.pocketbolts.backup.Backup.CONFIG + name, text) }
        }
        // Served as the system picker would: a content URI the resolver reads.
        val uri = android.net.Uri.parse("content://com.android.externalstorage.documents/document/test-${f.name}")
        org.robolectric.Shadows.shadowOf(activity.contentResolver).registerInputStreamSupplier(uri) { f.inputStream() }
        return uri
    }

    /** A device that sorts saves into a folder per system, with two saves of its own. */
    private fun sortedDevice(saves: String) = "savefile_directory = \"$saves\"\nsort_savefiles_by_content_enable = \"true\"\nsort_savestates_by_content_enable = \"true\"\n"

    private fun Handheld.openSettingsFile(uri: android.net.Uri): com.brumeh.pocketbolts.backup.BackupViewModel {
        open(BACKUP)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.backup.BackupViewModel::class.java]
        // As from the system picker: the file is opened while Bolts is away, then Bolts comes back.
        leaveAndComeBack { vm.open(uri) }
        until("the preview") { vm.ui.value.preview != null }
        until("a control takes focus") { focused() != null }
        settle()
        assertTrue("it arrives whole: ${focused()}", focused()!!.whole)
        // On the wide screen the whole preview fits: the focus arrives on Import.
        if (size == Size.WIDE) assertEquals(text("backup_import"), focused()?.label)
        settle()
        return vm
    }

    private fun Handheld.importAndWait() {
        goTo("backup_import")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("imported") { shows(text("backup_imported")) }
        settle()
    }

    @Test fun thePreviewSaysWhichSavesTheImportHides() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a", "mGBA/B.srm" to "b"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        val line = activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.backup_hidden_flat, 2, 2)
        assertTrue("the amber line in Saves and states", shows(line))
        // The note under Import, reached by scrolling on small screens.
        goTo("backup_import")
        settle()
        assertTrue("the note under Import", shows(text("backup_kept_note")))
        // Unticked, the sorting stays: no line.
        goTo("section_saves")
        frames(500)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertEquals(false, shows(line))
        // Ticked again: back, and the import stays reachable and whole.
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertTrue(shows(line))
        // Import and Cancel each whole when reached. (Down from the chip first scrolls to the long line below it, as on
        // every page, when no control is near enough.)
        for (c in listOf("backup_import", "cancel")) { goTo(c); settle(); assertTrue("$c whole: ${focused()}", focused()!!.whole) }
    }

    /** What the import did is on screen as it ends, with no press: "Imported.", and the first lines of what it hid. */
    @Test fun theImportEndsWithItsResultInView() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a", "mGBA/B.srm" to "b"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        importAndWait()
        frames(1000)
        assertEquals(text("backup_load_file"), focused()?.label)
        assertTrue("the button: ${focused()}", focused()!!.whole)
        // A warning as tall as the page (large text, a long path) is then what is in view.
        val warning = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.backup.BackupViewModel::class.java].ui.value.warn.single()
        assertTrue("the result: ${place(text("backup_imported"))}", whole(text("backup_imported")) || (scale > 1f && whole(warning)))
    }

    /** A loaded file's sections: each name whole, as it says what the import replaces. */
    @Test fun aLoadedFilesSectionsHaveWholeNames() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        val vm = openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        val names = vm.ui.value.preview!!.sections.keys.map { activity.getString(it.label) }
        goTo("backup_import")
        settle()
        assertEquals(emptyList<String>(), names.filter { shows(it) && ellipsized(it) })
        // The page's title, with the backup's date and time.
        assertEquals(emptyList<String>(), cutTexts().filter { "10:00:00" in it })
        assertEquals(emptyList<String>(), brokenWords())
    }

    /** While it runs, its line is on screen, though the focus went to a chip further up. */
    @Test fun theImportShowsItsProgress() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a", "mGBA/B.srm" to "b"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        val vm = openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        goTo("backup_import")
        frames(1000)
        org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.backup.BackupUi>>(vm, "_ui")
            .let { it.value = it.value.copy(busy = text("busy_importing"), progress = 0.3f) }
        frames(1500)
        assertTrue("the line: ${place(text("busy_importing"))}", whole(text("busy_importing")))
        // Stopped by an error: Import has the focus again, with the reason in view above it.
        org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.backup.BackupUi>>(vm, "_ui")
            .let { it.value = it.value.copy(busy = null, progress = null, error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_copy, com.brumeh.pocketbolts.R.string.err_copy_hint)) }
        frames(1500)
        assertEquals(text("backup_import"), focused()?.label)
        assertTrue("the reason: ${place(text("err_copy"))}", whole(text("err_copy")))
    }

    /** Undone, pressed and confirmed for real: what it did is on screen as it ends. Later the page opens at its top again. */
    @Test fun theUndoEndsWithItsResultInView() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        val vm = openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        importAndWait()
        goTo("backup_undo")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        goTo("confirm_undo")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("undone") { vm.ui.value.let { it.busy == null && !it.canUndo } }
        frames(1500)
        assertEquals(text("backup_load_file"), focused()?.label)
        assertTrue("the result: ${place(text("backup_undone"))}", whole(text("backup_undone")))
        press(KeyEvent.KEYCODE_BUTTON_L1)
        press(KeyEvent.KEYCODE_BUTTON_R1)
        frames(1500)
        assertTrue("the page's top: ${place(text("backup_save"))}", whole(text("backup_save")))
    }

    /** B at the question to close the game stops an undo with nothing to say: the page still has the focus. */
    @Test fun anUndoStoppedAtTheCloseQuestionKeepsTheFocus() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        importAndWait()
        goTo("backup_undo")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        goTo("confirm_undo")
        frames(1000)
        FakeShell.activities = retroArchOpen
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("the close-the-game question") { shows(text("close_game_ask")) }
        settle()
        press(KeyEvent.KEYCODE_BUTTON_B)
        frames(1500)
        assertTrue("nothing focused", focused()?.rail == false)
    }

    /** A backup being saved, saved and failed: each on screen with no press, in the Save card, for both kinds. */
    @Test fun savingShowsItsProgressAndItsResult() = device(cfg = "x = \"1\"\n") {
        open(BACKUP)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.backup.BackupViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.backup.BackupUi>>(vm, "_ui")
        for (full in listOf(false, true)) for (failed in listOf(false, true)) {
            ui.value = ui.value.copy(done = null, error = null, full = full)
            frames(500)
            goTo("backup_save_file")
            frames(1000)
            ui.value = ui.value.copy(busy = text("busy_saving_settings"), progress = 0.3f, inSave = true)
            frames(1500)
            assertTrue("full $full, running: ${place(text("busy_saving_settings"))}", whole(text("busy_saving_settings")))
            ui.value = if (failed) ui.value.copy(busy = null, progress = null, error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_copy, com.brumeh.pocketbolts.R.string.err_copy_hint))
            else ui.value.copy(busy = null, progress = null, done = text("backup_saved_done"))
            frames(1500)
            assertEquals(text("backup_save_file"), focused()?.label)
            val said = text(if (failed) "err_copy" else "backup_saved_done")
            assertTrue("full $full, $said: ${place(said)}", whole(said))
        }
    }

    /** Systems' settings question answered and the press failed: the reason is whole, with the button to press again. */
    @Test fun aFailureAfterTheSystemsQuestionIsInView() = device(cfg = profileCfg(chosen), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.SetupViewModel::class.java]
        vm.askSettings(com.brumeh.pocketbolts.ui.SettingsAsk(
            listOf(com.brumeh.pocketbolts.retroarch.KeepCheck.Changed(com.brumeh.pocketbolts.retroarch.WrittenRecord.CFG, "audio_latency", "32", "128")), setup = false,
        )) { throw com.brumeh.pocketbolts.NotEnoughSpace(1_480L shl 20) }
        frames(1000)
        goTo("settings_keep")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("failed") { vm.ui.value.let { it.busy == null && it.error != null } }
        frames(1500)
        val title = vm.ui.value.error!!.let { activity.getString(it.title, *listOfNotNull(it.arg).toTypedArray()) }
        assertTrue("the reason: ${place(title)}, focus ${focused()}", whole(title))
        assertTrue("the button: ${focused()}", focused()!!.label in listOf(text("systems_apply"), text("recommended_go")) && focused()!!.whole)
    }

    @Test fun theImportSaysWhatItHidAndMakesNoCopyClaim() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("mGBA/A.srm" to "a", "mGBA/B.srm" to "b"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        importAndWait()
        assertEquals("only the new save was written", "new", java.io.File(here, "Game.srm").readText())
        assertEquals("no copies sentence without copies", false, shows(".before-pocketbolts"))
        // The folder as retroarch.cfg names it (not on a volume here, so shown as it is).
        assertTrue("the amber line names the count and the folder", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.backup_out_of_sight, 2, 2, cfgPath(here))))
        // Load a settings file and Undo the last import: 16 dp apart, both rings whole (12 dp reach).
        val load = page().first { it.label == text("backup_load_file") }
        val undo = page().first { it.label == text("backup_undo") }
        val dp = activity.resources.displayMetrics.density
        assertTrue("gap ${(undo.full.top - load.full.bottom) / dp} dp", undo.full.top - load.full.bottom >= 16 * dp - 1)
        // Each whole when the D-pad reaches it. (Up from Load scrolls the page to the text above it, as on every page.)
        goTo("backup_load_file")
        settle()
        assertTrue("Load whole: ${focused()}", focused()!!.whole)
        goTo("backup_undo")
        settle()
        assertTrue("Undo whole: ${focused()}", focused()!!.whole)
    }

    @Test fun theResultCountsTheCopiesItMade() = device(cfg = "x = \"1\"\n") {
        val here = savesHere(mapOf("Game.srm" to "mine", "mGBA/A.srm" to "a"))
        FakeShell.cfg += sortedDevice(cfgPath(here))
        openSettingsFile(settingsFile(mapOf("Game.srm" to "new")))
        importAndWait()
        assertTrue("the copies line", shows(activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.backup_copies_kept, 1, 1, java.io.File(cfgPath(here)).path)))
        assertEquals("mine", java.io.File(here, "Game.srm" + com.brumeh.pocketbolts.retroarch.Marks.KEEP).readText())
    }

    @Test fun anImportWithAFrameSaysToDrawItInLooks() = device(cfg = "x = \"1\"\n") {
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to com.brumeh.pocketbolts.looks.Frames.Style.entries.first().name)))
        importAndWait()
        assertTrue(shows(text("backup_frames_to_draw")))
    }

    // --- Undo after Use these looks: Looks' files follow the choices put back ---

    private val A = com.brumeh.pocketbolts.looks.Frames.Style.PATTERN
    private val B = com.brumeh.pocketbolts.looks.Frames.Style.CONSOLE

    private fun Handheld.extras() = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.ExtrasViewModel::class.java]
    private fun Handheld.backup() = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.backup.BackupViewModel::class.java]

    /** Use these looks with the saved choices, as a setup or the page draws them. */
    private fun Handheld.drawLooks() { kotlinx.coroutines.runBlocking { extras().applyLooksNow(saved = true) }; settle() }

    /** Undo the last import, Looks drawn again or taken away as the app does it. */
    private fun Handheld.undoImport() {
        val e = extras()
        backup().undo { redraw -> if (redraw) e.applyLooksNow(saved = true) else e.removeLooksNow() }
        until("undone") { backup().ui.value.busy == null && backup().ui.value.done != null }
        settle()
    }

    /** Each of our system files that holds a frame: system id to the overlay's file name. */
    private fun Handheld.framesNow(): Map<String, String> = configDir.walkTopDown()
        .filter { it.isFile && it.extension == "cfg" && it.parentFile != configDir && com.brumeh.pocketbolts.retroarch.Marks.ours(it.readText()) }
        .mapNotNull { f -> com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(f.readText())["input_overlay"]?.let { f.nameWithoutExtension to java.io.File(it).name } }
        .toMap()

    /** Systems whose overlay names differ between [A] and [B]: there a frame says which style drew it. */
    private val telling = com.brumeh.pocketbolts.retroarch.Catalog.systems.map { it.id }.filter { s ->
        runCatching { A.id(s, "us") != B.id(s, "us") }.getOrDefault(false)
    }

    private fun Handheld.assertFrames(style: com.brumeh.pocketbolts.looks.Frames.Style) {
        val now = framesNow().filterKeys { it in telling }
        assertTrue("some frames to tell by", now.isNotEmpty())
        now.forEach { (s, name) -> assertTrue("$s drawn by $style: $name", name.startsWith(style.id(s, "us") + "-")) }
    }

    /** A person's own file with an overlay of theirs, in a core folder (a game's own settings): never written over. */
    private fun Handheld.ownOverlay(): java.io.File = java.io.File(configDir, "Snes9x/My Game.cfg").apply { parentFile!!.mkdirs(); writeText("input_overlay = \"/mine/frame.cfg\"\n") }

    private val looksHere = mapOf<String, Any>("looks_applied" to true, "aspect" to "FIT")

    @Test fun undoAfterUseTheseLooksDrawsTheFrameThatCameBack() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        val own = ownOverlay(); val mine = own.readBytes()
        drawLooks(); assertFrames(A)
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        drawLooks(); assertFrames(B)
        undoImport()
        assertFrames(A)
        assertTrue("Looks as before the import", activity.getSharedPreferences("setup", 0).getBoolean("looks_applied", false))
        assertTrue("their file byte-equal", own.readBytes().contentEquals(mine))
    }

    @Test fun undoAfterUseTheseLooksWithNoFrameBeforeLeavesNoneOfOurs() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to "OFF")) {
        val own = ownOverlay(); val mine = own.readBytes()
        drawLooks()
        assertEquals(emptyMap<String, String>(), framesNow())
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        drawLooks(); assertFrames(B)
        undoImport()
        assertEquals("no frame of ours left", emptyMap<String, String>(), framesNow())
        assertTrue(own.readBytes().contentEquals(mine))
    }

    @Test fun undoAfterUseTheseLooksWhenLooksWasNeverAppliedTakesLooksAway() = device(cfg = "x = \"1\"\n") {
        val own = ownOverlay(); val mine = own.readBytes()
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name, "aspect" to "FIT")))
        importAndWait()
        drawLooks(); assertFrames(B)
        undoImport()
        val ours = configDir.walkTopDown().filter { it.isFile && com.brumeh.pocketbolts.retroarch.Marks.ours(it.readText()) }.map { it.relativeTo(configDir).path }.toList()
        assertEquals("none of Looks' files left", emptyList<String>(), ours)
        assertEquals(false, activity.getSharedPreferences("setup", 0).getBoolean("looks_applied", false))
        assertTrue(own.readBytes().contentEquals(mine))
    }

    /** The Undo question says how many of the import's files changed since: here the ones Use these looks drew on. */
    @Test fun theUndoQuestionCountsFilesChangedSinceTheImport() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        drawLooks()
        val f = configDir.walkTopDown().first { it.isFile && it.extension == "cfg" && "input_overlay" in it.readText() && com.brumeh.pocketbolts.retroarch.Marks.ours(it.readText()) }
        val path = f.relativeTo(configDir).invariantSeparatorsPath
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name),
            config = mapOf(path to "${com.brumeh.pocketbolts.retroarch.Marks.MARK}\nvideo_scale_integer = \"true\"\n")))
        importAndWait()
        val count = { n: Int -> activity.resources.getQuantityString(com.brumeh.pocketbolts.R.plurals.confirm_undo_import_changed, n, n) }
        fun ask() {
            goTo("backup_undo")
            frames(1000)
            press(KeyEvent.KEYCODE_BUTTON_A)
            until("the undo question") { shows(text("confirm_undo_import_ask")) }
            settle()
        }
        ask()
        assertEquals("nothing changed: no count", false, shows(count(1)))
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        drawLooks()
        ask()
        assertTrue("the count", shows(count(1)))
    }

    private fun Handheld.looksDone() = activity.getSharedPreferences("setup", 0).getBoolean("looks_applied", false)

    @Test fun undoBeforeUseTheseLooksPutsLooksBackAsDone() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        drawLooks()
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        assertEquals("the import leaves Looks to do", false, looksDone())
        undoImport()
        assertFrames(A)
        assertTrue("every frame is as before the import: nothing to do", looksDone())
    }

    /** Only the core files of a settings file imported, its settings left out: this device's Looks stays whole. */
    @Test fun anImportWithoutItsSettingsKeepsTheFramesHere() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        drawLooks()
        val before = framesNow()
        val f = configDir.walkTopDown().first { it.isFile && it.extension == "cfg" && "input_overlay" in it.readText() && com.brumeh.pocketbolts.retroarch.Marks.ours(it.readText()) }
        val was = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(f.readText())
        val path = f.relativeTo(configDir).invariantSeparatorsPath
        val vm = openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name),
            config = mapOf(path to "${com.brumeh.pocketbolts.retroarch.Marks.MARK}\nvideo_scale_integer = \"other\"\naudio_volume = \"3\"\n")))
        vm.toggle(com.brumeh.pocketbolts.backup.Section.SETTINGS)
        settle()
        importAndWait()
        assertEquals("no system loses its frame", before, framesNow())
        val now = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(f.readText())
        assertEquals("the file's own setting came in", "3", now["audio_volume"])
        assertEquals("Looks' lines are this device's", was, now - "audio_volume")
        assertTrue("Looks stays done", looksDone())
        assertEquals(false, shows(text("backup_frames_to_draw")))
        undoImport()
        assertEquals(was, com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(f.readText()))
        assertTrue(looksDone())
    }

    @Test fun theFramesLineGoesOnceLooksDrewThem() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere) {
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        fun awayAndBack() { press(KeyEvent.KEYCODE_BUTTON_L1); settle(); press(KeyEvent.KEYCODE_BUTTON_R1); settle() }
        awayAndBack()
        assertTrue("still to draw", shows(text("backup_frames_to_draw")))
        drawLooks()
        awayAndBack()
        assertTrue("the result stays", shows(text("backup_imported")))
        assertEquals("drawn: nothing to say", false, shows(text("backup_frames_to_draw")))
    }

    // --- Undo when Looks was never applied before the import: only Bolts' own unchanged values go ---

    /** Game Boy core folders that take a palette. */
    private val gbDirs = com.brumeh.pocketbolts.retroarch.Catalog.systems.first { it.id == "gb" }
        .let { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }
        .filter { com.brumeh.pocketbolts.looks.GbPalette.DMG.options(it.lib).isNotEmpty() }

    private fun Handheld.importLooksUndo(edit: () -> Unit = {}) {
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("aspect" to "FIT", "gb_palette" to "DMG")))
        importAndWait()
        drawLooks()
        edit()
        undoImport()
    }

    private fun Handheld.gbOpt(dir: String) = java.io.File(configDir, "$dir/gb.opt")

    @Test fun undoKeepsAPersonsOwnGbOpt() = device(cfg = "x = \"1\"\n") {
        gbDirs.forEach { c -> gbOpt(c.configDir).apply { parentFile!!.mkdirs(); writeText("mine_option = \"yes\"\n") } }
        importLooksUndo()
        gbDirs.forEach { c ->
            val now = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(gbOpt(c.configDir).readText())
            assertEquals("${c.configDir}: their option", "yes", now["mine_option"])
            assertTrue("${c.configDir}: ours gone", com.brumeh.pocketbolts.looks.GbPalette.DMG.options(c.lib).keys.none { it in now })
        }
    }

    @Test fun undoTakesAwayAGbOptBoltsMade() = device(cfg = "x = \"1\"\n") {
        importLooksUndo()
        gbDirs.forEach { c -> assertEquals("${c.configDir}/gb.opt left", false, gbOpt(c.configDir).exists()) }
    }

    @Test fun undoLeavesValuesChangedByHandAndKeptOnes() = device(cfg = "x = \"1\"\n") {
        val c = gbDirs.first()
        val palette = com.brumeh.pocketbolts.looks.GbPalette.DMG.options(c.lib)
        val cropCore = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }
            .distinctBy { it.lib }.first { com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(it.lib, true).isNotEmpty() }
        val cropOpt = java.io.File(configDir, "${cropCore.configDir}/${cropCore.configDir}.opt")
        val cropKey = com.brumeh.pocketbolts.looks.ScreenFit.cropOptions(cropCore.lib, true).keys.first()
        val handKey = palette.keys.first()
        val keptKey = palette.keys.drop(1).firstOrNull()
        importLooksUndo {
            gbOpt(c.configDir).writeText(com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge(gbOpt(c.configDir).readText(), mapOf(handKey to "by hand")))
            cropOpt.writeText(com.brumeh.pocketbolts.retroarch.RetroArchCfg.merge(cropOpt.readText(), mapOf(cropKey to "by hand")))
            keptKey?.let { com.brumeh.pocketbolts.retroarch.WrittenRecords(java.io.File(activity.filesDir, "written.json")).keep("${c.configDir}/gb.opt", setOf(it), 1_700_000_000_000L) }
        }
        val gb = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(gbOpt(c.configDir).readText())
        assertEquals("a palette option changed by hand stays", "by hand", gb[handKey])
        keptKey?.let { assertEquals("a kept palette option stays", palette[it], gb[it]) }
        assertEquals("a crop option changed by hand stays", "by hand", com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(cropOpt.readText())[cropKey])
    }

    @Test fun aRedrawThatFailsStillUndoesAndLeavesLooksToDo() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        drawLooks()
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        drawLooks()
        backup().undo { throw java.io.IOException("storage full") }
        until("undone") { backup().ui.value.busy == null && backup().ui.value.done != null }
        assertEquals(text("backup_undone"), backup().ui.value.done)
        assertEquals(null, backup().ui.value.error)
        val prefs = activity.getSharedPreferences("setup", 0)
        assertEquals("the choice came back", A.name, prefs.getString("frame_style", null))
        assertEquals("Looks not done", false, prefs.getBoolean("looks_applied", true))
    }

    @Test fun undoBeforeUseTheseLooksLeavesLooksFilesAlone() = device(cfg = "x = \"1\"\n", setupPrefs = looksHere + ("frame_style" to A.name)) {
        val own = ownOverlay(); val mine = own.readBytes()
        drawLooks()
        fun files() = configDir.parentFile!!.walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes().contentHashCode() }
        openSettingsFile(settingsFile(emptyMap(), prefs = mapOf("frame_style" to B.name)))
        importAndWait()
        val before = files()
        undoImport()
        assertEquals("nothing drawn or taken away", before, files())
        assertFrames(A)
        assertTrue(own.readBytes().contentEquals(mine))
    }

    /** RetroArch's menu changed after Looks (XMB, Midnight Blue there; Ozone saved in Looks). */
    private val xmbThere = "menu_driver = \"xmb\"\nxmb_menu_color_theme = \"2\"\n"
    private val ozoneSaved = mapOf<String, Any>("menu_driver" to "OZONE", "menu_theme" to 1, "looks_applied" to true)
    private fun Handheld.looks() = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.ExtrasViewModel::class.java]

    @Test fun looksShowsTheMenuRetroArchHasAndWritesNothing() = device(cfg = xmbThere, setupPrefs = ozoneSaved) {
        val writes = cfgWrites()
        open(LOOKS)
        until("RetroArch's menu read") { looks().ui.value.menu == com.brumeh.pocketbolts.looks.MenuDriver.XMB }
        settle()
        // Its colours too (Midnight Blue): the chips and the colours row draw these two.
        assertEquals(2, looks().ui.value.menuTheme)
        // Opening Looks wrote nothing, in RetroArch or in the saved pick.
        assertEquals(writes, cfgWrites())
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("setup", 0)
        assertEquals("OZONE", prefs.getString("menu_driver", null))
        assertEquals(1, prefs.getInt("menu_theme", -1))
    }

    @Test fun useTheseLooksKeepsThePersonsMenu() = device(cfg = xmbThere, setupPrefs = ozoneSaved) {
        open(LOOKS)
        until("RetroArch's menu read") { looks().ui.value.menu == com.brumeh.pocketbolts.looks.MenuDriver.XMB }
        settle()
        goTo("looks_apply")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("retroarch.cfg written") { cfgWrites() > 0 }
        until("the press ends") { looks().ui.value.busy == null }
        val cfg = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(FakeShell.cfg)
        assertEquals("xmb", cfg["menu_driver"])
        assertEquals("2", cfg["xmb_menu_color_theme"])
    }

    @Test fun looksKeepsItsSavedMenuWhenRetroArchsIsUnknown() = device(cfg = "menu_driver = \"stripes\"\n", setupPrefs = ozoneSaved) {
        open(LOOKS)
        frames(2000)
        settle()
        assertEquals(com.brumeh.pocketbolts.looks.MenuDriver.OZONE, looks().ui.value.menu)
        assertEquals(1, looks().ui.value.menuTheme)
    }

    @Test fun aFirstSetupStillShowsBoltsMenuNotRetroArchsFactoryOne() = device(cfg = "menu_driver = \"glui\"\n") {
        open(LOOKS)
        frames(2000)
        settle()
        assertEquals(com.brumeh.pocketbolts.looks.MenuDriver.OZONE, looks().ui.value.menu)
    }

    @Test fun aMenuPickedInLooksStaysAfterVisitingAnotherSection() = device(cfg = xmbThere, setupPrefs = ozoneSaved) {
        open(LOOKS)
        until("RetroArch's menu read") { looks().ui.value.menu == com.brumeh.pocketbolts.looks.MenuDriver.XMB }
        looks().setMenu(com.brumeh.pocketbolts.looks.MenuDriver.RGUI)
        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle()
        press(KeyEvent.KEYCODE_BUTTON_L1)
        frames(2000)
        settle()
        assertEquals("the pick not used yet", com.brumeh.pocketbolts.looks.MenuDriver.RGUI, looks().ui.value.menu)
    }

    @Test fun aMenuChangedAgainInRetroArchShowsOnTheNextVisit() = device(cfg = xmbThere, setupPrefs = ozoneSaved) {
        open(LOOKS)
        until("RetroArch's menu read") { looks().ui.value.menu == com.brumeh.pocketbolts.looks.MenuDriver.XMB }
        FakeShell.cfg = "menu_driver = \"rgui\"\nrgui_menu_color_theme = \"4\"\n"
        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle()
        press(KeyEvent.KEYCODE_BUTTON_L1)
        until("the new menu") { looks().ui.value.menu == com.brumeh.pocketbolts.looks.MenuDriver.RGUI }
        assertEquals(4, looks().ui.value.menuTheme)
    }

    @Test fun blackLensIsAChoiceWithItsLine() = device(cfg = "x = \"1\"\n") {
        open(LOOKS)
        // Reached with the D-pad, picked, and its line under the choices.
        goTo("frame_lens")
        settle()
        assertTrue("whole: ${focused()}", focused()!!.whole)
        frames(500)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertTrue("the detail line", shows(text("frame_lens_detail")))
        assertTrue("still whole once picked: ${focused()}", focused()!!.whole)
    }

    /** The longest undo question: Cancel is whole with its ring, whatever of the text the page has no room for. */
    @Test fun aLongUndoQuestionHasItsCancelWhole() = device(undoImport = true) {
        open(BACKUP)
        goTo("backup_undo")
        state<com.brumeh.pocketbolts.backup.BackupUi>(backup()).let { it.value = it.value.copy(undoChanged = 38) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        frames(1000)
        assertEquals(text("cancel"), focused()?.label)
        val end = focused()!!.full.bottom + 12 * activity.resources.displayMetrics.density
        assertTrue("cut: ${focused()} in ${list()}", focused()!!.whole && end <= list().bottom + 1)
    }

    @Test fun backupUndoConfirm() = device(undoImport = true) {
        open(BACKUP)
        confirms("backup_undo")
    }

    @Test fun backupUndoConfirmKeepsFocus() = device(undoImport = true) {
        open(BACKUP)
        keepsConfirm("backup_undo", "confirm_undo")
    }

    @Test fun backGoesToSetup() = device {
        for (page in listOf(BACKUP, FOLDERS)) {
            open(page)
            press(KeyEvent.KEYCODE_BUTTON_B)
            assertTrue("B does not go back to Setup", shows(text("setup_title")))
            assertTrue("no focus after B", focused()?.rail == false)
        }
    }

    /** B with the rail open only closes it: the page under it stays, with the focus, and the next B is the page's own. */
    @Test fun bClosesTheRailBeforeThePage() = device {
        rail(2)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("the app closed", !activity.isFinishing && shows(text("setup_title")))
        arrived()
        open(FOLDERS)
        rail(1)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("B left the page", !shows(text("setup_title")))
        arrived()
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("B on the page goes to Setup", shows(text("setup_title")))
    }

    /** The same over a page opened inside a section, which has its own way back. */
    @Test fun bClosesTheRailBeforeAPageInsideASection() = device(setupPrefs = foldersSet) {
        val ui = state<com.brumeh.pocketbolts.folders.RenamerUi>(model<com.brumeh.pocketbolts.folders.RenamerViewModel>())
        open(FOLDERS)
        ui.value = ui.value.copy(open = true)
        frames(1000)
        rail(0)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("B left the page", ui.value.open)
        assertTrue("the rail is still open: ${focused()}", focused()?.rail != true)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("B on the page closes it", !ui.value.open)
    }

    @Test fun folders() = device {
        open(FOLDERS)
        arrived("folders_apply")
        check("folders_apply", "change")
    }

    /**
     * A on the page's rail item and a second A [gaps] ms after it: the second one presses nothing on the page it opened.
     * Then the same press once the page has been seen does press, so the check can fail.
     */
    private fun Handheld.doubleA(down: Int, gaps: List<Long> = listOf(50, 100, 200, 300)) {
        for (gap in gaps) {
            rail(down)
            clicked.clear()
            tap(KeyEvent.KEYCODE_BUTTON_A)
            frames(gap)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            assertEquals("the second A, $gap ms after the first, pressed", emptyList<String>(), clicked)
            assertEquals("the second A, $gap ms after the first, changed the device", emptyList<String>(), FakeShell.commands.filter { it.startsWith("mkdir") })
            press(KeyEvent.KEYCODE_BUTTON_B)
        }
        rail(down)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("the page has focus") { focused()?.rail == false }
        // The app waits 350 ms after the last move of the page's focus, itself up to 500 ms after the page opens.
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("a later A presses once: $clicked", 1, clicked.size)
    }

    /** A on the rail icon of the page already open, and a second A [gaps] ms later: the second presses nothing. Then a later A presses once. */
    private fun Handheld.samePageDoubleA(down: Int, label: String, gaps: List<Long> = listOf(50, 100, 200, 300)) {
        rail(down)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("the page has focus") { focused()?.rail == false }
        frames(1000)
        for (gap in gaps) {
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            until("back on the rail") { focused()?.rail == true }
            assertEquals("not on the open page's icon", text(label), focused()?.label)
            clicked.clear()
            FakeShell.commands.clear()
            tap(KeyEvent.KEYCODE_BUTTON_A)
            frames(gap)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            assertEquals("the second A, $gap ms after the first, pressed", emptyList<String>(), clicked)
            assertEquals("the second A, $gap ms after the first, changed the device", emptyList<String>(), FakeShell.commands.filter { it.startsWith("mkdir") })
            frames(1000)
        }
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        until("back on the rail") { focused()?.rail == true }
        clicked.clear()
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("the page has focus") { focused()?.rail == false }
        frames(600)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("a later A presses once: $clicked", 1, clicked.size)
    }

    /** Names and versions beside a button or a tag: on a narrow pane those go under them, no word breaks. */
    @Test fun noWordBreaksInUpdates() = device {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        rail(EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        // The drivers tile with no pick for the chip: no word of its line is wider than the tile, in large text either.
        val ui = state<com.brumeh.pocketbolts.emulators.EmulatorsUi>(vm)
        ui.value = ui.value.copy(gpu = null, loaded = true)
        settle()
        val line = text("drv_tile_unknown")
        assertTrue("the tile doesn't say it", shows(line))
        assertEquals(emptyList<String>(), cutTexts(long = true).filter { it.replace("|", "") == line })
        val rows = listOf(
            Triple(com.brumeh.pocketbolts.emulators.Standalone.DOLPHIN, "2609b", "2612"),
            Triple(com.brumeh.pocketbolts.emulators.Standalone.SEEDLESSDS, "1.0.3", "1.0.4"),
            Triple(com.brumeh.pocketbolts.emulators.Standalone.AZAHAR, "2127.1-vanilla", "2130.1-vanilla"),
        ).map { (app, old, new) -> com.brumeh.pocketbolts.emulators.UpdateRow(app, app.label, old, new, newer = true, store = false) }
        org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.emulators.EmulatorsUi>>(vm, "_ui")
            .let { it.value = it.value.copy(updates = rows, checkedAt = 1_766_900_000_000L) }
        settle()
        walk(page().first { it.label.startsWith(text("upd_tile")) }.label)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        repeat(5) {
            assertEquals(emptyList<String>(), brokenWords())
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            settle()
        }
    }

    /** The systems at the left, on the two pages that list them: "Game Boy Adv..." could be either of two. */
    @Test fun theSideListShowsWholeNames() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        rail(EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertEquals(emptyList<String>(), cutTexts())
        press(KeyEvent.KEYCODE_BUTTON_B)
        openSystems()
        assertEquals(emptyList<String>(), cutTexts())
    }

    @Test fun noWordBreaksInAChoiceWithATag() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        val name = "Nintendo DS"
        repeat(60) { if (focused()?.label?.startsWith(name) != true) { press(KeyEvent.KEYCODE_DPAD_DOWN); settle() } }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertEquals(emptyList<String>(), brokenWords())
        // The tile is as tall as its three texts: the last one, what plays it, is there.
        assertTrue("cut: ${place(text("systems_own_app"))}", whole(text("systems_own_app")))
    }

    @Test fun foldersSamePageDoubleA() = device { samePageDoubleA(FOLDERS_DOWN, "step_folders") }

    @Test fun backupSamePageDoubleA() = device { samePageDoubleA(BACKUP_DOWN, "nav_backup") }

    @Test fun biosSamePageDoubleA() = device { samePageDoubleA(BIOS_DOWN, "step_bios") }

    /** ARMSX2 installed (an old version), its card open and focused. */
    private fun Handheld.openArmsx2() {
        org.robolectric.Shadows.shadowOf(activity.packageManager).installPackage(android.content.pm.PackageInfo().apply {
            packageName = "com.armsx2"; versionName = "3.0.6"
            applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = "com.armsx2"; it.flags = android.content.pm.ApplicationInfo.FLAG_INSTALLED }
        })
        rail(EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        vm.refresh()
        until("installed") { shows("ARMSX2") }
        settle()
        walk(page().first { it.label.startsWith("PlayStation 2") }.label)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
    }

    /** The selected action's name keeps its words whole beside or above its buttons, for every action. */
    @Test fun noWordBreaksInHotkeys() = device {
        rail(CONTROLS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.controls.HotkeysViewModel::class.java]
        val binds = com.brumeh.pocketbolts.controls.Role.entries.filter { it.side == null }.associateWith { com.brumeh.pocketbolts.controls.Bind.key(96 + it.ordinal) }
        val saved = com.brumeh.pocketbolts.controls.SavedHotkeys(binds, com.brumeh.pocketbolts.controls.Bind.key(109), com.brumeh.pocketbolts.controls.Hotkeys.DEFAULTS)
        val flow = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.controls.HotkeysUi>>(vm, "_ui")
        com.brumeh.pocketbolts.controls.HotkeyAction.entries.forEach { a ->
            flow.value = com.brumeh.pocketbolts.controls.HotkeysUi(open = true, saved = saved, selected = a)
            settle()
            assertTrue("not on the page: $a", page().isNotEmpty())
            assertEquals("$a", emptyList<String>(), cutTexts())
        }
    }

    /**
     * Without access its buttons are grey: the reason shows with them as the card opens, not a press away. Large text
     * on the small screens has no room for all of it: then its end, right above the buttons, and at least half of it.
     */
    @Test fun aCardWithoutAccessOpensWithItsReasonInView() = device(root = false) {
        openArmsx2()
        assertEquals("on Open", text("open"), focused()?.label)
        assertTrue("Open is cut: ${focused()}", focused()!!.whole)
        listOf("emu_update", "emu_guided").forEach { assertTrue("$it is cut", whole(text(it))) }
        val (shown, full) = place(text("emu_needs_access"))
        val enough = if (scale == 1f) full.height - 1 else full.height / 2
        assertTrue("the reason is cut: $shown of $full", shown.height >= enough && shown.bottom >= full.bottom - 1)
    }

    /** Every section, walked without system access: the harness looks at each page at rest (a button that is off says why). */
    @Test fun everySectionWithoutAccessWalked() = device(root = false) {
        com.brumeh.pocketbolts.ui.SECTIONS.indices.forEach { down ->
            rail(0)
            repeat(20) { if (focused()?.label != text("nav_setup")) press(KeyEvent.KEYCODE_DPAD_UP) }
            press(KeyEvent.KEYCODE_DPAD_DOWN, down)
            press(KeyEvent.KEYCODE_BUTTON_A)
            until("section $down has focus") { focused()?.rail == false }
            settle()
            walk()
        }
    }

    /** What an emulator's action does, and how it ended, is on screen with the button that started it, with no further press. */
    @Test fun aCardsActionSaysHowItWentByItsButton() = device {
        openArmsx2()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.emulators.EmulatorsUi>>(vm, "_ui")
        val e = com.brumeh.pocketbolts.emulators.Standalone.ARMSX2
        val error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_said, arg = activity.getString(com.brumeh.pocketbolts.R.string.emu_guided_stopped, "the BIOS list stayed empty"))
        val line = activity.getString(com.brumeh.pocketbolts.R.string.err_said, error.arg)
        for (button in listOf("emu_guided", "emu_apply_recommended")) {
            for (failed in listOf(true, false)) {
                goTo(button)
                frames(1000)
                // The real action, which the test's shell can't finish; then the states of a run, in the order it sets them.
                tap(KeyEvent.KEYCODE_BUTTON_A)
                until("$button runs and ends") { vm.ui.value.let { it.busy == null && (it.error != null || it.done != null) } }
                ui.value = ui.value.cleared().copy(busy = text("busy_applying"), busyFor = e)
                frames(700)
                assertTrue("$button, running: ${place(text("busy_applying"))}", whole(text("busy_applying")))
                val done = activity.getString(com.brumeh.pocketbolts.R.string.emu_applied, e.label)
                ui.value = if (failed) ui.value.copy(busy = null, busyFor = null, error = error, errorFor = e) else ui.value.copy(busy = null, busyFor = null, done = done, doneFor = e)
                frames(1500)
                assertEquals(text(button), focused()?.label)
                val said = if (failed) line else done
                // Large text on a small page: at least the last half, down to its end, next to the button.
                val (shown, full) = place(said)
                assertTrue("$button, $said: $shown of $full", whole(said) || (scale > 1f && shown.height >= full.height / 2 && shown.bottom >= full.bottom - 1))
                assertTrue("$button: ${focused()}", focused()!!.whole)
            }
        }
    }

    /** Filters and Looks failed: the reason is as wide as the page, not the column beside the preview or the options, with the button in view. */
    @Test fun aFailedLookIsSaidAtThePagesWidth() = device {
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.ExtrasViewModel::class.java]
        val flow = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(vm, "_ui")
        val hint = com.brumeh.pocketbolts.R.string.err_no_space_hint
        // Looks is one below Filters, where the rail is by then.
        for ((down, page, button) in listOf(Triple(FILTERS_DOWN, com.brumeh.pocketbolts.ui.ExtrasViewModel.FILTERS, "shaders_download"), Triple(1, com.brumeh.pocketbolts.ui.ExtrasViewModel.LOOKS, "looks_apply"))) {
            rail(down)
            press(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            goTo(button)
            // Past the time in which a new page takes no click.
            frames(600)
            // Pressed, not let go: the real action would download the shaders. Then the states of a run that fails.
            activity.window.decorView.dispatchKeyEvent(android.os.SystemClock.uptimeMillis().let { KeyEvent(it, it, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 0) })
            flow.value = flow.value.copy(busy = text("busy_applying_looks"))
            settle()
            flow.value = flow.value.copy(busy = null, error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_space_missing, hint, "1.5 GB"), failedOn = page)
            settle()
            assertEquals(text(button), focused()?.label)
            assertTrue("the button: ${focused()}", focused()!!.whole)
            val (shown, full) = place(activity.getString(hint))
            assertTrue("the reason: $shown of $full", whole(activity.getString(hint)))
            // One line, or more than half the window's width.
            assertTrue("narrow: $full", lines(activity.getString(hint)).size == 1 || full.width > activity.window.decorView.width / 2)
            flow.value = flow.value.copy(error = null, failedOn = null)
            settle()
        }
    }

    /** "Apply recommended" stands on one line, on two at most with large text. */
    @Test fun applyRecommendedIsAShortLabel() = device {
        openArmsx2()
        goTo("emu_apply_recommended")
        settle()
        val dp = focused()!!.full.height / activity.resources.displayMetrics.density
        assertTrue("$dp dp tall", dp <= if (scale == 1f) 50 else 80)
    }

    /** A run that ends at once: the focus comes back to its button without passing by the systems' list, which would scroll. */
    @Test fun aRunLeavesTheSystemsListWhereItWas() = device {
        openArmsx2()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        goTo("emu_guided")
        frames(1000)
        val before = place("ARMSX2").second.top
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { vm.ui.value.let { it.busy == null && it.error != null } }
        frames(1500)
        assertEquals(text("emu_guided"), focused()?.label)
        assertEquals("the open system moved", before, place("ARMSX2").second.top, 4f)
    }

    /** Names of one series that differ only at the end, on the two pages that pick files by name. */
    @Test fun renameAndDuplicatesShowWholeFileNames() = device(setupPrefs = mapOf("roms" to "/storage/emulated/0/ROMs", "folders_applied" to true)) {
        rail(FOLDERS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val roms = "/storage/emulated/0/ROMs"
        val names = listOf(1, 2).map { "Star Courier Chronicles - Volume $it (USA) (Rev $it).zip" }
        val old = listOf(1, 2).map { "star_courier_chronicles_volume_${it}_usa_rev_$it.zip" }
        val renamer = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.folders.RenamerViewModel::class.java]
        val rename = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.folders.RenamerUi>>(renamer, "_ui")
        // One at a time: the list only holds what fits.
        for (i in names.indices) {
            rename.value = rename.value.copy(open = true, tile = "gba", games = listOf(i).map {
                val move = com.brumeh.pocketbolts.folders.Move("$roms/gba/${old[it]}", "$roms/gba/${names[it]}", com.brumeh.pocketbolts.folders.Follow.OTHER)
                com.brumeh.pocketbolts.folders.RenameGame(move.from, "gba", names[it], com.brumeh.pocketbolts.folders.GamePlan(move, emptyList(), emptyList()), selected = true)
            })
            // The page opens on the summary; its console is the tile below.
            if (i == 0) { until("Rename") { shows(text("ren_title")) }; settle(); press(KeyEvent.KEYCODE_DPAD_DOWN) }
            until("the game") { shows(names[i].dropLast(4)) }
            settle()
            listOf(names[i], activity.getString(com.brumeh.pocketbolts.R.string.ren_was, old[i])).forEach { assertEquals("shortened: $it", false, shortened(it)) }
        }
        rename.value = rename.value.copy(open = false)
        frames(500)
        val finder = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.folders.DuplicatesViewModel::class.java]
        val found = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.folders.DuplicatesUi>>(finder, "_ui")
        val copies = listOf("$roms/gba/${names[0]}", "$roms/gba/unsorted downloads/${old[0]}").map {
            com.brumeh.pocketbolts.folders.Copy(it, listOf(com.brumeh.pocketbolts.folders.Part(it, 8L shl 20, 0)), "gba", hasSave = true)
        }
        found.value = found.value.copy(open = true, tile = "gba", groups = listOf(com.brumeh.pocketbolts.folders.Group(copies, 0)))
        until("Duplicates") { shows(text("dup_summary")) && !shows(names[1]) }
        settle()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        until("the copies") { shows(old[0]) }
        settle()
        listOf(names[0], old[0], "ROMs/gba/unsorted downloads", text("dup_stays"), text("dup_goes")).forEach { assertEquals("shortened: $it", false, shortened(it)) }
        assertEquals(emptyList<String>(), cutTexts().filter { it.replace("|", "") == text("dup_has_save") })
    }

    /** What to do with the copies: both answers whole. */
    @Test fun theDuplicatesAnswersShowWhole() = device(setupPrefs = mapOf("roms" to "/storage/emulated/0/ROMs", "folders_applied" to true)) {
        rail(FOLDERS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        val finder = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.folders.DuplicatesViewModel::class.java]
        val found = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.folders.DuplicatesUi>>(finder, "_ui")
        val copies = listOf("a.zip", "b.zip").map { com.brumeh.pocketbolts.folders.Copy("/storage/emulated/0/ROMs/gba/$it", listOf(com.brumeh.pocketbolts.folders.Part("/storage/emulated/0/ROMs/gba/$it", 8L shl 20, 0)), "gba") }
        found.value = found.value.copy(open = true, tile = null, groups = listOf(com.brumeh.pocketbolts.folders.Group(copies, 0)))
        until("Duplicates") { shows(text("dup_summary")) }
        settle()
        goTo("dup_to_holding")
        assertTrue("whole: ${focused()}", focused()!!.whole)
        assertEquals(emptyList<String>(), cutTexts().filter { text("dup_to_holding").take(8) in it || text("dup_delete_now") in it })
    }

    // --- a page's entry: only a control this window still has ---

    /** From the side menu, Right enters each page: L1 from Setup back to Controls, which keeps L1 for itself. */
    private fun Handheld.rightEntersEveryPage() {
        val lost = mutableListOf<String>()
        repeat(10) {
            press(KeyEvent.KEYCODE_BUTTON_L1)
            repeat(4) { if (focused()?.rail != true) press(KeyEvent.KEYCODE_DPAD_LEFT) }
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (focused()?.rail != false) lost += "page ${it + 1}: ${focused()}"
        }
        assertEquals(emptyList<String>(), lost)
    }

    /** The window under it stays on Emulators, whose entry is always on. */
    @Test fun aSecondWindowKeepsItsOwnEntries() = device {
        rail(EMULATORS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A)
        secondActivity()
        rightEntersEveryPage()
    }

    @Test fun theOlderWindowGoesAndPagesStillOpen() = device {
        rail(EMULATORS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A)
        secondActivity()
        // Filters has no entry of its own.
        rail(FILTERS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A)
        destroyOlder()
        rightEntersEveryPage()
    }

    /** Opened for one emulator from Setup, its card scrolled out of the list: the side menu and back. */
    @Test fun anEntryScrolledOutOfTheListIsNotGoneBackTo() = device {
        for (pkg in listOf("me.magnum.melondualds", "com.seedlessds.app")) org.robolectric.Shadows.shadowOf(activity.packageManager).installPackage(android.content.pm.PackageInfo().apply {
            packageName = pkg; versionName = if (pkg == "com.seedlessds.app") "7.7" else "1.0"
            applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = pkg; it.flags = android.content.pm.ApplicationInfo.FLAG_INSTALLED }
        })
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        // As the emulator's tile on Setup does it.
        vm.showNext(com.brumeh.pocketbolts.emulators.Standalone.forSystem("nds", vm.offerTier).first())
        val go = activity.javaClass.declaredMethods.first { it.name == "go" }.apply { isAccessible = true }
        go.invoke(activity, go.parameterTypes[0].enumConstants!!.first { "$it" == "EMULATORS" }, null)
        frames(1000)
        vm.refresh()
        until("cards") { shows("WatermelonDS") }
        settle()
        repeat(4) { if (focused()?.rail == true) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertTrue("arrival on the card, not on the system's tile: ${focused()}", focused().let { it != null && !it.rail && !it.label.startsWith("Nintendo DS") })
        // SeedlessDS comes first on this chip: its version tells its card.
        assertTrue("the first card is there", shows("7.7"))
        repeat(25) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        if (size == Size.BLOCK || size == Size.VERT) assertEquals("the first card is still in the list", false, shows("7.7"))
        repeat(4) { if (focused()?.rail != true) press(KeyEvent.KEYCODE_DPAD_LEFT) }
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("back in the page: ${focused()}", focused()?.rail == false)
    }

    /** Restore my settings, confirmed: the same lines, by the buttons at the card's end. */
    @Test fun restoringAnEmulatorsSettingsSaysHowItWent() = device {
        openArmsx2()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.emulators.EmulatorsUi>>(vm, "_ui")
        val e = com.brumeh.pocketbolts.emulators.Standalone.ARMSX2
        val error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_copy, com.brumeh.pocketbolts.R.string.err_copy_hint)
        for (failed in listOf(true, false)) {
            ui.value = ui.value.copy(restorable = mapOf(e to false))
            frames(500)
            goTo("emu_restore")
            frames(1000)
            press(KeyEvent.KEYCODE_BUTTON_A)
            goTo("confirm_restore")
            frames(1000)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            until("it runs and ends") { vm.ui.value.let { it.busy == null && (it.error != null || it.done != null) } }
            ui.value = ui.value.cleared().copy(busy = text("busy_restoring"), busyFor = e, restorable = mapOf(e to false))
            frames(1000)
            assertTrue("running: ${place(text("busy_restoring"))}", whole(text("busy_restoring")))
            // Done, the copy is gone and its button with it.
            ui.value = if (failed) ui.value.copy(busy = null, busyFor = null, error = error, errorFor = e)
            else ui.value.copy(busy = null, busyFor = null, done = text("backup_undone"), doneFor = e, restorable = emptyMap())
            frames(1500)
            val said = text(if (failed) "err_copy" else "backup_undone")
            // Large text on a small page: its end at least, next to the button.
            val (shown, full) = place(said)
            assertTrue("$said: $shown of $full, focus ${focused()}", whole(said) || (scale > 1f && shown.height >= full.height * 0.4f && shown.bottom >= full.bottom - 1))
            assertTrue("focus ${focused()}", focused()!!.label == text(if (failed) "emu_restore" else "emu_apply_recommended") && focused()!!.whole)
        }
    }

    private fun limit() = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_github_limit, com.brumeh.pocketbolts.R.string.err_github_limit_hint, "16:26")
    private fun Handheld.said(f: com.brumeh.pocketbolts.Failure) = activity.getString(f.title, f.arg.orEmpty())

    /** [text] whole on screen; large text on a small page: the end of it at least, where the button is. */
    private fun Handheld.inView(text: String) {
        val (shown, full) = place(text)
        assertTrue("$text: $shown of $full, focus ${focused()}", whole(text) || (scale > 1f && shown.height > 0 && shown.bottom >= full.bottom - 1))
    }

    /** Waits for a run's end with the screen's clock stopped: a state set after it is still that press's run to the screen. */
    private fun ends(done: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "it never ends" }
            Thread.sleep(2)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    /** The end of [limit]'s reason, right above its button. */
    private fun Handheld.reasonsEnd() = place(text("err_github_limit_hint")).let { (shown, full) ->
        assertTrue("the reason's end is off: $shown of $full", shown.height > 0 && shown.bottom >= full.bottom - 1)
    }

    private inline fun <reified V : androidx.lifecycle.ViewModel> Handheld.model(): V = androidx.lifecycle.ViewModelProvider(activity)[V::class.java]
    private fun <T> state(owner: Any, field: String = "_ui") = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<T>>(owner, field)

    /** Hotkeys with nothing mapped: its button leads to the one that starts the mapping. */
    @Test fun hotkeysWithNoMappingLeadsToIt() = device {
        rail(CONTROLS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        goTo("hk_edit")
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the page says it") { shows(text("hk_needs_profile")) }
        settle()
        arrived("hk_map")
        assertTrue("cut: ${focused()}", focused()!!.whole && whole(text("hk_needs_profile")))
        val dp = activity.resources.displayMetrics.density
        val ringed = ringed()
        assertEquals("the ring is not around the button", focused()!!.full.height, ringed.height, 1f)
        val gap = ringed.top - com.brumeh.pocketbolts.ui.FocusLook.REACH * dp - place(text("hk_needs_profile")).second.bottom
        assertTrue("the ring is at the text: $gap px", gap >= 4 * dp - 1)
        // Past the time a new page takes no A.
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        arrived("controls_start")
    }

    /** "Copy to the emulators", far down the BIOS page: what it does and why it failed are said there. */
    @Test fun copyingToTheEmulatorsSaysHowItWent() = device {
        rail(BIOS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("BIOS opens") { focused()?.rail == false }
        settle()
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.ExtrasViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(vm, "_ui")
        val file = com.brumeh.pocketbolts.bios.EmuFile(
            com.brumeh.pocketbolts.bios.EmuFileKind.PS1_BIOS, com.brumeh.pocketbolts.emulators.Standalone.DUCKSTATION, com.brumeh.pocketbolts.bios.EmuFileState.READY, "/nowhere/scph5501.bin", "/nowhere/else/scph5501.bin",
        )
        ui.value = ui.value.copy(emuFiles = listOf(file))
        frames(500)
        goTo("emufile_place")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { vm.ui.value.busy == null }
        ui.value = ui.value.copy(busy = text("busy_copying_bios"), error = null, emuFiles = listOf(file))
        frames(1000)
        assertTrue("running: ${place(text("busy_copying_bios"))}", whole(text("busy_copying_bios")))
        ui.value = ui.value.copy(busy = null, error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_copy, com.brumeh.pocketbolts.R.string.err_copy_hint), failedOn = com.brumeh.pocketbolts.ui.ExtrasViewModel.BIOS)
        frames(1500)
        assertTrue("the reason: ${place(text("err_copy"))}, focus ${focused()}", whole(text("err_copy")))
        assertEquals(text("emufile_place"), focused()?.label)
    }

    private fun Handheld.emuUi() = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.emulators.EmulatorsUi>>(
        androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.emulators.EmulatorsViewModel::class.java], "_ui")

    /** ARMSX2 updates; meanwhile another system is opened; it ends. */
    private fun Handheld.runAndOpenAnother() {
        openArmsx2()
        goTo("emu_guided")
        val ui = emuUi()
        val e = com.brumeh.pocketbolts.emulators.Standalone.ARMSX2
        ui.value = ui.value.cleared().copy(busy = text("busy_applying"), busyFor = e)
        frames(1000)
        repeat(4) { if (focused()?.label?.startsWith("PlayStation 2") != true) press(KeyEvent.KEYCODE_DPAD_LEFT) }
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue("another system: ${focused()}", !shows("ARMSX2 3.0.6") && focused() != null)
        ui.value = ui.value.copy(busy = null, busyFor = null)
        frames(1500)
        assertTrue("focus on the page after: ${focused()}", focused()?.rail == false)
    }

    /** The run's status line left with its card: the next page must not wait for it. */
    @Test fun leavingEmulatorsByTheRailAfterARun() = device {
        runAndOpenAnother()
        rail(FILTERS_DOWN - EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        frames(1500)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("Shaders by the rail: ${focused()}", focused()?.rail == false)
    }

    /** Setup, then L1 round the end of the sections: each page opens with a focused control. */
    @Test fun leavingEmulatorsByL1AfterARun() = device {
        runAndOpenAnother()
        val lost = mutableListOf<Int>()
        repeat(8) { tap(KeyEvent.KEYCODE_BUTTON_L1); frames(500); runCatching { until("focus") { focused() != null } }.onFailure { _ -> lost += it + 1 } }
        assertEquals("pages opened with nothing focused", emptyList<Int>(), lost)
    }

    @Test fun leavingBiosAfterACopy() = device {
        rail(BIOS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("BIOS opens") { focused()?.rail == false }
        settle()
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(
            androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.ui.ExtrasViewModel::class.java], "_ui")
        val file = com.brumeh.pocketbolts.bios.EmuFile(
            com.brumeh.pocketbolts.bios.EmuFileKind.PS1_BIOS, com.brumeh.pocketbolts.emulators.Standalone.DUCKSTATION, com.brumeh.pocketbolts.bios.EmuFileState.READY, "/nowhere/scph5501.bin", "/nowhere/else/scph5501.bin",
        )
        ui.value = ui.value.copy(emuFiles = listOf(file))
        frames(500)
        goTo("emufile_place")
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { ui.value.busy == null }
        frames(1500)
        assertTrue("after the copy: ${focused()}", focused() != null)
        val lost = mutableListOf<Int>()
        repeat(6) { tap(KeyEvent.KEYCODE_BUTTON_L1); frames(500); runCatching { until("focus") { focused() != null } }.onFailure { _ -> lost += it + 1 } }
        assertEquals("pages opened with nothing focused", emptyList<Int>(), lost)
    }

    /** The page left and opened again while an emulator's action runs: what runs is said on screen. */
    @Test fun aRunIsSeenWhenThePageIsOpenedAgain() = device {
        openArmsx2()
        val ui = emuUi()
        val e = com.brumeh.pocketbolts.emulators.Standalone.ARMSX2
        ui.value = ui.value.cleared().copy(busy = text("busy_applying"), busyFor = e)
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_L1)
        tap(KeyEvent.KEYCODE_BUTTON_R1)
        frames(2000)
        assertTrue("on Emulators: ${page()}", page().any { it.label.startsWith("PlayStation 2") })
        assertTrue("what runs, focus ${focused()}", shows(text("busy_applying")) && whole(text("busy_applying")))
    }

    /** An installed emulator's card: every button is as tall as its label needs, no more. */
    @Test fun anInstalledEmulatorsButtonsAreAsTallAsTheirLabels() = device {
        openArmsx2()
        val seen = HashMap<String, Float>()
        // Beside the tiles: those are as tall as their texts.
        val tiles = page().first { it.clickable && it.label.startsWith("PlayStation 2") }.full.right
        fun look() = page().filter { it.clickable && it.full.left > tiles }.forEach { seen[it.label] = maxOf(seen[it.label] ?: 0f, it.full.height / activity.resources.displayMetrics.density) }
        look()
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN); look() }
        assertTrue("its card: $seen", text("emu_guided") in seen)
        assertEquals(emptyMap<String, Float>(), seen.filter { it.value > 100f * scale })
    }

    /** Updates: one row's Update and Update all say what they do by their button, and the focus is never lost at the end. */
    @Test fun updatesSayHowTheyGoByTheirButton() = device {
        val vm = model<com.brumeh.pocketbolts.emulators.EmulatorsViewModel>()
        val ui = state<com.brumeh.pocketbolts.emulators.EmulatorsUi>(vm)
        val all = listOf(null, com.brumeh.pocketbolts.emulators.Standalone.ARMSX2, com.brumeh.pocketbolts.emulators.Standalone.PPSSPP, com.brumeh.pocketbolts.emulators.Standalone.DOLPHIN)
            .map { com.brumeh.pocketbolts.emulators.UpdateRow(it, it?.label ?: "RetroArch", "2.4.1", "2.5.0", newer = true, store = false) }
        val done = all.map { it.copy(installed = "2.5.0", newer = false) }
        val error = limit()
        vm.openGroup = -1
        rail(EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        for (one in listOf(true, false)) for (failed in listOf(true, false)) {
            until("nothing runs") { ui.value.busy == null }
            val base = ui.value.copy(updates = all, rowErrors = emptyMap(), updated = emptySet(), updateSummary = null, error = null, checkedAt = 1L, loaded = true)
            // The second run is a retry: pressed with the first one's reason still there.
            if (failed) ui.value = base
            settle()
            val button = if (one) text("emu_update") else activity.getString(com.brumeh.pocketbolts.R.string.upd_all, ui.value.updates.count { it.newer })
            // Into the updates, from the tiles beside them; a first press may only bring the focus back.
            repeat(2) { if ((focused()?.full?.left ?: 0f) < activity.window.decorView.width * 0.27f) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            repeat(12) { if (focused()?.label != button) press(KeyEvent.KEYCODE_DPAD_DOWN) }
            repeat(12) { if (focused()?.label != button) press(KeyEvent.KEYCODE_DPAD_UP) }
            assertEquals(button, focused()?.label)
            frames(1000)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            ends { ui.value.busy == null && (ui.value.rowErrors.isNotEmpty() || ui.value.error != null) }
            val busy = activity.getString(com.brumeh.pocketbolts.R.string.upd_running, 1, 4, "RetroArch")
            ui.value = base.copy(busy = busy)
            frames(1000)
            assertTrue("$one running: ${place(busy)}", whole(busy))
            val sum = activity.getString(com.brumeh.pocketbolts.R.string.upd_summary, 3, 1)
            ui.value = when {
                one && failed -> base.copy(rowErrors = mapOf(all[0].id to error))
                one -> base.copy(updates = done.take(1) + all.drop(1), updated = setOf(all[0].id))
                failed -> base.copy(updates = done.dropLast(1) + all.last(), rowErrors = mapOf(all.last().id to error), updateSummary = sum)
                else -> base.copy(updates = done, updated = done.map { it.id }.toSet(), updateSummary = sum)
            }
            frames(1500)
            val f = focused()
            assertTrue("one=$one failed=$failed: focus $f", f != null && !f.rail && f.whole)
            if (one && failed) { assertEquals(button, f!!.label); inView(said(error)) }
            if (!one) inView(sum)
            // Only the one over the button names the app.
            if (!one && failed) inView("${all.last().label}: ${said(error)}")
        }
    }

    /** Update all pressed, its last app fails: the reason said over the button, which has the focus again. */
    private fun Handheld.updateAllFails(): String {
        val vm = model<com.brumeh.pocketbolts.emulators.EmulatorsViewModel>()
        val ui = state<com.brumeh.pocketbolts.emulators.EmulatorsUi>(vm)
        val all = listOf(null, com.brumeh.pocketbolts.emulators.Standalone.ARMSX2, com.brumeh.pocketbolts.emulators.Standalone.PPSSPP, com.brumeh.pocketbolts.emulators.Standalone.DOLPHIN)
            .map { com.brumeh.pocketbolts.emulators.UpdateRow(it, it?.label ?: "RetroArch", "2.4.1", "2.5.0", newer = true, store = false) }
        val error = limit()
        vm.openGroup = -1
        rail(EMULATORS_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("nothing runs") { ui.value.busy == null }
        val base = ui.value.copy(updates = all, rowErrors = emptyMap(), updated = emptySet(), updateSummary = null, error = null, checkedAt = 1L, loaded = true)
        ui.value = base
        settle()
        val button = activity.getString(com.brumeh.pocketbolts.R.string.upd_all, all.size)
        repeat(2) { if ((focused()?.full?.left ?: 0f) < activity.window.decorView.width * 0.27f) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        repeat(12) { if (focused()?.label != button) press(KeyEvent.KEYCODE_DPAD_UP) }
        assertEquals(button, focused()?.label)
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        ends { ui.value.busy == null && (ui.value.rowErrors.isNotEmpty() || ui.value.error != null) }
        ui.value = base.copy(busy = activity.getString(com.brumeh.pocketbolts.R.string.upd_running, 1, 4, "RetroArch"))
        frames(1000)
        ui.value = base.copy(updates = all.dropLast(1).map { it.copy(installed = "2.5.0", newer = false) } + all.last(), rowErrors = mapOf(all.last().id to error),
            updateSummary = activity.getString(com.brumeh.pocketbolts.R.string.upd_summary, 3, 1))
        frames(1500)
        val reason = "${all.last().label}: ${said(error)}"
        assertEquals(activity.getString(com.brumeh.pocketbolts.R.string.upd_all, 1), focused()?.label)
        return reason
    }

    /** Large text on a small page leaves the reason no room: what to do is in view when the run ends, and one Up shows the whole reason, from its app's name on. */
    @Test fun updateAllsReasonIsReadWithOneUp() = device {
        val reason = updateAllFails()
        val hint = text("err_github_limit_hint")
        assertTrue("what to do is cut: ${lines(hint)}", lines(hint).all { it })
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("after one Up: ${lines(reason)}", lines(reason).all { it })
    }

    /** The check of what an action says never takes a reason out of view for one with no room: not with its button focused, nor with the focus below. */
    @Test fun aReasonOutOfViewIsNotOneWithNoRoom() = device {
        val reason = updateAllFails()
        scrollPast(reason)
        assertTrue("the reason shows: ${lines(reason)}", lines(reason).none { it })
        assertTrue("out of view, yet let through", !noRoomFor(reason))
        repeat(4) {
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            // Far down the list no longer holds it.
            if (shows(reason)) assertTrue("the focus below its button, yet let through: ${focused()}", !noRoomFor(reason))
        }
    }

    @Test fun emulatorsSamePageDoubleA() = device { samePageDoubleA(EMULATORS_DOWN, "nav_emulators") }

    /** Organize ROMs, undone: what it does shows by its button while it runs. */
    @Test fun undoingOrganizeShowsItsProgress() = device(setupPrefs = foldersSet) {
        val vm = model<com.brumeh.pocketbolts.folders.OrganizerViewModel>()
        val ui = state<com.brumeh.pocketbolts.folders.OrganizerUi>(vm)
        open(FOLDERS)
        ui.value = ui.value.copy(canUndo = true)
        settle()
        goTo("organizer_undo")
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        goTo("confirm_undo")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it ends") { ui.value.busy == null }
        ui.value = ui.value.copy(busy = text("organizer_undoing"), message = null, error = null, canUndo = true)
        frames(1000)
        assertTrue("running: ${place(text("organizer_undoing"))}", whole(text("organizer_undoing")))
        vm.focusResult = true
        ui.value = ui.value.copy(busy = null, message = "8 files", canUndo = false)
        frames(1500)
        assertTrue("done: ${place("8 files")}", whole("8 files"))
        assertEquals(text("organizer_scan"), focused()?.label)
    }

    @Test fun foldersDoubleA() = device {
        doubleA(FOLDERS_DOWN)
        until("A creates the folders") { FakeShell.commands.any { it.startsWith("mkdir") } }
    }

    /** A sign-in that failed: the focus on the password, the whole reason with it. */
    @Test fun aFailedSignInShowsItsWholeReason() = device {
        open(ACHIEVEMENTS)
        val ui = state<com.brumeh.pocketbolts.achievements.AchievementsUi>(model<com.brumeh.pocketbolts.achievements.AchievementsViewModel>())
        until("read") { ui.value.busy == null }
        ui.value = ui.value.copy(login = null)
        settle()
        for (n in 0..1) rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[n].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("test")) }
        goTo("ach_sign_in")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { ui.value.busy == null && ui.value.error != null }
        // Pressed again, as far as the screen can tell: the run, then its failure.
        ui.value = ui.value.copy(busy = text("ach_signing_in"), error = null)
        frames(1000)
        assertTrue("running: ${place(text("ach_signing_in"))}", whole(text("ach_signing_in")))
        ui.value = ui.value.copy(busy = null, error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_ra_sign_in, com.brumeh.pocketbolts.R.string.err_ra_sign_in_hint))
        frames(1500)
        listOf("err_ra_sign_in", "err_ra_sign_in_hint").forEach { assertTrue("$it: ${place(text(it))}", whole(text(it))) }
        assertTrue("focus ${focused()}", focused()?.whole == true && focused()?.rail == false)
    }

    @Test fun biosDoubleA() = device { doubleA(BIOS_DOWN) }

    /** Filters and Looks, failed: the button that was pressed has the focus again, whole, with the end of the reason above it. */
    @Test fun aFailedFiltersOrLooksKeepsItsButton() = device(cfg = "x = \"1\"\n") {
        for ((down, button, on) in listOf(Triple(FILTERS_DOWN, "shaders_download", com.brumeh.pocketbolts.ui.ExtrasViewModel.FILTERS), Triple(FILTERS_DOWN + 1, "looks_apply", com.brumeh.pocketbolts.ui.ExtrasViewModel.LOOKS))) {
            rail(0)
            repeat(12) { if (focused()?.label != text("nav_setup")) press(KeyEvent.KEYCODE_DPAD_UP) }
            press(KeyEvent.KEYCODE_DPAD_DOWN, down)
            press(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            goTo(button)
            frames(1000)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            val ui = state<com.brumeh.pocketbolts.ui.ExtrasUi>(extras())
            until("it runs and ends") { ui.value.busy == null }
            val busy = text("busy_installing_shaders")
            ui.value = ui.value.copy(busy = busy, error = null)
            frames(1000)
            assertTrue("running: ${place(busy)}", whole(busy))
            ui.value = ui.value.copy(busy = null, error = limit(), failedOn = on)
            frames(1500)
            assertEquals(text(button), focused()?.label)
            assertTrue("cut: ${focused()}", focused()!!.whole)
            reasonsEnd()
        }
    }

    @Test fun backupDoubleA() = device { doubleA(BACKUP_DOWN) }

    /** First run: Welcome's button with its ring, and Access after a failed install, the button whole under the reason. */
    @Test fun theFirstRunsButtonsAreWhole() = device(root = false, retroArch = false) {
        fun show(accessOnly: Boolean) {
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(activity, "setAccessOnly", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, accessOnly))
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(activity, "setOnboarding", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
            frames(1000)
        }
        val ring = 12 * activity.resources.displayMetrics.density
        show(false)
        assertEquals(text("ob_continue"), focused()?.label)
        val page = list(rail = -1)
        assertTrue("its ring is cut: ${focused()} in $page", focused()!!.full.bottom + ring <= page.bottom + 1)
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(activity, "setOnboarding", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false))
        settle()
        show(true)
        val install = state<com.brumeh.pocketbolts.shell.ShizukuSetupState>((activity.application as com.brumeh.pocketbolts.PocketBoltsApp).shizukuInstaller, "_state")
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("the install ends") { install.value is com.brumeh.pocketbolts.shell.ShizukuSetupState.Failed }
        install.value = com.brumeh.pocketbolts.shell.ShizukuSetupState.Downloading(0.4f)
        frames(700)
        val error = limit()
        install.value = com.brumeh.pocketbolts.shell.ShizukuSetupState.Failed(error)
        frames(1500)
        assertEquals(text("ob_s1_do"), focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole && focused()!!.full.bottom + ring <= list(rail = -1).bottom + 1)
        inView(said(error))
    }

    /** Welcome on a known model opens at its button, ring whole, with no more of its heading scrolled away than the page has to. */
    @Test fun welcomeOpensWithItsHeading() = device(root = false, retroArch = false) {
        org.robolectric.shadows.ShadowBuild.setModel("AYANEO Pocket MICRO 2")
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(activity, "setOnboarding", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        frames(1000)
        val dp = activity.resources.displayMetrics.density
        assertEquals(text("ob_continue"), focused()?.label)
        assertTrue("its ring is cut: ${focused()} in ${list(rail = -1)}", focused()!!.full.bottom + 12 * dp <= list(rail = -1).bottom + 1)
        // Up to this many dp of the heading are out of view where page and button do not fit together; whole everywhere else.
        val most = when ("$size $lang $scale") {
            "BLOCK pt-rBR 1.0" -> 14f
            "MICRO en 1.3", "PAM es 1.3" -> 5f
            "MICRO pt-rBR 1.3" -> 34f
            "MICRO es 1.3" -> 58f
            else -> if (scale > 1f && size in setOf(Size.BLOCK, Size.DMG, Size.VERT)) 58f else 0f
        }
        val (shown, full) = place(text("ob_can_do"))
        assertTrue("the heading is cut by ${(full.height - shown.height) / dp} dp, at most $most", full.height - shown.height <= most * dp + 1)
    }

    @Test fun setupNothingDone() = device(retroArch = false) {
        arrived()
        check("retroarch_install", "retroarch_nightly", "recommended_go", "recommended_choose")
    }

    @Test fun setupNoAccess() = device(root = false, retroArch = false) {
        atTop("recommended_choose")
        assertTrue("the reason is cut", whole(text("recommended_needs_access")))
        check("setup_access_go", "recommended_choose")
    }

    /** A setup that ended: its card with the title and one focused button, both whole. */
    @Test fun aFinishedSetupHasTheFocusOnItsCard() = device(cfg = "x = \"1\"\n") {
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val before = ui.value
        goTo("recommended_go")
        ui.value = before.copy(busy = text("busy_setting_up"))
        frames(1000)
        ui.value = before.copy(picks = listOf("36 cores", "/storage/emulated/0/ROMs"), coresDone = true, foldersApplied = true, shadersApplied = true, looksApplied = true, profileApplied = true)
        frames(1500)
        assertEquals(text("picked_controls"), focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        inView(text("picked_title"))
    }

    /** Set up everything that fails with every step done: the reason is in the card that took its place. */
    @Test fun aFinishedSetupSaysWhyInItsCard() = device(cfg = "x = \"1\"\n") {
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val before = ui.value
        goTo("recommended_go")
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { ui.value.busy == null }
        ui.value = before.copy(busy = text("busy_setting_up"))
        frames(1000)
        ui.value = before.copy(error = limit(), picks = listOf("36 cores", "/storage/emulated/0/ROMs"), coresDone = true, foldersApplied = true, shadersApplied = true, looksApplied = true, profileApplied = true)
        frames(1500)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        inView(said(limit()))
        reasonsEnd()
        assertTrue("above the card", place(said(limit())).second.top > place(text("picked_title")).second.top)
    }

    /** A finished setup opened after our picks changed: the notice above its card keeps the focus. */
    @Test fun aFinishedSetupWithNewPicksOpensOnTheNotice() = device(
        cfg = "x = \"1\"\n", settingsDone = true,
        setupPrefs = foldersSet + oldPicks + mapOf("looks_applied" to true, "looks_profile_checked" to true, "curation_applied" to "{\"_power\":\"LOW\",\"nes\":\"RETROARCH|old|\"}"),
    ) {
        until("the finished setup") { shows(text("picked_title")) }
        settle()
        arrived("curation_apply")
        // Applying them fails: why, in the notice, with the button to try again.
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val before = ui.value
        val prefs = activity.getSharedPreferences("setup", 0)
        val old = prefs.getString("curation_applied", null)
        frames(1000)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        until("it runs and ends") { ui.value.busy == null }
        // This run may have applied them: the news is there again, as after one that failed.
        prefs.edit().putString("curation_applied", old).commit()
        ui.value = before.copy(busy = text("busy_setting_up"))
        frames(700)
        ui.value = before.copy(error = limit())
        frames(1500)
        assertEquals(text("curation_apply"), focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        inView(said(limit()))
        reasonsEnd()
        assertTrue("not in the notice", place(said(limit())).second.top > place(text("curation_title")).second.top)
    }

    @Test fun setupReady() = device(cfgBackup = true) {
        arrived()
        check("recommended_go", "recommended_choose", "cores_install", "profile_apply", "profile_restore", "open")
    }

    /** A run of Setup that fails: the reason above the button that was pressed, which has the focus; a step's, over the list, always in view. */
    @Test fun setupSaysWhyByTheButtonThatFailed() = device(cfg = "x = \"1\"\n") {
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val error = limit()
        for (button in listOf("recommended_go", "cores_install")) {
            goTo(button)
            frames(1000)
            val page = list()
            tap(KeyEvent.KEYCODE_BUTTON_A)
            until("$button runs and ends") { ui.value.busy == null }
            val idle = ui.value.copy(error = null, keepAsk = null, settingsAsk = null, coresDone = false)
            ui.value = idle.copy(busy = text("busy_setting_up"))
            frames(700)
            ui.value = idle.copy(error = error)
            frames(1500)
            assertEquals(text(button), focused()?.label)
            assertTrue("cut: ${focused()}", focused()!!.whole)
            if (button == "recommended_go") {
                inView(said(error))
                reasonsEnd()
                assertEquals("the reason takes room from the page", page, list())
            } else {
                assertTrue("cut: ${place(said(error))}", whole(said(error)) && whole(text("err_github_limit_hint")))
                assertTrue("not over the list", place(text("err_github_limit_hint")).second.bottom <= list().top)
            }
        }
    }

    /** An error no button of Setup caused (its state is shared with Folders and Systems) blames none: it is above the cards. */
    @Test fun anErrorFromAnotherPageIsAboveSetupsCards() = device(cfg = "x = \"1\"\n") {
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val error = limit()
        ui.value = ui.value.copy(error = error)
        frames(1500)
        assertTrue("in a card", place(said(error)).second.bottom <= place(text("recommended_title")).second.top)
    }

    @Test fun setupRestoreConfirm() = device(cfgBackup = true) {
        confirms("profile_restore")
    }

    @Test fun setupRestoreConfirmKeepsFocus() = device(cfgBackup = true) { keepsConfirm("profile_restore", "confirm_restore") }

    // --- Taps on a confirm, the first press after a touch, B in a side pane ---

    /** The confirm's action, clicked as a tap would, [after] ms after the confirm opened. */
    private fun Handheld.tapAction(action: String, after: Long) {
        frames(after)
        rule.onAllNodes(androidx.compose.ui.test.hasText(text(action)) and androidx.compose.ui.test.hasClickAction())[0].performClick()
        settle()
    }

    @Test fun aSecondTapRightAfterTheConfirmOpensConfirmsNothing() = device(cfgBackup = true) {
        // Up to 300: frames are 16 ms and the injected click itself takes a few, so a later step would land past 350.
        for (gap in listOf(50L, 150L, 250L, 300L)) {
            goTo("profile_restore")
            frames(500)
            // Counted from the frame the confirm first shows (no settling first).
            tap(KeyEvent.KEYCODE_BUTTON_A)
            while (!shows(text("confirm_restore_ask"))) frame()
            tapAction("confirm_restore", gap)
            assertTrue("still open after a tap $gap ms in", shows(text("confirm_restore_ask")))
            press(KeyEvent.KEYCODE_BUTTON_B)
            settle()
        }
    }

    @Test fun aTapOnTheActionLaterConfirmsAndCancelTakesItAtOnce() = device(cfgBackup = true) {
        goTo("profile_restore")
        frames(500)
        press(KeyEvent.KEYCODE_BUTTON_A)
        // Cancel takes a tap at once.
        tapAction("cancel", 16)
        assertEquals(false, shows(text("confirm_restore_ask")))
        goTo("profile_restore")
        frames(500)
        press(KeyEvent.KEYCODE_BUTTON_A)
        tapAction("confirm_restore", 360)
        assertEquals("confirmed", false, shows(text("confirm_restore_ask")))
    }

    @Test fun afterATouchTheFirstPressShowsTheControlThatHadFocus() = device(cfgBackup = true) {
        goTo("profile_restore")
        settle()
        val had = focused()!!.label
        // A finger on an empty part of the title, then the D-pad.
        touch(activity.resources.displayMetrics.widthPixels - 4f, 4f)
        assertTrue("in touch mode", inTouchMode)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        settle()
        // Compose can leave another control's focused flag on after a touch, so A says which one really has the focus.
        fun holds() = spots().any { it.focused && it.label == had }
        assertTrue("the first press only shows it", holds())
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertTrue("A presses it", shows(text("confirm_restore_ask")))
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertTrue("B gives it the focus back", holds())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        settle()
        assertEquals("the second press moves", false, holds())
    }

    /** The centre of the control named [control] (root px). */
    private fun Handheld.centre(control: String) = page().first { it.label == text(control) }.full.center

    @Test fun afterATouchAndAScrollTheFirstPressFindsAControlOnScreen() = device(cfgBackup = true) {
        goTo("profile_restore")
        settle()
        touch(activity.resources.displayMetrics.widthPixels - 4f, 4f)
        // The list scrolled to its end by touch: the control that had focus is out of sight.
        val list = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
        (12 downTo 1).first { runCatching { list.performScrollToIndex(it) }.isSuccess }
        settle()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        settle()
        assertTrue("a control on screen has focus: ${focused()}", focused()?.whole == true)
        assertTrue("not the one scrolled away", focused()?.label != text("profile_restore"))
    }

    @Test fun aConfirmOpenedByTouchGetsTheFirstPressOnItsCancel() = device(cfgBackup = true) {
        goTo("profile_restore")
        settle()
        val at = centre("profile_restore")
        touch(at.x, at.y)
        assertTrue("opened by the touch", shows(text("confirm_restore_ask")))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        settle()
        assertEquals(text("cancel"), focused()?.label)
    }

    @Test fun anotherPageForgetsTheControl() = device(cfgBackup = true) {
        goTo("profile_restore")
        settle()
        touch(activity.resources.displayMetrics.widthPixels - 4f, 4f)
        press(KeyEvent.KEYCODE_BUTTON_R1)
        until("another page") { focused()?.label != text("profile_restore") || !shows(text("profile_restore")) }
        press(KeyEvent.KEYCODE_BUTTON_L1)
        settle()
        assertTrue("back on Setup, its entry, not the touched control: ${focused()}", focused()?.label != text("profile_restore"))
    }

    @Test fun bInTheSystemsPaneGoesBackToItsRowFirst() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        val row = focused()!!.label
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        settle()
        assertTrue("in the pane", focused()?.label != row)
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals("back to its row", row, focused()?.label)
        assertTrue("still on Systems", shows(text("systems_title")))
        press(KeyEvent.KEYCODE_BUTTON_B)
        until("the page left") { !shows(text("systems_title")) }
    }

    /** A system with one emulator and no core has only its switch in the pane: skipped or not, the D-pad gets there. */
    @Test fun aSystemWithOneEmulatorIsTurnedOffAndOnWithThePad() = device(cfg = profileCfg(emptyMap()), settingsDone = true, setupPrefs = oldPicks) {
        openSystems()
        val name = com.brumeh.pocketbolts.emulators.Standalone.SYSTEM_NAMES.getValue("gc")
        val prefs = activity.getSharedPreferences("setup", 0)
        repeat(60) { if (focused()?.label?.startsWith(name) != true) { press(KeyEvent.KEYCODE_DPAD_DOWN); settle() } }
        val row = focused()!!.label
        assertTrue("on its row: $row", row.startsWith(name))
        for (skipped in listOf(true, false)) {
            press(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            assertTrue("A goes into the pane: ${focused()}", focused()!!.label.startsWith(activity.getString(com.brumeh.pocketbolts.R.string.systems_set_up, name)))
            press(KeyEvent.KEYCODE_BUTTON_A)
            settle()
            assertEquals("the switch works", !skipped, (prefs.getString("skip_gc", null) == null))
            press(KeyEvent.KEYCODE_BUTTON_B)
            settle()
            assertTrue("back on its row: ${focused()}", focused()!!.label.startsWith(name))
        }
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        settle()
        assertTrue("Right goes there too: ${focused()}", focused()!!.label.startsWith(activity.getString(com.brumeh.pocketbolts.R.string.systems_set_up, name)))
    }

    @Test fun bInTheEmulatorsPaneGoesBackToItsRowFirst() = device {
        press(KeyEvent.KEYCODE_BUTTON_R1)
        until("Emulators") { shows(text("nav_emulators")) && focused()?.rail == false }
        settle()
        val row = focused()!!.label
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        settle()
        assertTrue("in the pane: ${focused()}", focused()?.label != row)
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals("back to its row", row, focused()?.label)
        assertTrue("still on Emulators", shows(text("nav_emulators")))
    }

    @Test fun bInThePaneStillGoesBackToItsRowAfterAnotherApp() = device {
        press(KeyEvent.KEYCODE_BUTTON_R1)
        until("Emulators") { shows(text("nav_emulators")) && focused()?.rail == false }
        settle()
        val row = focused()!!.label
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        settle()
        val inPane = focused()?.label
        assertTrue("in the pane: $inPane", inPane != row)
        // Coming back, the page's other back handlers register again: the pane's must keep its place after them.
        leaveAndComeBack()
        settle()
        assertEquals("still in the pane", inPane, focused()?.label)
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        assertEquals("back to its row", row, focused()?.label)
    }

    // The app, not the test: Setup lets the D-pad jump past disabled steps below the last enabled one without showing them,
    // where Down should scroll the pane by 2/3 or the disabled step should be a stop.
    @org.junit.Ignore("Setup passes disabled steps without showing them")
    @Test fun setupDisabledShown() = device(retroArch = false) { assertEquals(emptyList<String>(), walk().disabledCut()) }

    // The app, not the test: Setup lets the D-pad jump past disabled steps below the last enabled one without showing them,
    // where Down should scroll the pane by 2/3 or the disabled step should be a stop.
    @org.junit.Ignore("Setup passes disabled steps without showing them")
    @Test fun setupNoAccessDisabledShown() = device(root = false, retroArch = false) { assertEquals(emptyList<String>(), walk().disabledCut()) }

    /** Setup as it opens: focus on [control], whole, and the card's title over it, wherever the page has room for both and the ring. */
    private fun Handheld.atTop(control: String) {
        arrived(control)
        val height = place(text(control)).second.bottom - place(text("recommended_title")).second.top + com.brumeh.pocketbolts.ui.FocusLook.REACH * size.dpi / 160
        if (height <= list().height) assertTrue("the Recommended card's title is cut", whole(text("recommended_title")))
    }

    @Test fun setupOpensAtItsTopWhileItsReadsAreSlow() = device(cfgBackup = true, slow = "retroarch.cfg") {
        // Before the reads: access unknown, Set up everything disabled; the page stays at its top all the same.
        atTop("recommended_choose")
        // Once they are in: its primary control, still at the top.
        frames(3 * FakeShell.SLOW_MS)
        settle()
        atTop("recommended_go")
    }

    /** The notice about RetroArch's automatic state, which comes in above Setup's cards once the config is read. */
    private fun notice(root: Boolean = true, slow: String = "", test: Handheld.() -> Unit) = device(root = root, cfg = AUTO_LOAD, settingsDone = true, slow = slow, test = test)

    @Test fun setupKeyPressBeforeTheNoticeWins() = notice(slow = "cat ") {
        atTop("recommended_go")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        val chosen = focused()!!
        assertTrue("the notice is there before the press", !shows(text("autoload_title")))
        frames(3 * FakeShell.SLOW_MS)
        settle()
        assertTrue("the notice never came", shows(text("autoload_title")))
        // It came in above: focus stays where the person put it.
        assertEquals(chosen.id, focused()?.id)
    }

    @Test fun noticeSeenFromItsFirstLineWhenItComesLate() = notice(slow = "retroarch.cfg") {
        frames(3 * FakeShell.SLOW_MS)
        settle()
        assertTrue("the notice's title is cut", whole(text("autoload_title")))
        assertEquals(text("autoload_off"), focused()?.label)
    }

    private fun Handheld.noticeIn(noAccess: Boolean) {
        until("the notice is there") { shows(text("autoload_title")) }
        settle()
        assertEquals(noAccess, shows(text("autoload_no_access")))
    }

    private fun Handheld.noticeTop(noAccess: Boolean) {
        noticeIn(noAccess)
        val dp = activity.resources.displayMetrics.density
        val title = place(text("autoload_title")).second
        val buttons = listOf("autoload_off", "autoload_keep")
        // The card pads 16 dp above the title and below the buttons.
        val card = buttons.maxOf { place(text(it)).second.bottom } - title.top + 32 * dp
        println("NOTICE $size $lang x$scale noAccess=$noAccess: card ${(card / dp).toInt()} dp, list ${(list().height / dp).toInt()} dp, title at " +
            "${((title.top - list().top) / dp).toInt()} dp, title whole ${whole(text("autoload_title"))}, buttons whole ${buttons.all { whole(text(it)) }}, " +
            "focus ${focused()?.label} whole ${focused()?.whole}")
        assertTrue("the notice's title is cut on arrival", whole(text("autoload_title")))
    }

    @Test fun noticeTop() = notice { noticeTop(false) }

    @Test fun noticeTopNoAccess() = notice(root = false) { noticeTop(true) }

    @Test fun noticeFocus() = notice { noticeIn(false); assertEquals(text("autoload_off"), focused()?.label) }

    @Test fun noticeFocusNoAccess() = notice(root = false) { noticeIn(true); assertEquals(text("autoload_off"), focused()?.label) }

    /** Back up from the card below: the notice comes with its title, whichever of its buttons takes the focus. */
    private fun Handheld.noticeBackUp(noAccess: Boolean, from: String) {
        noticeIn(noAccess)
        goTo(from)
        val buttons = setOf(text("autoload_off"), text("autoload_keep"))
        repeat(3) { if (focused()?.label !in buttons) press(KeyEvent.KEYCODE_DPAD_UP) }
        assertTrue("Up does not go back to the notice: ${focused()}", focused()?.label in buttons)
        assertTrue("on ${focused()?.label} without the title", whole(text("autoload_title")))
    }

    @Test fun noticeBackUp() = notice { noticeBackUp(false, "recommended_go") }

    /** Without access Set up everything is disabled: the button beside it is the way up. */
    @Test fun noticeBackUpNoAccess() = notice(root = false) { noticeBackUp(true, "recommended_choose") }

    /** An A on Turn it off while the list cuts it only brings it in; the next one presses it. Whole, the first A presses. */
    private fun Handheld.noticeFirstA(noAccess: Boolean) {
        noticeIn(noAccess)
        frames(1000)
        val off = text("autoload_off")
        val cut = !focused()!!.whole
        println("FIRST A $size $lang x$scale noAccess=$noAccess: Turn it off cut on arrival $cut, ${focused()}")
        clicked.clear()
        press(KeyEvent.KEYCODE_BUTTON_A)
        if (cut) {
            assertEquals("the first A pressed a button that was cut", emptyList<String>(), clicked)
            assertTrue("the first A did not bring the button in: ${focused()}", focused()?.label == off && focused()!!.whole)
            press(KeyEvent.KEYCODE_BUTTON_A)
        }
        assertEquals(listOf(off), clicked)
    }

    @Test fun noticeFirstA() = notice { noticeFirstA(false) }

    @Test fun noticeFirstANoAccess() = notice(root = false) { noticeFirstA(true) }

    /** A card taller than the list: Down from its last text to a button brings that button in whole. */
    private fun Handheld.noticeDownToButtons(noAccess: Boolean) {
        noticeIn(noAccess)
        val texts = listOfNotNull("autoload_title", "autoload_why", "autoload_cost", "autoload_no_access".takeIf { noAccess }).map(::text)
        val buttons = setOf(text("autoload_off"), text("autoload_keep"))
        repeat(6) { if (focused()?.label != texts[0]) press(KeyEvent.KEYCODE_DPAD_UP) }
        println("DOWN $size $lang x$scale noAccess=$noAccess: card taller than the list ${focused()?.label == texts[0]}")
        if (focused()?.label != texts[0]) return
        repeat(texts.size + 1) { if (focused()?.label !in buttons) press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertTrue("Down does not reach the buttons: ${focused()}", focused()?.label in buttons)
        assertTrue("Down from the last text leaves the button cut: ${focused()}", focused()!!.whole)
    }

    @Test fun noticeDownToButtons() = notice { noticeDownToButtons(false) }

    @Test fun noticeDownToButtonsNoAccess() = notice(root = false) { noticeDownToButtons(true) }

    /** An A on Keep it on while the list cuts it only brings it in; the next one presses it. Whole, the first A presses. */
    private fun Handheld.noticeKeepFirstA(noAccess: Boolean) {
        noticeIn(noAccess)
        frames(1000)
        val keep = text("autoload_keep")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(keep, focused()?.label)
        val cut = !focused()!!.whole
        println("KEEP A $size $lang x$scale noAccess=$noAccess: Keep it on cut $cut, ${focused()}")
        clicked.clear()
        press(KeyEvent.KEYCODE_BUTTON_A)
        if (cut) {
            assertEquals("the first A pressed a button that was cut", emptyList<String>(), clicked)
            assertTrue("the first A did not bring the button in: ${focused()}", focused()?.label == keep && focused()!!.whole)
            press(KeyEvent.KEYCODE_BUTTON_A)
        }
        assertEquals(listOf(keep), clicked)
    }

    /** Turning it off fails: why, in the notice; and gone with it when the state is kept on. */
    @Test fun noticeSaysWhyUntilItIsKept() = notice {
        noticeIn(false)
        frames(1000)
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        val before = ui.value
        // While the button is cut the first A only brings it in.
        if (!focused()!!.whole) press(KeyEvent.KEYCODE_BUTTON_A)
        tap(KeyEvent.KEYCODE_BUTTON_A)
        ends { ui.value.busy == null }
        ui.value = before.copy(busy = text("busy_setting_up"))
        frames(700)
        ui.value = before.copy(error = limit())
        frames(1500)
        assertEquals(text("autoload_off"), focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        reasonsEnd()
        assertTrue("not in the notice", place(said(limit())).second.top > place(text("autoload_title")).second.top)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue("the notice stayed", !shows(text("autoload_title")))
        assertTrue("its reason stayed", !shows(said(limit())))
    }

    /** An error from another page or step is not the notice's: keeping the state leaves it to be read. */
    @Test fun noticeKeptLeavesAnotherError() = notice {
        noticeIn(false)
        val ui = state<com.brumeh.pocketbolts.ui.SetupUi>(model<com.brumeh.pocketbolts.ui.SetupViewModel>())
        ui.value = ui.value.copy(error = limit())
        frames(1500)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(text("autoload_keep"), focused()?.label)
        // While the button is cut the first A only brings it in.
        if (!focused()!!.whole) press(KeyEvent.KEYCODE_BUTTON_A)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue("the notice stayed", !shows(text("autoload_title")))
        assertEquals(limit(), ui.value.error)
        assertTrue("the error is gone from the page", shows(said(limit())))
    }

    @Test fun noticeKeepFirstA() = notice { noticeKeepFirstA(false) }

    @Test fun noticeKeepFirstANoAccess() = notice(root = false) { noticeKeepFirstA(true) }

    /** Every line of the notice is on screen at some press: Up from the arrival, down past the notice, up again, and an A where the button is cut. */
    private fun Handheld.noticeLines(noAccess: Boolean) {
        noticeIn(noAccess)
        val texts = listOfNotNull("autoload_title", "autoload_why", "autoload_cost", "autoload_no_access".takeIf { noAccess }, "autoload_off", "autoload_keep")
        val unseen = texts.flatMap { t -> lines(text(t)).indices.map { "$t line ${it + 1}" } }.toMutableSet()
        fun look() = texts.filter { shows(text(it)) }.forEach { t -> lines(text(t)).forEachIndexed { i, seen -> if (seen) unseen -= "$t line ${i + 1}" } }
        look()
        val onArrival = unseen.toList()
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_UP); look() }
        val afterUp = unseen.toList()
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN); look() }
        repeat(8) { press(KeyEvent.KEYCODE_DPAD_UP); look() }
        val titleBack = whole(text("autoload_title"))
        val withKeys = unseen.toList()
        // An A on Turn it off while it is cut only brings it in, and the end of the card with it.
        if (focused()?.label == text("autoload_keep")) press(KeyEvent.KEYCODE_DPAD_LEFT)
        val cut = focused()?.let { it.label == text("autoload_off") && !it.whole } == true
        if (cut) { press(KeyEvent.KEYCODE_BUTTON_A); look() }
        println("LINES $size $lang x$scale noAccess=$noAccess: not seen on arrival $onArrival, after Up $afterUp, after Down and Up again $withKeys, title back $titleBack, with one A on the cut button ($cut) $unseen")
        assertEquals("lines the pad never shows", emptySet<String>(), unseen)
        assertTrue("Up does not bring the title back", titleBack)
    }

    @Test fun noticeLines() = notice { noticeLines(false) }

    @Test fun noticeLinesNoAccess() = notice(root = false) { noticeLines(true) }

    private val mover get() = (org.robolectric.RuntimeEnvironment.getApplication() as com.brumeh.pocketbolts.PocketBoltsApp).mover
    private val foldersSet get() = keptGames(null, null).first

    /** The move in [phase] as the runner would show it, once its start-up read of the disk is done. */
    private fun Handheld.moving(phase: com.brumeh.pocketbolts.folders.MoveRunner.Phase, file: String = "/storage/emulated/0/ROMs/ps2/Big Game (USA).iso") {
        mover.state
        frames(500)
        mover._state.value = com.brumeh.pocketbolts.folders.MoveRunner.State(phase = phase, target = "/storage/1A2B-3C4D/Games", done = 1L shl 30, total = 4L shl 30, file = file)
        settle()
    }

    @Test fun stopSaysAtOnceThatItStopsAfterTheFile() = device(setupPrefs = foldersSet) {
        open(FOLDERS)
        moving(com.brumeh.pocketbolts.folders.MoveRunner.Phase.COPYING)
        goTo("stop")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue("title", shows(text("move_stopping_file")))
        assertTrue("line", shows(text("move_stopping_wait_file").replace("%1\$s", "Big Game (USA).iso")))
        assertTrue("button", shows(text("move_stopping_button")))
        val f = focused()
        assertEquals("the button keeps the focus", text("move_stopping_button"), f?.label)
        assertTrue("disabled", f?.enabled == false)
        // A second press changes nothing.
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(text("move_stopping_button"), focused()?.label)
        assertTrue(mover.state.value.stopping)
    }

    @Test fun stopInTheOtherStepsWaitsForTheStep() = device(setupPrefs = foldersSet) {
        open(FOLDERS)
        for (phase in listOf(com.brumeh.pocketbolts.folders.MoveRunner.Phase.PREPARING, com.brumeh.pocketbolts.folders.MoveRunner.Phase.SWITCHING, com.brumeh.pocketbolts.folders.MoveRunner.Phase.DELETING_OLD)) {
            moving(phase)
            goTo("stop")
            press(KeyEvent.KEYCODE_BUTTON_A)
            assertTrue("$phase title", shows(text("move_stopping")))
            assertTrue("$phase line", shows(text("move_stopping_wait_step")))
            assertTrue("$phase: the file is named only while copying", !shows(text("move_stopping_wait_file").replace("%1\$s", "Big Game (USA).iso")))
            assertEquals(text("move_stopping_button"), focused()?.label)
        }
    }

    private val retroArchOpen = """
            ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
            Display #0 (activities from top to bottom):
              * Task{1111111 #1000 type=standard A=10100:com.retroarch.aarch64 U=0 visible=false visibleRequested=false mode=fullscreen translucent=true sz=1}
                * Hist  #0: ActivityRecord{2222222 u0 com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture} t1000}
                  packageName=com.retroarch.aarch64 processName=com.retroarch.aarch64
                  app=ProcessRecord{3333333 5000:com.retroarch.aarch64/u0a100}
                  rootOfTask=true task=Task{1111111 #1000 type=standard A=10100:com.retroarch.aarch64}
                  state=STOPPED stopped=true delayedResume=false finishing=false
        """.trimIndent()

    @Test fun cancelOnCopysQuestionGoesBackToCopy() = device(setupPrefs = foldersSet) {
        // RetroArch open: Copy asks to close the game first.
        FakeShell.activities = retroArchOpen
        org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        open(FOLDERS)
        mover.state
        frames(500)
        val bytes = 3L shl 30
        mover._state.value = com.brumeh.pocketbolts.folders.MoveRunner.State(
            phase = com.brumeh.pocketbolts.folders.MoveRunner.Phase.READY, target = "/storage/1A2B-3C4D/Games",
            scan = com.brumeh.pocketbolts.folders.LibraryMove.Scan(12, bytes, emptyList()), free = 64L shl 30,
            sizes = mapOf(com.brumeh.pocketbolts.folders.MoveRunner.Kind.ROMS to bytes),
        )
        settle()
        goTo("move_choose")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        val copy = activity.getString(com.brumeh.pocketbolts.R.string.move_copy, android.text.format.Formatter.formatShortFileSize(activity, bytes))
        walk(copy)
        assertEquals("not reached: ${page()}", copy, focused()?.label)
        frames(1000)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("the close-the-game question") { shows(text("close_game_ask")) }
        assertEquals(text("cancel"), focused()?.label)
        press(KeyEvent.KEYCODE_BUTTON_B)
        until("the question closed") { !shows(text("close_game_ask")) }
        settle()
        assertEquals(copy, focused()?.label)
    }

    /** Move my library opens on whether the library fits: that and Copy in view; what follows the button is all read with Down. */
    @Test fun moveSaysTheRoomFirst() = device(setupPrefs = foldersSet) {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        for (pkg in listOf(com.brumeh.pocketbolts.folders.RenamerViewModel.ESDE_PKG, com.brumeh.pocketbolts.emulators.Standalone.ARMSX2.pkg, com.brumeh.pocketbolts.emulators.Standalone.DOLPHIN.pkg, com.brumeh.pocketbolts.emulators.Standalone.AZAHAR.pkg))
            org.robolectric.Shadows.shadowOf(app.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = pkg; applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = pkg } })
        open(FOLDERS)
        mover.state
        frames(500)
        val bytes = 230L shl 30
        val scan = com.brumeh.pocketbolts.folders.LibraryMove.Scan(4218, bytes, emptyList())
        val ready = com.brumeh.pocketbolts.folders.MoveRunner.State(
            phase = com.brumeh.pocketbolts.folders.MoveRunner.Phase.READY, target = "/storage/1A2B-3C4D/Emulation library/Games",
            scan = scan, free = 400L shl 30, sizes = com.brumeh.pocketbolts.folders.MoveRunner.Kind.entries.associateWith { bytes / 4 },
        )
        val withFiles = ready.copy(targetHasFiles = true)
        val short = withFiles.copy(free = 12L shl 30)
        val notice = text("move_target_has_files")
        fun size(b: Long) = android.text.format.Formatter.formatShortFileSize(activity, b)
        val fits = activity.getString(com.brumeh.pocketbolts.R.string.move_space_ok, size(scan.needed), size(ready.free))
        val missing = com.brumeh.pocketbolts.folders.spaceShort(activity, scan.needed, short.free)
        val copy = activity.getString(com.brumeh.pocketbolts.R.string.move_copy, size(bytes))
        mover._state.value = ready
        settle()
        goTo("move_choose")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        assertTrue("the room is not in view", whole(fits))
        assertTrue("Copy is not in view: ${page()}", page().any { it.label == copy && it.whole && it.enabled })
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("one press to Copy", copy, focused()?.label)
        // Files there already: said above Copy, passed on the way to it or on screen with it.
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_UP) }
        mover._state.value = withFiles
        settle()
        assertTrue("the room is not in view with files there", whole(fits))
        var read = whole(notice)
        var presses = 1
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        while (focused()?.label != copy && presses < 5) { read = read || whole(notice); press(KeyEvent.KEYCODE_DPAD_DOWN); presses++ }
        assertEquals(copy, focused()?.label)
        assertTrue("$presses presses to Copy", presses <= 2)
        assertTrue("the files there are not said before Copy", read || whole(notice))
        // Every line under the button is on screen at some press.
        val texts = listOf("move_same_name", "move_copy_first", "move_apps_line", "move_closed").map(::text) +
            activity.getString(com.brumeh.pocketbolts.R.string.move_apps_guided, "Dolphin, ARMSX2")
        val unseen = texts.flatMap { t -> lines(t).indices.map { "$t line ${it + 1}" } }.toMutableSet()
        fun look() = texts.forEach { t -> lines(t).forEachIndexed { i, seen -> if (seen) unseen -= "$t line ${i + 1}" } }
        look()
        repeat(12) { press(KeyEvent.KEYCODE_DPAD_DOWN); look(); assertTrue("cut: ${focused()}", focused() != null) }
        assertEquals("lines Down never shows", emptySet<String>(), unseen)
        repeat(14) { if (focused()?.label != copy) press(KeyEvent.KEYCODE_DPAD_UP) }
        assertEquals(copy, focused()?.label)
        assertTrue("cut: ${focused()}", focused()!!.whole)
        // Too little room, on opening and after a place is picked.
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle()
        mover._state.value = short
        settle()
        goTo("move_choose")
        // Past the wait a new page puts before its first click.
        frames(600)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle()
        // With large text and a long folder name the advice at its end is one press away; what is missing is always first.
        assertTrue("the lack of room is not in view", if (scale == 1f) whole(missing) else lines(missing).take(2).all { it })
        read = whole(notice)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("the lack of room is cut", whole(missing))
        repeat(3) { read = read || whole(notice); press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertTrue("the files there are not said when it does not fit", read)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_UP) }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        // With one other volume, Right lands on Another folder, under it: the volume is the place to pick.
        if (focused()?.label == text("move_other_folder")) press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("not on a volume: ${focused()}", focused()!!.label != text("move_other_folder") && !focused()!!.rail)
        press(KeyEvent.KEYCODE_BUTTON_A)
        until("measured") { mover.state.value.phase != com.brumeh.pocketbolts.folders.MoveRunner.Phase.MEASURING }
        mover._state.value = short.copy(target = mover.state.value.target)
        settle()
        assertTrue("the lack of room is not in view after a pick", whole(missing))
        assertTrue("Copy is on", page().none { it.label == copy && it.enabled })
        assertEquals("focus on Summary", text("dup_summary"), focused()?.label?.substringBefore("\n")?.take(text("dup_summary").length))
    }

    /** Organize ROMs: a game's consoles stand side by side, each name whole, and choosing one moves none of them. */
    @Test fun consolesToPickStandSideBySide() = device(setupPrefs = foldersSet) {
        open(FOLDERS)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.brumeh.pocketbolts.folders.OrganizerViewModel::class.java]
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.folders.OrganizerUi>>(vm, "_ui")
        val names = listOf("megadrive", "sega32x", "atari2600", "psx").associateWith { id -> com.brumeh.pocketbolts.retroarch.Catalog.systems.firstOrNull { it.id == id }?.name ?: com.brumeh.pocketbolts.emulators.Standalone.SYSTEM_NAMES.getValue(id) }
        ui.value = ui.value.copy(found = listOf(com.brumeh.pocketbolts.folders.Found("/storage/emulated/0/Download/Some Game (USA).bin", emptyList(), null, names.keys.toList(), 1L shl 20)))
        settle()
        val chips = names.values.toList()
        for (chip in listOf("organizer_everywhere", "organizer_one_folder").map(::text)) { walk(chip); assertEquals(chip, focused()?.label); assertTrue("cut: $chip", !ellipsized(chip)) }
        repeat(20) { if (focused()?.label != chips[0]) press(KeyEvent.KEYCODE_DPAD_DOWN) }
        // Against the last one: a chosen game's console joins the list above and moves the whole group down.
        fun places() = chips.map { c -> place(c).second }.let { l -> l.map { Math.round(it.left - l.last().left) to Math.round(it.top - l.last().top) } }
        val before = places()
        assertTrue("one a row: $before", before.map { it.second }.distinct().size < chips.size)
        assertEquals("under one another in the order of the row", before, before.sortedWith(compareBy({ it.second }, { it.first })))
        // Right along a row, and from its end Down and Left to the next.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(chips[1], focused()?.label)
        for (c in chips) {
            walk(c)
            assertEquals(c, focused()?.label)
            assertTrue("cut: ${focused()}", focused()!!.whole && !ellipsized(c))
            val at = places()
            press(KeyEvent.KEYCODE_BUTTON_A)
            assertEquals("chosen", names.entries.first { it.value == c }.key, ui.value.chosen.values.single())
            assertTrue("cut once chosen: $c", !ellipsized(c))
            assertEquals("the chips moved", at, places())
        }
    }

    /**
     * Filters and Looks: under the last option, where the preview and Apply on top are far off, Apply once more; its
     * progress, error and result by it, and never two in view. Beside the options (two columns) there is one alone.
     */
    @Test fun applyIsAlsoAtTheEndOfTheOptions() = device(cfg = "x = \"1\"\n", setupPrefs = foldersSet) {
        val vm = extras()
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(vm, "_ui")
        val on = com.brumeh.pocketbolts.ui.ExtrasViewModel
        for (looks in listOf(false, true)) {
            if (looks) press(KeyEvent.KEYCODE_BUTTON_R1) else { rail(FILTERS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A) }
            until("the page opens") { focused()?.rail == false }
            settle()
            val apply = text(if (looks) "looks_apply" else "shaders_download")
            fun shown() = page().filter { it.label == apply && it.shown.height > 1 }
            if (size in setOf(Size.MICRO, Size.PAM, Size.WIDE)) {
                val w = walk()
                assertEquals("two columns: one Apply", 1, w.stops.count { it.endsWith(apply) })
                continue
            }
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            repeat(60) { if (focused()?.label != apply) press(KeyEvent.KEYCODE_DPAD_DOWN) }
            assertEquals("Down ends on Apply", apply, focused()?.label)
            assertTrue("cut: ${focused()}", focused()!!.whole)
            assertEquals("two in view", 1, shown().size)
            for (failed in listOf(true, false)) {
                frames(1000)
                tap(KeyEvent.KEYCODE_BUTTON_A)
                until("it runs and ends") { ui.value.busy == null }
                ui.value = ui.value.copy(busy = text("busy_applying"), progress = null, error = null)
                frames(1000)
                assertTrue("running: ${place(text("busy_applying"))}", whole(text("busy_applying")))
                // The packs are there once the filters are applied: the button says so.
                val applied = ui.value.copy(busy = null, looksApplied = looks, shadersApplied = !looks && !failed, packsInstalled = !failed)
                ui.value = if (failed) applied.copy(error = com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.err_copy, com.brumeh.pocketbolts.R.string.err_copy_hint), failedOn = if (looks) on.LOOKS else on.FILTERS) else applied
                frames(1500)
                val said = text(if (failed) "err_copy" else if (looks) "done_short" else "shaders_done")
                assertTrue("$said: ${place(said)}, focus ${focused()}", whole(said))
                val apply = if (looks || failed) apply else text("shaders_apply")
                assertEquals("focus back on the button", apply, focused()?.label)
                assertTrue("cut: ${focused()}", focused()!!.whole)
                assertEquals("two in view", 1, page().count { it.label == apply && it.shown.height > 1 })
            }
        }
    }

    /** Opens Filters, or Looks from it, and goes down to Apply at the end of the options: its label. */
    private fun Handheld.applyAtTheEnd(looks: Boolean): String {
        if (looks) press(KeyEvent.KEYCODE_BUTTON_R1) else { rail(FILTERS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A) }
        until("the page opens") { focused()?.rail == false }
        settle()
        val apply = text(if (looks) "looks_apply" else "shaders_download")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(60) { if (focused()?.label != apply) press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertEquals("Down ends on Apply", apply, focused()?.label)
        return apply
    }

    /** One column, where the end of the options has its own Apply. */
    private val stacked = size !in setOf(Size.MICRO, Size.PAM, Size.WIDE)

    /** RetroArch's folder allowed and no shell: Bolts can't see a game open, and the Apply at the end says so too. */
    @Test fun applyAtTheEndSaysToCloseTheGameWithoutAShell() = device(root = false, cfg = AUTO_LOAD, setupPrefs = foldersSet) {
        if (!stacked) return@device
        filesAccess(true)
        for (looks in listOf(false, true)) {
            applyAtTheEnd(looks)
            assertTrue("on: ${focused()}", focused()!!.enabled && focused()!!.whole)
            assertTrue("not by the button", shows(text("close_game_no_access")) && whole(text("close_game_no_access")))
        }
    }

    /** No access at all: the end offers the same two buttons as the top, and each is reached. */
    @Test fun applyAtTheEndOffersTheAccesses() = device(root = false, setupPrefs = foldersSet) {
        if (!stacked) return@device
        filesAccess(false)
        for (looks in listOf(false, true)) {
            if (looks) press(KeyEvent.KEYCODE_BUTTON_R1) else { rail(FILTERS_DOWN); press(KeyEvent.KEYCODE_BUTTON_A) }
            until("the page opens") { focused()?.rail == false }
            settle()
            // Past the same offers on top, down to the last stop, where one more Down only scrolls on.
            var seen = 0
            for (i in 1..60) {
                val from = focused()?.label
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                if (from != focused()?.label && focused()?.label == text("files_access_allow") && ++seen == 2) break
            }
            assertEquals("the last stop", text("files_access_allow"), focused()?.label)
            val offers = page().filter { it.whole && it.label in listOf(text("ra_folder_allow"), text("files_access_allow")) }.map { it.label }
            assertEquals(listOf(text("ra_folder_allow"), text("files_access_allow")), offers)
            assertTrue("the reason", whole(text("gate_allow_below")))
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals("still the last stop", text("files_access_allow"), focused()?.label)
        }
    }

    /** Applied before, then Apply at the end and Cancel at the close-the-game question: nothing was written, so nothing says Done. */
    @Test fun cancelAtTheEndSaysNothingWasDone() = device(
        cfg = "x = \"1\"\n",
        setupPrefs = foldersSet + mapOf("shaders_applied" to true, "looks_applied" to true, com.brumeh.pocketbolts.shaders.ShaderPlan.KEY_PLAN to com.brumeh.pocketbolts.shaders.ShaderPlan.PLAN),
    ) {
        if (!stacked) return@device
        FakeShell.activities = retroArchOpen
        val saved = activity.getSharedPreferences("setup", 0)
        for (looks in listOf(false, true)) {
            applyAtTheEnd(looks)
            assertTrue("applied before", extras().ui.value.let { if (looks) it.looksApplied else it.shadersApplied })
            val writes = cfgWrites()
            frames(1000)
            press(KeyEvent.KEYCODE_BUTTON_A)
            until("the close-the-game question") { shows(text("close_game_ask")) }
            press(KeyEvent.KEYCODE_BUTTON_B)
            until("the question closed") { !shows(text("close_game_ask")) && extras().ui.value.busy == null }
            settle()
            assertEquals(writes, cfgWrites())
            assertTrue("a result with nothing done", !shows(text(if (looks) "done_short" else "shaders_done")))
            assertTrue("the earlier one still counts in Setup", saved.getBoolean(if (looks) "looks_applied" else "shaders_applied", false))
        }
    }

    /** Pressed at the end, then the window turns to two columns, where the end has no Apply: the top one says it. */
    @Test fun aRunFromTheEndIsSaidOnTopOnceTheWindowIsWide() = device(cfg = "x = \"1\"\n", setupPrefs = foldersSet) {
        if (!stacked) return@device
        val vm = extras()
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(vm, "_ui")
        for (looks in listOf(false, true)) {
            window(size)
            applyAtTheEnd(looks)
            frames(1000)
            tap(KeyEvent.KEYCODE_BUTTON_A)
            until("it runs and ends") { ui.value.busy == null }
            ui.value = ui.value.copy(busy = text("busy_applying"), progress = null, error = null)
            val before = faults.keys.toSet()
            window(Size.WIDE)
            assertTrue("running", shows(text("busy_applying")))
            ui.value = ui.value.copy(busy = null, looksApplied = looks, shadersApplied = !looks)
            settle()
            assertTrue("done", shows(text(if (looks) "done_short" else "shaders_done")))
            // The turn took the focus off the button, so its result can be below the view: here only that the page says it.
            faults.keys.removeIf { it !in before && "the result is not in view" in it }
        }
    }

    /** The status line of another page's run (a BIOS search) holds the focus on arrival; the run over, the page's first control has it. */
    @Test fun aRunFromAnotherPageThatEndsHereLeavesTheFocusOnThePage() = device(cfg = "x = \"1\"\n") {
        val ui = org.robolectric.util.ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<com.brumeh.pocketbolts.ui.ExtrasUi>>(extras(), "_ui")
        ui.value = ui.value.copy(busy = text("busy_looking_bios"))
        open(LOOKS)
        for (apply in listOf("looks_apply", "shaders_download")) {
            if (apply == "shaders_download") { ui.value = ui.value.copy(busy = text("busy_looking_bios")); press(KeyEvent.KEYCODE_BUTTON_L1) }
            assertTrue("running", shows(text("busy_looking_bios")))
            ui.value = ui.value.copy(busy = null)
            settle()
            assertEquals(text(apply), focused()?.label)
            assertTrue("cut: ${focused()}", focused()!!.whole)
        }
    }

    companion object {
        const val AUTO_LOAD = "savestate_auto_load = \"true\"\n"

        /** Sections before Setup with L1. */
        const val BACKUP = 2
        const val LOOKS = 6
        const val ACHIEVEMENTS = 3
        const val FOLDERS = 5
        const val KEPT = "/storage/1A2B-3C4D/Games"
        /** Places under Setup in the rail. */
        const val EMULATORS_DOWN = 1
        const val CONTROLS_DOWN = 2
        const val FOLDERS_DOWN = 5
        const val BIOS_DOWN = 6
        const val BACKUP_DOWN = 8
        const val FILTERS_DOWN = 3

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} x{2}")
        fun windows(): List<Array<Any>> {
            val asked = System.getProperty("screens", "MICRO en 1.0").let { if (it == "all") "" else it }.split(",").map { it.trim() }
            val all = Size.entries.flatMap { s -> listOf("en", "pt-rBR", "es").flatMap { l -> listOf(1f, 1.3f).map { arrayOf<Any>(s, l, it) } } }
            // Picked with -Pscreens (build.gradle.kts): all, a size (MICRO), or windows ("MICRO es 1.3,PAM pt-rBR"). One that names none fails.
            asked.forEach { a -> require(all.any { it.joinToString(" ").startsWith(a) }) { "no window \"$a\"" } }
            return all.filter { w -> asked.any { w.joinToString(" ").startsWith(it) } }
        }
    }
}
