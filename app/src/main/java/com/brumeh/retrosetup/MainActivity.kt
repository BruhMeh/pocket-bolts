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

enum class Screen { SETUP, FOLDERS, CONTROLS, SHADERS, BIOS, LOOKS, BACKUP }

class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()
    private val controls: ControlsViewModel by viewModels()
    private val extras: com.brumeh.retrosetup.ui.ExtrasViewModel by viewModels()
    private val backup: com.brumeh.retrosetup.backup.BackupViewModel by viewModels()
    private var screen by mutableStateOf(Screen.SETUP)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RetroSetupTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    BackHandler(screen != Screen.SETUP) {
                        controls.cancel()
                        if (screen == Screen.BACKUP) extras.reload()
                        screen = Screen.SETUP
                        setup.refresh()
                    }
                    when (screen) {
                        Screen.SETUP -> SetupScreen(setup, onOpen = { screen = it }, onRecommended = {
                            setup.recommended(extras::applyShadersNow) { extras.applyLooksNow() }
                        })
                        Screen.FOLDERS -> FoldersScreen(setup)
                        Screen.CONTROLS -> ControlsScreen(controls)
                        Screen.SHADERS -> com.brumeh.retrosetup.ui.ShadersScreen(extras)
                        Screen.BIOS -> com.brumeh.retrosetup.ui.BiosScreen(extras)
                        Screen.LOOKS -> com.brumeh.retrosetup.ui.LooksScreen(extras)
                        Screen.BACKUP -> com.brumeh.retrosetup.backup.BackupScreen(backup)
                    }
                }
            }
        }
    }

    // The controls screen reads the pad itself: while it asks for a button, every press is its.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (screen == Screen.CONTROLS && controls.onKey(event)) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        (screen == Screen.CONTROLS && controls.onMotion(event)) || super.dispatchGenericMotionEvent(event)

    // Back from Shizuku, Settings or the installer: every step re-reads its state.
    override fun onResume() {
        super.onResume()
        setup.refresh()
    }
}
