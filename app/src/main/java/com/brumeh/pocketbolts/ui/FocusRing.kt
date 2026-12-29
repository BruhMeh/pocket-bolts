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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.focusable
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.onFocusedBoundsChanged
import com.brumeh.pocketbolts.ui.theme.Dimens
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
 * bounds (up to [FocusLook.REACH]), so scrolling containers need that much padding, and two ring
 * controls sit [Dimens.focusGap] apart. A focused control draws above its siblings (put this first
 * in the chain, so the z-index is the item's own). With [inset], for tight lists like the section
 * rail, a thinner ring sits 2 dp inside the bounds, with no halo or growth, so it never reaches a
 * neighbour. Scrolling to it keeps the theme's [FocusMarginSpec] around it.
 */
fun Modifier.focusRing(radius: Int = 24, inset: Boolean = false): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Known as the last control focused, so the first press after a touch can give it the focus back ([TouchFocus]).
    val own = remember { androidx.compose.ui.focus.FocusRequester() }
    val at = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    androidx.compose.runtime.DisposableEffect(own) { onDispose { TouchFocus.gone(own) } }
    // Follows the system animator scale, so "Remove animations" leaves only the ring.
    val grow by animateFloatAsState(if (focused && !inset) 1f else 0f, tween(120), label = "focus")
    val accent = MaterialTheme.colorScheme.primary
    this
        .zIndex(if (focused) 1f else 0f)
        .focusRequester(own)
        .onGloballyPositioned { at[0] = it }
        .onFocusChanged { focused = it.hasFocus; if (it.isFocused) TouchFocus.focused(own) { at[0] } }
        .graphicsLayer { val s = 1f + (focusScale(size.width, FocusLook.GROW_SIDE.dp.toPx()) - 1f) * grow; scaleX = s; scaleY = s }
        .drawWithContent {
            drawContent()
            if (!focused) return@drawWithContent
            if (inset) {
                val w = 2.5.dp.toPx()
                val o = 2.dp.toPx() + w / 2
                drawRoundRect(accent, Offset(o, o), Size(size.width - 2 * o, size.height - 2 * o), CornerRadius(maxOf(0f, radius.dp.toPx() - o)), Stroke(w))
                return@drawWithContent
            }
            fun ring(centre: Float, width: Float, color: Color) {
                val o = centre.dp.toPx()
                drawRoundRect(
                    color, Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o),
                    CornerRadius(radius.dp.toPx() + o), Stroke(width.dp.toPx()),
                )
            }
            ring(FocusLook.HALO_CENTRE, FocusLook.HALO_STROKE, accent.copy(alpha = 0.22f))
            ring(FocusLook.RING_CENTRE, FocusLook.RING_STROKE, accent)
        }
}

/**
 * The outside ring's geometry in dp: the ring 3-6 dp out, the halo 6-10 dp out, and the control
 * grows at most 2 dp a side, so nothing reaches past [REACH], 4 dp short of the next ring control.
 */
object FocusLook {
    const val RING_STROKE = 3f
    const val RING_CENTRE = 4.5f
    const val HALO_STROKE = 4f
    const val HALO_CENTRE = 8f
    const val GROW_SIDE = 2f
    const val REACH = HALO_CENTRE + HALO_STROKE / 2 + GROW_SIDE
}

/** A focused control's scale: at most 4 %, and at most [growSide] on each side, so a wide card stays inside the list's padding. */
fun focusScale(width: Float, growSide: Float): Float = 1f + minOf(0.04f, 2 * growSide / maxOf(1f, width))

/**
 * Scrolling to a focused control keeps [margin] px of what is around it in view, so a card's title
 * shows with its first row and the ring clears the pane's edge. Less when the control and both
 * margins do not fit.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class FocusMarginSpec(private val margin: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        marginScroll(offset, size, containerSize, margin)
}

/** Kept around a focused control when it is scrolled into view (the theme's FocusMarginSpec). */
val FOCUS_MARGIN = 64.dp

/** Kept above a button that comes back from a failed run ([keepsFocus]), as far as the list has it: a long reason on a narrow card. */
val ERROR_ROOM = 320.dp

/** How far below a [focusBand]'s top a focused control may end and still bring the band in: the band and both margins fit a 400 dp pane. */
val FOCUS_BAND = 240.dp

/** The bottom of the band to bring in for a control ending [controlBottom] below the band's top; null past [reach]. */
fun bandBottom(controlBottom: Float, reach: Float): Float? = controlBottom.takeIf { it <= reach }

/**
 * How far to scroll so [offset]..[offset]+[size] shows with [margin] on both sides, as far as it fits. Less than a pixel
 * counts as there: a list scrolls by whole pixels, so a target between two (a block centred with a half-pixel margin)
 * would have it scroll back and forth by one pixel every few frames for as long as the block is in view.
 */
fun marginScroll(offset: Float, size: Float, containerSize: Float, margin: Float): Float {
    val m = margin.coerceAtMost(((containerSize - size) / 2).coerceAtLeast(0f))
    val before = offset - m
    val after = offset + size + m - containerSize
    val distance = when {
        before < 0 -> before
        after > 0 -> minOf(after, before)
        else -> 0f
    }
    return if (kotlin.math.abs(distance) < 1f) 0f else distance
}

/**
 * Keeps the text that belongs to a control in view with it: a card's title with its first control,
 * a confirm's question with its buttons, a reason line with what it is about. When a control inside
 * gains focus and ends within [reach] of this container's top, the band from the top down to the
 * control is brought into view, one frame after the focus move's own scroll (which keeps the margin
 * around the control alone). Past [reach] nothing more happens, or with [partly] the last [reach] of the band is.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.focusBand(reach: androidx.compose.ui.unit.Dp = FOCUS_BAND, partly: Boolean = false): Modifier = composed {
    val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val reachPx = with(androidx.compose.ui.platform.LocalDensity.current) { reach.toPx() }
    // Plain holders, not state: nothing here draws.
    val box = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(2) }
    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { box[0] = it }
        .onFocusedBoundsChanged { c ->
            // Also called as the page scrolls: act only when another control takes focus.
            if (c === box[1]) return@onFocusedBoundsChanged
            box[1] = c
            val self = box[0] ?: return@onFocusedBoundsChanged
            if (c == null) return@onFocusedBoundsChanged
            scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                if (!c.isAttached || !self.isAttached) return@launch
                val end = self.localBoundingBoxOf(c, clipBounds = false).bottom
                val bottom = if (partly) end else bandBottom(end, reachPx) ?: return@launch
                requester.bringIntoView(androidx.compose.ui.geometry.Rect(0f, (bottom - reachPx).coerceAtLeast(0f), self.size.width.toFloat(), bottom))
            }
        }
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
    val reach = with(androidx.compose.ui.platform.LocalDensity.current) { FocusLook.REACH.dp.toPx() }
    val page = LocalPageList.current
    // Keyed on enabled only: clearing lost must not restart (and so cancel) this before the scroll.
    androidx.compose.runtime.LaunchedEffect(enabled) {
        // Back from its own run, or enabled by a gate whose access button held focus and left.
        if (!enabled || !(lost || GateHandoff.take())) return@LaunchedEffect
        requester.requestFocus()
        // After the focus move's own scroll and the note's, so this band (note, button and its ring) wins.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        // No more than the list has over the button and its ring, or the button itself would be cut.
        val room = page.value?.layoutInfo?.viewportSize?.height?.let { (it - height - reach).coerceAtLeast(0f) } ?: extra
        val shown = minOf(extra, room)
        view.bringIntoView(androidx.compose.ui.geometry.Rect(0f, -shown, width.toFloat(), height + shown))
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

/** The open page's scrolling list: when nothing on screen can take focus, the app scrolls it back to the top. */
val LocalPageList = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<androidx.compose.foundation.lazy.LazyListState?>> {
    androidx.compose.runtime.mutableStateOf(null)
}

/** Makes [state] the open page's list while it is composed. */
@androidx.compose.runtime.Composable
fun PageList(state: androidx.compose.foundation.lazy.LazyListState) {
    val holder = LocalPageList.current
    androidx.compose.runtime.DisposableEffect(state) {
        holder.value = state
        onDispose { if (holder.value === state) holder.value = null }
    }
}

/**
 * Text with no enabled control of its own (a disabled button's reason, a row whose button is gone): a
 * D-pad stop all the same, so the page scrolls to it and it can be read. Off when [on] is false.
 */
fun Modifier.textStop(on: Boolean = true): Modifier = if (on) focusRing(16).focusable() else this

/** What a screen reader says for a control whose label is a text beside it (a switch in a row). */
fun Modifier.label(text: String): Modifier = semantics { contentDescription = text }

/**
 * The control that had the focus when a touch began: the first D-pad press after the touch gives it the focus back
 * when it is still on the page, enabled and whole on screen, so the person goes on where they were. Android drops the
 * focus as it enters touch mode; the note is taken just before (its touch-mode listener runs first). A page change
 * forgets it; an open confirm keeps its own Cancel.
 */
object TouchFocus {
    private var last: Pair<androidx.compose.ui.focus.FocusRequester, () -> androidx.compose.ui.layout.LayoutCoordinates?>? = null
    private var noted: Pair<androidx.compose.ui.focus.FocusRequester, () -> androidx.compose.ui.layout.LayoutCoordinates?>? = null

    fun focused(r: androidx.compose.ui.focus.FocusRequester, at: () -> androidx.compose.ui.layout.LayoutCoordinates?) { last = r to at }
    fun gone(r: androidx.compose.ui.focus.FocusRequester) { if (last?.first === r) last = null; if (noted?.first === r) noted = null }
    /** A touch began: the control with the focus now is the one to come back to. */
    fun noteTouch() { noted = last }
    /** Another page: nothing to come back to. */
    fun forget() { last = null; noted = null }

    /** Gives the noted control the focus back when it is still attached, enabled and whole on screen; false otherwise. */
    fun restore(confirmOpen: Boolean): Boolean {
        val (r, at) = noted ?: return false
        noted = null
        if (confirmOpen) return false
        val c = at()?.takeIf { it.isAttached } ?: return false
        val b = c.boundsInWindow()
        if (b.width < c.size.width - 1 || b.height < c.size.height - 1) return false
        // A disabled control can't take it: then nothing else changed, and the caller goes on as before.
        last = null
        runCatching { r.requestFocus() }
        return last?.first === r
    }
}

/** Gives this requester's control the focus; false when it could not take it (gone, disabled, not placed yet). */
fun androidx.compose.ui.focus.FocusRequester.takeFocus(): Boolean =
    runCatching { requestFocus(); captureFocus().also { if (it) freeFocus() } }.getOrDefault(false)

/**
 * B while focus is inside a list's pane ([enabled]): the focus goes back to the list's [row] first; when the row can't
 * take it, B leaves the page as it would without this.
 */
@androidx.compose.runtime.Composable
fun BackToRow(enabled: Boolean, row: () -> androidx.compose.ui.focus.FocusRequester?) {
    val owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current ?: return
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val current = androidx.compose.runtime.rememberUpdatedState(row)
    val callback = remember {
        object : androidx.activity.OnBackPressedCallback(enabled) {
            override fun handleOnBackPressed() {
                if (current.value()?.takeFocus() == true) return
                // Handed on as if this were not here: the page's own way back.
                isEnabled = false
                owner.onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        }
    }
    androidx.compose.runtime.SideEffect { callback.isEnabled = enabled }
    // With the lifecycle, as BackHandler: those register again when the app comes back, and this one must keep its place after them.
    androidx.compose.runtime.DisposableEffect(owner, lifecycle, callback) {
        owner.onBackPressedDispatcher.addCallback(lifecycle, callback)
        onDispose { callback.remove() }
    }
}
