package com.brumeh.pocketbolts.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/**
 * An accent ring 3 dp outside the control with a soft halo, and the control grows a little. These
 * handhelds are driven with a D-pad, and Material's focus overlay on a filled or outlined button is
 * too faint to find. The gap keeps the ring visible on accent-coloured buttons. Drawn outside the
 * bounds, so scrolling containers need a few dp of padding. A focused control draws above its
 * siblings (put this first in the chain, so the z-index is the item's own). With [inset], for
 * tight lists like the section rail, a thinner ring sits 2 dp inside the bounds, with no halo or
 * growth, so it never reaches a neighbour.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.focusRing(radius: Int = 24, inset: Boolean = false): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Follows the system animator scale, so "Remove animations" leaves only the ring.
    val grow by animateFloatAsState(if (focused && !inset) 1f else 0f, tween(120), label = "focus")
    val accent = MaterialTheme.colorScheme.primary
    // The focus move scrolls a list just enough for the control's own bounds; the ring, its halo
    // and the growth reach past them, so also ask for the control plus that margin.
    val view = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var bounds by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { (if (inset) 2.dp else 12.dp).toPx() }
    androidx.compose.runtime.LaunchedEffect(focused) {
        if (focused) view.bringIntoView(androidx.compose.ui.geometry.Rect(-margin, -margin, bounds.width + margin, bounds.height + margin))
    }
    this
        .zIndex(if (focused) 1f else 0f)
        .bringIntoViewRequester(view)
        .onSizeChanged { bounds = it }
        .onFocusChanged { focused = it.hasFocus }
        // At most 4 % and at most 4 dp a side: a wide tile must not outgrow the list's padding.
        .graphicsLayer { val s = 1f + minOf(0.04f, 8.dp.toPx() / maxOf(1f, size.width)) * grow; scaleX = s; scaleY = s }
        .drawWithContent {
            drawContent()
            if (!focused) return@drawWithContent
            if (inset) {
                val w = 2.5.dp.toPx()
                val o = 2.dp.toPx() + w / 2
                drawRoundRect(accent, Offset(o, o), Size(size.width - 2 * o, size.height - 2 * o), CornerRadius(maxOf(0f, radius.dp.toPx() - o)), Stroke(w))
                return@drawWithContent
            }
            val stroke = 3.dp.toPx()
            val out = 3.dp.toPx() + stroke / 2
            val corner = CornerRadius(radius.dp.toPx() + out)
            fun ring(o: Float, width: Float, color: Color) = drawRoundRect(
                color, Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o), corner, Stroke(width),
            )
            ring(out + stroke, stroke * 2, accent.copy(alpha = 0.22f))
            ring(out, stroke, accent)
        }
}

/**
 * D-pad left/right move a Slider by one [step] and commit it at once. Material's Slider lets them
 * move focus to the next control instead, so without a touch screen no slider could be changed
 * (Pocket ACE). Left/right are kept even at either end, so a press never jumps out of the row.
 */
fun Modifier.dpadSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onCommit: (Float) -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    val dir = when (e.key) {
        Key.DirectionLeft -> -1
        Key.DirectionRight -> 1
        else -> return@onPreviewKeyEvent false
    }
    if (e.type == KeyEventType.KeyDown) onCommit((value + dir * step).coerceIn(range.start, range.endInclusive))
    true
}

/**
 * Gives focus back to a control that lost it by being disabled (busy while its action ran) once
 * it is enabled again, and scrolls it into view with [around] above and below it, where the busy
 * line and the error note sit. Removed instead (its card replaced), it hands focus to the page.
 * Without it nothing keeps focus and the D-pad does nothing.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.keepsFocus(enabled: Boolean, around: androidx.compose.ui.unit.Dp = 112.dp): Modifier = composed {
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    val view = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val isEnabled by androidx.compose.runtime.rememberUpdatedState(enabled)
    var focused by remember { mutableStateOf(false) }
    var lost by remember { mutableStateOf(false) }
    // When A (or Enter) was last pressed on it: a control disabled right after is running its action.
    var pressedAt by remember { mutableStateOf(0L) }
    val refocusPage = LocalRefocusPage.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var height by remember { mutableStateOf(0) }
    var width by remember { mutableStateOf(0) }
    val extra = with(androidx.compose.ui.platform.LocalDensity.current) { around.toPx() }
    // Keyed on enabled only: clearing lost must not restart (and so cancel) this before the scroll.
    androidx.compose.runtime.LaunchedEffect(enabled) {
        if (!enabled || !lost) return@LaunchedEffect
        requester.requestFocus()
        // After the focus move's own scroll and the note's, so this band (note, button and its ring) wins.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        view.bringIntoView(androidx.compose.ui.geometry.Rect(0f, -extra, width.toFloat(), height + extra))
        lost = false
    }
    // Removed while it held focus or waited for it (a card replaced when its run ends): nothing on
    // the page has focus, so the page takes it once the new content is laid out.
    val host = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { if (focused || lost) host.postOnAnimation { host.post { refocusPage() } } }
    }
    this
        .focusRequester(requester)
        .onPreviewKeyEvent { e ->
            val confirm = e.key == Key.ButtonA || e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (confirm && e.type == KeyEventType.KeyDown) pressedAt = android.os.SystemClock.uptimeMillis()
            false
        }
        .onFocusChanged { f ->
            if (focused && !f.hasFocus && !isEnabled) {
                // Its own action runs: focus comes back when it ends. Disabled from outside (system
                // access lost while the page is open): nothing would hold focus, so the page takes it.
                if (android.os.SystemClock.uptimeMillis() - pressedAt < 1_500) lost = true
                else scope.launch { androidx.compose.runtime.withFrameNanos { }; refocusPage() }
            }
            focused = f.hasFocus
        }
        .bringIntoViewRequester(view)
        .onSizeChanged { width = it.width; height = it.height }
}

/**
 * Puts focus back on the page (its first enabled control) when nothing on it holds focus any more.
 * The app provides it around each section; the default does nothing.
 */
val LocalRefocusPage = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Where focus enters the page when the app gives it back (the first pad press after a tap, a
 * control gone): a control that must be focused first, such as an open confirm's Cancel; null for
 * the page's first control.
 */
val LocalPageEntry = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<androidx.compose.ui.focus.FocusRequester?>> {
    androidx.compose.runtime.mutableStateOf(null)
}
