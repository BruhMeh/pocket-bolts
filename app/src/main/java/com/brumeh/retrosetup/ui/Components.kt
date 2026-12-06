package com.brumeh.retrosetup.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A ring that fills as steps get done, with "done/total" in the middle. */
@Composable
fun ProgressRing(done: Int, total: Int, description: String, size: Dp = 52.dp, color: Color = MaterialTheme.colorScheme.primary) {
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(Modifier.size(size).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = this.size.minDimension * 0.12f
            val inset = Offset(w / 2, w / 2)
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, inset, arc, style = Stroke(w))
            if (total > 0 && done > 0) drawArc(color, -90f, 360f * done / total, false, inset, arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text("$done/$total", style = MaterialTheme.typography.titleMedium.copy(fontSize = (size.value * 0.27f).sp))
    }
}

/**
 * A section's page: title and intro on top, the hint bar at the foot. On landscape screens [side]
 * (a preview, the main action) sits in a column beside the scrolling [content]; on near-square and
 * vertical ones it scrolls at the top. Lists keep 8 dp of padding so focus rings are not clipped.
 */
@Composable
fun ScreenFrame(
    title: String,
    intro: String?,
    hint: String,
    side: (@Composable ColumnScope.() -> Unit)? = null,
    top: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        top?.invoke() ?: Text(title, style = MaterialTheme.typography.headlineSmall)
        intro?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        BoxWithConstraints(Modifier.weight(1f).padding(top = 4.dp)) {
            // Side by side only with room for both: the Block (4:3, low density) stacks.
            val wide = side != null && maxWidth > maxHeight && maxWidth >= 640.dp
            val list: @Composable (Modifier) -> Unit = { m ->
                LazyColumn(m, contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (side != null && !wide) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { side() } }
                    content()
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) { side!!() }
                    list(Modifier.weight(1f))
                }
            } else list(Modifier.fillMaxSize())
        }
        HintBar(hint, Modifier.padding(top = 4.dp))
    }
}

/** A choice as a tile: violet and outlined when it is the one in use. */
@Composable
fun ChoiceTile(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.focusRing(18),
        shape = MaterialTheme.shapes.medium,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainer,
            contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        ),
    ) { Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp), content = content) }
}

/** A row whose value changes with each press of A: no menu to open with a D-pad. */
@Composable
fun CycleRow(label: String, value: String, onClick: () -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().focusRing(12).clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text("$value  ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

/** A dark panel holding one group of controls. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** The app icon as drawn in the app: an accent ring three-quarters full round a play mark. */
@Composable
fun AppMark(size: Dp = 72.dp) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.size(size).clip(MaterialTheme.shapes.large).background(colors.surfaceContainer)) {
        val w = this.size.minDimension * 0.08f
        val r = this.size.minDimension * 0.3f
        val c = center
        val box = Size(r * 2, r * 2)
        val tl = Offset(c.x - r, c.y - r)
        drawArc(colors.surfaceContainerHigh, 0f, 360f, false, tl, box, style = Stroke(w))
        drawArc(colors.primary, -90f, 270f, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
        val t = r * 0.55f
        drawPath(Path().apply { moveTo(c.x - t * 0.5f, c.y - t * 0.7f); lineTo(c.x + t * 0.75f, c.y); lineTo(c.x - t * 0.5f, c.y + t * 0.7f); close() }, colors.onSurface)
    }
}

/** The buttons that work on this screen, at its foot. */
@Composable
fun HintBar(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
