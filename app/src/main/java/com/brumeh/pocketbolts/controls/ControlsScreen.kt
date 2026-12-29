package com.brumeh.pocketbolts.controls

import com.brumeh.pocketbolts.ui.label
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.ui.HintBar
import com.brumeh.pocketbolts.ui.dpadScroll
import com.brumeh.pocketbolts.ui.pane
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.theme.OkColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(vm: ControlsViewModel, hotkeys: HotkeysViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val hk by hotkeys.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.detect(); vm.reload() }
    // Back from the Hotkeys page: the combos may have changed, and focus returns to Edit hotkeys.
    val editHotkeys = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    // From the Hotkeys page's "Map buttons": the button that starts the mapping, or Save with one already made.
    val start = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    val save = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    val toMap = androidx.compose.runtime.remember { booleanArrayOf(false) }
    val wasOpen = androidx.compose.runtime.remember { booleanArrayOf(false) }
    LaunchedEffect(hk.open) {
        if (hk.open) { wasOpen[0] = true; return@LaunchedEffect }
        if (!wasOpen[0]) return@LaunchedEffect
        wasOpen[0] = false
        vm.reload()
        val map = toMap[0]
        toMap[0] = false
        (if (!map) editHotkeys else if (ui.binds.isEmpty()) start else save).take()
    }
    com.brumeh.pocketbolts.ui.NewPage(hk.open)
    if (hk.open) {
        HotkeysPage(hotkeys, hk, onMap = { toMap[0] = true; hotkeys.close() })
        return
    }
    // When a mapping ends, its buttons go away: focus goes to Save, the next thing to do.
    var mapping by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(ui.asking != null) {
        if (ui.asking != null) mapping = true
        else if (mapping) {
            mapping = false
            save.take()
        }
    }
    val pad = ui.pad

    // Drawing beside the options on landscape screens, above them on near-square and vertical ones.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
    // A near-square page (the DMG, the VERT) still has the width for both side by side.
    val side = maxWidth >= maxHeight * 0.85f
    val pageHeight = maxHeight
    Column(Modifier.fillMaxSize()) {
    val drawing: @Composable (Modifier) -> Unit = { m ->
        Column(
            m.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GamepadDrawing(
                ui.asking, ui.pressed, pad?.leftStick ?: true, pad?.rightStick ?: true, vm.form, ui.leftAxis, ui.rightAxis,
                Modifier.fillMaxWidth(if (side) 1f else 0.6f).weight(1f, fill = false),
            )
            pad?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // Android cannot tell: some pad drivers declare sticks the body does not have.
            if (pad != null && ui.asking == null && !ui.askingHotkey) {
                Text(stringResource(R.string.controls_sticks), style = MaterialTheme.typography.titleSmall)
                val choices = listOf(R.string.sticks_none, R.string.sticks_left, R.string.sticks_both)
                // Three in a row when each gets room for its name, else one per row (a narrow drawing panel).
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if ((maxWidth - com.brumeh.pocketbolts.ui.theme.Dimens.focusGap * 2) / 3 >= 96.dp) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                        choices.forEachIndexed { n, label -> AppChip(pad.sticks == n, { vm.setSticks(n) }, stringResource(label), Modifier.weight(1f)) }
                    } else Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                        choices.forEachIndexed { n, label -> AppChip(pad.sticks == n, { vm.setSticks(n) }, stringResource(label), Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
    val layout: @Composable (@Composable (Modifier) -> Unit) -> Unit = { options ->
        if (side) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val scroll = rememberScrollState()
            // Down at the end of the drawing's chips scrolls the options beside it: the drawing never
            // scrolls, and the options' last lines (the hotkeys) showed only with focus in that column.
            drawing(Modifier.weight(0.42f).fillMaxHeight().pane().dpadScroll(scroll))
            options(Modifier.weight(0.58f).fillMaxHeight().pane().dpadScroll(scroll).verticalScroll(scroll))
        }
        // Stacked: one scrolling column, so the options can never be squeezed out by the drawing.
        else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            drawing(Modifier.fillMaxWidth().height(pageHeight * 0.55f))
            options(Modifier)
        }
    }
    layout { m ->
        Column(m.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.step_controls), style = MaterialTheme.typography.headlineSmall)
            if (pad == null) {
                Text(stringResource(R.string.controls_no_pad))
                AppButton(stringResource(R.string.look_again), vm::detect, primary = true)
                return@Column
            }
            when {
                ui.askingHotkey -> {
                    Text(stringResource(R.string.controls_press_hotkey), style = MaterialTheme.typography.titleLarge)
                    AppButton(stringResource(R.string.cancel), vm::cancel)
                }
                ui.asking != null -> {
                    Text(stringResource(R.string.controls_step, ui.step, ui.steps), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.controls_press, stringResource(ui.asking!!.label)), style = MaterialTheme.typography.titleLarge)
                    // While capturing every pad button is taken, so these work by touch.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = vm::skip) { Text(stringResource(R.string.controls_skip)) }
                        OutlinedButton(onClick = vm::back) { Text(stringResource(R.string.controls_previous)) }
                        OutlinedButton(onClick = vm::cancel) { Text(stringResource(R.string.cancel)) }
                        ui.asking?.side?.let { side ->
                            OutlinedButton(onClick = vm::noStick) { Text(stringResource(if (side == 'l') R.string.controls_no_left else R.string.controls_no_right)) }
                        }
                    }
                }
                else -> {
                    // Who set the profile in use: Set up everything's check, or the user.
                    ui.autoModel?.let { Text("✓ " + stringResource(R.string.controls_auto, it), color = OkColor) }
                        ?: if (ui.saved) Text(stringResource(R.string.controls_yours), color = MaterialTheme.colorScheme.onSurfaceVariant) else Unit
                    Text(
                        if (ui.binds.isEmpty()) stringResource(R.string.controls_intro)
                        else stringResource(R.string.controls_test),
                    )
                    // The page's primary action takes focus on arrival, not the sticks' first chip.
                    com.brumeh.pocketbolts.ui.PageEntry(start.requester)
                    // 16 dp to the switch row below: its focus ring reaches 12 dp out.
                    androidx.compose.foundation.layout.Box(Modifier.padding(bottom = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - 8.dp)) {
                        AppButton(if (ui.binds.isEmpty()) stringResource(R.string.controls_start) else stringResource(R.string.controls_map_again), vm::start, start.modifier, primary = true)
                    }
                    if (pad.sticks < 2) {
                        Text(
                            listOfNotNull(
                                stringResource(R.string.controls_no_stick_hint).takeIf { pad.sticks == 0 },
                                stringResource(R.string.controls_cbuttons_hint),
                            ).joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // The switch and the hotkey buttons 16 dp apart, as their focus rings need.
                    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.controls_bottom_confirms))
                                Text(stringResource(R.string.controls_bottom_confirms_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(ui.bottomConfirms, vm::setBottomConfirms, Modifier.focusRing().label(stringResource(R.string.controls_bottom_confirms)))
                        }
                        // The button's name (from the mapping, else a keycode sure of it), else its number.
                        val hotkeyName = ui.hotkey?.let { b -> Hotkeys.hotkeyRole(b, ui.binds)?.let { keyName(it) } ?: stringResource(R.string.hotkey_button, b.value) }
                            ?: stringResource(R.string.hotkey_select)
                        // The label and the buttons on one line when both fit, else the buttons under it: the label never breaks inside a word.
                        androidx.compose.foundation.layout.FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(stringResource(R.string.controls_hotkey, hotkeyName), Modifier.align(Alignment.CenterVertically).padding(end = 12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppButton(stringResource(R.string.change), vm::askHotkey)
                                if (ui.hotkey != null) {
                                    Spacer(Modifier.size(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap))
                                    AppButton(stringResource(R.string.hotkey_select), vm::useSelectAsHotkey)
                                }
                            }
                        }
                    }
                    Text(stringResource(R.string.hk_hotkey_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ui.hotkeyNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    // Your combos, one per line in two columns, plain text: nothing here takes focus, so
                    // nothing looks pressable. Edit hotkeys below changes them.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        maxItemsInEachRow = 2,
                    ) {
                        HotkeyAction.entries.forEach { a ->
                            val role = ui.combos[a] ?: return@forEach
                            // Android ends no line after a hyphen by itself: "Fast-forward" broke inside a word in large text.
                            Text(stringResource(R.string.hk_combo_line, keyName(role), stringResource(a.label)).replace("-", "-\u200B"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        }
                    }
                    // The core's own fast-forward on R2, not one of our binds.
                    Text(stringResource(R.string.controls_hotkeys_gambatte), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // 16 dp to Save below: its focus ring reaches 12 dp out.
                    androidx.compose.foundation.layout.Box(Modifier.padding(bottom = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - 8.dp)) {
                        AppButton(stringResource(R.string.hk_edit), hotkeys::open, editHotkeys.modifier)
                    }
                    if (ui.binds.isNotEmpty()) {
                        // retroarch.cfg through the shell or RetroArch's folder grant; profiles and remaps need file access.
                        val blocked = com.brumeh.pocketbolts.ui.gated(com.brumeh.pocketbolts.ui.Need.RA_CFG, com.brumeh.pocketbolts.ui.Need.FILES, com.brumeh.pocketbolts.ui.Need.RETROARCH)
                        AppButton(if (ui.busy) stringResource(R.string.controls_saving) else stringResource(R.string.controls_save), vm::save, save.modifier, enabled = !ui.busy && !blocked, primary = true)
                    }
                }
            }
            ui.failure?.let { com.brumeh.pocketbolts.ui.ErrorNote(it) }
            ui.message?.let { Text(it, color = if (it == stringResource(R.string.controls_saved_msg)) OkColor else MaterialTheme.colorScheme.error) }
        }
    }
    HintBar(stringResource(if (ui.asking != null || ui.askingHotkey) R.string.ui_hint_mapping else R.string.ui_hint_controls), Modifier.padding(top = 8.dp))
    }
    }
}

/**
 * The device's controls in the shape of its body (assets/pads.json): the asked button in the
 * accent colour, pressed ones in green; the stick caps move with the real sticks.
 */
@Composable
fun GamepadDrawing(
    asking: Role?,
    pressed: Set<Role>,
    leftStick: Boolean,
    rightStick: Boolean,
    form: String?,
    leftAxis: Offset,
    rightAxis: Offset,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val art = androidx.compose.runtime.remember { PadArt.load(context) }
    val shape = art.form(form)
    val logo = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground)
    val state = PadState(asking, pressed, leftStick, rightStick, leftAxis, rightAxis, MaterialTheme.colorScheme.primary, OkColor)
    // The largest drawing of the body's shape that fits both the width and the height left.
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.aspectRatio(shape.viewport[0] / shape.viewport[1], matchHeightConstraintsFirst = true)) {
            drawPad(art, shape, state, logo)
        }
    }
}
