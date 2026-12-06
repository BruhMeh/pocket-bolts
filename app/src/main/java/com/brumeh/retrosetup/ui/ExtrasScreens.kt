package com.brumeh.retrosetup.ui

import androidx.compose.ui.res.stringResource
import com.brumeh.retrosetup.R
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.bios.BiosState
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.shaders.ShaderStyle
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor

@Composable
fun ShadersScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(stringResource(R.string.step_shaders), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.shaders_intro),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShaderStyle.entries.forEach { s ->
                    FilterChip(ui.style == s, { vm.setStyle(s) }, { Text(stringResource(s.label)) }, Modifier.focusRing(8))
                }
            }
            Text(stringResource(ui.style.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            // Forty on the Game Boy Color line: grid filters draw lines between the pixels.
            val gbc = ui.choice["gbc"]
            GamePreview("forty", grid = gbc != null && gbc.preset != null)
            Text(stringResource(R.string.shaders_gbc_preview, stringResource(gbc?.label ?: R.string.style_off)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(Catalog.systems) { s ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, Modifier.weight(1f))
                // A press moves to the next filter: no menus to open with a D-pad.
                OutlinedButton(onClick = { vm.cycle(s.id) }, modifier = Modifier.focusRing()) {
                    Text(stringResource(ui.choice[s.id]?.label ?: R.string.style_off))
                }
            }
        }
        item {
            Busy(ui.busy, ui.progress, ui.error)
            Button(onClick = vm::applyShaders, enabled = ui.busy == null, modifier = Modifier.focusRing()) {
                Text(if (ui.packsInstalled) stringResource(R.string.shaders_apply) else stringResource(R.string.shaders_download))
            }
            if (!ui.packsInstalled) Text(stringResource(R.string.shaders_size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.shadersApplied && ui.busy == null) Text(stringResource(R.string.shaders_done), color = OkColor)
        }
    }
}

@Composable
fun BiosScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (ui.bios.isEmpty()) vm.scanBios() }
    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(stringResource(R.string.step_bios), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.bios_intro, ui.biosDir),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Busy(ui.busy, ui.progress, ui.error)
        }
        // Actions first: the rows below are not focusable, so a D-pad could not scroll down to them.
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.bios.any { it.state == BiosState.FOUND_ELSEWHERE }) {
                    Button(onClick = vm::copyBiosIn, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.bios_copy_in)) }
                }
                OutlinedButton(onClick = vm::scanBios, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.look_again)) }
            }
        }
        items(ui.bios) { st ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (st.state) {
                        BiosState.OK -> Icons.Filled.CheckCircle
                        BiosState.FOUND_ELSEWHERE -> Icons.Outlined.ErrorOutline
                        BiosState.MISSING -> Icons.Outlined.Circle
                    },
                    contentDescription = null,
                    tint = when {
                        st.state == BiosState.OK -> OkColor
                        st.state == BiosState.FOUND_ELSEWHERE || !st.need.optional -> WarnColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(st.need.label))
                    Text(
                        when (st.state) {
                            BiosState.OK -> stringResource(R.string.bios_found, st.file ?: "")
                            BiosState.FOUND_ELSEWHERE -> stringResource(R.string.bios_found_elsewhere, st.source ?: "")
                            BiosState.MISSING -> stringResource(
                                if (st.need.optional) R.string.bios_optional else R.string.bios_needed,
                                st.need.names.ifEmpty { listOf(st.need.prefix.orEmpty()) }.joinToString(" " + stringResource(R.string.or) + " "),
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun Busy(busy: String?, progress: Float?, error: String?) {
    busy?.let {
        Spacer(Modifier.size(4.dp))
        Text(it)
        if (progress != null) LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    error?.let { Text(stringResource(R.string.setup_error, it), color = MaterialTheme.colorScheme.error) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LooksScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text(stringResource(R.string.step_looks), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.looks_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text(stringResource(R.string.looks_shape), style = MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.brumeh.retrosetup.looks.Aspect.entries.forEach { a ->
                    FilterChip(ui.aspect == a, { vm.setAspect(a) }, { Text(stringResource(a.label)) }, Modifier.focusRing(8))
                }
            }
            Text(stringResource(ui.aspect.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text(stringResource(R.string.looks_gb), style = MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.brumeh.retrosetup.looks.GbPalette.entries.forEach { p ->
                    FilterChip(ui.palette == p, { vm.setPalette(p) }, { Text(stringResource(p.label)) }, Modifier.focusRing(8))
                }
            }
            Text(
                stringResource(R.string.looks_gb_detail) + if (ui.palette.perGame) " " + stringResource(R.string.looks_gb_per_game) else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // RAM Rush, built as a pure Game Boy game.
            GamePreview("ramrush", palette = ui.palette)
        }
        item {
            Text(stringResource(R.string.looks_menu), style = MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.brumeh.retrosetup.looks.MenuDriver.entries.forEach { m ->
                    FilterChip(ui.menu == m, { vm.setMenu(m) }, { Text(m.label) }, Modifier.focusRing(8))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.looks_menu_colours), Modifier.padding(end = 8.dp))
                OutlinedButton(onClick = vm::nextMenuTheme, modifier = Modifier.focusRing()) { Text(ui.menu.themes[ui.menuTheme.coerceIn(0, ui.menu.themes.lastIndex)]) }
            }
        }
        item {
            Busy(ui.busy, ui.progress, ui.error)
            Button(onClick = vm::applyLooks, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.looks_apply)) }
            if (ui.looksApplied && ui.busy == null) Text(stringResource(R.string.done_short), color = OkColor)
        }
    }
}
