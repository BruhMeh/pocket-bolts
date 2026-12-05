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
    Screen.SETUP to R.string.nav_setup,
    Screen.EMULATORS to R.string.nav_emulators,
    Screen.CONTROLS to R.string.step_controls,
    Screen.SHADERS to R.string.nav_filters,
    Screen.LOOKS to R.string.step_looks,
    Screen.FOLDERS to R.string.step_folders,
    Screen.BIOS to R.string.step_bios,
    Screen.BACKUP to R.string.nav_backup,
    Screen.ABOUT to R.string.nav_about,
)

/** Section list: a column at the side on wide screens, a row of tabs on top otherwise. */
@Composable
fun SectionBar(selected: Screen, vertical: Boolean, onSelect: (Screen) -> Unit) {
    val items: @Composable () -> Unit = {
        SECTIONS.forEach { (screen, label) ->
            val on = screen == selected
            Text(
                stringResource(label),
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
        Text(stringResource(R.string.about_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text(stringResource(R.string.step_report), style = MaterialTheme.typography.titleMedium)
        Text(
            (known?.let { stringResource(R.string.about_this_device, it.name) + " " } ?: "") +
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

        Text(stringResource(R.string.about_made_with), style = MaterialTheme.typography.titleMedium)
        listOf(
            stringResource(R.string.credit_libretro),
            stringResource(R.string.credit_rc),
            stringResource(R.string.credit_sameboy),
            stringResource(R.string.credit_shizuku),
            stringResource(R.string.credit_previews),
        ).forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
    }
}
