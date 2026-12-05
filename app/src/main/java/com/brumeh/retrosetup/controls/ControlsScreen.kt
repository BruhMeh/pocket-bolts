package com.brumeh.retrosetup.controls

import androidx.compose.foundation.Canvas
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
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(vm: ControlsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.detect() }
    val pad = ui.pad

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            GamepadDrawing(ui.asking, ui.pressed, pad?.leftStick ?: true, pad?.rightStick ?: true, Modifier.fillMaxWidth())
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Controls", style = MaterialTheme.typography.headlineSmall)
            if (pad == null) {
                Text("No controller found. Turn on the gamepad mode of your device, then try again.")
                Button(onClick = vm::detect, modifier = Modifier.focusRing()) { Text("Look again") }
                return@Column
            }
            Text(pad.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                ui.askingHotkey -> {
                    Text("Press the button to hold for hotkeys", style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = vm::cancel, modifier = Modifier.focusRing()) { Text("Cancel") }
                }
                ui.asking != null -> {
                    Text("Step ${ui.step} of ${ui.steps}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Press: ${ui.asking!!.label}", style = MaterialTheme.typography.titleLarge)
                    // While capturing every pad button is taken, so these work by touch.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = vm::skip) { Text("Skip") }
                        OutlinedButton(onClick = vm::back) { Text("Previous") }
                        OutlinedButton(onClick = vm::cancel) { Text("Cancel") }
                        ui.asking?.side?.let { side ->
                            OutlinedButton(onClick = vm::noStick) { Text("My device has no ${if (side == 'l') "left" else "right"} stick") }
                        }
                    }
                }
                else -> {
                    Text(
                        if (ui.binds.isEmpty()) "Press Start to map your buttons. You press each button once, by its position."
                        else "Press any button to test it: it lights up on the drawing.",
                    )
                    Button(onClick = vm::start, modifier = Modifier.focusRing()) { Text(if (ui.binds.isEmpty()) "Start" else "Map again") }
                    // Android cannot tell: some pad drivers declare sticks the body does not have.
                    Text("Analog sticks")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("None", "Left", "Both").forEachIndexed { n, label ->
                            androidx.compose.material3.FilterChip(pad.sticks == n, { vm.setSticks(n) }, { Text(label) }, Modifier.focusRing(8))
                        }
                    }
                    if (pad.sticks < 2) {
                        Text(
                            listOfNotNull(
                                "Without a left stick, the D-pad works as the analog stick in N64 and PSP games.".takeIf { pad.sticks == 0 },
                                "N64 C-buttons: hold R2 and press a face button.",
                            ).joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bottom button confirms")
                            Text("Xbox-style labels (A at the bottom)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(ui.bottomConfirms, vm::setBottomConfirms, Modifier.focusRing())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Hotkey: " + if (ui.hotkey == null) "Select" else "button ${ui.hotkey!!.value}", Modifier.weight(1f))
                        OutlinedButton(onClick = vm::askHotkey, modifier = Modifier.focusRing()) { Text("Change") }
                        if (ui.hotkey != null) {
                            Spacer(Modifier.size(8.dp))
                            OutlinedButton(onClick = vm::useSelectAsHotkey, modifier = Modifier.focusRing()) { Text("Select") }
                        }
                    }
                    Text(
                        "Hotkey + Start quits · + Top button menu · + D-pad up FPS · + R1/L1 save/load state · + R2 fast-forward · + L2 rewind",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (ui.binds.isNotEmpty()) {
                        Button(onClick = vm::save, enabled = !ui.busy, modifier = Modifier.focusRing()) { Text(if (ui.busy) "Saving…" else "Save to RetroArch") }
                    }
                }
            }
            ui.message?.let { Text(it, color = if (it.startsWith("Saved")) OkColor else MaterialTheme.colorScheme.error) }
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
