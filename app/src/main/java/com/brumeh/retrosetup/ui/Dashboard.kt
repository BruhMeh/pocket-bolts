package com.brumeh.retrosetup.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
    Screen.ACHIEVEMENTS to R.string.nav_achievements,
    Screen.BACKUP to R.string.nav_backup,
    Screen.ABOUT to R.string.nav_about,
)

/** Section list: a column at the side on wide screens, a row of tabs on top otherwise. */
@Composable
fun SectionBar(selected: Screen, vertical: Boolean, onSelect: (Screen) -> Unit) {
    // The open section is a light pill (it is not a choice like the violet chips); focus adds the ring.
    // When the section changes (L1/R1, or a card's Open), focus follows it, so the ring never stays
    // on the section left behind. Not on the first frame: nothing has moved yet.
    val requesters = androidx.compose.runtime.remember { SECTIONS.associate { it.first to androidx.compose.ui.focus.FocusRequester() } }
    val moved = androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(selected) {
        if (moved.value) runCatching { requesters.getValue(selected).requestFocus() }
        moved.value = true
    }
    val items: @Composable (Modifier) -> Unit = { width ->
        SECTIONS.forEach { (screen, label) ->
            val on = screen == selected
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = width
                    .focusRequester(requesters.getValue(screen))
                    .focusRing(12)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                    .clickable { onSelect(screen) }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = 14.dp),
            )
        }
    }
    if (vertical) {
        Column(
            Modifier.fillMaxHeight().width(152.dp).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 10.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { items(Modifier.fillMaxWidth()) }
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { items(Modifier) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val known = androidx.compose.runtime.remember { runCatching { DeviceCatalog.thisDevice(context) }.getOrNull() }
    ScreenFrame(
        stringResource(R.string.app_name) + " ${BuildConfig.VERSION_NAME}",
        null,
        stringResource(R.string.hint_bar),
        top = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppMark()
                Column {
                    Text(stringResource(R.string.app_name) + " ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.about_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), maxItemsInEachRow = 2) {
                Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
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
                }
                Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                    Text(stringResource(R.string.about_made_with), style = MaterialTheme.typography.titleMedium)
                    listOf(
                        stringResource(R.string.credit_libretro),
                        stringResource(R.string.credit_rc),
                        stringResource(R.string.credit_sameboy),
                        stringResource(R.string.credit_shizuku),
                        stringResource(R.string.credit_previews),
                        stringResource(R.string.credit_fonts),
                    ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
