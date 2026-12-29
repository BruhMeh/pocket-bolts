package com.brumeh.pocketbolts

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.brumeh.pocketbolts.controls.ControlsScreen
import com.brumeh.pocketbolts.controls.ControlsViewModel
import com.brumeh.pocketbolts.folders.FoldersScreen
import com.brumeh.pocketbolts.ui.SetupScreen
import com.brumeh.pocketbolts.ui.placesPageFocus
import com.brumeh.pocketbolts.ui.SetupViewModel
import com.brumeh.pocketbolts.ui.theme.PocketBoltsTheme

enum class Screen { SETUP, EMULATORS, FOLDERS, CONTROLS, SHADERS, BIOS, ACHIEVEMENTS, LOOKS, BACKUP, ABOUT }

class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()
    private val controls: ControlsViewModel by viewModels()
    private val extras: com.brumeh.pocketbolts.ui.ExtrasViewModel by viewModels()
    private val backup: com.brumeh.pocketbolts.backup.BackupViewModel by viewModels()
    private val organizer: com.brumeh.pocketbolts.folders.OrganizerViewModel by viewModels()
    private val duplicates: com.brumeh.pocketbolts.folders.DuplicatesViewModel by viewModels()
    private val renamer: com.brumeh.pocketbolts.folders.RenamerViewModel by viewModels()
    private val achievements: com.brumeh.pocketbolts.achievements.AchievementsViewModel by viewModels()
    private val emulators: com.brumeh.pocketbolts.emulators.EmulatorsViewModel by viewModels()
    private var screen by mutableStateOf(Screen.SETUP)
    /** The first-launch flow (Welcome, Access, Ready), or only its Access step from Setup's first row. */
    private var onboarding by mutableStateOf(false)
    private var accessOnly by mutableStateOf(false)
    /** The Systems and cores page, open over the section it came from (Setup or Emulators); null when closed. */
    private var systemsFrom by mutableStateOf<Screen?>(null)
    /** The system the Systems page opens on (Review from "Our picks changed"), null for its first. */
    private var systemsStart by mutableStateOf<String?>(null)
    /** B just closed the Systems page opened from Setup: its button there takes focus. */
    private var backFromSystems by mutableStateOf(false)
    /** The section opened from a Setup tile (its Open or a "We picked" button); B there returns to that tile. */
    private var fromTile by mutableStateOf<Pair<Screen, String>?>(null)
    /** B just closed [fromTile]'s section: Setup's focus goes back to that tile (its id). */
    private var backToTile by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // "user" alone follows user_rotation, which AYANEO's per-game rotation can leave at portrait.
        if (com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(this)?.landscape == true)
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        enableEdgeToEdge()
        hideBars()
        onboarding = !com.brumeh.pocketbolts.ui.onboardingDone(this)
        // Recreated (a new display density) or restarted after Android closed it: back on the page that was open, so a
        // picker it had opened (Backup's save, a folder) delivers its answer there instead of to no one.
        savedInstanceState?.getString(KEY_SCREEN)?.let { s -> Screen.entries.firstOrNull { it.name == s } }?.let { screen = it }
        setContent {
            PocketBoltsTheme {
                // Sections, Systems in and back, onboarding and back: a new page.
                com.brumeh.pocketbolts.ui.NewPage(Triple(onboarding, screen, systemsFrom))
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if (onboarding) androidx.compose.foundation.layout.Box(Modifier.placesPageFocus()) {
                        com.brumeh.pocketbolts.ui.OnboardingScreen(
                            setup, accessOnly,
                            onRecommended = { setup.recommended(extras::applyShadersNow) { extras.applyLooksNow(saved = true) } },
                            onDone = {
                                onboarding = false
                                accessOnly = false
                                screen = Screen.SETUP
                                setup.refresh()
                            },
                        )
                    }
                    if (onboarding) return@Surface
                    BackHandler(screen != Screen.SETUP) {
                        // Opened from a Setup tile: back to that tile. From the rail or L1/R1: Setup's primary control, as before.
                        val tile = backTile(fromTile, screen)
                        go(Screen.SETUP)
                        backToTile = tile
                    }
                    BackHandler(systemsFrom != null) {
                        backFromSystems = systemsFrom == Screen.SETUP
                        systemsFrom = null
                        setup.refresh()
                    }
                    // Landscape: an icon rail that opens over the page on focus. Portrait and
                    // vertical screens: tabs on top.
                    // A violet dot on Emulators when an installed app has a newer version.
                    val emuUi by emulators.ui.collectAsStateWithLifecycle()
                    val setupUi by setup.ui.collectAsStateWithLifecycle()
                    val news = androidx.compose.runtime.remember(setupUi) { setup.noticeChanges().isNotEmpty() }
                    val dots = setOfNotNull(Screen.EMULATORS.takeIf { emuUi.newerCount > 0 }, Screen.SETUP.takeIf { news })
                    androidx.compose.foundation.layout.BoxWithConstraints {
                        val wide = maxWidth > maxHeight
                        if (wide) {
                            var railOpen by androidx.compose.runtime.remember { mutableStateOf(false) }
                            // At start and after L1/R1 from the page, focus goes to the page, not the rail.
                            val page = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                            var pageFocused by androidx.compose.runtime.remember { mutableStateOf(false) }
                            val entry = androidx.compose.runtime.remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
                            androidx.compose.runtime.LaunchedEffect(screen) {
                                if (!railOpen) {
                                    kotlinx.coroutines.delay(120)
                                    runCatching { (entry.value ?: page).requestFocus() }
                                }
                            }
                            // The app opens in touch mode, where that focus is dropped: the first
                            // D-pad press leaves touch mode, so focus the page then.
                            val view = androidx.compose.ui.platform.LocalView.current
                            androidx.compose.runtime.DisposableEffect(view) {
                                val listener = android.view.ViewTreeObserver.OnTouchModeChangeListener { touch ->
                                    if (!touch && !railOpen && !pageFocused) runCatching { (entry.value ?: page).requestFocus() }
                                }
                                view.viewTreeObserver.addOnTouchModeChangeListener(listener)
                                onDispose { view.viewTreeObserver.removeOnTouchModeChangeListener(listener) }
                            }
                            val list = androidx.compose.runtime.remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
                            val lostFocus = pageFocusLost({ entry.value ?: page }, page, list, { pageFocused }, { railOpen })
                            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                                androidx.compose.foundation.layout.Row {
                                    androidx.compose.foundation.layout.Spacer(Modifier.width(64.dp))
                                    androidx.compose.foundation.layout.Box(Modifier.weight(1f).focusRequester(page).onFocusChanged { pageFocused = it.hasFocus }.then(lostFocus).enterAt(entry).focusGroup()) {
                                        androidx.compose.runtime.CompositionLocalProvider(
                                            com.brumeh.pocketbolts.ui.LocalRefocusPage provides { if (!pageFocused && !railOpen) runCatching { (entry.value ?: page).requestFocus() } },
                                            com.brumeh.pocketbolts.ui.LocalPageEntry provides entry,
                                            com.brumeh.pocketbolts.ui.LocalPageList provides list,
                                        ) { Section() }
                                    }
                                }
                                if (railOpen) androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)))
                                com.brumeh.pocketbolts.ui.SectionRail(
                                    screen, expanded = railOpen, onSelect = ::go, dots = dots,
                                    modifier = Modifier.zIndex(1f).onFocusChanged { railOpen = it.hasFocus },
                                )
                            }
                        } else {
                            androidx.compose.foundation.layout.Column {
                                var tabsFocused by androidx.compose.runtime.remember { mutableStateOf(false) }
                                androidx.compose.foundation.layout.Box(Modifier.onFocusChanged { tabsFocused = it.hasFocus }) {
                                    com.brumeh.pocketbolts.ui.SectionTabs(screen, onSelect = ::go, dots = dots)
                                }
                                val page = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                                var pageFocused by androidx.compose.runtime.remember { mutableStateOf(false) }
                                val entry = androidx.compose.runtime.remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
                                val list = androidx.compose.runtime.remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
                                val lostFocus = pageFocusLost({ entry.value ?: page }, page, list, { pageFocused }, { tabsFocused })
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f).focusRequester(page).onFocusChanged { pageFocused = it.hasFocus }.then(lostFocus).enterAt(entry).focusGroup()) {
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        com.brumeh.pocketbolts.ui.LocalRefocusPage provides { if (!pageFocused) runCatching { (entry.value ?: page).requestFocus() } },
                                        com.brumeh.pocketbolts.ui.LocalPageEntry provides entry,
                                        com.brumeh.pocketbolts.ui.LocalPageList provides list,
                                    ) { Section() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Makes this page the one [refocusIfLost] serves while it is shown, and returns the modifier for
     * its container that follows its focused control. Lost: the page does not have focus and
     * neither does [elsewhere] (the rail or the tabs), or the control it last reported is no longer
     * on screen. Giving focus back: the [page] entry; if that is scrolled out of its lazy list, a control on
     * screen ([group]'s first); with none, the page's [list] goes back to the top and the entry takes it.
     */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun pageFocusLost(
        page: () -> androidx.compose.ui.focus.FocusRequester,
        group: androidx.compose.ui.focus.FocusRequester,
        list: androidx.compose.runtime.State<androidx.compose.foundation.lazy.LazyListState?>,
        hasFocus: () -> Boolean,
        elsewhere: () -> Boolean,
    ): Modifier {
        val focused = androidx.compose.runtime.remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        androidx.compose.runtime.DisposableEffect(Unit) {
            focusLost = { !elsewhere() && (!hasFocus() || focused[0]?.isAttached == false) }
            // The control that has focus is still on screen (a disabled one has lost it): after a touch it keeps it.
            focusShown = { !elsewhere() && hasFocus() && focused[0]?.takeIf { it.isAttached }?.boundsInWindow()?.let { b -> b.width > 1f && b.height > 1f } == true }
            focusElsewhere = elsewhere
            focusPage = {
                android.util.Log.i("BoltsFocus", "no focused control on $screen: the page takes focus")
                runCatching { page().requestFocus() }
                // A request that finds nothing fails silently: checked a frame later, then the next way.
                scope.launch {
                    androidx.compose.runtime.withFrameNanos { }
                    if (hasFocus() || elsewhere()) return@launch
                    runCatching { group.requestFocus() }
                    androidx.compose.runtime.withFrameNanos { }
                    if (hasFocus() || elsewhere()) return@launch
                    list.value?.scrollToItem(0)
                    androidx.compose.runtime.withFrameNanos { }
                    runCatching { page().requestFocus() }
                }
            }
            onDispose {
                focusShown = { false }
                focusLost = { false }
                focusPage = {}
                focusElsewhere = { false }
            }
        }
        return Modifier.onFocusedBoundsChanged { focused[0] = it; if (it != null) com.brumeh.pocketbolts.ui.PageGuard.placed() }
    }

    @Composable
    private fun Section() {
        Page()
        // The close-the-game question, over whichever page asked: nothing is drawn while there is none.
        com.brumeh.pocketbolts.ui.CloseGameBlock()
    }

    @Composable
    private fun Page() {
        if (systemsFrom != null) {
            com.brumeh.pocketbolts.ui.SystemsScreen(setup, onSetUp = {
                systemsFrom = null
                screen = Screen.SETUP
                setup.recommended(extras::applyShadersNow) { extras.applyLooksNow(saved = true) }
            }, onApply = { setup.applyPicks(extras::applyShadersNow) { extras.applyLooksNow(saved = true) } }, startOn = systemsStart)
            return
        }
        when (screen) {
            Screen.SETUP -> SetupScreen(setup, onOpen = { s, tile -> go(s, tile) }, onEmulator = { e, tile -> emulators.showNext(e); go(Screen.EMULATORS, tile) }, backToTile = backToTile, onRecommended = {
                setup.recommended(extras::applyShadersNow) { extras.applyLooksNow(saved = true) }
            }, onAccess = {
                accessOnly = true
                onboarding = true
            }, onSystems = { s ->
                systemsStart = s
                systemsFrom = Screen.SETUP
            }, onApplyNew = { setup.applyPicks(extras::applyShadersNow) { extras.applyLooksNow(saved = true) } },
                backFromSystems = backFromSystems, onBackHandled = { backFromSystems = false })
            Screen.EMULATORS -> com.brumeh.pocketbolts.emulators.EmulatorsScreen(emulators) {
                systemsStart = null
                systemsFrom = Screen.EMULATORS
            }
            Screen.FOLDERS -> FoldersScreen(setup, organizer, duplicates, renamer, emulators)
            Screen.CONTROLS -> ControlsScreen(controls)
            Screen.SHADERS -> com.brumeh.pocketbolts.ui.ShadersScreen(extras)
            Screen.BIOS -> com.brumeh.pocketbolts.ui.BiosScreen(extras)
            Screen.ACHIEVEMENTS -> com.brumeh.pocketbolts.achievements.AchievementsScreen(achievements)
            Screen.LOOKS -> com.brumeh.pocketbolts.ui.LooksScreen(extras)
            // Undo after Use these looks: Looks' files follow the choices the undo put back.
            Screen.BACKUP -> com.brumeh.pocketbolts.backup.BackupScreen(backup) { redraw -> if (redraw) extras.applyLooksNow(saved = true) else extras.removeLooksNow() }
            Screen.ABOUT -> com.brumeh.pocketbolts.ui.AboutScreen()
        }
    }

    /** Leaving a section: a capture stops, an import's choices are read again, the checklist re-reads the device. */
    private fun go(to: Screen, tile: String? = null) {
        com.brumeh.pocketbolts.ui.TouchFocus.forget()
        systemsFrom = null
        fromTile = tile?.let { to to it }
        backToTile = null
        if (to == screen) return
        controls.cancel()
        if (screen == Screen.BACKUP) extras.reload()
        screen = to
        setup.refresh()
    }

    /**
     * Focus moving into the page by a D-pad move (A or Right on the rail, Down from the tabs) lands
     * on the page's entry; without one, on the nearest control. Only directional moves: a request
     * for a control while nothing on the page has focus (a button enabled again after its run) also
     * passes through the page's enter, as FocusDirection.Enter, and must reach that control.
     */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun Modifier.enterAt(entry: androidx.compose.runtime.State<androidx.compose.ui.focus.FocusRequester?>): Modifier =
        focusProperties {
            enter = { dir ->
                if (dir == androidx.compose.ui.focus.FocusDirection.Enter) androidx.compose.ui.focus.FocusRequester.Default
                // An entry whose control is gone would crash the move: any call on it throws, and freeFocus does nothing else here.
                else entry.value?.takeIf { runCatching { it.freeFocus() }.isSuccess } ?: androidx.compose.ui.focus.FocusRequester.Default
            }
        }

    /** Set by the open page: whether nothing on it holds focus, and how to give it focus. */
    private var focusLost: () -> Boolean = { false }
    private var focusPage: () -> Unit = {}
    private var focusShown: () -> Boolean = { false }

    /** The first press after a touch shows focus again: on the control that had it when it is still on screen, else the page's. */
    private fun focusAfterTouch(lostBefore: Boolean) {
        if (com.brumeh.pocketbolts.ui.TouchFocus.restore(com.brumeh.pocketbolts.ui.confirmOpen())) return
        if (lostBefore || !focusShown()) focusPage()
    }
    private fun refocusIfLost(): Boolean = focusLost().also { if (it) focusPage() }
    private var swallowUp = -1

    /** Whether the rail or the tabs hold focus: A there keeps working right after a page change. */
    private var focusElsewhere: () -> Boolean = { false }
    private var tooSoonKey = -1

    /**
     * A click key pressed too soon after a page change ([com.brumeh.pocketbolts.ui.PageGuard]) is used up, with its
     * repeats and release: the second A of a double press would press the new page's first control.
     */
    private fun tooSoon(event: KeyEvent): Boolean {
        val fresh = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        // A new press of that key: its old up never came (another window took focus), so it is judged afresh.
        if (event.keyCode == tooSoonKey && !fresh) {
            if (event.action == KeyEvent.ACTION_UP) tooSoonKey = -1
            return true
        }
        if (event.keyCode == tooSoonKey) tooSoonKey = -1
        // A release judged by its press: a down let through on the rail or the tabs, focus moved into the page since, and Compose
        // clicks on a release even when that control never saw the press. Android's DPAD_CENTER fallback carries the same down time.
        if (event.action == KeyEvent.ACTION_UP && event.keyCode in CLICK_KEYS && !focusElsewhere() && com.brumeh.pocketbolts.ui.PageGuard.tooEarly(event.downTime)) return true
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in DPAD_MOVES) com.brumeh.pocketbolts.ui.PageGuard.moved()
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 || event.keyCode !in CLICK_KEYS || focusElsewhere()) return false
        if (!com.brumeh.pocketbolts.ui.PageGuard.tooEarly(event.eventTime)) return false
        tooSoonKey = event.keyCode
        return true
    }

    /**
     * Leaves touch mode, where Android drops every focus request, so focus and its ring show. The
     * app starts in touch mode and a tap puts it back; only D-pad directions leave it on their own,
     * not A or the other pad buttons.
     */
    private fun padMode() {
        val v = window.decorView
        if (v.isInTouchMode) (findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) ?: v).requestFocusFromTouch()
        // Left by the app itself (start, back from another app), not by a press: no press to use up.
        leftTouch = false
    }

    /** A physical gamepad is connected: the handheld's own pad, or one plugged in. */
    private fun hasPad() = android.view.InputDevice.getDeviceIds().any { id ->
        android.view.InputDevice.getDevice(id)?.let { !it.isVirtual && it.supportsSource(android.view.InputDevice.SOURCE_GAMEPAD) } == true
    }

    /**
     * A focused control that goes away (removed or disabled when a run ends, a grant comes back,
     * another app was on top) leaves nothing focused and the D-pad dead. Whatever the cause, the
     * first D-pad or A press then puts focus back on the page, and that press (with its release) is
     * used up so it does not also act.
     */
    private fun refocused(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == swallowUp) { swallowUp = -1; return true }
        if (event.action != KeyEvent.ACTION_DOWN || event.keyCode !in FOCUS_KEYS || !refocusIfLost()) return false
        swallowUp = event.keyCode
        return true
    }

    // The controls screen reads the pad itself: while it asks for a button, every press is its.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // A held button's repeats are the same press: the one that started an action must not end its focus move.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) com.brumeh.pocketbolts.ui.KeyPresses.count++
        // A pad button after a tap: back to pad mode. If that leaves nothing focused, this press
        // only brings focus back, so it cannot press whatever just took focus.
        val padKey = event.action == KeyEvent.ACTION_DOWN && KeyEvent.isGamepadButton(event.keyCode) && window.decorView.isInTouchMode
        // The press that leaves touch mode (Android leaves it for the D-pad before the press gets here).
        val fromTouch = event.action == KeyEvent.ACTION_DOWN && (window.decorView.isInTouchMode || leftTouch)
        val lostBefore = padKey && !onboarding && focusLost()
        if (padKey) padMode()
        if (event.action == KeyEvent.ACTION_DOWN) leftTouch = false
        if (tooSoon(event)) return true
        if (onboarding) return event.keyCode == KeyEvent.KEYCODE_BUTTON_START || super.dispatchKeyEvent(event)
        // Set up everything's two-press check: every key of the pad is its while it asks.
        if (setup.onPadKey(event)) return true
        if (screen == Screen.CONTROLS && controls.onKey(event)) return true
        // Start has no action of its own. Left unhandled, Android sends its key map's fallback, DPAD_CENTER,
        // which clicked the focused control; consumed (down and up), it only brings the ring back after a tap.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (fromTouch || lostBefore) focusAfterTouch(lostBefore)
            return true
        }
        // After a tap, the first D-pad or A press only shows focus again (the control that had it, if still on screen,
        // else the page's entry: an open confirm's Cancel), so it cannot move past it or press it. B, L1, R1 and Select act at once.
        if ((fromTouch || lostBefore) && event.keyCode in FOCUS_KEYS) {
            focusAfterTouch(lostBefore)
            swallowUp = event.keyCode
            return true
        }
        if (lostBefore) focusPage()
        if (screen == Screen.CONTROLS) return refocused(event) || super.dispatchKeyEvent(event)
        if (refocused(event)) return true
        // L1/R1 walk the sections (not on Controls, where every button belongs to the test).
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> -1
            KeyEvent.KEYCODE_BUTTON_R1 -> 1
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val i = com.brumeh.pocketbolts.ui.SECTIONS.indexOfFirst { it.first == screen }.coerceAtLeast(0)
            go(com.brumeh.pocketbolts.ui.SECTIONS[(i + step).mod(com.brumeh.pocketbolts.ui.SECTIONS.size)].first)
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        setup.onPadMotion(event) || (screen == Screen.CONTROLS && controls.onMotion(event)) || super.dispatchGenericMotionEvent(event)

    /**
     * Full screen, always: bar visibility follows the focused window, and each core sideload
     * passes focus between RetroArch (no bars) and this app, so the status bar used to blink.
     * A swipe still shows the bars for a moment.
     */
    private fun hideBars() = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        hideBars()
        // On a handheld the pad is the input: show focus at once, at start and back from another
        // app (picker, Settings), where a focus request made meanwhile was dropped.
        if (hasPad()) {
            padMode()
            refocusIfLost()
        }
    }

    /** Set when touch mode ends; read by the press that ended it. */
    private var leftTouch = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Entering touch mode, before Android drops the focus: the control that had it is noted (TouchFocus).
        window.decorView.viewTreeObserver.addOnTouchModeChangeListener { touch -> if (!touch) leftTouch = true else com.brumeh.pocketbolts.ui.TouchFocus.noteTouch() }
        // Before the first frame, so the first screen's focus request (Welcome's Continue) is kept.
        if (hasPad()) padMode()
    }

    private companion object {
        const val KEY_SCREEN = "screen"
        val FOCUS_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER,
        )
        val DPAD_MOVES = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
        val CLICK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCREEN, screen.name)
    }

    // Back from Shizuku, Settings or the installer: every step re-reads its state.
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { (application as PocketBoltsApp).updater.check() }
        // Killed with an install cover up: the status bar it quieted comes back.
        com.brumeh.pocketbolts.ui.QuietStatusBar.restoreIfLeft(this)
        setup.refresh()
        emulators.refresh()
    }
}

/** B in [screen]: the Setup tile (its id) to return to, when the section was opened from one ([fromTile]); null after the rail or L1/R1. */
internal fun backTile(fromTile: Pair<Screen, String>?, screen: Screen): String? = fromTile?.takeIf { it.first == screen }?.second
