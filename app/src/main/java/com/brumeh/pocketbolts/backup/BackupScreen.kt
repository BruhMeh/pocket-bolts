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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.ui.Busy
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor
import java.time.LocalDate

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(vm: BackupViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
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
        if (preview == null) {
            item {
                // Save and Load side by side when the pane is wide enough, equal heights, buttons on the bottom line.
                androidx.compose.foundation.layout.BoxWithConstraints {
                    val two = maxWidth >= 576.dp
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
                    com.brumeh.pocketbolts.ui.CardGrid(listOf(true, false), if (two) 2 else 1) { isSave, m ->
                        if (isSave) {
                            Panel(m, actions = {
                                Button(
                                    onClick = { save.launch("PocketBolts-${Backup.thisDeviceName(context).replace(' ', '-')}-${LocalDate.now()}.zip") },
                                    enabled = idle && !saveBlocked,
                                    modifier = Modifier.focusRing().keepsFocus(idle && !saveBlocked).focusRequester(saveFocus)
                                        .focusProperties { right = beside(idle && loadBlocked == null, loadFocus) },
                                ) { Text(stringResource(R.string.backup_save_file)) }
                            }) {
                                Text(stringResource(R.string.backup_save), style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                                    AppChip(!ui.full, { vm.setFull(false) }, stringResource(R.string.backup_settings_only), Modifier.weight(1f))
                                    AppChip(ui.full, { vm.setFull(true) }, stringResource(R.string.backup_full), Modifier.weight(1f))
                                    if (ui.full) AppChip(ui.signIns, { vm.setSignIns(!ui.signIns) }, stringResource(R.string.backup_include_signins))
                                }
                                Text(
                                    if (ui.full) stringResource(R.string.backup_full_detail) else stringResource(R.string.backup_settings_detail),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (ui.signIns) WarnLine(stringResource(R.string.backup_signins_warning))
                                // The reason, and the folder grant where it can stand in for the shell.
                                com.brumeh.pocketbolts.ui.gated(*saveNeeds)
                                if (ui.inSave) Status(ui, gated = saveBlocked)
                            }
                        } else {
                            Panel(m, actions = {
                                if (undoImport.open) com.brumeh.pocketbolts.ui.ConfirmBlock(undoImport, stringResource(R.string.confirm_undo_import_ask), stringResource(R.string.confirm_undo_import_detail), stringResource(R.string.confirm_undo), vm::undo)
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
            items(preview.sections.entries.toList().chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    pair.forEach { (section, detail) ->
                        Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                            AppChip(section in ui.chosen, { vm.toggle(section) }, stringResource(section.label))
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (section == Section.SIGN_INS) WarnLine(stringResource(R.string.backup_replaces_logins), style = MaterialTheme.typography.bodySmall)
                            if (section == Section.CONTROLS && preview.otherPad != null) {
                                WarnLine(stringResource(R.string.backup_other_pad, preview.otherPad), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL)
                blocked?.let { WarnLine(it, Modifier.textStop()) }
                Status(ui)
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    AppButton(stringResource(R.string.backup_import), vm::import, enabled = idle && ui.chosen.isNotEmpty() && blocked == null, primary = true)
                    AppButton(stringResource(R.string.cancel), vm::closePreview, enabled = idle)
                }
                Text(stringResource(R.string.backup_kept_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The running action, its failure or what it did, in the card of that action. */
@Composable
private fun Status(ui: BackupUi, gated: Boolean = false) {
    Busy(ui.busy, ui.progress, ui.error, gated)
    ui.done?.let { Text(it, color = OkColor) }
}
