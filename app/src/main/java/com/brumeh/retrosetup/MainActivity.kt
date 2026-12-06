package com.brumeh.retrosetup

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.brumeh.retrosetup.controls.ControlsScreen
import com.brumeh.retrosetup.controls.ControlsViewModel
import com.brumeh.retrosetup.folders.FoldersScreen
import com.brumeh.retrosetup.ui.SetupScreen
import com.brumeh.retrosetup.ui.SetupViewModel
import com.brumeh.retrosetup.ui.theme.RetroSetupTheme

enum class Screen { SETUP, EMULATORS, FOLDERS, CONTROLS, SHADERS, BIOS, ACHIEVEMENTS, LOOKS, BACKUP, ABOUT }

class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()
    private val controls: ControlsViewModel by viewModels()
    private val extras: com.brumeh.retrosetup.ui.ExtrasViewModel by viewModels()
    private val backup: com.brumeh.retrosetup.backup.BackupViewModel by viewModels()
    private val organizer: com.brumeh.retrosetup.folders.OrganizerViewModel by viewModels()
    private val achievements: com.brumeh.retrosetup.achievements.AchievementsViewModel by viewModels()
    private val emulators: com.brumeh.retrosetup.emulators.EmulatorsViewModel by viewModels()
    private var screen by mutableStateOf(Screen.SETUP)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RetroSetupTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    BackHandler(screen != Screen.SETUP) { go(Screen.SETUP) }
                    // Side list on wide screens (16:9, 3:2), tabs on top on 4:3 and vertical ones.
                    androidx.compose.foundation.layout.BoxWithConstraints {
                        val wide = maxWidth > maxHeight * 1.4f
                        val content: @Composable () -> Unit = { Section() }
                        if (wide) {
                            androidx.compose.foundation.layout.Row {
                                com.brumeh.retrosetup.ui.SectionBar(screen, vertical = true, onSelect = ::go)
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { content() }
                            }
                        } else {
                            androidx.compose.foundation.layout.Column {
                                com.brumeh.retrosetup.ui.SectionBar(screen, vertical = false, onSelect = ::go)
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { content() }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Section() {
        when (screen) {
            Screen.SETUP -> SetupScreen(setup, onOpen = ::go, onRecommended = {
                setup.recommended(extras::applyShadersNow) { extras.applyLooksNow() }
            })
            Screen.EMULATORS -> com.brumeh.retrosetup.emulators.EmulatorsScreen(emulators)
            Screen.FOLDERS -> FoldersScreen(setup, organizer)
            Screen.CONTROLS -> ControlsScreen(controls)
            Screen.SHADERS -> com.brumeh.retrosetup.ui.ShadersScreen(extras)
            Screen.BIOS -> com.brumeh.retrosetup.ui.BiosScreen(extras)
            Screen.ACHIEVEMENTS -> com.brumeh.retrosetup.achievements.AchievementsScreen(achievements)
            Screen.LOOKS -> com.brumeh.retrosetup.ui.LooksScreen(extras)
            Screen.BACKUP -> com.brumeh.retrosetup.backup.BackupScreen(backup)
            Screen.ABOUT -> com.brumeh.retrosetup.ui.AboutScreen()
        }
    }

    /** Leaving a section: a capture stops, an import's choices are read again, the checklist re-reads the device. */
    private fun go(to: Screen) {
        if (to == screen) return
        controls.cancel()
        if (screen == Screen.BACKUP) extras.reload()
        screen = to
        setup.refresh()
    }

    // The controls screen reads the pad itself: while it asks for a button, every press is its.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (screen == Screen.CONTROLS) return controls.onKey(event) || super.dispatchKeyEvent(event)
        // L1/R1 walk the sections (not on Controls, where every button belongs to the test).
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> -1
            KeyEvent.KEYCODE_BUTTON_R1 -> 1
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val i = com.brumeh.retrosetup.ui.SECTIONS.indexOfFirst { it.first == screen }.coerceAtLeast(0)
            go(com.brumeh.retrosetup.ui.SECTIONS[(i + step).mod(com.brumeh.retrosetup.ui.SECTIONS.size)].first)
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        (screen == Screen.CONTROLS && controls.onMotion(event)) || super.dispatchGenericMotionEvent(event)

    // Back from Shizuku, Settings or the installer: every step re-reads its state.
    override fun onResume() {
        super.onResume()
        setup.refresh()
        emulators.refresh()
    }
}
