package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.looks.Frames
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.WarnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Width of the frames drawn for the screen, pixels: a share of the panel's size, never the whole panel. */
private const val DRAWN_W = 480

/** One frame drawn at [w]×[h], off the main thread; null while drawing or if it cannot be drawn. */
@Composable
private fun rememberFrame(style: Frames.Style?, system: String, variant: String?, hole: Frames.Hole?, w: Int, h: Int, strength: Frames.Strength): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, style, system, variant, hole, w, h, strength) {
        value = null
        if (style == null || hole == null) return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching {
                val paint = style.painter(system, variant, hole, w, h, strength)
                val line = IntArray(w)
                android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply {
                    for (y in 0 until h) { paint(y, line); setPixels(line, 0, w, 0, y, w, 1) }
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return image
}

/** Whether an SNES core is installed: Console's SNES look is offered only then. */
internal fun snesInstalled(cores: Set<String>) = Catalog.systems.first { it.id == "snes" }.let { s -> Tier.entries.flatMap(s::cores).any { it.lib in cores } }

/**
 * Looks' side preview: The Night Shift on this panel in the picked frame, or, while the SNES look is
 * chosen ([snes]), an SNES game in it, with a line saying which look.
 */
@Composable
fun LooksPreview(ui: ExtrasUi, vm: ExtrasViewModel, snes: Boolean) {
    val (pw, ph) = ui.panel
    val system = if (snes) "snes" else "gb"
    val lib = vm.coreLib(system)
    val place = Frames.placement(system, ui.aspect, pw, ph, ui.crop, lib)
    val dh = (DRAWN_W.toLong() * ph / pw).toInt()
    val hole = place?.takeIf { lib in Frames.cores[system].orEmpty() && Frames.fits(it) }?.let { Frames.hole(it, DRAWN_W, dh) }
    val frame = rememberFrame(ui.frame, system, ui.snesLook, hole, DRAWN_W, dh, ui.frameStrength)
    val screen = place?.let { ScreenShape(pw.toFloat() / ph, it) }
    if (snes && screen != null) ShotPreview("snes-unarmed", screen, frame, crop = 4 / 3f)
    else GamePreview("nightshift", palette = ui.palette, screen = screen, frame = frame)
}

/** The preview's caption for the SNES look, or null while it shows the Game Boy game. */
@Composable
fun snesCaption(ui: ExtrasUi, snes: Boolean): String? =
    if (snes) stringResource(if (ui.snesLook == "sfc") R.string.snes_preview_sfc else R.string.snes_preview_us) else null

private fun label(style: Frames.Style?) = when (style) {
    null -> R.string.frame_off
    Frames.Style.PATTERN -> R.string.frame_pattern
    Frames.Style.CONSOLE -> R.string.frame_console
    Frames.Style.WOOD_TV -> R.string.frame_tv_wood
    Frames.Style.BLACK_TV -> R.string.frame_tv_black
    Frames.Style.BLACK_LENS -> R.string.frame_lens
}

/**
 * Looks' Frame section: a tile per style, each a sample on this panel's shape (a 4:3 game in that
 * frame, the PlayStation look); Console with SNES installed adds the SNES look, whose focus or change
 * [onSnes] reports for the preview.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FrameSection(ui: ExtrasUi, vm: ExtrasViewModel, onSnes: (Boolean) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (pw, ph) = ui.panel
    Text(stringResource(R.string.looks_frame), style = MaterialTheme.typography.titleMedium)
    if (!Frames.fitsAny(ui.aspect, ui.crop, pw, ph, ui.cores)) {
        Text(stringResource(R.string.frame_none_fits), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 6.dp))
    } else {
        val sw = 240
        val sh = (sw.toLong() * ph / pw).toInt()
        val hole = Frames.sampleHole(sw, sh)
        // Black lens is drawn for the handhelds only: its sample is a Game Boy's (a PlayStation would show Black TV).
        val samples = Frames.Style.entries.associateWith { rememberFrame(it, if (it == Frames.Style.BLACK_LENS) "gb" else "psx", null, hole, sw, sh, Frames.Strength.VISIBLE) }
        BoxWithConstraints(Modifier.padding(top = 6.dp)) {
            val gap = Dimens.focusGap
            // Three a row while each keeps 150 dp, two from 120 dp (the fifth then takes the row), else one.
            val columns = when {
                (maxWidth - gap * 2) / 3 >= 150.dp -> 3
                (maxWidth - gap) / 2 >= 120.dp -> 2
                else -> 1
            }
            val sketch = (maxWidth - gap * (columns - 1)) / columns - 32.dp
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                (listOf(null) + Frames.Style.entries).chunked(columns).forEach { row ->
                    CardRow(row, if (columns == 2) row.size else columns) { style, m ->
                        val picked = ui.frame == style
                        ChoiceTile(picked, { vm.setFrame(style) }, m) {
                            Sample(style?.let { samples[it] }, hole, sw, sh, sketch)
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(label(style)), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                if (picked) CheckMark()
                            }
                            if (style == Frames.Style.PATTERN) Text("★ " + stringResource(R.string.systems_our_pick), style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                }
            }
        }
        if (ui.frame == Frames.Style.CONSOLE && snesInstalled(ui.cores)) SnesLook(ui, vm, onSnes)
        val detail = when (ui.frame) {
            Frames.Style.PATTERN -> R.string.frame_pattern_detail
            Frames.Style.CONSOLE -> R.string.frame_console_detail
            Frames.Style.BLACK_LENS -> R.string.frame_lens_detail
            else -> null
        }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            detail?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = muted) }
            Text(stringResource(R.string.frame_detail), style = MaterialTheme.typography.bodySmall, color = muted)
            if (ui.framesKept > 0) Text(pluralStringResource(R.plurals.frame_own_kept, ui.framesKept, ui.framesKept), style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
    if (ui.framesFailed && ui.busy == null) WarnLine(stringResource(R.string.frames_failed), Modifier.padding(top = 8.dp).textStop(), style = MaterialTheme.typography.bodySmall)
}

/** A tile's sample: this panel's shape, the app's gradient for a 4:3 game, the frame over it. */
@Composable
private fun Sample(frame: ImageBitmap?, hole: Frames.Hole, sw: Int, sh: Int, width: androidx.compose.ui.unit.Dp) {
    // Fixed size: tiles sit in a CardRow, which measures intrinsic heights.
    Canvas(Modifier.size(width, width * sh / sw)) {
        drawRect(Color.Black)
        val k = size.width / sw
        val x = hole.x * k
        val y = hole.y * k
        val w = hole.w * k
        val h = hole.h * k
        // The tiles' gradient: blue, green at 60 %, violet, running mostly downward.
        val reach = (0.34f * w + 0.94f * h) / (0.34f * 0.34f + 0.94f * 0.94f)
        drawRect(
            Brush.linearGradient(
                0f to Color(0xFF7FB2FF), 0.6f to Color(0xFF5FD38D), 1f to Color(0xFFC9A7FF),
                start = Offset(x, y), end = Offset(x + 0.34f * reach, y + 0.94f * reach),
            ),
            topLeft = Offset(x, y), size = Size(w, h),
        )
        frame?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
    }
}

/** Console's SNES shell: two one-choice chips, side by side where each keeps its whole label (104 dp at least). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SnesLook(ui: ExtrasUi, vm: ExtrasViewModel, onSnes: (Boolean) -> Unit) {
    val looks = listOf("us" to R.string.snes_look_us, "sfc" to R.string.snes_look_sfc)
    val labels = looks.map { stringResource(it.second) }
    Column(Modifier.padding(top = 16.dp).onFocusChanged { onSnes(it.hasFocus) }) {
        Text(stringResource(R.string.snes_look), style = MaterialTheme.typography.titleSmall)
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        // The label, the check and the chip's padding.
        val need = with(LocalDensity.current) { labels.maxOf { measurer.measure(it, style, softWrap = false).size.width }.toDp() } + 64.dp
        BoxWithConstraints(Modifier.padding(top = 8.dp)) {
            val gap = Dimens.focusGap
            val perRow = if ((maxWidth - gap) / 2 >= maxOf(need, 104.dp)) 2 else 1
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = perRow) {
                looks.forEachIndexed { i, (id, _) ->
                    AppChip(ui.snesLook == id, { vm.setSnesLook(id); onSnes(true) }, labels[i], Modifier.weight(1f))
                }
            }
        }
    }
}
