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
import androidx.compose.foundation.lazy.LazyColumn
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
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(ui.loaded) {
        if (!ui.loaded || !ui.manual) return@LaunchedEffect
        val open = listOf(access, ra.version != null, ra.firstRunDone, ui.coresDone, ui.foldersApplied, ui.controlsSaved, ui.shadersApplied, ui.looksApplied, true, ui.profileApplied)
            .indexOfFirst { !it }
        if (open >= 0) list.scrollToItem(open + 1)
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.setup_tier, vm.tier.name.lowercase()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        Spacer(Modifier.size(12.dp))
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            item {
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
                            Spacer(Modifier.width(8.dp))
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
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = vm::restoreConfig, enabled = idle, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.profile_restore))
                        }
                    }
                }
            }
            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                val known = androidx.compose.runtime.remember { runCatching { com.brumeh.retrosetup.device.DeviceCatalog.thisDevice(context) }.getOrNull() != null }
                Step(
                    stringResource(R.string.step_report),
                    stringResource(if (known) R.string.report_detail_known else R.string.report_detail_unknown),
                    done = false,
                    warn = !known,
                ) {
                    Action(R.string.report_share, true) {
                        val d = com.brumeh.retrosetup.device.DeviceReport
                        val report = d.build(context)
                        runCatching { d.saveToDownloads(context, report) }.onSuccess {
                            android.widget.Toast.makeText(context, context.getString(R.string.report_saved, it), android.widget.Toast.LENGTH_LONG).show()
                        }
                        runCatching { context.startActivity(d.shareIntent(report)) }
                    }
                }
            }
            item {
                Step(stringResource(R.string.step_backup), stringResource(R.string.backup_detail), done = false) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.BACKUP) })
                }
            }
        }
        Text(
            stringResource(R.string.hint_bar),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun Recommended(access: Boolean, idle: Boolean, onRecommended: () -> Unit, onManual: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recommended_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.recommended_detail), style = MaterialTheme.typography.bodyMedium)
            if (!access) Text(stringResource(R.string.recommended_needs_access), color = WarnColor)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRecommended, enabled = idle && access, modifier = Modifier.focusRing()) { Text(stringResource(R.string.recommended_go)) }
                OutlinedButton(onClick = onManual, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.recommended_manual)) }
            }
        }
    }
}

/** After the setup: what was picked, a way to change each part, and what still needs the user. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Picked(ui: SetupUi, idle: Boolean, onOpen: (Screen) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.picked_title), style = MaterialTheme.typography.titleMedium)
            ui.picks.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ui.controlsSaved) Button(onClick = { onOpen(Screen.CONTROLS) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.picked_controls)) }
                OutlinedButton(onClick = { onOpen(Screen.BIOS) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.step_bios)) }
                OutlinedButton(onClick = { onOpen(Screen.FOLDERS) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.step_folders)) }
                OutlinedButton(onClick = { onOpen(Screen.SHADERS) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.step_shaders)) }
                OutlinedButton(onClick = { onOpen(Screen.LOOKS) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.step_looks)) }
            }
        }
    }
}

@Composable
private fun Step(title: String, detail: String, done: Boolean, warn: Boolean = false, actions: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = when {
                    done -> OkColor
                    warn -> WarnColor
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    }
}

@Composable
private fun Action(label: Int, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.focusRing()) { Text(stringResource(label)) }
}
