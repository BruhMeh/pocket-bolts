package com.brumeh.retrosetup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.brumeh.retrosetup.ui.SetupScreen
import com.brumeh.retrosetup.ui.SetupViewModel
import com.brumeh.retrosetup.ui.theme.RetroSetupTheme

class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RetroSetupTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) { SetupScreen(setup) }
            }
        }
    }

    // Back from Shizuku, Settings or the installer: every step re-reads its state.
    override fun onResume() {
        super.onResume()
        setup.refresh()
    }
}
