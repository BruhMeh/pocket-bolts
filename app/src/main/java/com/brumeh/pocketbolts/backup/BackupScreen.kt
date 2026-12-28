package com.brumeh.pocketbolts.backup

import com.brumeh.pocketbolts.ui.textStop
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.ui.Busy
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.focusBand
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor
import java.time.LocalDate

@Composable
fun BackupScreen(vm: BackupViewModel, undoLooks: suspend (redraw: Boolean) -> Unit = {}) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // The kind chosen when the picker opened (bit 1 full, bit 2 sign-ins): kept if Bolts restarts behind the picker.
    var asked by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { vm.export(it, full = asked and 1 != 0, signIns = asked and 2 != 0) }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::open) }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.reopened() }
    val idle = ui.busy == null
    val preview = ui.preview
    // A file opened from the picker replaces Save and Load: the page takes the focus again (Import where it is on screen,
    // else its first control), so the D-pad never comes back to nothing focused.
    val refocus = com.brumeh.pocketbolts.ui.LocalRefocusPage.current
    androidx.compose.runtime.LaunchedEffect(preview != null) { androidx.compose.runtime.withFrameNanos { }; refocus() }
    // A result already there when the page opens is not news: the page opens at its top.
    var news by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(!idle) }
    androidx.compose.runtime.LaunchedEffect(idle) { if (!idle) news = true }

    // One section a row on a narrow page: half of it cut the names of what the import replaces.
    val perRow = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= PREVIEW_TWO) 2 else 1

    // Save and Load side by side; a loaded file replaces them with what it holds.
    ScreenFrame(
        if (preview == null) stringResource(R.string.step_backup) else stringResource(R.string.backup_from, preview.manifest.device, preview.manifest.created.replace('T', ' ')),
        if (preview == null) stringResource(R.string.backup_intro) else stringResource(R.string.backup_pick),
        stringResource(R.string.hint_bar),
    ) {
        if (preview == null) {
            item {
                // Save and Load side by side when the pane is wide enough, equal heights, buttons on the bottom line.
                androidx.compose.foundation.layout.BoxWithConstraints {
                    val two = maxWidth >= 576.dp
                    val pane = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 116).dp
                    // Right from Save goes to Load beside it, not up to the nearest chip; Left from Load back to Save.
                    val saveFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                    val loadFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                    val loadBlocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL, com.brumeh.pocketbolts.ui.Need.RETROARCH, com.brumeh.pocketbolts.ui.Need.MOVE)
                    val undoImport = com.brumeh.pocketbolts.ui.rememberConfirm()
                    val saveNeeds = arrayOf(com.brumeh.pocketbolts.ui.Need.RA_CFG, com.brumeh.pocketbolts.ui.Need.FILES, com.brumeh.pocketbolts.ui.Need.RETROARCH)
                    val saveBlocked = com.brumeh.pocketbolts.ui.missing(*saveNeeds) != null
                    val beside = { usable: Boolean, to: androidx.compose.ui.focus.FocusRequester ->
                        if (two && usable && !undoImport.open) to else androidx.compose.ui.focus.FocusRequester.Default
                    }
                    val columns = if (two) 2 else 1
                    // Nothing in these cards may wrap in a row: the card row sizes them by intrinsic height, which counts a
                    // wrapping row as one line and clips the last control out of the card. The two kinds sit side by side
                    // only when both labels fit; Panel stacks the actions.
                    val chipWidth = (maxWidth - com.brumeh.pocketbolts.ui.theme.Dimens.focusGap * (columns - 1)) / columns -
                        com.brumeh.pocketbolts.ui.theme.Dimens.group * 2
                    val chipsSide = chipsSideBySide(chipWidth, stringResource(R.string.backup_settings_only), stringResource(R.string.backup_full))
                    com.brumeh.pocketbolts.ui.CardGrid(listOf(true, false), columns) { isSave, m ->
                        if (isSave) {
                            // Saved or failed, the page arrives here, as in the Load card.
                            val told = news && ui.inSave && idle && (ui.done ?: ui.error) != null
                            com.brumeh.pocketbolts.ui.PageEntry(saveFocus, on = told && !saveBlocked)
                            Panel(if (told) m.focusBand(pane, partly = true) else m, actions = {
                                Button(
                                    onClick = {
                                        asked = (if (ui.full) 1 else 0) or (if (ui.signIns) 2 else 0)
                                        save.launch("PocketBolts-${Backup.thisDeviceName(context).replace(' ', '-')}-${LocalDate.now()}.zip")
                                    },
                                    enabled = idle && !saveBlocked,
                                    modifier = Modifier.focusRing().keepsFocus(idle && !saveBlocked).focusRequester(saveFocus)
                                        .focusProperties { right = beside(idle && loadBlocked == null, loadFocus) },
                                ) { Text(stringResource(R.string.backup_save_file)) }
                            }) {
                                Text(stringResource(R.string.backup_save), style = MaterialTheme.typography.titleMedium)
                                val kinds: @Composable (Modifier) -> Unit = { cm ->
                                    AppChip(!ui.full, { vm.setFull(false) }, stringResource(R.string.backup_settings_only), cm)
                                    AppChip(ui.full, { vm.setFull(true) }, stringResource(R.string.backup_full), cm)
                                }
                                // Focusable chips keep focusGap between them, the sign-ins one included, so no ring touches a neighbour.
                                Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                                    if (chipsSide) Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) { kinds(Modifier.weight(1f)) }
                                    else kinds(Modifier.fillMaxWidth())
                                    if (ui.full) AppChip(ui.signIns, { vm.setSignIns(!ui.signIns) }, stringResource(R.string.backup_include_signins))
                                }
                                Text(
                                    if (ui.full) stringResource(R.string.backup_full_detail) else stringResource(R.string.backup_settings_detail),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (ui.signIns) WarnLine(stringResource(R.string.backup_signins_warning))
                                // The reason, and the folder grant where it can stand in for the shell.
                                com.brumeh.pocketbolts.ui.gated(*saveNeeds, writes = false)
                                if (ui.inSave) Status(ui, gated = saveBlocked)
                            }
                        } else {
                            androidx.compose.runtime.LaunchedEffect(undoImport.open) { if (undoImport.open) vm.countChanged() }
                            val undoDetail = stringResource(R.string.confirm_undo_import_detail) +
                                ui.undoChanged?.takeIf { it > 0 }?.let { " " + androidx.compose.ui.res.pluralStringResource(R.plurals.confirm_undo_import_changed, it, it) }.orEmpty()
                            // After an import or its undo the page arrives here, with what it did and its warnings above the button in view.
                            val told = news && !ui.inSave && idle && (ui.done ?: ui.error) != null
                            com.brumeh.pocketbolts.ui.PageEntry(loadFocus, on = told && loadBlocked == null)
                            Panel(if (told) m.focusBand(pane, partly = true) else m, actions = {
                                if (undoImport.open) com.brumeh.pocketbolts.ui.ConfirmBlock(undoImport, stringResource(R.string.confirm_undo_import_ask), undoDetail, stringResource(R.string.confirm_undo), { vm.undo(undoLooks) })
                                else {
                                    OutlinedButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = idle && loadBlocked == null, modifier = Modifier.focusRing().keepsFocus(idle && loadBlocked == null).focusRequester(loadFocus)
                                        .focusProperties { left = beside(idle && !saveBlocked, saveFocus) }) {
                                        Text(stringResource(R.string.backup_load_file))
                                    }
                                    if (ui.canUndo) com.brumeh.pocketbolts.ui.ConfirmTrigger(undoImport, stringResource(R.string.backup_undo), enabled = idle && loadBlocked == null)
                                }
                            }) {
                                Text(stringResource(R.string.ui_backup_load), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.ui_backup_load_detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                loadBlocked?.let { WarnLine(it, Modifier.textStop()) }
                                if (!ui.inSave) Status(ui, gated = loadBlocked != null)
                            }
                        }
                    }
                }
            }
        } else {
            items(preview.sections.entries.toList().chunked(perRow)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    pair.forEach { (section, detail) ->
                        Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                            AppChip(section in ui.chosen, { vm.toggle(section) }, stringResource(section.label))
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (section == Section.SIGN_INS) WarnLine(stringResource(R.string.backup_replaces_logins), style = MaterialTheme.typography.bodySmall)
                            // Only while Saves and states is ticked: unticked, the sorting stays and nothing is hidden.
                            if (section == Section.SAVES && section in ui.chosen) preview.outOfSight?.let { o ->
                                val res = if (o.bySystem) R.plurals.backup_hidden_by_system else R.plurals.backup_hidden_flat
                                WarnLine(androidx.compose.ui.res.pluralStringResource(res, o.count, o.count), style = MaterialTheme.typography.bodySmall)
                            }
                            if (section == Section.CONTROLS && preview.otherPad != null) {
                                WarnLine(stringResource(R.string.backup_other_pad, preview.otherPad), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (pair.size < perRow) Spacer(Modifier.weight(1f))
                }
            }
            item {
                val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL)
                blocked?.let { WarnLine(it, Modifier.textStop()) }
                Status(ui)
                // Back from the picker with a file open, the focus arrives on Import (nothing on the page held it).
                val importFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                val canImport = idle && ui.chosen.isNotEmpty() && blocked == null
                com.brumeh.pocketbolts.ui.PageEntry(importFocus, on = canImport)
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    AppButton(stringResource(R.string.backup_import), vm::import, Modifier.focusRequester(importFocus), enabled = canImport, primary = true)
                    AppButton(stringResource(R.string.cancel), vm::closePreview, enabled = idle)
                }
                Text(stringResource(R.string.backup_kept_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** From this screen width two sections of a loaded file fit a row: 280 dp each, their gap and the rail. */
private const val PREVIEW_TWO = 700

/**
 * The running action, its failure or what it did, in the card of that action. While it runs its button is off, so this
 * takes the focus: it would else go to the page's first control and leave the progress off screen.
 */
@Composable
private fun Status(ui: BackupUi, gated: Boolean = false) {
    if (ui.busy == null && ui.error == null && ui.done == null && ui.warn.isEmpty()) return
    val runs = ui.busy != null
    val running = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    com.brumeh.pocketbolts.ui.PageEntry(running, on = runs)
    Column(Modifier.focusRequester(running).textStop(runs), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Busy(ui.busy, ui.progress, ui.error, gated)
        ui.done?.let { Text(it, color = OkColor) }
        ui.warn.forEach { WarnLine(it) }
    }
}

/**
 * Whether the two backup kinds fit side by side in [width]: each half holds the wider label on one line with a selected
 * chip's frame (Material 3's filter chip: 8 dp, the 18 dp check, the label padded 8 dp on each side, 8 dp: 50 dp) and
 * 6 dp for rounding. Otherwise they stack, never cut short.
 */
@Composable
private fun chipsSideBySide(width: androidx.compose.ui.unit.Dp, vararg labels: String): Boolean {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = androidx.compose.ui.platform.LocalDensity.current
    val need = with(density) { labels.maxOf { measurer.measure(it, style, softWrap = false).size.width }.toDp() } + 56.dp
    return (width - com.brumeh.pocketbolts.ui.theme.Dimens.focusGap) / 2 >= need
}
