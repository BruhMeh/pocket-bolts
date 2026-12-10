package com.brumeh.pocketbolts.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.PadCheckUi
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor

/**
 * Set up everything's first step on Setup's card: the pad drawing lights the bottom, then the top
 * face button; afterwards the card says how it ended while the run goes on.
 */
@Composable
fun PadCheckCard(check: PadCheckUi, onSkip: () -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            val asking = when {
                check.outcome != null -> null
                check.step == 0 -> Role.SOUTH
                else -> Role.NORTH
            }
            val pressed = if (check.step >= 1) setOf(Role.SOUTH) else emptySet()
            val drawing: @Composable (Modifier) -> Unit = { m ->
                GamepadDrawing(asking, pressed, check.leftStick, check.rightStick, check.form, Offset.Zero, Offset.Zero, m)
            }
            // Side by side from about 360 dp (PAM and wider); a narrow portrait page puts the drawing on top.
            val width = maxWidth
            if (width >= 360.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                drawing(Modifier.width(if (width >= 600.dp) 200.dp else 150.dp))
                Texts(check, asking, onSkip, Modifier.weight(1f))
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                drawing(Modifier.width(200.dp).align(Alignment.CenterHorizontally))
                Texts(check, asking, onSkip, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Texts(check: PadCheckUi, asking: Role?, onSkip: () -> Unit, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.padcheck_title), style = MaterialTheme.typography.titleMedium)
        when (val o = check.outcome) {
            null -> {
                Text(stringResource(R.string.padcheck_intro), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val bottomDone = check.step >= 1
                    Text((if (bottomDone) "✓ " else "1 ") + stringResource(R.string.padcheck_step_bottom), color = if (bottomDone) OkColor else MaterialTheme.colorScheme.primary)
                    Text("2 " + stringResource(R.string.padcheck_step_top), color = if (bottomDone) MaterialTheme.colorScheme.primary else muted)
                }
                Text(stringResource(if (asking == Role.SOUTH) R.string.padcheck_press_bottom else R.string.padcheck_press_top), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(if (asking == Role.SOUTH) R.string.padcheck_press_bottom_detail else R.string.padcheck_press_top_detail), color = muted)
                if (check.wrong) Text(stringResource(R.string.padcheck_wrong), color = WarnColor)
                // Every pad key belongs to the check (Start skips): this one is for touch and takes no focus.
                TextButton(onSkip, Modifier.focusProperties { canFocus = false }) { Text(stringResource(R.string.controls_skip)) }
            }
            is PadCheck.Outcome.Matched -> Text("✓ " + stringResource(R.string.padcheck_done, check.model), color = OkColor)
            PadCheck.Outcome.NoMatch -> Text(stringResource(R.string.padcheck_no_match), color = WarnColor)
            PadCheck.Outcome.Skipped -> Text(stringResource(R.string.padcheck_skipped), color = muted)
            PadCheck.Outcome.TimedOut -> Text(stringResource(R.string.padcheck_timeout), color = muted)
        }
    }
}
