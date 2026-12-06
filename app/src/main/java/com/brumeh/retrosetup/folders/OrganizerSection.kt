package com.brumeh.retrosetup.folders

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.emulators.Standalone
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.ui.Busy
import com.brumeh.retrosetup.ui.Panel
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor

private fun systemName(id: String) = Catalog.systems.firstOrNull { it.id == id }?.name ?: Standalone.SYSTEM_NAMES[id] ?: id

/** "Organize ROMs" on the Folders screen: options, the preview of every move, then run or undo. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun LazyListScope.organizerItems(vm: OrganizerViewModel, ui: OrganizerUi, folders: Folders) {
    item {
        Panel {
            Text(stringResource(R.string.organizer_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.organizer_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                uri?.let(Folders::pathOf)?.let(vm::setSource)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(ui.source == null, { vm.setSource(null) }, { Text(stringResource(R.string.organizer_everywhere)) }, Modifier.focusRing(10))
                FilterChip(ui.source != null, { picker.launch(null) }, { Text(ui.source?.substringAfterLast('/') ?: stringResource(R.string.organizer_one_folder)) }, Modifier.focusRing(10))
            }
            Toggle(stringResource(R.string.organizer_console_folders), stringResource(R.string.organizer_console_folders_detail), ui.includeConsoleFolders, vm::setIncludeConsoleFolders, warn = true)
            Toggle(stringResource(R.string.organizer_copy), stringResource(R.string.organizer_copy_detail), ui.copy, vm::setCopy)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { vm.scan(folders) }, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.organizer_scan)) }
                if (ui.canUndo) OutlinedButton(onClick = vm::undo, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.organizer_undo)) }
            }
            Busy(ui.busy, ui.progress, ui.error)
            ui.message?.let { Text(it, color = OkColor) }
        }
    }
    val found = ui.found ?: return
    val games = vm.games(ui)
    val plan = vm.plan(folders, ui)
    val known = games.filter { it.system != null }
    val unknown = found.filter { it.system == null }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.organizer_found, known.size, unknown.count { it.path !in ui.chosen }), style = MaterialTheme.typography.titleSmall)
            if (plan.playlists.isNotEmpty()) Text(stringResource(R.string.organizer_m3u, plan.playlists.size), style = MaterialTheme.typography.bodySmall)
            if (ui.consoleFolders.isNotEmpty() && !ui.includeConsoleFolders) {
                Text(stringResource(R.string.organizer_left_alone, ui.consoleFolders.map { it.substringAfterLast('/') }.distinctBy { it.lowercase() }.let { n -> n.take(8).joinToString(", ") + if (n.size > 8) " +${n.size - 8}" else "" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    items(known.groupBy { it.system!! }.toList(), key = { "sys-" + it.first }) { (system, list) ->
        val context = LocalContext.current
        Column {
            Text("${systemName(system)} · ${list.size} · ${Formatter.formatShortFileSize(context, list.sumOf { it.size })}", style = MaterialTheme.typography.titleSmall)
            Text(list.joinToString(" · ") { it.path.substringAfterLast('/') }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (unknown.isNotEmpty()) item { Text(stringResource(R.string.organizer_pick_console), style = MaterialTheme.typography.titleSmall, color = WarnColor) }
    items(unknown, key = { "unk-" + it.path }) { f ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(f.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(f.path.substringBeforeLast('/'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                f.candidates.forEach { c ->
                    val on = ui.chosen[f.path] == c
                    FilterChip(on, { vm.choose(f.path, if (on) null else c) }, { Text(systemName(c)) }, Modifier.focusRing(10))
                }
            }
        }
    }
    item {
        Button(onClick = { vm.run(folders) }, enabled = ui.busy == null && plan.steps.isNotEmpty(), modifier = Modifier.focusRing()) {
            Text(stringResource(if (ui.copy) R.string.organizer_copy_n else R.string.organizer_move_n, known.size))
        }
    }
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit, warn: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = if (warn && on) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onChange, Modifier.focusRing())
    }
}
