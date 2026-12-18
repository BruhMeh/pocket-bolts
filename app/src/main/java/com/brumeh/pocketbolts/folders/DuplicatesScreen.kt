package com.brumeh.pocketbolts.folders

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import com.brumeh.pocketbolts.ui.ButtonGroup
import com.brumeh.pocketbolts.ui.ChoiceTile
import com.brumeh.pocketbolts.ui.ConfirmBlock
import com.brumeh.pocketbolts.ui.ConfirmTrigger
import com.brumeh.pocketbolts.ui.ErrorNote
import com.brumeh.pocketbolts.ui.Need
import com.brumeh.pocketbolts.ui.PageEntry
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.missing
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.rememberConfirm
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.OkColor

@Composable
private fun size(bytes: Long) = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** "Find duplicates" on Folders, under Organize ROMs: the scan, and the holding folder's Put back and Empty. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun LazyListScope.duplicatesItems(vm: DuplicatesViewModel, ui: DuplicatesUi, folders: Folders, volumes: List<Volume>, composed: BooleanArray) {
    item {
        LaunchedEffect(Unit) { vm.refreshHeld() }
        // Folders scrolls until this panel is composed when focus must come back to it.
        androidx.compose.runtime.DisposableEffect(Unit) { composed[0] = true; onDispose { composed[0] = false } }
        Panel {
            Text(stringResource(R.string.dup_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.dup_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.dup_only_roms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The whole row is the switch: full width, Down from the panel above lands on it, and TalkBack reads its label.
            Row(
                // 16 dp to the button below: outside the ring, so the ring keeps to the row.
                Modifier.padding(bottom = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - Dimens.gap).focusRing(12).fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .toggleable(ui.oneVersion, enabled = !ui.busy, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = vm::setOneVersion)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dup_1g1r))
                    Text(stringResource(R.string.dup_1g1r_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(ui.oneVersion, null, enabled = !ui.busy)
            }
            val blocked = missing(Need.FILES)
            blocked?.let { WarnLine(it) }
            val idle = !ui.busy && !ui.heldBusy && blocked == null
            // Back from the Duplicates page, focus returns here.
            val scan = remember { FocusRequester() }
            var scanFocused by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                if (!vm.backToPanel) return@LaunchedEffect
                vm.backToPanel = false
                // The page's own entry (its first button) can take focus in these first frames too: ask until it holds.
                repeat(20) {
                    androidx.compose.runtime.withFrameNanos { }
                    if (scanFocused) return@LaunchedEffect
                    runCatching { scan.requestFocus() }
                }
            }
            // Put them back and Empty it can remove the holding row with the button that has focus: focus
            // moves here when they start, so it stays in this panel (a scan waits until they are done).
            LaunchedEffect(ui.heldBusy) {
                if (!ui.heldBusy) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                runCatching { scan.requestFocus() }
            }
            AppButton(stringResource(R.string.dup_scan), { vm.scan(folders) }, Modifier.focusRequester(scan).onFocusChanged { scanFocused = it.isFocused }, enabled = !ui.busy && blocked == null, primary = true)
            val held = ui.held
            if (held.copies > 0) {
                HorizontalDivider()
                Text(pluralStringResource(R.plurals.dup_holding, held.copies, held.copies, size(held.bytes)), style = MaterialTheme.typography.titleSmall)
                val internal = stringResource(R.string.folders_internal)
                val where = held.volumes.map { v ->
                    val vol = volumes.firstOrNull { it.path == v }
                    if (vol == null || !vol.removable) internal.replaceFirstChar { it.lowercase() } else stringResource(R.string.folders_sd, vol.label)
                }.joinToString(", ")
                Text(stringResource(R.string.dup_holding_where, where), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val empty = rememberConfirm()
                if (empty.open) ConfirmBlock(
                    empty, pluralStringResource(R.plurals.confirm_dup_empty_ask, held.copies, held.copies),
                    stringResource(R.string.confirm_dup_gone_detail, size(held.bytes)), stringResource(R.string.delete), vm::empty,
                ) else {
                    val back = stringResource(R.string.dup_put_back)
                    val emptyIt = stringResource(R.string.dup_empty)
                    ButtonGroup(listOf(back, emptyIt)) {
                        AppButton(back, vm::putBack, Modifier.weight(1f), enabled = idle)
                        ConfirmTrigger(empty, emptyIt, enabled = idle, modifier = Modifier.weight(1f), danger = true)
                    }
                }
            }
            if (ui.heldBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ui.heldError?.let { ErrorNote(it) }
            if (!ui.heldBusy && ui.heldError == null) ui.heldDone?.let { Text(it, color = OkColor) }
        }
    }
}

/**
 * The Duplicates page over Folders: the scan's steps, then the Summary and one tile per console,
 * the open tile's games beside them. B goes back to Folders (and stops a scan).
 */
@Composable
fun DuplicatesPage(vm: DuplicatesViewModel, ui: DuplicatesUi, roms: String) {
    androidx.activity.compose.BackHandler { vm.close() }
    // Big disc images can take minutes: the screen stays on while the scan reads them.
    if (ui.scanning) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    val title = stringResource(R.string.dup_page)
    val hint = stringResource(R.string.hint_bar)
    val groups = ui.groups
    if (groups == null) {
        ScreenFrame(title, null, hint) { item { ScanPanel(vm, ui) } }
        return
    }
    if (groups.isEmpty() && ui.done == null) {
        ScreenFrame(title, null, stringResource(R.string.ui_hint_back)) {
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(20.dp))
                        Text(pluralStringResource(R.plurals.dup_none, ui.listed, ui.listed))
                    }
                    ui.error?.let { ErrorNote(it) }
                }
            }
        }
        return
    }
    val consoles = vm.consoles(groups)
    val going = groups.flatMap { it.going }
    val summary = remember { FocusRequester() }
    val act = remember { FocusRequester() }
    val tiles = remember(consoles.map { it.first }) { consoles.associate { it.first to FocusRequester() } }
    val firstCopy = remember { FocusRequester() }
    var jump by remember { mutableStateOf(false) }
    LaunchedEffect(ui.tile, jump) {
        if (!jump) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { firstCopy.requestFocus() }
        jump = false
    }
    val confirm = rememberConfirm()
    val canAct = ui.done == null && going.isNotEmpty() && !confirm.open
    ScreenFrame(
        title, null, hint,
        side = {
            // D-pad Left from the games lands back on the open tile.
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Column(
                Modifier.focusProperties { enter = { ui.tile?.let { tiles[it] } ?: summary } }.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
            ) {
                // Its button is one press away: Right goes straight to it.
                // The right pane follows focus; A on a console also jumps to its first game.
                ChoiceTile(ui.tile == null, { vm.openTile(null) }, Modifier.focusRequester(summary).onFocusChanged { if (it.isFocused) vm.openTile(null) }.focusProperties { if (ui.tile == null && canAct) right = act }) {
                    Text(stringResource(R.string.dup_summary), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(pluralStringResource(R.plurals.dup_summary_tile, going.size, going.size, size(going.sumOf { it.size })), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                consoles.forEach { (system, indices) ->
                    ChoiceTile(ui.tile == system, { vm.openTile(system); jump = true }, Modifier.focusRequester(tiles.getValue(system)).onFocusChanged { if (it.isFocused) vm.openTile(system) }) {
                        Text(consoleName(system), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val bytes = indices.sumOf { i -> groups[i].going.sumOf { it.size } }
                        Text(pluralStringResource(R.plurals.dup_console_tile, indices.size, indices.size, size(bytes)), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PageEntry(summary, !ui.busy)
            }
        },
        sideFrom = 420.dp,
    ) {
        val open = ui.tile?.let { t -> consoles.firstOrNull { it.first == t } }
        if (open == null) item { SummaryPanel(vm, ui, groups, going, act, confirm) }
        else {
            // Exact copies first, then other regions (one version per game), each under its heading.
            val (regions, exact) = open.second.partition { groups[it].regions }
            var first = true
            for ((heading, list) in listOf(R.string.dup_exact to exact, R.string.dup_regions to regions)) {
                if (list.isEmpty()) continue
                item(key = "h-$heading") { Text(stringResource(heading), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                list.forEach { i ->
                    val focus = if (first) firstCopy else null
                    first = false
                    item(key = groups[i].copies.first().path + groups[i].regions) { GameCard(vm, i, groups[i], roms, focus) }
                }
            }
        }
    }
}

@Composable
private fun consoleName(system: String) = if (system.isEmpty()) stringResource(R.string.dup_other_system) else DuplicatesViewModel.systemName(system)

@Composable
private fun ScanPanel(vm: DuplicatesViewModel, ui: DuplicatesUi) {
    Panel {
        Text(stringResource(R.string.dup_looking), style = MaterialTheme.typography.titleMedium)
        ScanStep(pluralStringResource(R.plurals.dup_listed, ui.listed, ui.listed), done = ui.recognizing || ui.comparing || !ui.scanning, current = !ui.recognizing && !ui.comparing && ui.scanning)
        if (ui.oneVersion) ScanStep(stringResource(R.string.dup_recognized, ui.recognized, ui.unknown), done = ui.comparing || !ui.scanning, current = ui.recognizing)
        ScanStep(stringResource(R.string.dup_comparing), done = false, current = ui.comparing)
        if (ui.comparing) {
            if (ui.toRead > 0) {
                LinearProgressIndicator(progress = { ui.read / ui.toRead.toFloat() }, Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.dup_bytes, size(ui.read), size(ui.toRead), ui.readingSystem?.let(DuplicatesViewModel::systemName) ?: stringResource(R.string.dup_other_system)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Text(stringResource(R.string.dup_slow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ui.error?.let { ErrorNote(it) }
        val stop = remember { FocusRequester() }
        AppButton(stringResource(R.string.stop), vm::close, Modifier.focusRequester(stop))
        PageEntry(stop)
    }
}

/** One step of the scan: done (green check), the current one (accent) or still to come (muted). */
@Composable
private fun ScanStep(text: String, done: Boolean, current: Boolean) {
    val (icon: ImageVector, tint) = when {
        done -> Icons.Rounded.CheckCircle to OkColor
        current -> Icons.Rounded.RadioButtonChecked to MaterialTheme.colorScheme.primary
        else -> Icons.Rounded.RadioButtonUnchecked to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(text, color = if (done || current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SummaryPanel(vm: DuplicatesViewModel, ui: DuplicatesUi, groups: List<Group>, going: List<Copy>, act: FocusRequester, confirm: com.brumeh.pocketbolts.ui.Confirm) {
    Panel {
        if (ui.done != null) {
            Text(ui.done, color = OkColor)
            if (ui.notDone > 0) WarnLine(pluralStringResource(R.plurals.dup_not_done, ui.notDone, ui.notDone))
            return@Panel
        }
        val bytes = size(going.sumOf { it.size })
        Text(pluralStringResource(R.plurals.dup_can_go, going.size, going.size, bytes), style = MaterialTheme.typography.titleMedium)
        val forSaves = groups.count { it.savesBoth && it.keepAll }
        if (ui.oneVersion) {
            // Split into exact copies and other regions, and what was left alone: unrecognized games and those kept for a save.
            val (regionGroups, exactGroups) = groups.partition { it.regions }
            for ((key, list) in listOf(R.string.dup_exact_n to exactGroups, R.string.dup_regions_n to regionGroups)) {
                val goes = list.flatMap { it.going }
                Text(stringResource(key, goes.size, size(goes.sumOf { it.size })), style = MaterialTheme.typography.bodySmall)
            }
            Text(pluralStringResource(R.plurals.dup_left_alone, ui.unknown, ui.unknown, forSaves), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (forSaves > 0) Text(pluralStringResource(R.plurals.dup_left_saves, forSaves, forSaves), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // The two choices and the action 16 dp apart, as their focus rings need.
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
            // One per row: side by side, the pt-BR labels were cut.
            AppChip(!ui.deleteNow, { vm.setDeleteNow(false) }, stringResource(R.string.dup_to_holding), Modifier.fillMaxWidth(), enabled = !ui.busy)
            AppChip(ui.deleteNow, { vm.setDeleteNow(true) }, stringResource(R.string.dup_delete_now), Modifier.fillMaxWidth(), enabled = !ui.busy)
            val enabled = !ui.busy && going.isNotEmpty()
            if (ui.deleteNow) {
                if (confirm.open) ConfirmBlock(
                    confirm, pluralStringResource(R.plurals.confirm_dup_delete_ask, going.size, going.size),
                    stringResource(R.string.confirm_dup_gone_detail, bytes), stringResource(R.string.delete), vm::act,
                ) else ConfirmTrigger(confirm, pluralStringResource(R.plurals.dup_delete_n, going.size, going.size), enabled, Modifier.focusRequester(act), primary = true)
            } else {
                Text(stringResource(R.string.dup_holding_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // No confirm: Put them back on Folders undoes it.
                AppButton(pluralStringResource(R.plurals.dup_move_n, going.size, going.size), vm::act, Modifier.focusRequester(act), primary = true, enabled = enabled)
            }
        }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        ui.error?.let { ErrorNote(it) }
    }
}

/** One game: its copies, the one that stays as the selection, and Keep all last. */
@Composable
private fun GameCard(vm: DuplicatesViewModel, index: Int, group: Group, roms: String, first: FocusRequester?) {
    Panel {
        val stays = group.copies[group.stays]
        Text(
            group.game ?: "${stays.path.substringAfterLast('/').substringBeforeLast('.')} · ${size(stays.size)}",
            style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (group.noAmerican) {
            val region = group.names.getOrNull(group.stays)?.regions?.firstOrNull()
            val name = when (region) { "Europe" -> stringResource(R.string.region_europe); "Japan" -> stringResource(R.string.region_japan); else -> region ?: "?" }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.dup_no_usa, name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (group.savesBoth && group.keepAll) Text(stringResource(if (group.regions) R.string.dup_region_save_kept else R.string.dup_saves_kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val top = roms.substringBeforeLast('/') + "/"
        val copies = remember(group.copies.size) { List(group.copies.size) { FocusRequester() } }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        // The copies and Keep all 16 dp apart, as their focus rings need.
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
            group.copies.forEachIndexed { i, c ->
                val staying = group.keepAll || i == group.stays
                val m = if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier
                ChoiceTile(staying, { vm.stay(index, i) }, m.focusRequester(copies[i]).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            if (staying) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null, modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(c.path.substringAfterLast('/'), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${c.path.substringBeforeLast('/').removePrefix(top)} · ${stringResource(if (staying) R.string.dup_stays else R.string.dup_goes)}",
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            // Its own line: on the DMG it was cut on the line above.
                            if (c.hasSave) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(stringResource(R.string.dup_has_save), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
            // Keep all turns itself off: focus goes to the copy that was staying, so it stays on this game.
            AppButton(stringResource(R.string.dup_keep_all), {
                val stays = group.stays
                vm.keepAll(index)
                scope.launch { androidx.compose.runtime.withFrameNanos { }; runCatching { copies[stays].requestFocus() } }
            }, Modifier.fillMaxWidth(), enabled = !group.keepAll)
        }
    }
}
