package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.emulators.RETROARCH
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.CoreTuning
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.systems.Picks
import com.brumeh.pocketbolts.ui.theme.Dimens

/**
 * Systems and cores: per system, the emulator or RetroArch core it plays in and whether it is set
 * up, our pick marked and what the user changed kept as theirs; first, the device power. [onSetUp]
 * runs the first setup (back on Setup), [onApply] sets up what changed after it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SystemsScreen(vm: SetupViewModel, onSetUp: () -> Unit, onApply: () -> Unit, startOn: String? = null) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Picks live in preferences: [changes] reads them again after each one.
    var changes by remember { mutableIntStateOf(0) }
    val picks = remember(changes) { vm.systemPicks() }
    // Systems whose pick an update moved and that are not applied yet.
    val news = remember(changes, ui) { vm.curationChanges().filterNot { it.settingsOnly }.associateBy { it.system } }
    val edit: (Picks.() -> Unit) -> Unit = { block -> picks.block(); changes++ }
    val idle = ui.busy == null
    val systems = picks.systems()
    // Index into [systems]; POWER is the device power's tile above them.
    // Opened from "Our picks changed" › Review: on the first changed system.
    var open by rememberSaveable(startOn) { mutableIntStateOf(startOn?.let { systems.indexOf(it) }?.takeIf { it >= 0 } ?: 0) }
    val system = systems.getOrNull(open)
    val tiles = remember(systems.size) { List(systems.size) { FocusRequester() } }
    val powerTile = remember { FocusRequester() }
    val firstOption = remember { FocusRequester() }
    var jump by remember { mutableStateOf(false) }
    LaunchedEffect(startOn) {
        if (startOn == null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { tiles.getOrNull(open)?.requestFocus() }
    }
    LaunchedEffect(open, jump) {
        if (jump) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { firstOption.requestFocus() }
            jump = false
        }
    }
    val name = { s: String -> Catalog.systems.firstOrNull { it.id == s }?.name ?: Standalone.SYSTEM_NAMES[s] ?: s }
    val power = stringResource(tierLabel(picks.power))
    // Apply changes would replace settings someone chose: the question takes the whole content area until answered.
    val keep = rememberConfirm()
    val applyFocus = remember { FocusRequester() }
    var answered by remember { mutableStateOf(false) }
    val settingsAsk = ui.settingsAsk?.takeIf { !it.setup }
    if (settingsAsk != null) {
        androidx.compose.runtime.SideEffect { answered = true }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (vm.ui.value.settingsAsk?.setup == false) vm.clearSettingsAsk() } }
        ScreenFrame(stringResource(R.string.systems_title), null, stringResource(R.string.hint_bar)) {
            item { KeepSettingsBlock(keep, settingsAsk, ui.volumes, vm) }
        }
        return
    }
    LaunchedEffect(Unit) { vm.refreshKept() }
    // B: focus back on Apply changes. An answer: on the first row under "Use Bolts' values" (never on it) as the page comes
    // back, and again when the press ends.
    val powerView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val applyView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(answered, idle, ui.busy, ui.progress != null, ui.keptSettings) {
        if (!answered) return@LaunchedEffect
        if (keep.refocus) { keep.refocus = false; answered = false; androidx.compose.runtime.withFrameNanos { }; runCatching { applyFocus.requestFocus() }; return@LaunchedEffect }
        // Failed: on Apply changes, with the reason under it whole.
        val failed = idle && vm.ui.value.error != null
        androidx.compose.runtime.withFrameNanos { }
        runCatching { (if (failed) applyFocus else powerTile).requestFocus() }
        // The press's lines above it grow after the focus move's own scroll: whole again once they are laid out.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        runCatching { (if (failed) applyView else powerView).bringIntoView() }
        if (idle) answered = false
    }
    // B in the pane goes back to the open row first; a second B leaves the page.
    var frameFocused by remember { mutableStateOf(false) }
    var sideFocused by remember { mutableStateOf(false) }
    BackToRow(frameFocused && !sideFocused) { if (open == POWER) powerTile else tiles.getOrNull(open) }
    ScreenFrame(
        stringResource(R.string.systems_title),
        if (picks.chosen != null) stringResource(R.string.systems_intro_override, power) else stringResource(R.string.systems_intro, power),
        stringResource(R.string.hint_bar),
        side = {
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Column(
                // A focus group, or the enter rule does not apply: Left from the pane lands on the open system.
                Modifier.focusProperties { enter = { if (open == POWER) powerTile else tiles.getOrNull(open) ?: FocusRequester.Default } }.focusGroup()
                    .onFocusChanged { sideFocused = it.hasFocus },
                verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
            ) {
                // The page's one action, its progress and result under it.
                val firstDone = ui.profileApplied
                if (!firstDone || vm.picksPending() || !idle || ui.error != null) {
                    val gate = missing(Need.SHELL)?.let { stringResource(R.string.systems_needs_access) } ?: missing(Need.MOVE)
                    gate?.let { WarnLine(it, Modifier.textStop()) }
                    Column(Modifier.bringIntoViewRequester(applyView), verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) {
                        AppButton(
                            stringResource(if (firstDone) R.string.systems_apply else R.string.recommended_go),
                            if (firstDone) onApply else onSetUp,
                            Modifier.fillMaxWidth().focusRequester(applyFocus), primary = true, enabled = idle && gate == null,
                        )
                        Busy(ui.busy, ui.progress, ui.error, gated = gate != null)
                    }
                }
                // Settings kept at the question: Bolts leaves them, until the person takes Bolts' values back here.
                if (ui.keptSettings > 0) {
                    Text(pluralStringResource(R.plurals.settings_kept_note, ui.keptSettings, ui.keptSettings), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AppButton(stringResource(R.string.settings_use_values), vm::useBoltsValues, Modifier.fillMaxWidth(), enabled = idle)
                }
                ui.valuesBack?.takeIf { ui.keptSettings == 0 }?.let { ResultLine(pluralStringResource(R.plurals.settings_values_back, it, it), ui.busy, ui.error) }
                picks.changedCount().takeIf { it > 0 }?.let {
                    Text(pluralStringResource(R.plurals.systems_changed_count, it, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SystemTile(open == POWER, stringResource(R.string.power_title), picks.chosen?.let { stringResource(R.string.power_using, stringResource(tierLabel(it))) } ?: power, picks.chosen != null, Modifier.focusRequester(powerTile).bringIntoViewRequester(powerView)) {
                    open = POWER; jump = true
                }
                systems.forEachIndexed { i, s ->
                    if (i > 0 && Catalog.systems.none { it.id == s } && Catalog.systems.any { it.id == systems[i - 1] }) {
                        Text(stringResource(R.string.systems_standalone_only), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    }
                    val plays = when {
                        !picks.enabled(s) -> stringResource(R.string.systems_not_set_up)
                        picks.emulator(s) != RETROARCH -> Standalone.valueOf(picks.emulator(s)).label
                        else -> Catalog.systems.first { it.id == s }.let { picks.core(it).name }
                    }
                    SystemTile(i == open, name(s), plays, picks.changed(s), Modifier.focusRequester(tiles[i]), isNew = s in news) { open = i; jump = true }
                }
                picks.tooHeavy().takeIf { it.isNotEmpty() }?.let { heavy ->
                    Text(stringResource(R.string.systems_too_heavy, heavy.joinToString(", ") { name(it) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        sideFrom = 420.dp,
        modifier = Modifier.onFocusChanged { frameFocused = it.hasFocus },
    ) {
        // Right from the list lands on the chosen option, wherever it sits in the grid.
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        val pane = Modifier.focusProperties { enter = { firstOption } }.focusGroup()
        if (open == POWER || system == null) item { androidx.compose.foundation.layout.Box(pane) { PowerPane(picks, firstOption) { t -> edit { choosePower(t) } } } }
        // After "Back to our picks" its button goes: focus moves to the chosen option, in this system.
        else item { androidx.compose.foundation.layout.Box(pane) { SystemPane(picks, system, name(system), news[system], firstOption, edit) { jump = true } } }
    }
}

private const val POWER = -1

/** A system in the side list: its name, then what plays it; violet with a pencil when the user changed it. */
@Composable
private fun SystemTile(selected: Boolean, title: String, line: String, changed: Boolean, modifier: Modifier, isNew: Boolean = false, onClick: () -> Unit) {
    ChoiceTile(selected, onClick, modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isNew) {
                Text(
                    stringResource(R.string.systems_new), style = MaterialTheme.typography.labelSmall, color = com.brumeh.pocketbolts.ui.theme.OkColor,
                    modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(com.brumeh.pocketbolts.ui.theme.OkColor.copy(alpha = 0.18f)).padding(horizontal = 6.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            if (changed) {
                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.systems_changed), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                line, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One choice of a group: its name with our tag on the right (shown whether picked or not), then one line. */
@Composable
private fun Option(selected: Boolean, title: String, line: String, tag: String?, modifier: Modifier, dim: Boolean = false, onClick: () -> Unit) {
    ChoiceTile(selected, onClick, modifier, dim = dim) {
        NameAndTag {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    com.brumeh.pocketbolts.ui.CheckMark()
                    androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                }
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            tag?.let { StateTag(it, StateKind.OUR_PICK) }
        }
        Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A name and, if any, its tag: the tag at the right end, or under the name when both do not fit on one line, so a name
 * never breaks inside a word. Not a FlowRow: in a tile as tall as its neighbour it asked for one line's height too little.
 */
@Composable
private fun NameAndTag(content: @Composable () -> Unit) = androidx.compose.ui.layout.Layout(content, Modifier.fillMaxWidth()) { parts, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val beside = parts.sumOf { it.maxIntrinsicWidth(constraints.maxHeight) } + Dimens.gap.roundToPx() <= constraints.maxWidth
    val placed = parts.map { it.measure(loose) }
    val height = if (beside) placed.maxOf { it.height } else placed.sumOf { it.height }
    layout(constraints.maxWidth, height) {
        var y = 0
        placed.forEachIndexed { i, p ->
            if (beside) p.placeRelative(if (i == 0) 0 else constraints.maxWidth - p.width, (height - p.height) / 2)
            else { p.placeRelative(0, y); y += p.height }
        }
    }
}

/** Choices as tiles: two a row from a 400 dp pane, else one (a lone choice spans the pane). [focus] goes on the selected one. */
@Composable
private fun <T> Options(items: List<T>, selected: (T) -> Boolean, focus: FocusRequester?, tile: @Composable (T, Modifier) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints {
        CardGrid(items, if (maxWidth >= 400.dp && items.size > 1) 2 else 1) { item, m ->
            tile(item, if (focus != null && selected(item)) m.focusRequester(focus) else m)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.titleSmall, modifier = modifier)

/** The pane's title, with "Changed by you" at its right, or under it where both don't fit: it never breaks the title's word. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PaneTitle(text: String, changed: Boolean) =
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (changed) StateTag(stringResource(R.string.systems_changed), StateKind.CHANGED)
    }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SystemPane(picks: Picks, system: String, name: String, news: com.brumeh.pocketbolts.systems.CurationChange?, first: FocusRequester, edit: (Picks.() -> Unit) -> Unit, onReset: () -> Unit) {
    val raSystem = Catalog.systems.firstOrNull { it.id == system }
    val on = picks.enabled(system)
    val changed = picks.changed(system)
    val ourTag = stringResource(R.string.systems_our_pick)
    val switchRow = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        PaneTitle(name, changed)
        news?.let { Text(if (it.added) stringResource(R.string.systems_new_system) else stringResource(R.string.systems_new_detail, pickName(it.was)), color = com.brumeh.pocketbolts.ui.theme.OkColor) }
        if (!on) Text(stringResource(R.string.systems_skipped), color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Dimmed while skipped; still choosable, so switching back on keeps them. Each part dims on its own:
        // an alpha on the whole block would also fade the tiles' focus rings.
        val dim = Modifier.alpha(if (on) 1f else 0.5f)
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
            val emulators = picks.emulators(system)
            val choices = emulators.map { it.name } + listOfNotNull(RETROARCH.takeIf { raSystem != null })
            if (choices.size > 1) {
                SectionTitle(stringResource(R.string.systems_plays_in, name), dim)
                Options(choices, { it == picks.emulator(system) }, first) { id, m ->
                    val standalone = emulators.firstOrNull { it.name == id }
                    Option(
                        id == picks.emulator(system), standalone?.label ?: "RetroArch",
                        stringResource(if (standalone != null) R.string.systems_own_app else R.string.systems_with_core),
                        ourTag.takeIf { id == picks.ourEmulator(system) }, m, dim = !on,
                    ) { edit { setEmulator(system, id) } }
                }
            } else emulators.firstOrNull()?.let { Text(it.label, dim, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (raSystem != null) {
                SectionTitle(stringResource(R.string.systems_core), dim)
                val core = picks.core(raSystem)
                Options(raSystem.cores(picks.power), { it.lib == core.lib }, first.takeIf { choices.size <= 1 }) { c, m ->
                    Option(c.lib == core.lib, c.name, if (c.trait != 0) stringResource(c.trait) else "", ourTag.takeIf { c.lib == picks.ourCore(raSystem).lib }, m, dim = !on) {
                        edit { setCore(raSystem, c.lib) }
                    }
                }
                Text(tuneLine(core.lib, picks.power), dim, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (raSystem.games != 0) Row(dim) {
                    Icon(androidx.compose.material.icons.Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(raSystem.games), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (picks.achievements && core.lib in Picks.RA_UNSUPPORTED) WarnLine(stringResource(R.string.ach_core_unsupported, core.name), dim)
            }
        }
        Row(
            // 16 dp under the option tiles, whose rings reach 12 dp out.
            Modifier.padding(top = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - Dimens.gap).focusRing(12, inset = true)
                .bringIntoViewRequester(switchRow).fillMaxWidth().heightIn(min = Dimens.control)
                // Before the toggle, which takes the focus: the only control of a system with one emulator and no core.
                .then(if (raSystem == null && picks.emulators(system).size <= 1) Modifier.focusRequester(first) else Modifier)
                .toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) {
                    edit { setEnabled(system, it) }
                    // Turning off adds the Skipped line above and pushes this row down, off a short screen:
                    // bring it back once the new layout is done.
                    scope.launch { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; switchRow.bringIntoView() }
                }
                // Room inside the inset ring for the text (PAM: the title sat on it, the last word under it).
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.systems_set_up, name))
                Text(stringResource(R.string.systems_set_up_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(on, null)
        }
        // 16 dp under the row above: the button's halo reaches 12 dp out.
        if (changed) androidx.compose.foundation.layout.Box(Modifier.padding(top = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - Dimens.gap)) {
            AppButton(stringResource(R.string.systems_reset), { edit { reset(system) }; onReset() }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PowerPane(picks: Picks, first: FocusRequester, choose: (Tier) -> Unit) {
    val labels = mapOf(Tier.LOW to R.string.power_low, Tier.MID to R.string.power_medium, Tier.HIGH to R.string.power_high, Tier.MAX to R.string.power_max)
    val details = mapOf(Tier.LOW to R.string.power_low_detail, Tier.MID to R.string.power_medium_detail, Tier.HIGH to R.string.power_high_detail, Tier.MAX to R.string.power_max_detail)
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        PaneTitle(stringResource(R.string.power_title), picks.chosen != null)
        val forChip = stringResource(R.string.power_for_chip)
        Options(Tier.entries, { it == picks.power }, first) { t, m ->
            Option(t == picks.power, stringResource(labels.getValue(t)), stringResource(details.getValue(t)), forChip.takeIf { t == picks.chip }, m) { choose(t) }
        }
        picks.chosen?.let { c ->
            WarnLine(stringResource(if (c > picks.chip) R.string.power_warn_higher else R.string.power_warn_lower))
        }
        Text(stringResource(R.string.power_follow, stringResource(tierLabel(picks.power))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What the profile does for this core, in words: its class (what it can take) and the tier's values. */
@Composable
private fun tuneLine(lib: String, tier: Tier): String {
    val c = CoreTuning.classes[lib] ?: CoreTuning.CoreClass.BASIC
    val t = CoreTuning.tuning(lib, tier)
    val id = when {
        c == CoreTuning.CoreClass.BASIC -> return stringResource(R.string.tune_none_core)
        t.runAhead && t.rewind != null -> R.string.tune_both
        t.rewind != null && (c == CoreTuning.CoreClass.SERIALIZED || c == CoreTuning.CoreClass.SERIALIZED_REWIND || lib in CoreTuning.noRunAhead) -> R.string.tune_rewind_core
        t.rewind != null -> R.string.tune_rewind_power
        else -> R.string.tune_off
    }
    return stringResource(id, stringResource(tierLabel(tier)))
}
