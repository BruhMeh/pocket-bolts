package com.brumeh.retrosetup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brumeh.retrosetup.BuildConfig
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.Screen
import com.brumeh.retrosetup.device.DeviceCatalog
import com.brumeh.retrosetup.device.DeviceReport

/** The dashboard's sections, in order (L1/R1 walk them). */
val SECTIONS = listOf(
    Screen.SETUP to "Setup",
    Screen.CONTROLS to "Controls",
    Screen.SHADERS to "Filters",
    Screen.LOOKS to "Looks",
    Screen.FOLDERS to "Folders",
    Screen.BIOS to "BIOS",
    Screen.BACKUP to "Backup",
    Screen.ABOUT to "About",
)

/** Section list: a column at the side on wide screens, a row of tabs on top otherwise. */
@Composable
fun SectionBar(selected: Screen, vertical: Boolean, onSelect: (Screen) -> Unit) {
    val items: @Composable () -> Unit = {
        SECTIONS.forEach { (screen, label) ->
            val on = screen == selected
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .focusRing(12)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable { onSelect(screen) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
    if (vertical) {
        Column(
            Modifier.fillMaxHeight().width(120.dp).verticalScroll(rememberScrollState()).padding(start = 12.dp, top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { items() }
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { items() }
    }
}

@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val known = androidx.compose.runtime.remember { runCatching { DeviceCatalog.thisDevice(context) }.getOrNull() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("RetroSetup ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineSmall)
        Text("Sets up RetroArch on Android handhelds. Everything is downloaded from its official source; nothing is bundled.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text(stringResource(R.string.step_report), style = MaterialTheme.typography.titleMedium)
        Text(
            (known?.let { "This device: ${it.name}. " } ?: "") +
                stringResource(if (known != null) R.string.report_detail_known else R.string.report_detail_unknown),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = {
            val report = DeviceReport.build(context)
            runCatching { DeviceReport.saveToDownloads(context, report) }.onSuccess {
                android.widget.Toast.makeText(context, context.getString(R.string.report_saved, it), android.widget.Toast.LENGTH_LONG).show()
            }
            runCatching { context.startActivity(DeviceReport.shareIntent(report)) }
        }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.report_share)) }

        Text("Made with", style = MaterialTheme.typography.titleMedium)
        listOf(
            "RetroArch, its cores, slang shaders and controller profiles: the libretro team",
            "Retro Crisis GDV-NTSC shaders: Retro Crisis",
            "Game Boy palettes from SameBoy",
            "Shizuku: RikkaApps",
            "Preview frames: Forty and RAM Rush, homebrew Game Boy games",
        ).forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
    }
}
