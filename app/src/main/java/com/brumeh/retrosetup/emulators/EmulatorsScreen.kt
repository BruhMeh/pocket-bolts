package com.brumeh.retrosetup.emulators

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.retroarch.Tier
import com.brumeh.retrosetup.ui.Busy
import com.brumeh.retrosetup.ui.ChoiceTile
import com.brumeh.retrosetup.ui.ScreenFrame
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor

/** Systems the next releases add, shown dimmed so the list's place is clear (product names, not translated). */
private val COMING = listOf("Xbox", "Xbox 360")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EmulatorsScreen(vm: EmulatorsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Back from an install, the store or the emulator itself: read the packages again.
    LaunchedEffect(Unit) { vm.refresh() }
    val idle = ui.busy == null
    // Systems served by the same emulators share one entry (GameCube and Wii: Dolphin).
    val groups = Standalone.groupsFor(vm.tier)
    var open by rememberSaveable { mutableIntStateOf(0) }
    val systems = groups.getOrNull(open) ?: groups.first()
    val system = systems.first()
    val emulators = Standalone.forSystem(system, vm.tier)
    val title = { g: List<String> -> g.joinToString(" / ") { id -> Catalog.systems.firstOrNull { it.id == id }?.name ?: Standalone.SYSTEM_NAMES[id] ?: id } }

    ScreenFrame(
        stringResource(R.string.nav_emulators),
        stringResource(R.string.emu_intro),
        stringResource(R.string.hint_bar),
        side = {
            groups.forEachIndexed { i, g ->
                val chosen = ui.preferred[g.first()]
                val pick = Standalone.entries.firstOrNull { it.name == chosen }
                ChoiceTile(i == open, { open = i }) {
                    Text(title(g), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (pick == null) "RetroArch"
                        else pick.label + " · " + (ui.versions[pick]?.let { stringResource(R.string.emu_installed, it) } ?: stringResource(R.string.emu_not_installed)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(stringResource(R.string.ui_coming_next), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            COMING.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline) }
        },
    ) {
        if (ui.busy != null || ui.error != null || ui.done != null) item {
            Column {
                Busy(ui.busy, ui.progress, ui.error)
                ui.done?.let { Text(it, color = OkColor) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title(systems), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.emu_used_for), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // RetroArch only for systems it runs.
                    val retroArch = if (Catalog.systems.any { it.id == system }) listOf(RETROARCH to "RetroArch") else emptyList()
                    (emulators.map { it.name to it.label } + retroArch).forEach { (id, label) ->
                        FilterChip(ui.preferred[system] == id, { systems.forEach { vm.setPreferred(it, id) } }, { Text(label) }, Modifier.focusRing(10))
                    }
                }
            }
        }
        emulators.forEachIndexed { i, e -> item(key = e.name) { EmulatorCard(e, main = i == 0, ui = ui, idle = idle, vm = vm) } }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EmulatorCard(e: Standalone, main: Boolean, ui: EmulatorsUi, idle: Boolean, vm: EmulatorsViewModel) {
    val version = ui.versions[e]
    val bios = ui.biosDir ?: stringResource(R.string.emu_your_bios)
    val games = ui.romsDir?.let { "$it/${e.systems.first()}" } ?: stringResource(R.string.emu_your_games)
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(stringResource(if (main) R.string.emu_main else R.string.emu_alternative), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                if (version != null) stringResource(R.string.emu_installed, version) else stringResource(R.string.emu_not_installed),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (val src = e.source) {
                    is Source.GitHub, is Source.Feed -> Button(onClick = { vm.install(e) }, enabled = idle, modifier = Modifier.focusRing()) {
                        Text(stringResource(if (version == null) R.string.emu_install else R.string.emu_update))
                    }
                    // The official beta is the newer build (DuckStation): it comes first, the store second.
                    is Source.Store -> {
                        if (src.betaPage != null) Button(onClick = { vm.openBeta(e) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.emu_beta)) }
                        val store: @Composable () -> Unit = { Text(stringResource(R.string.emu_play)) }
                        if (src.betaPage != null) OutlinedButton(onClick = { vm.openStore(e) }, enabled = idle, modifier = Modifier.focusRing(), content = { store() })
                        else Button(onClick = { vm.openStore(e) }, enabled = idle, modifier = Modifier.focusRing(), content = { store() })
                    }
                }
                if (version != null) OutlinedButton(onClick = { vm.open(e) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.open)) }
                if (version != null && e in ui.configurable) {
                    OutlinedButton(onClick = { vm.applyRecommended(e) }, enabled = idle, modifier = Modifier.focusRing()) { Text(stringResource(R.string.emu_apply_recommended)) }
                }
            }
            if (e.source is Source.Store) Text(stringResource(R.string.emu_store_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val steps = when (e) {
                Standalone.ARMSX1 -> stringResource(R.string.emu_armsx1_steps, bios, games)
                Standalone.DUCKSTATION -> stringResource(R.string.emu_duck_steps, bios, games)
                Standalone.DOLPHIN -> stringResource(R.string.emu_dolphin_steps, ui.romsDir?.let { "$it/gc" } ?: games, ui.romsDir?.let { "$it/wii" } ?: games)
                Standalone.FLYCAST -> stringResource(R.string.emu_flycast_steps, games)
                Standalone.WATERMELONDS -> stringResource(R.string.emu_watermelon_steps, games)
                Standalone.SEEDLESSDS -> stringResource(R.string.emu_seedless_steps, games)
                Standalone.AZAHAR -> stringResource(R.string.emu_azahar_steps, games)
                Standalone.CEMU -> stringResource(R.string.emu_cemu_steps, games)
                Standalone.EDEN -> stringResource(R.string.emu_eden_steps, games)
                Standalone.PPSSPP -> stringResource(R.string.emu_ppsspp_steps, games)
                Standalone.ARMSX3 -> stringResource(R.string.emu_armsx3_steps, games)
                Standalone.ARMSX2 -> stringResource(R.string.emu_armsx2_steps, ui.biosDir?.let { "$it/${com.brumeh.retrosetup.bios.Bios.PS2_BIOS_DIR.trimEnd('/')}" } ?: bios, games)
            }
            Text(steps, style = MaterialTheme.typography.bodyMedium)
            val recRes = when (e) {
                Standalone.ARMSX1 -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_armsx1_rec_high
                    Tier.MID -> R.string.emu_armsx1_rec_mid
                    Tier.LOW -> R.string.emu_armsx1_rec_low
                }
                Standalone.ARMSX2 -> if (vm.tier == Tier.HIGH) R.string.emu_armsx2_rec_high else R.string.emu_armsx2_rec_default
                Standalone.DOLPHIN -> if (vm.tier == Tier.HIGH) R.string.emu_dolphin_rec_high else R.string.emu_dolphin_rec_default
                Standalone.FLYCAST -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_flycast_rec_high
                    Tier.MID -> R.string.emu_flycast_rec_mid
                    Tier.LOW -> R.string.emu_flycast_rec_low
                }
                Standalone.WATERMELONDS -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_watermelon_rec_high
                    Tier.MID -> R.string.emu_watermelon_rec_mid
                    Tier.LOW -> R.string.emu_watermelon_rec_low
                }
                Standalone.AZAHAR -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_azahar_rec_high
                    Tier.MID -> R.string.emu_azahar_rec_mid
                    Tier.LOW -> R.string.emu_azahar_rec_low
                }
                Standalone.CEMU -> R.string.emu_cemu_rec
                Standalone.ARMSX3 -> R.string.emu_armsx3_rec
                Standalone.PPSSPP -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_ppsspp_rec_high
                    Tier.MID -> R.string.emu_ppsspp_rec_mid
                    Tier.LOW -> R.string.emu_ppsspp_rec_low
                }
                Standalone.EDEN -> when (vm.tier) {
                    Tier.HIGH -> R.string.emu_eden_rec_high
                    Tier.MID -> R.string.emu_eden_rec_mid
                    Tier.LOW -> R.string.emu_eden_rec_low
                }
                // Its defaults already fit: touch controls hide while a controller is connected.
                Standalone.DUCKSTATION, Standalone.SEEDLESSDS -> null
            }
            if (recRes != null) {
                val rec = stringResource(recRes)
                Text(
                    stringResource(if (e in ui.configurable) R.string.emu_rec_auto else R.string.emu_rec_manual, rec),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
