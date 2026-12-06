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
import androidx.compose.ui.geometry.Rect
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
            GamepadDrawing(
                ui.asking, ui.pressed, pad?.leftStick ?: true, pad?.rightStick ?: true, vm.form, ui.leftAxis, ui.rightAxis,
                Modifier.fillMaxWidth(if (side) 1f else 0.6f).weight(1f, fill = false),
            )
            pad?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            // Android cannot tell: some pad drivers declare sticks the body does not have.
            if (pad != null && ui.asking == null && !ui.askingHotkey) {
                Text(stringResource(R.string.controls_sticks), style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

/**
 * Where each part sits, as fractions of the canvas (x of its width, y of its height). [unit] is
 * the D-pad square, as a fraction of the canvas width; the other parts scale from it.
 */
private class PadShape(
    val aspect: Float,
    val unit: Float,
    val bodies: List<Rect>,
    val screens: List<Rect>,
    val dpad: Offset,
    val face: Offset,
    val leftStick: Offset,
    val rightStick: Offset,
    val select: Offset,
    val start: Offset,
    /** Left edge and width of the left shoulder bars; the right ones mirror them. */
    val shoulderX: Float,
    val shoulderW: Float,
)

/** The body outline of the device form (devices.json), or a plain pad for unknown models. */
private fun padShape(form: String?): PadShape = when (form) {
    // Pocket S, ACE, EVO, FIT: wide screen between the controls, sticks below them.
    "wide" -> PadShape(2.3f, 0.045f, listOf(Rect(0f, 0.13f, 1f, 1f)), listOf(Rect(0.24f, 0.2f, 0.76f, 0.8f)),
        Offset(0.12f, 0.38f), Offset(0.88f, 0.38f), Offset(0.12f, 0.75f), Offset(0.88f, 0.75f),
        Offset(0.4f, 0.9f), Offset(0.6f, 0.9f), 0.04f, 0.16f)
    // Micro, KPA, Air Mini, S mini: horizontal body, 4:3 or 3:2 screen.
    "square" -> PadShape(2.1f, 0.05f, listOf(Rect(0f, 0.13f, 1f, 1f)), listOf(Rect(0.3f, 0.2f, 0.7f, 0.8f)),
        Offset(0.14f, 0.4f), Offset(0.86f, 0.4f), Offset(0.14f, 0.77f), Offset(0.86f, 0.77f),
        Offset(0.42f, 0.9f), Offset(0.58f, 0.9f), 0.05f, 0.18f)
    // DMG, VERT, Block: screen on top, controls below it.
    "vertical" -> PadShape(0.66f, 0.1f, listOf(Rect(0f, 0.09f, 1f, 1f)), listOf(Rect(0.1f, 0.13f, 0.9f, 0.46f)),
        Offset(0.25f, 0.6f), Offset(0.75f, 0.6f), Offset(0.3f, 0.8f), Offset(0.7f, 0.8f),
        Offset(0.4f, 0.94f), Offset(0.6f, 0.94f), 0.08f, 0.26f)
    // Pocket DS: lid with the top screen, base with the second screen between the controls.
    "dual" -> PadShape(1.15f, 0.06f, listOf(Rect(0.12f, 0f, 0.88f, 0.47f), Rect(0f, 0.53f, 1f, 1f)),
        listOf(Rect(0.18f, 0.04f, 0.82f, 0.43f), Rect(0.3f, 0.57f, 0.7f, 0.86f)),
        Offset(0.14f, 0.66f), Offset(0.86f, 0.66f), Offset(0.14f, 0.88f), Offset(0.86f, 0.88f),
        Offset(0.43f, 0.94f), Offset(0.57f, 0.94f), 0.0f, 0.11f)
    else -> PadShape(1.8f, 0.055f, listOf(Rect(0f, 0.12f, 1f, 1f)), emptyList(),
        Offset(0.2f, 0.45f), Offset(0.8f, 0.45f), Offset(0.36f, 0.72f), Offset(0.64f, 0.72f),
        Offset(0.435f, 0.325f), Offset(0.565f, 0.325f), 0.06f, 0.2f)
}

/**
 * The device's controls in the shape of its body: the asked button in the accent colour, pressed
 * ones in green; the sticks move with the real sticks.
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
    val accent = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.surfaceContainerHigh
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = padShape(form)
    // The largest drawing of the body's shape that fits both the width and the height left.
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.aspectRatio(shape.aspect, matchHeightConstraintsFirst = true)) {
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
        fun at(o: Offset) = Offset(o.x * w, o.y * h)
        val s = shape.unit * w
        for (b in shape.bodies) {
            drawRoundRect(outline, Offset(b.left * w, b.top * h), Size(b.width * w, b.height * h), CornerRadius(s * 1.6f), style = Stroke(3f))
        }
        for (b in shape.screens) {
            drawRoundRect(outline.copy(alpha = 0.18f), Offset(b.left * w, b.top * h), Size(b.width * w, b.height * h), CornerRadius(s * 0.3f))
        }
        // Shoulders and triggers, above the body's top edge.
        val top = shape.bodies.last().top * h
        val sx = shape.shoulderX * w
        val sw = shape.shoulderW * w
        bar(color(Role.L2), sx, top - s * 1.2f, sw, s * 0.55f)
        bar(color(Role.L1), sx, top - s * 0.55f, sw, s * 0.5f)
        bar(color(Role.R2), w - sx - sw, top - s * 1.2f, sw, s * 0.55f)
        bar(color(Role.R1), w - sx - sw, top - s * 0.55f, sw, s * 0.5f)
        // D-pad.
        val d = at(shape.dpad)
        bar(color(Role.UP), d.x - s / 2, d.y - s * 1.5f, s, s)
        bar(color(Role.DOWN), d.x - s / 2, d.y + s / 2, s, s)
        bar(color(Role.LEFT), d.x - s * 1.5f, d.y - s / 2, s, s)
        bar(color(Role.RIGHT), d.x + s / 2, d.y - s / 2, s, s)
        // Face buttons by position.
        val f = at(shape.face)
        val r = s * 0.6f
        drawCircle(color(Role.NORTH), r, Offset(f.x, f.y - s * 1.1f))
        drawCircle(color(Role.SOUTH), r, Offset(f.x, f.y + s * 1.1f))
        drawCircle(color(Role.WEST), r, Offset(f.x - s * 1.1f, f.y))
        drawCircle(color(Role.EAST), r, Offset(f.x + s * 1.1f, f.y))
        // Select / Start.
        at(shape.select).let { bar(color(Role.SELECT), it.x - s * 0.6f, it.y - s * 0.25f, s * 1.2f, s * 0.5f) }
        at(shape.start).let { bar(color(Role.START), it.x - s * 0.6f, it.y - s * 0.25f, s * 1.2f, s * 0.5f) }
        // Sticks: a ring for the well, the cap moved by the real stick (its click lights the cap).
        fun stick(center: Offset, axis: Offset, side: Char, click: Role) {
            val c = at(center)
            drawCircle(outline, s, c, style = Stroke(2f))
            drawCircle(stickColor(side, click), s * 0.7f, c + Offset(axis.x.coerceIn(-1f, 1f), axis.y.coerceIn(-1f, 1f)) * (s * 0.3f))
        }
        if (leftStick) stick(shape.leftStick, leftAxis, 'l', Role.L3)
        if (rightStick) stick(shape.rightStick, rightAxis, 'r', Role.R3)
    }
    }
}

private fun DrawScope.bar(color: Color, x: Float, y: Float, w: Float, h: Float) =
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(h * 0.3f))
