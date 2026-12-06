package com.brumeh.retrosetup.controls

import androidx.compose.ui.res.stringResource
import com.brumeh.retrosetup.R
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.retrosetup.ui.HintBar
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(vm: ControlsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.detect() }
    val pad = ui.pad

    // Drawing beside the options on landscape screens, above them on near-square and vertical ones.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
    val side = maxWidth > maxHeight
    Column(Modifier.fillMaxSize()) {
    val drawing: @Composable (Modifier) -> Unit = { m ->
        Column(
            m.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GamepadDrawing(ui.asking, ui.pressed, pad?.leftStick ?: true, pad?.rightStick ?: true, Modifier.fillMaxWidth(if (side) 1f else 0.6f))
            pad?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // Android cannot tell: some pad drivers declare sticks the body does not have.
            if (pad != null && ui.asking == null && !ui.askingHotkey) {
                Text(stringResource(R.string.controls_sticks), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.sticks_none, R.string.sticks_left, R.string.sticks_both).forEachIndexed { n, label ->
                        androidx.compose.material3.FilterChip(pad.sticks == n, { vm.setSticks(n) }, { Text(stringResource(label)) }, Modifier.focusRing(10))
                    }
                }
            }
        }
    }
    val layout: @Composable (@Composable (Modifier) -> Unit) -> Unit = { options ->
        if (side) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) { drawing(Modifier.weight(1f).fillMaxHeight()); options(Modifier.weight(1f)) }
        else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { drawing(Modifier.fillMaxWidth()); options(Modifier.weight(1f)) }
    }
    layout { m ->
        Column(m.fillMaxHeight().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.step_controls), style = MaterialTheme.typography.headlineSmall)
            if (pad == null) {
                Text(stringResource(R.string.controls_no_pad))
                Button(onClick = vm::detect, modifier = Modifier.focusRing()) { Text(stringResource(R.string.look_again)) }
                return@Column
            }
            when {
                ui.askingHotkey -> {
                    Text(stringResource(R.string.controls_press_hotkey), style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = vm::cancel, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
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
                    Text(
                        if (ui.binds.isEmpty()) stringResource(R.string.controls_intro)
                        else stringResource(R.string.controls_test),
                    )
                    Button(onClick = vm::start, modifier = Modifier.focusRing()) { Text(if (ui.binds.isEmpty()) stringResource(R.string.controls_start) else stringResource(R.string.controls_map_again)) }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.controls_bottom_confirms))
                            Text(stringResource(R.string.controls_bottom_confirms_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(ui.bottomConfirms, vm::setBottomConfirms, Modifier.focusRing())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.controls_hotkey, if (ui.hotkey == null) stringResource(R.string.hotkey_select) else stringResource(R.string.hotkey_button, ui.hotkey!!.value)), Modifier.weight(1f))
                        OutlinedButton(onClick = vm::askHotkey, modifier = Modifier.focusRing()) { Text(stringResource(R.string.change)) }
                        if (ui.hotkey != null) {
                            Spacer(Modifier.size(8.dp))
                            OutlinedButton(onClick = vm::useSelectAsHotkey, modifier = Modifier.focusRing()) { Text(stringResource(R.string.hotkey_select)) }
                        }
                    }
                    // One tile per combo: the translated list is " · "-separated in every language.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        maxItemsInEachRow = 2,
                    ) {
                        stringResource(R.string.controls_hotkeys_list).split(" · ").forEach {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (ui.binds.isNotEmpty()) {
                        Button(onClick = vm::save, enabled = !ui.busy, modifier = Modifier.focusRing()) { Text(if (ui.busy) stringResource(R.string.controls_saving) else stringResource(R.string.controls_save)) }
                    }
                }
            }
            ui.message?.let { Text(it, color = if (it == stringResource(R.string.controls_saved_msg)) OkColor else MaterialTheme.colorScheme.error) }
        }
    }
    HintBar(stringResource(if (ui.asking != null || ui.askingHotkey) R.string.ui_hint_mapping else R.string.ui_hint_controls), Modifier.padding(top = 6.dp))
    }
    }
}

/** A plain handheld pad: the asked button in the accent colour, pressed ones in green. */
@Composable
fun GamepadDrawing(asking: Role?, pressed: Set<Role>, leftStick: Boolean, rightStick: Boolean, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.surfaceContainerHigh
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.aspectRatio(1.8f)) {
        fun color(role: Role) = when (role) {
            asking -> accent
            in pressed -> OkColor
            else -> idle
        }
        // A stick lights up for its click and for any of its directions.
        fun stickColor(side: Char, click: Role) = when {
            asking?.side == side -> accent
            pressed.any { it.side == side } -> OkColor
            else -> color(click)
        }
        val w = size.width
        val h = size.height
        drawRoundRect(outline, Offset(0f, h * 0.12f), Size(w, h * 0.88f), CornerRadius(h * 0.25f), style = Stroke(3f))
        // Shoulders and triggers.
        bar(color(Role.L2), w * 0.06f, 0f, w * 0.2f, h * 0.07f)
        bar(color(Role.L1), w * 0.06f, h * 0.08f, w * 0.2f, h * 0.06f)
        bar(color(Role.R2), w * 0.74f, 0f, w * 0.2f, h * 0.07f)
        bar(color(Role.R1), w * 0.74f, h * 0.08f, w * 0.2f, h * 0.06f)
        // D-pad.
        val dx = w * 0.2f
        val dy = h * 0.45f
        val s = h * 0.1f
        bar(color(Role.UP), dx - s / 2, dy - s * 1.5f, s, s)
        bar(color(Role.DOWN), dx - s / 2, dy + s / 2, s, s)
        bar(color(Role.LEFT), dx - s * 1.5f, dy - s / 2, s, s)
        bar(color(Role.RIGHT), dx + s / 2, dy - s / 2, s, s)
        // Face buttons by position.
        val fx = w * 0.8f
        val r = h * 0.06f
        drawCircle(color(Role.NORTH), r, Offset(fx, dy - s * 1.1f))
        drawCircle(color(Role.SOUTH), r, Offset(fx, dy + s * 1.1f))
        drawCircle(color(Role.WEST), r, Offset(fx - s * 1.1f, dy))
        drawCircle(color(Role.EAST), r, Offset(fx + s * 1.1f, dy))
        // Select / Start.
        bar(color(Role.SELECT), w * 0.4f, h * 0.3f, w * 0.07f, h * 0.05f)
        bar(color(Role.START), w * 0.53f, h * 0.3f, w * 0.07f, h * 0.05f)
        // Sticks (their click is the stick).
        if (leftStick) drawCircle(stickColor('l', Role.L3), h * 0.1f, Offset(w * 0.36f, h * 0.72f))
        if (rightStick) drawCircle(stickColor('r', Role.R3), h * 0.1f, Offset(w * 0.64f, h * 0.72f))
    }
}

private fun DrawScope.bar(color: Color, x: Float, y: Float, w: Float, h: Float) =
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(h * 0.3f))
