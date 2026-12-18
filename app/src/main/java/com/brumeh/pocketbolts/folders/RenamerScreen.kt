package com.brumeh.pocketbolts.folders

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.AppButton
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
import com.brumeh.pocketbolts.ui.rememberConfirm
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.OkColor

/** What follows a game (or all of them) as "1 save, 3 states, 1 setting or remap", empty when nothing does. */
@Composable
private fun followText(saves: Int, states: Int, settings: Int, playlists: Int, other: Int): String {
    val parts = listOfNotNull(
        saves.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ren_n_saves, it, it) },
        states.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ren_n_states, it, it) },
        settings.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ren_n_settings, it, it) },
        playlists.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ren_n_playlists, it, it) },
        other.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ren_n_other, it, it) },
    )
    if (parts.isEmpty()) return ""
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return android.icu.text.ListFormatter.getInstance(locale).format(parts)
}

@Composable
private fun followText(plans: List<GamePlan>) = followCounts(plans).let { c ->
    followText(c.getValue(Follow.SAVE), c.getValue(Follow.STATE), c.getValue(Follow.SETTING), c.getValue(Follow.PLAYLIST), c.getValue(Follow.OTHER))
}

/** "Close RetroArch and ES-DE first", in place, when Bolts cannot close them itself; else straight to [action]. */
@Composable
private fun CloseFirst(confirm: com.brumeh.pocketbolts.ui.Confirm, hasShell: Boolean, ask: String, action: String, onGo: () -> Unit) {
    if (hasShell) ConfirmBlock(confirm, ask, stringResource(R.string.ren_confirm_closing), action, onGo, danger = false)
    else ConfirmBlock(confirm, stringResource(R.string.ren_close_first), stringResource(R.string.ren_close_why), stringResource(R.string.ren_closed), onGo, danger = false)
}

/** "Rename games" on Folders, after Find duplicates: the scan, and Put the old names back while Bolts' log has games. */
fun LazyListScope.renamerItems(vm: RenamerViewModel, ui: RenamerUi, folders: Folders, composed: BooleanArray) {
    item {
        LaunchedEffect(Unit) { vm.refreshLog() }
        androidx.compose.runtime.DisposableEffect(Unit) { composed[0] = true; onDispose { composed[0] = false } }
        Panel {
            Text(stringResource(R.string.ren_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ren_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.dup_only_roms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val blocked = missing(Need.FILES)
            blocked?.let { WarnLine(it) }
            val scan = remember { FocusRequester() }
            var scanFocused by remember { mutableStateOf(false) }
            // Back from the page, and while Put the old names back runs (its row may go): focus here.
            LaunchedEffect(Unit) {
                if (!vm.backToPanel) return@LaunchedEffect
                vm.backToPanel = false
                repeat(20) {
                    androidx.compose.runtime.withFrameNanos { }
                    if (scanFocused) return@LaunchedEffect
                    runCatching { scan.requestFocus() }
                }
            }
            LaunchedEffect(ui.undoBusy) {
                if (!ui.undoBusy) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                runCatching { scan.requestFocus() }
            }
            AppButton(stringResource(R.string.ren_scan), { vm.scan(folders) }, Modifier.focusRequester(scan).onFocusChanged { scanFocused = it.isFocused }, enabled = !ui.running && blocked == null, primary = true)
            if (ui.logged > 0) {
                HorizontalDivider()
                Text(pluralStringResource(R.plurals.ren_log, ui.logged, ui.logged), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ren_log_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val idle = !ui.undoBusy && !ui.running && blocked == null
                val confirm = rememberConfirm()
                // No confirm with system access: renaming again redoes it. Without it, the user closes RetroArch and ES-DE.
                if (confirm.open) CloseFirst(confirm, vm.hasShell, stringResource(R.string.ren_undo), stringResource(R.string.ren_undo)) { vm.putBack(folders) }
                else if (vm.hasShell) AppButton(stringResource(R.string.ren_undo), { vm.putBack(folders) }, enabled = idle)
                else ConfirmTrigger(confirm, stringResource(R.string.ren_undo), enabled = idle)
            }
            if (ui.undoBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ui.undoError?.let { ErrorNote(it) }
            if (!ui.undoBusy && ui.undoError == null) ui.undoDone?.let { Text(it, color = OkColor) }
        }
    }
}

/**
 * The Rename games page over Folders: the scan's steps, then the Summary and one tile per console
 * with its games. B goes back to Folders (and stops a scan; a run finishes first).
 */
@Composable
fun RenamerPage(vm: RenamerViewModel, ui: RenamerUi, folders: Folders) {
    androidx.activity.compose.BackHandler { vm.close() }
    if (ui.scanning || ui.running) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    val title = stringResource(R.string.ren_title)
    val hint = stringResource(R.string.hint_bar)
    val games = ui.games
    if (games == null) {
        ScreenFrame(title, null, hint) { item { ScanPanel(vm, ui) } }
        return
    }
    if (games.isEmpty() && ui.done == null) {
        ScreenFrame(title, null, stringResource(R.string.ui_hint_back)) {
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.ren_none))
                    }
                    LeftAlone(ui)
                    ui.error?.let { ErrorNote(it) }
                }
            }
        }
        return
    }
    val consoles = vm.consoles(games)
    val chosen = games.filter { it.selected }
    val summary = remember { FocusRequester() }
    val act = remember { FocusRequester() }
    val allTile = remember { FocusRequester() }
    val tiles = remember(consoles.map { it.first }) { consoles.associate { it.first to FocusRequester() } }
    val confirm = rememberConfirm()
    var jump by remember { mutableStateOf(false) }
    LaunchedEffect(ui.tile, jump) {
        if (!jump) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { allTile.requestFocus() }
        jump = false
    }
    val canAct = ui.done == null && chosen.isNotEmpty() && !confirm.open && !ui.running
    ScreenFrame(
        title, null, hint,
        side = {
            // Left from the games lands on the open tile; only D-pad moves are redirected.
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Column(
                Modifier.focusProperties {
                    enter = { dir -> if (dir == androidx.compose.ui.focus.FocusDirection.Enter) FocusRequester.Default else ui.tile?.let { tiles[it] } ?: summary }
                }.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
            ) {
                ChoiceTile(ui.tile == null, { vm.openTile(null) }, Modifier.focusRequester(summary).onFocusChanged { if (it.isFocused) vm.openTile(null) }.focusProperties { if (ui.tile == null && canAct) right = act }) {
                    Text(stringResource(R.string.dup_summary), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(pluralStringResource(R.plurals.ren_summary_tile, chosen.size, chosen.size, followCounts(chosen.map { it.plan }).values.sum()), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                consoles.forEach { (system, indices) ->
                    ChoiceTile(ui.tile == system, { vm.openTile(system); jump = true }, Modifier.focusRequester(tiles.getValue(system)).onFocusChanged { if (it.isFocused) vm.openTile(system) }) {
                        Text(DuplicatesViewModel.systemName(system), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(pluralStringResource(R.plurals.ren_console_tile, indices.size, indices.size), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PageEntry(summary, !ui.running)
            }
        },
        sideFrom = 420.dp,
    ) {
        val open = ui.tile?.let { t -> consoles.firstOrNull { it.first == t } }
        if (open == null) item { SummaryPanel(vm, ui, folders, games, chosen, act, confirm) }
        else {
            val mine = open.second.map { games[it] }
            val renamable = mine.filter { it.plan.taken == null }
            item(key = "all-" + open.first) {
                ChoiceTile(renamable.isNotEmpty() && renamable.all { it.selected }, { vm.toggleAll(open.first) }, Modifier.focusRequester(allTile).fillMaxWidth(), enabled = !ui.running) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tick(renamable.isNotEmpty() && renamable.all { it.selected })
                        Column {
                            Text(pluralStringResource(R.plurals.ren_all, mine.size, mine.size), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.ren_all_detail, renamable.count { it.selected }, mine.size - renamable.size), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            open.second.forEach { i -> item(key = games[i].path) { GameTile(vm, i, games[i], !ui.running) } }
        }
    }
}

@Composable
private fun Tick(on: Boolean) = Icon(
    if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
    contentDescription = null, modifier = Modifier.size(20.dp),
)

/** One game: the new name, the old one, what follows it; A ticks or clears it. Skipped games are dimmed with the reason. */
@Composable
private fun GameTile(vm: RenamerViewModel, index: Int, g: RenameGame, idle: Boolean) {
    val skipped = g.plan.taken != null
    ChoiceTile(g.selected, { vm.toggle(index) }, Modifier.fillMaxWidth(), enabled = idle && !skipped) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tick(g.selected)
            Column {
                // The name ellipsizes, the extension stays: it tells .sfc from .smc or .zip.
                Row {
                    Text(g.newFile.substringBeforeLast('.'), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if ('.' in g.newFile) Text("." + g.newFile.substringAfterLast('.'), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
                Text(stringResource(R.string.ren_was, g.path.substringAfterLast('/')), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (skipped) WarnLine(stringResource(R.string.ren_skip_taken, g.plan.taken!!), style = MaterialTheme.typography.bodySmall)
                else {
                    val follow = followText(listOf(g.plan))
                    Text(if (follow.isEmpty()) stringResource(R.string.ren_follow_none) else stringResource(R.string.ren_follow, follow), style = MaterialTheme.typography.bodySmall)
                    if (g.seedlessPrefs) WarnLine(stringResource(R.string.ren_seedless_prefs), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun LeftAlone(ui: RenamerUi) = Text(
    stringResource(R.string.ren_left_alone, ui.alreadyRight, ui.notRecognized),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun SummaryPanel(vm: RenamerViewModel, ui: RenamerUi, folders: Folders, games: List<RenameGame>, chosen: List<RenameGame>, act: FocusRequester, confirm: com.brumeh.pocketbolts.ui.Confirm) {
    Panel {
        if (ui.running) {
            Text(stringResource(R.string.ren_running), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { if (ui.runTotal == 0) 0f else (ui.runIndex - 1).coerceAtLeast(0) / ui.runTotal.toFloat() }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.ren_progress, ui.runIndex, ui.runTotal, ui.runName), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.ren_whole), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val stop = remember { FocusRequester() }
            AppButton(stringResource(R.string.stop), vm::stopRun, Modifier.focusRequester(stop))
            LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; runCatching { stop.requestFocus() } }
            return@Panel
        }
        if (ui.done != null) {
            Text(ui.done, color = OkColor)
            ui.error?.let { ErrorNote(it) }
            return@Panel
        }
        Text(pluralStringResource(R.plurals.ren_count, chosen.size, chosen.size), style = MaterialTheme.typography.titleMedium)
        followText(chosen.map { it.plan }).takeIf { it.isNotEmpty() }?.let { Text(stringResource(R.string.ren_with, it)) }
        LeftAlone(ui)
        val taken = games.count { it.plan.taken != null }
        if (taken > 0) WarnLine(pluralStringResource(R.plurals.ren_skipped_n, taken, taken))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(18.dp))
            Text(stringResource(R.string.ren_thumbs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val go = pluralStringResource(R.plurals.ren_go, chosen.size, chosen.size)
        if (confirm.open) CloseFirst(confirm, vm.hasShell, pluralStringResource(R.plurals.ren_confirm_ask, chosen.size, chosen.size), stringResource(R.string.ren_rename)) { vm.rename(folders) }
        else ConfirmTrigger(confirm, go, chosen.isNotEmpty(), Modifier.focusRequester(act), primary = true)
        ui.error?.let { ErrorNote(it) }
    }
}

@Composable
private fun ScanPanel(vm: RenamerViewModel, ui: RenamerUi) {
    Panel {
        Text(stringResource(R.string.ren_scan), style = MaterialTheme.typography.titleMedium)
        Step(stringResource(R.string.ren_listing), ui.step > 0 || !ui.scanning, ui.step == 0 && ui.scanning)
        Step(stringResource(R.string.ren_recognizing), ui.step > 1, ui.step == 1 && ui.scanning)
        if (ui.step == 1 && ui.listed > 0) {
            LinearProgressIndicator(progress = { ui.checked / ui.listed.toFloat() }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.ren_progress_short, ui.checked, ui.listed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Step(stringResource(R.string.ren_companions), false, ui.step == 2 && ui.scanning)
        ui.error?.let { ErrorNote(it) }
        val stop = remember { FocusRequester() }
        AppButton(stringResource(R.string.stop), vm::close, Modifier.focusRequester(stop))
        PageEntry(stop)
    }
}

@Composable
private fun Step(text: String, done: Boolean, current: Boolean) {
    val (icon, tint) = when {
        done -> Icons.Rounded.CheckCircle to OkColor
        current -> Icons.Rounded.RadioButtonChecked to MaterialTheme.colorScheme.primary
        else -> Icons.Rounded.RadioButtonUnchecked to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(text, color = if (done || current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
