package com.brumeh.retrosetup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.Screen
import com.brumeh.retrosetup.shell.ShizukuState
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(vm: SetupViewModel, onOpen: (Screen) -> Unit, onRecommended: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ra = ui.retroArch
    val access = ui.access.hasShell
    val idle = ui.busy == null
    // Step by step, the list reopens on the first unfinished row (item 0 is the card).
    val list = rememberLazyGridState()
    // Steps that know their own state, in grid order (BIOS and Share have none, so the ring skips them).
    val states = listOf(access, ra.version != null, ra.firstRunDone, ui.coresDone, ui.foldersApplied, ui.controlsSaved, ui.shadersApplied, ui.looksApplied, true, ui.profileApplied)
    androidx.compose.runtime.LaunchedEffect(ui.loaded) {
        if (!ui.loaded || !ui.manual) return@LaunchedEffect
        val open = states.indexOfFirst { !it }
        if (open >= 0) list.scrollToItem(open + 1)
    }
    val done = states.count { it } - 1
    val total = states.size - 1

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressRing(done, total, stringResource(R.string.ui_steps_done, done, total))
            Column {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.setup_tier, stringResource(tierLabel(vm.tier))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ui.busy?.let { label ->
            Spacer(Modifier.size(12.dp))
            Text(label)
            val p = ui.progress
            if (p != null) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ui.error?.let {
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.setup_error, it), color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.size(8.dp))
        // 3 columns on 16:9 and 3:2, 2 on 4:3 and near-square screens; padding leaves room for the focus ring.
        LazyVerticalGrid(
            GridCells.Adaptive(200.dp),
            state = list,
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                when {
                    ui.autoDone -> Picked(ui, idle, onOpen)
                    !ui.manual -> Recommended(access, idle, onRecommended, vm::chooseManually)
                }
            }
            item {
                Step(
                    stringResource(R.string.step_access),
                    when {
                        ui.access.hasRoot -> stringResource(R.string.access_root)
                        access -> stringResource(R.string.access_shizuku)
                        else -> stringResource(R.string.shizuku_status, stringResource(ui.access.shizuku.labelRes))
                    },
                    done = access,
                ) {
                    if (!access) when (ui.access.shizuku) {
                        ShizukuState.NOT_INSTALLED -> Action(R.string.shizuku_install, idle, vm::installShizuku)
                        ShizukuState.NOT_RUNNING -> Action(R.string.shizuku_open, idle, vm::openShizuku)
                        ShizukuState.NO_PERMISSION -> Action(R.string.shizuku_grant, idle, vm::requestShizukuPermission)
                        ShizukuState.READY -> Unit
                    }
                }
            }
            item {
                Step(
                    stringResource(R.string.step_retroarch),
                    when {
                        ra.version != null && !ra.canSideload -> stringResource(R.string.retroarch_no_sideload, ra.version)
                        ra.version != null -> stringResource(R.string.retroarch_installed, ra.version)
                        ra.playStoreBuild -> stringResource(R.string.retroarch_play_store)
                        else -> stringResource(R.string.retroarch_missing)
                    },
                    done = ra.version != null,
                    warn = ra.version == null,
                ) {
                    if (ra.version == null) {
                        Action(R.string.retroarch_install, idle && access) { vm.installRetroArch() }
                        // The nightly takes cores only through root.
                        if (ui.access.hasRoot) {
                            OutlinedButton(onClick = { vm.installRetroArch(nightly = true) }, enabled = idle, modifier = Modifier.focusRing()) {
                                Text(stringResource(R.string.retroarch_nightly))
                            }
                        }
                    }
                }
            }
            item {
                Step(
                    stringResource(R.string.step_first_run),
                    stringResource(if (ra.firstRunDone) R.string.first_run_done else R.string.first_run_todo),
                    done = ra.firstRunDone,
                ) {
                    if (!ra.firstRunDone) Action(R.string.first_run_action, idle && access && ra.version != null, vm::firstRun)
                }
            }
            item {
                Step(
                    stringResource(R.string.step_cores),
                    stringResource(R.string.cores_detail, vm.cores.size, vm.cores.joinToString { it.name }),
                    done = ui.coresDone,
                ) {
                    Action(
                        if (ui.coresDone) R.string.cores_reinstall else R.string.cores_install,
                        idle && access && ra.firstRunDone && (ra.canSideload || ui.access.hasRoot),
                        vm::installCores,
                    )
                }
            }
            item {
                Step(
                    stringResource(R.string.step_folders),
                    ui.folders?.let { stringResource(R.string.folders_detail, it.roms.substringBeforeLast('/')) } ?: "",
                    done = ui.foldersApplied,
                ) {
                    Action(R.string.open, idle && access, { onOpen(Screen.FOLDERS) })
                }
            }
            item {
                Step(
                    stringResource(R.string.step_controls),
                    stringResource(if (ui.controlsSaved) R.string.controls_done else R.string.controls_todo),
                    done = ui.controlsSaved,
                ) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.CONTROLS) })
                }
            }
            item {
                Step(
                    stringResource(R.string.step_shaders),
                    stringResource(R.string.shaders_detail),
                    done = ui.shadersApplied,
                ) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.SHADERS) })
                }
            }
            item {
                Step(
                    stringResource(R.string.step_looks),
                    stringResource(R.string.looks_detail),
                    done = ui.looksApplied,
                ) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.LOOKS) })
                }
            }
            item {
                Step(
                    stringResource(R.string.step_bios),
                    stringResource(R.string.bios_detail),
                    done = false,
                ) {
                    Action(R.string.open, idle && access, { onOpen(Screen.BIOS) })
                }
            }
            item {
                Step(
                    stringResource(R.string.step_profile),
                    stringResource(if (ui.profileApplied) R.string.profile_applied else R.string.profile_todo),
                    done = ui.profileApplied,
                ) {
                    Action(R.string.profile_apply, idle && access && ra.firstRunDone, vm::applyProfile)
                    if (ra.hasBackup) {
                        OutlinedButton(onClick = vm::restoreConfig, enabled = idle, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.profile_restore))
                        }
                    }
                }
            }
            item {
                Step(stringResource(R.string.step_backup), stringResource(R.string.backup_detail), done = false) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.BACKUP) })
                }
            }
        }
        HintBar(stringResource(R.string.hint_bar), Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Recommended(access: Boolean, idle: Boolean, onRecommended: () -> Unit, onManual: () -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recommended_title), style = MaterialTheme.typography.titleMedium)
            // Short screens (DMG, VERT, Air Mini) keep the first sentence, so more step tiles show.
            val detail = stringResource(R.string.recommended_detail)
            val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 520
            Text(if (short) detail.substringBefore(". ").let { if (it == detail) it else "$it." } else detail, style = MaterialTheme.typography.bodyMedium)
            if (!access) Text(stringResource(R.string.recommended_needs_access), color = WarnColor)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.recommended_go), onRecommended, enabled = idle && access, primary = true)
                AppButton(stringResource(R.string.recommended_manual), onManual, enabled = idle)
            }
        }
    }
}

/** After the setup: what was picked, a way to change each part, and what still needs the user. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Picked(ui: SetupUi, idle: Boolean, onOpen: (Screen) -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(com.brumeh.retrosetup.ui.theme.Dimens.group), verticalArrangement = Arrangement.spacedBy(com.brumeh.retrosetup.ui.theme.Dimens.gap)) {
            Text(stringResource(R.string.picked_title), style = MaterialTheme.typography.titleMedium)
            Text(ui.picks.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            // Equal widths, two a row; the optional sign-in takes the last row.
            val gap = com.brumeh.retrosetup.ui.theme.Dimens.gap
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = 2) {
                val w = Modifier.weight(1f)
                if (!ui.controlsSaved) AppButton(stringResource(R.string.picked_controls), { onOpen(Screen.CONTROLS) }, w, enabled = idle, primary = true)
                AppButton(stringResource(R.string.step_folders), { onOpen(Screen.FOLDERS) }, w, enabled = idle)
                AppButton(stringResource(R.string.step_shaders), { onOpen(Screen.SHADERS) }, w, enabled = idle)
                AppButton(stringResource(R.string.step_looks), { onOpen(Screen.LOOKS) }, w, enabled = idle)
                AppButton(stringResource(R.string.step_bios), { onOpen(Screen.BIOS) }, w, enabled = idle)
                // Optional: a sign-in cannot be part of the automatic setup.
                AppButton(stringResource(R.string.picked_achievements), { onOpen(Screen.ACHIEVEMENTS) }, w, enabled = idle)
            }
        }
    }
}

/** One step as a tile: state at the top, then what it is, then its buttons. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Step(title: String, detail: String, done: Boolean, warn: Boolean = false, actions: @Composable () -> Unit) {
    val tint = when {
        done -> OkColor
        warn -> WarnColor
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null, tint = tint)
                Spacer(Modifier.weight(1f))
                Text(stringResource(if (done) R.string.ui_ready else R.string.ui_to_do), style = MaterialTheme.typography.labelMedium, color = tint)
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { actions() }
        }
    }
}

@Composable
private fun Action(label: Int, enabled: Boolean, onClick: () -> Unit) {
    AppButton(stringResource(label), onClick, enabled = enabled, primary = true)
}
