package com.brumeh.retrosetup.folders

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.ui.SetupViewModel
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor

@Composable
fun FoldersScreen(vm: SetupViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val folders = ui.folders
    var editing by remember { mutableStateOf<((String) -> Folders)?>(null) }
    var pickError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val path = uri?.let(Folders::pathOf)
        val edit = editing
        pickError = uri != null && path == null
        if (path != null && edit != null) vm.changeFolder(edit(path))
        editing = null
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Folders", style = MaterialTheme.typography.headlineSmall)
        Text("Where your games, BIOS, saves and states live. One folder per system is created inside ROMs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (v in ui.volumes) {
                FilterChip(
                    selected = folders?.roms == Folders.under(v.path).roms,
                    onClick = { vm.chooseVolume(v) },
                    label = { Text(if (v.removable) "SD card · ${v.label}" else "Internal storage") },
                    modifier = Modifier.focusRing(8),
                )
            }
        }
        if (folders != null) {
            FolderRow("ROMs", folders.roms) { editing = { p -> folders.copy(roms = p) }; picker.launch(null) }
            FolderRow("BIOS", folders.bios) { editing = { p -> folders.copy(bios = p) }; picker.launch(null) }
            FolderRow("Saves", folders.saves) { editing = { p -> folders.copy(saves = p) }; picker.launch(null) }
            FolderRow("States", folders.states) { editing = { p -> folders.copy(states = p) }; picker.launch(null) }
            if (pickError) Text("Pick a folder on internal storage or an SD card.", color = MaterialTheme.colorScheme.error)
            Button(onClick = vm::applyFolders, enabled = ui.busy == null && ui.retroArch.firstRunDone, modifier = Modifier.focusRing()) {
                Text("Create folders and use them in RetroArch")
            }
            if (!ui.retroArch.firstRunDone) Text("Install RetroArch and open it once first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.foldersApplied) Text("Done. RetroArch uses these folders.", color = OkColor)
            ui.busy?.let { Text(it) }
            ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun FolderRow(name: String, path: String, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onChange, modifier = Modifier.focusRing()) { Text("Change") }
    }
}
