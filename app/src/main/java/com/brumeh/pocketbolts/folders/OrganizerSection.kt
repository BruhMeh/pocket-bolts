package com.brumeh.pocketbolts.folders

import com.brumeh.pocketbolts.ui.label
import com.brumeh.pocketbolts.ui.textStop
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import com.brumeh.pocketbolts.ui.chipWidth
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.ui.Busy
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor

private fun systemName(id: String) = Catalog.systems.firstOrNull { it.id == id }?.name ?: Standalone.SYSTEM_NAMES[id] ?: id

/** "Organize ROMs" on the Folders screen: options, the preview of every move, then run or undo. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
fun LazyListScope.organizerItems(vm: OrganizerViewModel, ui: OrganizerUi, folders: Folders, composed: BooleanArray) {
    item {
        // Folders scrolls until this panel is composed when a result must take focus here.
        androidx.compose.runtime.DisposableEffect(Unit) { composed[0] = true; onDispose { composed[0] = false } }
        Panel {
            Text(stringResource(R.string.organizer_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.organizer_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            var pickError by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            val oneFolder = com.brumeh.pocketbolts.ui.rememberHeldFocus()
            var backFromPicker by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                val path = uri?.let(Folders::pathOf)
                pickError = uri != null && path == null
                path?.let(vm::setSource)
                backFromPicker++
            }
            // Back from Android's picker (a folder or none) focus landed elsewhere on the page: the chip
            // takes it again. Requests before the window has focus back are dropped, so ask until it holds.
            androidx.compose.runtime.LaunchedEffect(backFromPicker) {
                if (backFromPicker == 0) return@LaunchedEffect
                oneFolder.take()
            }
            // The chips, switches and actions 16 dp apart, as their focus rings need.
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                val everywhere = stringResource(R.string.organizer_everywhere)
                val one = ui.source?.substringAfterLast('/') ?: stringResource(R.string.organizer_one_folder)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    AppChip(ui.source == null, { pickError = false; vm.setSource(null) }, everywhere, Modifier.width(chipWidth(everywhere)))
                    AppChip(ui.source != null, { picker.launch(null) }, one, Modifier.width(chipWidth(one)).then(oneFolder.modifier))
                }
                if (pickError) Text(stringResource(R.string.folders_pick_error), color = MaterialTheme.colorScheme.error)
                Toggle(stringResource(R.string.organizer_console_folders), stringResource(R.string.organizer_console_folders_detail), ui.includeConsoleFolders, vm::setIncludeConsoleFolders, warn = true)
                Toggle(stringResource(R.string.organizer_copy), stringResource(R.string.organizer_copy_detail), ui.copy, vm::setCopy)
                val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.FILES, com.brumeh.pocketbolts.ui.Need.MOVE)
                blocked?.let { WarnLine(it, Modifier.textStop()) }
                val undoRun = com.brumeh.pocketbolts.ui.rememberConfirm()
                val scan = com.brumeh.pocketbolts.ui.rememberHeldFocus()
                val result = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                // A run or an undo removes the list below with the button that had focus, which then fell to the
                // page's first control: focus comes here, next to the result, and the result comes whole into view.
                androidx.compose.runtime.LaunchedEffect(ui.busy == null) {
                    if (ui.busy != null || !vm.focusResult) return@LaunchedEffect
                    vm.focusResult = false
                    scan.take { result.bringIntoView() }
                    // Look for games disabled (no file access): the result still comes into view.
                    if (!scan.focused) result.bringIntoView()
                }
                Column(Modifier.bringIntoViewRequester(result), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                    if (undoRun.open) com.brumeh.pocketbolts.ui.ConfirmBlock(undoRun, stringResource(R.string.confirm_undo_run_ask), stringResource(R.string.confirm_undo_run_detail), stringResource(R.string.confirm_undo), vm::undo)
                    else Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                        AppButton(stringResource(R.string.organizer_scan), { vm.scan(folders) }, scan.modifier, enabled = ui.busy == null && blocked == null, primary = true)
                        if (ui.canUndo) com.brumeh.pocketbolts.ui.ConfirmTrigger(undoRun, stringResource(R.string.organizer_undo), enabled = ui.busy == null && blocked == null)
                    }
                    Busy(ui.busy, ui.progress, ui.error)
                    ui.message?.let { if (ui.messageWarn) WarnLine(it) else Text(it, color = OkColor) }
                }
            }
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
    if (unknown.isNotEmpty()) item { WarnLine(stringResource(R.string.organizer_pick_console), style = MaterialTheme.typography.titleSmall) }
    items(unknown, key = { "unk-" + it.path }) { f ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(f.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(f.path.substringBeforeLast('/'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                f.candidates.forEach { c ->
                    val on = ui.chosen[f.path] == c
                    AppChip(on, { vm.choose(f.path, if (on) null else c) }, systemName(c), Modifier.width(chipWidth(systemName(c))))
                }
            }
        }
    }
    item {
        Button(onClick = { vm.run(folders) }, enabled = ui.busy == null && plan.steps.isNotEmpty(), modifier = Modifier.focusRing().keepsFocus(ui.busy == null && plan.steps.isNotEmpty())) {
            Text(stringResource(if (ui.copy) R.string.organizer_copy_n else R.string.organizer_move_n, known.size))
        }
    }
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit, warn: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (warn && on) WarnLine(detail, style = MaterialTheme.typography.bodySmall)
            else Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onChange, Modifier.focusRing().label(title))
    }
}
