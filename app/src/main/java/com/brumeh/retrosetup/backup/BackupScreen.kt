package com.brumeh.retrosetup.backup

import androidx.compose.ui.res.stringResource
import com.brumeh.retrosetup.R
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor
import java.time.LocalDate

@Composable
fun BackupScreen(vm: BackupViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(vm::export) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::open) }
    val idle = ui.busy == null
    val preview = ui.preview

    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(stringResource(R.string.step_backup), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.backup_intro),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Busy(ui.busy, ui.progress, ui.error)
            ui.done?.let { Text(it, color = OkColor) }
        }
        if (preview == null) {
            item {
                Text(stringResource(R.string.backup_save), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!ui.full, { vm.setFull(false) }, { Text(stringResource(R.string.backup_settings_only)) }, Modifier.focusRing(8))
                    FilterChip(ui.full, { vm.setFull(true) }, { Text(stringResource(R.string.backup_full)) }, Modifier.focusRing(8))
                    if (ui.full) FilterChip(ui.signIns, { vm.setSignIns(!ui.signIns) }, { Text(stringResource(R.string.backup_include_signins)) }, Modifier.focusRing(8))
                }
                Text(
                    if (ui.full) stringResource(R.string.backup_full_detail) else stringResource(R.string.backup_settings_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ui.signIns) {
                    Text(
                        stringResource(R.string.backup_signins_warning),
                        color = WarnColor,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { save.launch("RetroSetup-${Build.MODEL.replace(' ', '-')}-${LocalDate.now()}.zip") },
                        enabled = idle,
                        modifier = Modifier.focusRing(),
                    ) { Text(stringResource(R.string.backup_save_file)) }
                    OutlinedButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = idle, modifier = Modifier.focusRing()) {
                        Text(stringResource(R.string.backup_load_file))
                    }
                    if (ui.canUndo) OutlinedButton(onClick = vm::undo, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.backup_undo)) }
                }
            }
        } else {
            item {
                Text(stringResource(R.string.backup_from, preview.manifest.device, preview.manifest.created.replace('T', ' ')), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.backup_pick), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(preview.sections.entries.toList()) { (section, detail) ->
                Row {
                    FilterChip(section in ui.chosen, { vm.toggle(section) }, { Text(stringResource(section.label)) }, Modifier.focusRing(8))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (section == Section.SIGN_INS) Text(stringResource(R.string.backup_replaces_logins), style = MaterialTheme.typography.bodySmall, color = WarnColor)
                        if (section == Section.CONTROLS && preview.otherPad != null) {
                            Text(
                                stringResource(R.string.backup_other_pad, preview.otherPad),
                                style = MaterialTheme.typography.bodySmall,
                                color = WarnColor,
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::import, enabled = idle && ui.chosen.isNotEmpty(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.backup_import)) }
                    OutlinedButton(onClick = vm::closePreview, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
                }
                Text(
                    stringResource(R.string.backup_kept_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
