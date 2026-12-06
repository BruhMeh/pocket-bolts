package com.brumeh.retrosetup.backup

import androidx.compose.ui.res.stringResource
import com.brumeh.retrosetup.R
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.ui.Busy
import com.brumeh.retrosetup.ui.Panel
import com.brumeh.retrosetup.ui.ScreenFrame
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor
import java.time.LocalDate

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(vm: BackupViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(vm::export) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::open) }
    val idle = ui.busy == null
    val preview = ui.preview

    // Save and Load side by side; a loaded file replaces them with what it holds.
    ScreenFrame(
        if (preview == null) stringResource(R.string.step_backup) else stringResource(R.string.backup_from, preview.manifest.device, preview.manifest.created.replace('T', ' ')),
        if (preview == null) stringResource(R.string.backup_intro) else stringResource(R.string.backup_pick),
        stringResource(R.string.hint_bar),
    ) {
        if (ui.busy != null || ui.error != null || ui.done != null) item {
            Column {
                Busy(ui.busy, ui.progress, ui.error)
                ui.done?.let { Text(it, color = OkColor) }
            }
        }
        if (preview == null) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), maxItemsInEachRow = 2) {
                    Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                        Text(stringResource(R.string.backup_save), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!ui.full, { vm.setFull(false) }, { Text(stringResource(R.string.backup_settings_only)) }, Modifier.focusRing(10))
                            FilterChip(ui.full, { vm.setFull(true) }, { Text(stringResource(R.string.backup_full)) }, Modifier.focusRing(10))
                            if (ui.full) FilterChip(ui.signIns, { vm.setSignIns(!ui.signIns) }, { Text(stringResource(R.string.backup_include_signins)) }, Modifier.focusRing(10))
                        }
                        Text(
                            if (ui.full) stringResource(R.string.backup_full_detail) else stringResource(R.string.backup_settings_detail),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (ui.signIns) Text(stringResource(R.string.backup_signins_warning), color = WarnColor)
                        Button(
                            onClick = { save.launch("PocketBolts-${Build.MODEL.replace(' ', '-')}-${LocalDate.now()}.zip") },
                            enabled = idle,
                            modifier = Modifier.focusRing(),
                        ) { Text(stringResource(R.string.backup_save_file)) }
                    }
                    Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                        Text(stringResource(R.string.ui_backup_load), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.ui_backup_load_detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = idle, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.backup_load_file))
                        }
                        if (ui.canUndo) OutlinedButton(onClick = vm::undo, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.backup_undo)) }
                    }
                }
            }
        } else {
            items(preview.sections.entries.toList().chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (section, detail) ->
                        Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                            FilterChip(section in ui.chosen, { vm.toggle(section) }, { Text(stringResource(section.label)) }, Modifier.focusRing(10))
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (section == Section.SIGN_INS) Text(stringResource(R.string.backup_replaces_logins), style = MaterialTheme.typography.bodySmall, color = WarnColor)
                            if (section == Section.CONTROLS && preview.otherPad != null) {
                                Text(stringResource(R.string.backup_other_pad, preview.otherPad), style = MaterialTheme.typography.bodySmall, color = WarnColor)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = vm::import, enabled = idle && ui.chosen.isNotEmpty(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.backup_import)) }
                    OutlinedButton(onClick = vm::closePreview, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
                }
                Text(stringResource(R.string.backup_kept_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
