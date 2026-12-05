package com.brumeh.retrosetup.backup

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
            Text("Share or back up", style = MaterialTheme.typography.headlineSmall)
            Text(
                "One file with your RetroArch setup, to share with friends or set up another device. Games and BIOS files never go in it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Busy(ui.busy, ui.progress, ui.error)
            ui.done?.let { Text(it, color = OkColor) }
        }
        if (preview == null) {
            item {
                Text("Save", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!ui.full, { vm.setFull(false) }, { Text("Settings only") }, Modifier.focusRing(8))
                    FilterChip(ui.full, { vm.setFull(true) }, { Text("Full backup") }, Modifier.focusRing(8))
                    if (ui.full) FilterChip(ui.signIns, { vm.setSignIns(!ui.signIns) }, { Text("Include sign-ins") }, Modifier.focusRing(8))
                }
                Text(
                    if (ui.full) "Adds your saves and states. For your own devices." else "Settings, controller profiles, core options and screen filters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ui.signIns) {
                    Text(
                        "This file will hold your RetroAchievements, netplay and cloud sync logins. Anyone with it can sign in as you: do not share it.",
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
                    ) { Text("Save settings file") }
                    OutlinedButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = idle, modifier = Modifier.focusRing()) {
                        Text("Load a settings file")
                    }
                    if (ui.canUndo) OutlinedButton(onClick = vm::undo, enabled = idle, modifier = Modifier.focusRing()) { Text("Undo the last import") }
                }
            }
        } else {
            item {
                Text("From ${preview.manifest.device}, ${preview.manifest.created.replace('T', ' ')}", style = MaterialTheme.typography.titleMedium)
                Text("Pick what to bring in. SD card folders go to this device's SD card.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(preview.sections.entries.toList()) { (section, detail) ->
                Row {
                    FilterChip(section in ui.chosen, { vm.toggle(section) }, { Text(section.label) }, Modifier.focusRing(8))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (section == Section.SIGN_INS) Text("Replaces this device's logins.", style = MaterialTheme.typography.bodySmall, color = WarnColor)
                        if (section == Section.CONTROLS && preview.otherPad != null) {
                            Text(
                                "Made for another controller: this device has ${preview.otherPad}, so the hotkeys would point at the wrong buttons. " +
                                    "On AYANEO and Konkr devices the controller mode in AyaSettings (Xbox or AYANEO) changes this: switch it and load the file again, or map the controls here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarnColor,
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::import, enabled = idle && ui.chosen.isNotEmpty(), modifier = Modifier.focusRing()) { Text("Import these") }
                    OutlinedButton(onClick = vm::closePreview, enabled = idle, modifier = Modifier.focusRing()) { Text("Cancel") }
                }
                Text(
                    "Files already here are kept as .before-retrosetup. RetroArch settings can be restored from the checklist.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
