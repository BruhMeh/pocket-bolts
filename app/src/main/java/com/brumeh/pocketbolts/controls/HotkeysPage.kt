package com.brumeh.pocketbolts.controls

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import com.brumeh.pocketbolts.ui.focusRing
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.CardGrid
import com.brumeh.pocketbolts.ui.ChoiceTile
import com.brumeh.pocketbolts.ui.ConfirmBlock
import com.brumeh.pocketbolts.ui.ConfirmTrigger
import com.brumeh.pocketbolts.ui.ErrorNote
import com.brumeh.pocketbolts.ui.PageEntry
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.rememberConfirm
import com.brumeh.pocketbolts.ui.tilesPerRow
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.OkColor

@Composable
fun keyName(role: Role): String = Hotkeys.keyLabel(role)?.let { stringResource(it) } ?: Hotkeys.keyText(role)

@Composable
private fun comboText(role: Role?) = role?.let { stringResource(R.string.hk_combo, keyName(it)) } ?: stringResource(R.string.hk_no_button)

@Composable
private fun Info(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(18.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Hotkeys, over Controls: the actions in groups (Most used first) beside the selected action's
 * buttons, a grid laid out like the pad's parts. A taken button names its action and swaps on A;
 * the hotkey button takes no press. Save hotkeys writes retroarch.cfg; B with changes asks first.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HotkeysPage(vm: HotkeysViewModel, ui: HotkeysUi, onMap: () -> Unit) {
    val leave = rememberConfirm()
    androidx.activity.compose.BackHandler { if (ui.changes > 0 && !leave.open) leave.ask() else if (!leave.open) vm.close() }
    val title = stringResource(R.string.hk_page)
    val saved = ui.saved
    if (saved == null) {
        ScreenFrame(title, null, stringResource(if (ui.loading) R.string.ui_hint_back else R.string.hint_bar)) {
            item {
                Panel {
                    if (ui.loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    else {
                        Info(stringResource(R.string.hk_needs_profile))
                        val map = remember { FocusRequester() }
                        PageEntry(map)
                        // Outside the button: a padding given to it would be inside its ring.
                        androidx.compose.foundation.layout.Box(Modifier.padding(top = Dimens.focusGap - Dimens.gap)) {
                            AppButton(stringResource(R.string.hk_map), onMap, Modifier.focusRequester(map), primary = true)
                        }
                    }
                }
            }
        }
        return
    }
    val first = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    val tiles = remember { HotkeyAction.entries.associateWith { FocusRequester() } }
    ScreenFrame(
        title, null, stringResource(R.string.hint_bar),
        side = {
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Column(
                Modifier.focusProperties {
                    enter = { dir -> if (dir == androidx.compose.ui.focus.FocusDirection.Enter) FocusRequester.Default else tiles.getValue(ui.selected) }
                }.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
            ) {
                // Disabled until something changes, so arrival lands on the first action.
                val blocked = com.brumeh.pocketbolts.ui.gated(com.brumeh.pocketbolts.ui.Need.RA_CFG, com.brumeh.pocketbolts.ui.Need.FILES, com.brumeh.pocketbolts.ui.Need.RETROARCH)
                AppButton(
                    if (ui.changes == 0) stringResource(R.string.hk_save) else pluralStringResource(R.plurals.hk_save_n, ui.changes, ui.changes),
                    vm::save, Modifier.fillMaxWidth(), primary = true, enabled = ui.changes > 0 && !ui.busy && !blocked,
                )
                // Saved: the line stays under the button, and focus goes to the first action (the button is disabled now).
                if (ui.changes == 0) ui.done?.let { Text(it, color = OkColor, style = MaterialTheme.typography.bodySmall) }
                ui.error?.let { ErrorNote(it) }
                androidx.compose.runtime.LaunchedEffect(ui.saves) {
                    if (ui.saves == 0) return@LaunchedEffect
                    first.take()
                }
                HotkeyGroup.entries.forEach { g ->
                    val head = stringResource(g.label)
                    Text(if (g == HotkeyGroup.MOST_USED) head else stringResource(R.string.hk_g_ra_only, head), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HotkeyAction.entries.filter { it.group == g }.forEach { a ->
                        val m = Modifier.focusRequester(tiles.getValue(a)).onFocusChanged { if (it.isFocused) vm.select(a) }
                        ChoiceTile(ui.selected == a, { vm.select(a) }, if (a == HotkeyAction.MENU) m.then(first.modifier) else m) {
                            Text(stringResource(a.label), style = MaterialTheme.typography.titleSmall)
                            Text(comboText(ui.combos[a]), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                val reset = rememberConfirm()
                if (reset.open) ConfirmBlock(reset, stringResource(R.string.hk_defaults_ask), stringResource(R.string.hk_defaults_detail), stringResource(R.string.hk_defaults), vm::defaults, danger = false)
                else ConfirmTrigger(reset, stringResource(R.string.hk_defaults), enabled = !ui.busy, modifier = Modifier.fillMaxWidth())
                PageEntry(first.requester, !leave.open)
            }
        },
        sideFrom = 420.dp,
    ) {
        item {
            if (leave.open) Panel {
                ConfirmBlock(leave, stringResource(R.string.hk_leave_ask), pluralStringResource(R.plurals.hk_leave_detail, ui.changes, ui.changes), stringResource(R.string.hk_leave), vm::close)
            } else ActionPane(vm, ui, saved)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun ActionPane(vm: HotkeysViewModel, ui: HotkeysUi, saved: SavedHotkeys) {
    val a = ui.selected
    val mine = ui.combos[a]
    val header = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    val keys = remember { (listOf<Role?>(null) + Role.entries).associateWith { FocusRequester() } }
    // A pick that added a line here (swap, none, Gambatte): focus on this header, which scrolls it into view.
    androidx.compose.runtime.LaunchedEffect(ui.noted) {
        if (ui.noted == 0) return@LaunchedEffect
        header.take()
    }
    // Right from an action enters at its current key (only D-pad moves; direct requests keep their target).
    val shown: List<Role?> = Hotkeys.GRID.flatMap { it.second }.filter { it in saved.binds } + (if (a != HotkeyAction.MENU) listOf(null) else emptyList())
    Panel(Modifier.focusProperties {
        enter = { dir -> if (dir == androidx.compose.ui.focus.FocusDirection.Enter || mine !in shown) FocusRequester.Default else keys.getValue(mine) }
    }) {
        // Text only, but a focus stop: Up from the grid reaches the title and the lines under it.
        Column(header.modifier.focusRing(12).focusable(), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        // The buttons go under the name when both do not fit on one line: beside it the name kept one letter's width.
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(a.label), style = MaterialTheme.typography.titleMedium)
            Text(comboText(mine), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Bottom))
        }
        if (ui.lineFor == a) ui.line?.let { line ->
            if (ui.swapped) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(16.dp))
                Text(line, style = MaterialTheme.typography.bodySmall, color = OkColor)
            } else Text(line, style = MaterialTheme.typography.bodySmall)
        }
        // Game Boy's Gambatte core fast-forwards on R2 by itself.
        if (mine == Role.R2) {
            if (a.fastForward) Info(stringResource(R.string.controls_hotkeys_gambatte))
            else WarnLine(stringResource(R.string.hk_gambatte_clash), style = MaterialTheme.typography.bodySmall)
        }
        when {
            a == HotkeyAction.MENU -> Info(stringResource(R.string.hk_menu_needs))
            mine == null && ui.combos[HotkeyAction.MENU] != null -> Info(stringResource(R.string.hk_menu_keep))
        }
        if (a.armsx != null) {
            Info(stringResource(if (a in Hotkeys.STANDALONE) R.string.hk_standalones_too else R.string.hk_armsx_too))
            mine?.takeIf { saved.binds[it]?.let { b -> b.isAxis || b.value.startsWith("h") } == true }?.let { Info(stringResource(R.string.hk_armsx_axis, keyName(it))) }
        } else Info(stringResource(R.string.hk_ra_only))
        }

        // 16 dp under the header, a focus stop of its own.
        BoxWithConstraints(Modifier.padding(top = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - Dimens.gap)) {
            // Fewer where a word of a key's or an action's name would not fit on a line (large text on the small screens).
            val keyNames = Hotkeys.GRID.flatMap { it.second }.filter { it in saved.binds }.map { keyName(it) } + stringResource(R.string.hk_none)
            val owners = HotkeyAction.entries.map { stringResource(it.label) } + stringResource(R.string.hk_this_one) + stringResource(R.string.hk_is_hotkey)
            val perRow = minOf(
                tilesPerRow(maxWidth, keyNames, MaterialTheme.typography.titleSmall, keyColumns(maxWidth), side = KEY_SIDE),
                tilesPerRow(maxWidth, owners, MaterialTheme.typography.bodySmall, keyColumns(maxWidth), side = KEY_SIDE),
            )
            val cell = keyCell(maxWidth, perRow)
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                // One cell of the grids below, not a fraction of the width: those cells lose the gaps.
                if (a != HotkeyAction.MENU) KeyTile(null, ui, saved, Modifier.width(cell).focusRequester(keys.getValue(null)), vm)
                Hotkeys.GRID.forEach { (heading, roles) ->
                    // Buttons this pad lacks would write nothing.
                    val here = roles.filter { it in saved.binds }
                    if (here.isEmpty()) return@forEach
                    Text(stringResource(heading), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    CardGrid(here, perRow) { role, m -> KeyTile(role, ui, saved, m.focusRequester(keys.getValue(role)), vm) }
                }
            }
        }
    }
}

/**
 * One button of the grid: this action's (the selection, "This one"), free, another action's
 * (dimmed, named; A swaps), the hotkey button (no press) or Menu's when a swap would leave it empty.
 */
@Composable
private fun KeyTile(role: Role?, ui: HotkeysUi, saved: SavedHotkeys, modifier: Modifier, vm: HotkeysViewModel) {
    val a = ui.selected
    val mine = ui.combos[a] == role
    val isHotkey = role != null && role == saved.hotkeyRole
    val owner = role?.let { r -> ui.combos.entries.firstOrNull { it.key != a && it.value == r }?.key }
    val pickable = !isHotkey && Hotkeys.canPick(ui.combos, a, role, saved.hotkeyRole)
    // Dimmed by its text, not the whole tile, so the focus ring keeps its full colour.
    val dim = owner != null || isHotkey || !pickable
    val color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f) else androidx.compose.ui.graphics.Color.Unspecified
    ChoiceTile(mine, { vm.pick(role) }, modifier.heightIn(min = 52.dp), enabled = pickable && !ui.busy, side = KEY_SIDE) {
        Text(role?.let { keyName(it) } ?: stringResource(R.string.hk_none), style = MaterialTheme.typography.titleSmall, color = color)
        val second = when {
            mine -> stringResource(R.string.hk_this_one)
            isHotkey -> stringResource(R.string.hk_is_hotkey)
            owner != null -> stringResource(owner.label)
            role == null -> stringResource(R.string.hk_no_button)
            else -> null
        }
        second?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = color) }
    }
}

/** A key tile's padding at its sides: half a tile's, so two a row hold an action's words on the small screens. */
private val KEY_SIDE = 8.dp

/** Key tiles a row in [width]: each at least 100 dp, [Dimens.focusGap] apart; two to four. */
internal fun keyColumns(width: androidx.compose.ui.unit.Dp): Int = ((width + Dimens.focusGap) / (100.dp + Dimens.focusGap)).toInt().coerceIn(2, 4)

/** One cell's width in a row of [columns] equal tiles across [width], [Dimens.focusGap] apart. */
internal fun keyCell(width: androidx.compose.ui.unit.Dp, columns: Int): androidx.compose.ui.unit.Dp = (width - Dimens.focusGap * (columns - 1)) / columns
