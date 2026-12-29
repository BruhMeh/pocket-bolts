package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import com.brumeh.pocketbolts.ui.theme.Dimens
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brumeh.pocketbolts.R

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
 * The span [offset]..[offset]+[size] lies whole in a [container]-long view, with [reach] to spare on both ends: the
 * focus ring is drawn outside the control. The page list ends above the hint bar and draws no fade, so the list's own
 * height is the visible area.
 */
fun wholeInView(offset: Float, size: Float, container: Float, reach: Float = 0f): Boolean = offset - reach >= 0f && offset + size + reach <= container

/**
 * A section's page: title and intro on top, the hint bar at the foot. On landscape screens [side]
 * (a preview, the main action) sits in a column beside the scrolling [content]; on near-square and
 * vertical ones it scrolls at the top. Lists keep 8 dp of padding so focus rings are not clipped.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ScreenFrame(
    title: String,
    intro: String?,
    hint: String,
    side: (@Composable ColumnScope.() -> Unit)? = null,
    top: (@Composable () -> Unit)? = null,
    /** Two panes from this width whatever the page's shape (null: landscape pages from 480 dp). */
    sideFrom: androidx.compose.ui.unit.Dp? = null,
    /** The page list's scroll, for a page that must scroll to a control the list has not composed yet. */
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    modifier: Modifier = Modifier,
    /** The arrival rule below; off for a page that lands below the fold on purpose (Folders' apply button). */
    arrival: Boolean = true,
    /** The page's action again after [content], where [side] is stacked on top, far from the last options. */
    end: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    // Arrival: until the first key, a control already whole in view does not scroll the page, so it opens at
    // its top; anything cut scrolls with the theme's margins. Whole means the focused control and the text
    // above it in its band, not text below it: that can still sit cut at the bottom edge.
    val presses = remember { KeyPresses.count }
    PageList(listState)
    val margins = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    // Whole includes the ring around the control.
    val ring = with(LocalDensity.current) { FocusLook.REACH.dp.toPx() }
    val spec = remember(margins, arrival, ring) {
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                return if (arrival && KeyPresses.count == presses && wholeInView(offset, size, containerSize, ring)) 0f
                else margins.calculateScrollDistance(offset, size, containerSize)
            }
        }
    }
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec) {
    // Only the title and the hint bar stay put; the intro scrolls away with the page, so small
    // screens (the Pocket Air Mini, 640x480 dp) keep their height for the content.
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        val small = maxHeight < 520.dp
        Column(Modifier.fillMaxSize()) {
            top?.invoke() ?: Text(title, style = if (small) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            BoxWithConstraints(Modifier.weight(1f).padding(top = 4.dp)) {
                // Side by side with room for both; the side column takes about a third.
                val wide = side != null && (sideFrom?.let { maxWidth >= it } ?: (maxWidth > maxHeight && maxWidth >= 480.dp))
                val sideWidth = (maxWidth * 0.36f).coerceIn(188.dp, 260.dp)
                val introItem: LazyListScope.() -> Unit = {
                    intro?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
                val sideState = rememberScrollState()
                val list: @Composable (Modifier) -> Unit = { m ->
                    // One list: Down still stays in it (the landscape rail overlaps the page's left edge and took
                    // focus at the end, or nothing did); Up must reach the tabs on top of portrait pages.
                    // 12 dp: the ring's reach past a control's edge, which the list would clip.
                    LazyColumn(m.pane(up = !wide).dpadScroll(listState), state = listState, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) {
                        introItem()
                        if (side != null && !wide) item { Column(verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) { side() } }
                        content()
                        if (side != null && !wide && end != null) item { Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) { end() } }
                    }
                }
                if (wide) {
                    // A failure from the side column, which is too narrow for its words: over both, always in view.
                    val failed = remember { mutableStateOf<com.brumeh.pocketbolts.Failure?>(null) }
                    Column(Modifier.fillMaxSize()) {
                        failed.value?.let { androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 12.dp)) { ErrorNote(it) } }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(
                                Modifier.width(sideWidth).fillMaxHeight().pane().dpadScroll(sideState).verticalScroll(sideState).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
                            ) { androidx.compose.runtime.CompositionLocalProvider(LocalPageError provides failed) { side!!() } }
                            list(Modifier.weight(1f))
                        }
                    }
                } else list(Modifier.fillMaxSize())
            }
            HintBar(hint, Modifier.padding(top = 8.dp))
        }
    }
    }
}

/**
 * One of two side-by-side panes: Up and Down never leave it, only Left and Right cross to the other,
 * so at its end Down keeps focus and [dpadScroll] scrolls it instead of jumping across. With [up],
 * Up may leave it (to the tabs above a page).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.pane(up: Boolean = false): Modifier = this
    .focusProperties {
        exit = { d ->
            if ((d == androidx.compose.ui.focus.FocusDirection.Up && !up) || d == androidx.compose.ui.focus.FocusDirection.Down) androidx.compose.ui.focus.FocusRequester.Cancel
            else androidx.compose.ui.focus.FocusRequester.Default
        }
    }
    .focusGroup()

/**
 * D-pad Down/Up with nothing focusable further that way scrolls this pane by two thirds of its
 * height, focus staying where it is, so text and disabled actions below the last control can be
 * read. A on a focused control scrolled out of view brings it back instead of pressing it.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.dpadScroll(state: ScrollableState): Modifier = composed {
    val scope = rememberCoroutineScope()
    val margin = with(LocalDensity.current) { 16.dp.toPx() }
    val seen = remember { DpadScrollState() }
    this
        .onGloballyPositioned { seen.pane = it }
        .onFocusedBoundsChanged { seen.focused = it }
        .onPreviewKeyEvent { e ->
            if (!isConfirm(e.key)) return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyUp && seen.swallowUp) { seen.swallowUp = false; return@onPreviewKeyEvent true }
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val pane = seen.pane ?: return@onPreviewKeyEvent false
            fun offView(): Float {
                val f = seen.focused?.takeIf { it.isAttached } ?: return 0f
                val r = pane.localBoundingBoxOf(f, clipBounds = false)
                return when {
                    r.top < 0f -> r.top - margin
                    r.bottom > pane.size.height -> r.bottom - pane.size.height + margin
                    else -> 0f
                }
            }
            if (offView() == 0f) return@onPreviewKeyEvent false
            seen.swallowUp = true
            // A lazy item far out of view keeps its last place until it is laid out again, so
            // scroll in steps and measure again until it is in view.
            scope.launch {
                repeat(20) {
                    val d = offView()
                    if (d == 0f || state.scrollBy(d) == 0f) return@launch
                    withFrameNanos { }
                }
            }
            true
        }
        .onKeyEvent { e ->
            // Reaches here only when no control used the key. The default focus move runs after
            // it; if focus is still on the same control a frame later, nothing was that way.
            val down = e.key == Key.DirectionDown
            if (e.type != KeyEventType.KeyDown || (!down && e.key != Key.DirectionUp)) return@onKeyEvent false
            val before = seen.focused
            val pane = seen.pane ?: return@onKeyEvent false
            scope.launch {
                withFrameNanos { }
                if (seen.focused !== before) return@launch
                // Two thirds of the pane, also past the focused control (the family rule): what lies further on, such as
                // Setup's done cards without a button, comes into view. A on the control scrolled away brings it back.
                state.animateScrollBy((if (down) 1f else -1f) * pane.size.height * 2f / 3f)
            }
            false
        }
}

private class DpadScrollState {
    var pane: LayoutCoordinates? = null
    var focused: LayoutCoordinates? = null
    var swallowUp = false
}

private fun isConfirm(k: Key) = k == Key.ButtonA || k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter

/** A choice as a tile: violet and outlined when it is the one in use. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChoiceTile(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, dim: Boolean = false, side: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides com.brumeh.pocketbolts.ui.theme.ChipRipple) {
    Card(
        onClick = onClick,
        enabled = enabled,
        // Dims after the ring's modifier, so a dimmed tile keeps a full-strength focus ring. Always a
        // layer (Modifier.alpha(1f) adds none): removing the layer behind focusRing's drawWithContent
        // left that draw node out of the draw pass (Compose 1.7.6), so the tile lost its ring for good.
        modifier = modifier.focusRing(16).graphicsLayer { alpha = if (dim) 0.5f else 1f },
        shape = MaterialTheme.shapes.medium,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainer,
            contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        ),
    ) {
        // Fills a grid row's height (CardRow), content centred: the tile is the control.
        Column(Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = Dimens.tile).padding(horizontal = side, vertical = 8.dp), verticalArrangement = Arrangement.Center, content = content)
    }
    }
}

/** The name on a tile of a side list, over as many lines as it needs: cut, two systems could read the same. */
@Composable
fun TileName(text: String) = Text(breakable(text), style = MaterialTheme.typography.titleSmall)

/** The line under a [TileName], whole too. */
@Composable
fun TileLine(text: String, color: Color = Color.Unspecified, modifier: Modifier = Modifier) = Text(breakable(text), modifier, color, style = MaterialTheme.typography.bodySmall)

/** Android ends no line after a hyphen by itself, and a name longer than the tile ("Mupen64Plus-Next") would break inside a word. */
private fun breakable(name: String) = name.replace("-", "-\u200B")

/**
 * How many [ChoiceTile]s (at most [max]) fit side by side in [maxWidth] so the longest word of
 * [labels], set in [style], fits on one line: a label wraps at its spaces and slashes (or a zero-width space, after a
 * hyphen, where Android breaks no line by itself), never inside a word.
 */
@Composable
fun tilesPerRow(maxWidth: androidx.compose.ui.unit.Dp, labels: List<String>, style: androidx.compose.ui.text.TextStyle, max: Int, gap: androidx.compose.ui.unit.Dp = Dimens.focusGap, side: Dp = 16.dp): Int {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val word = labels.flatMap { it.split(' ', '/', '\u200B') }.maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: return max
    // The tile's padding on each side, plus a little for rounding.
    val need = with(androidx.compose.ui.platform.LocalDensity.current) { word.toDp() } + side * 2 + 2.dp
    return (max downTo 2).firstOrNull { n -> (maxWidth - gap * (n - 1)) / n >= need } ?: 1
}

/**
 * Buttons of equal width side by side, at most [max] a row and fewer when the longest word of
 * [labels] would not fit on one line (the same measure as [tilesPerRow]: AppButton's 16 dp padding
 * on each side), so a label wraps at its spaces, never inside a word. Give each button
 * `Modifier.weight(1f)`.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ButtonGroup(labels: List<String>, max: Int = 2, gap: androidx.compose.ui.unit.Dp = Dimens.focusGap, content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints {
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = tilesPerRow(maxWidth, labels, MaterialTheme.typography.labelLarge, max, gap),
            content = content,
        )
    }
}

/**
 * Buttons of equal width and height a row, two a row or one under 320 dp; an odd last one takes its row. Not a FlowRow with
 * fillMaxRowHeight: that takes the row's height from the label wrapped at every space.
 */
@Composable
fun ButtonRows(content: @Composable () -> Unit) = androidx.compose.ui.layout.Layout(content) { buttons, constraints ->
    val gap = Dimens.focusGap.roundToPx()
    val rows = buttons.chunked(if (constraints.maxWidth < 320.dp.roundToPx()) 1 else 2).map { row ->
        val width = (constraints.maxWidth - gap * (row.size - 1)) / row.size
        val height = row.maxOf { it.maxIntrinsicHeight(width) }
        row.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(width, height)) }
    }
    layout(constraints.maxWidth, (rows.sumOf { it[0].height + gap } - gap).coerceAtLeast(0)) {
        var y = 0
        rows.forEach { row ->
            row.forEachIndexed { i, b -> b.placeRelative(i * (b.width + gap), y) }
            y += row[0].height + gap
        }
    }
}

/**
 * Every button: at least 48 dp high. [primary] is filled; a card has at most one, the rest are
 * outlined. In a group, give each `Modifier.weight(1f)` in a FlowRow of two for equal widths.
 */
@Composable
fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, danger: Boolean = false, around: androidx.compose.ui.unit.Dp = 112.dp, side: androidx.compose.ui.unit.Dp = 16.dp) {
    val m = Modifier.focusRing().keepsFocus(enabled, around).then(modifier).heightIn(min = Dimens.control)
    val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = side, vertical = 8.dp)
    // A long label on a narrow button wraps, over as many lines as it needs, instead of losing its end.
    val label: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Text(text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    if (primary) androidx.compose.material3.Button(onClick, m, enabled, contentPadding = pad, content = label)
    else androidx.compose.material3.OutlinedButton(
        onClick, m, enabled, contentPadding = pad, content = label,
        colors = if (danger) androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        else androidx.compose.material3.ButtonDefaults.outlinedButtonColors(),
    )
}

/**
 * One in-place confirm for a button that loses something with no way back: the button only opens
 * it ([ask]); the action runs from [ConfirmBlock]'s own button. The card shows the block instead
 * of its button row while [open]. Kept in `remember`, so leaving the section closes it.
 */
class Confirm {
    var open by mutableStateOf(false)
        private set
    /** Focus goes back to the button that asked once the block closes without acting. */
    internal var refocus = false
    val origin = androidx.compose.ui.focus.FocusRequester()
    fun ask() { open = true }
    fun cancel() { open = false; refocus = true }
    fun confirm(action: () -> Unit) { open = false; action() }
}

@Composable
fun rememberConfirm() = remember { Confirm() }

/** How long a confirm's action button ignores a tap after the confirm opens (the family's rule, as PageGuard for keys). */
const val CONFIRM_TAP_GUARD_MS = 350L

/** The button that opens [c]'s confirm; it never runs the action itself. */
@Composable
fun ConfirmTrigger(c: Confirm, text: String, enabled: Boolean, modifier: Modifier = Modifier, primary: Boolean = false, danger: Boolean = false) {
    AppButton(text, c::ask, modifier.focusRequester(c.origin), primary = primary, enabled = enabled, danger = danger)
    LaunchedEffect(Unit) { if (c.refocus) { c.refocus = false; runCatching { c.origin.requestFocus() } } }
}

/**
 * The question (amber), what is lost (in full), then Cancel, focused, and the action
 * in the error colour; side by side when both labels fit on one line, else stacked. B cancels.
 * It sits in Setup's card rows, which measure intrinsic heights ([CardRow]): no subcomposition
 * here (BoxWithConstraints, [ButtonGroup]), or opening it crashes the app.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ConfirmBlock(
    c: Confirm, ask: String, detail: String, action: String, onConfirm: () -> Unit, danger: Boolean = true,
    /** In Cancel's place (label, action), with its focus: an answer that loses nothing. B still cancels. */
    first: Pair<String, () -> Unit>? = null,
    onCancel: () -> Unit = {},
) {
    androidx.activity.compose.BackHandler { c.cancel(); onCancel() }
    // The second tap of a double tap on the button that opened this lands where the action now is: it is ignored for
    // CONFIRM_TAP_GUARD_MS. Cancel and the first answer take a tap at once.
    val openedAt = remember { android.os.SystemClock.uptimeMillis() }
    val cancel = remember { androidx.compose.ui.focus.FocusRequester() }
    val whole = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    // The block and its answers, to know how far down the answers end.
    val placed = remember { arrayOfNulls<LayoutCoordinates>(2) }
    val list = LocalPageList.current
    val ring = with(LocalDensity.current) { FocusLook.REACH.dp.toPx() }
    // Opened by a tap, the focus request below is dropped (touch mode): the first pad press then
    // gives the page focus, and it must land on Cancel, not on the page's first control.
    val entry = LocalPageEntry.current
    androidx.compose.runtime.DisposableEffect(cancel) {
        entry.value = cancel
        openConfirms.intValue++
        // Opened in place, and closed with focus back on the button that asked: a click waits for a fresh press,
        // so a double A neither answers the question unread nor opens it again.
        PageGuard.changed()
        onDispose {
            // The page's own entry (its primary control) comes back, if it is still there.
            if (entry.value === cancel) entry.value = liveEntries.lastOrNull { it.first === entry }?.second
            openConfirms.intValue--
            PageGuard.changed()
        }
    }
    val cancelText = first?.first ?: stringResource(R.string.cancel)
    // The wider label on one line, with AppButton's 16 dp padding each side and a little for rounding.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val need = listOf(cancelText, action).maxOf { measurer.measure(it, style, softWrap = false).size.width } +
        with(LocalDensity.current) { 34.dp.roundToPx() }
    // The band: focus on either button keeps the question in view too. No D-pad move leaves an open confirm (to the rail and
    // the tabs neither); Up and Down at its ends scroll the page instead (dpadScroll), so a long question can be read. B cancels.
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(whole).onGloballyPositioned { placed[0] = it }.focusBand()
            .focusProperties { exit = { d -> if (d in CONFIRM_HELD) androidx.compose.ui.focus.FocusRequester.Cancel else androidx.compose.ui.focus.FocusRequester.Default } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarnLine(ask, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        // Two answers under a text taller than the page would open out of view, as a page with nothing to press: they go
        // above it then. The room is the screen less the page's header, the hint bar and the question.
        val room = with(LocalDensity.current) { (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 190).dp.roundToPx() }
        androidx.compose.ui.layout.Layout({
        // Whole: what the user is about to lose is never cut short.
        Text(detail, style = MaterialTheme.typography.bodyMedium)
        androidx.compose.ui.layout.Layout({
            AppButton(cancelText, first?.second ?: { c.cancel(); onCancel() }, Modifier.focusRequester(cancel))
            AppButton(action, { if (android.os.SystemClock.uptimeMillis() - openedAt >= CONFIRM_TAP_GUARD_MS) c.confirm(onConfirm) }, danger = danger)
        }, Modifier.fillMaxWidth().padding(top = Dimens.focusGap - 8.dp).onGloballyPositioned { placed[1] = it }) { buttons, constraints ->
            val gap = Dimens.focusGap.roundToPx()
            // Measured for its intrinsic size the width can be unbounded: then side by side at their need.
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 2 * need + gap
            val side = confirmSideBySide(width, need, gap)
            val cell = if (side) (width - gap) / 2 else width
            val placed = buttons.map { it.measure(androidx.compose.ui.unit.Constraints.fixedWidth(cell)) }
            val height = if (side) placed.maxOf { it.height } else placed.sumOf { it.height } + gap
            layout(width, height) {
                if (side) { placed[0].place(0, 0); placed[1].place(cell + gap, 0) }
                else { placed[0].place(0, 0); placed[1].place(0, placed[0].height + gap) }
            }
        }
        }) { parts, constraints ->
            val (text, answers) = parts.map { it.measure(constraints.copy(minHeight = 0)) }
            val above = first != null && text.height + 8.dp.roundToPx() + answers.height > room
            // Under the answers the text also clears their focus ring.
            val gap = (if (above) Dimens.focusGap else 8.dp).roundToPx()
            layout(maxOf(text.width, answers.width), text.height + gap + answers.height) {
                text.place(0, if (above) answers.height + gap else 0)
                answers.place(0, if (above) 0 else text.height + gap)
            }
        }
    }
    LaunchedEffect(Unit) {
        runCatching { cancel.requestFocus() }
        // After the focus move's own scroll and the band's (which stops at its reach): the whole question and its buttons, or,
        // with the answers too far down for the page, as much of the text above them as leaves them whole with their ring.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        val block = placed[0]?.takeIf { it.isAttached }
        val answers = placed[1]?.takeIf { it.isAttached }
        val pane = list.value?.layoutInfo?.viewportSize?.height ?: 0
        val end = if (block != null && answers != null) block.localBoundingBoxOf(answers, clipBounds = false).bottom + ring else 0f
        if (block != null && pane > 0 && end > pane) whole.bringIntoView(androidx.compose.ui.geometry.Rect(0f, end - pane, block.size.width.toFloat(), end))
        else whole.bringIntoView()
    }
}

/** The D-pad's moves an open confirm keeps inside it; any other exit (a focus request from code, a tap elsewhere) goes as usual. */
private val CONFIRM_HELD = setOf(
    androidx.compose.ui.focus.FocusDirection.Up, androidx.compose.ui.focus.FocusDirection.Down,
    androidx.compose.ui.focus.FocusDirection.Left, androidx.compose.ui.focus.FocusDirection.Right,
    androidx.compose.ui.focus.FocusDirection.Next, androidx.compose.ui.focus.FocusDirection.Previous,
)

/** Cancel and the action side by side when each half of [width] holds the wider label ([need]). */
fun confirmSideBySide(width: Int, need: Int, gap: Int) = (width - gap) / 2 >= need

/**
 * Every chip: 48 dp, stadium, centred label, [Dimens.focusGap] apart. One-choice groups give each
 * `weight(1f)` in a Row. The selected chip always shows a leading check besides its fill, so a row of
 * names reads as a choice. Focus never fills a chip: the ring shows it, and the label brightens.
 * A label too long for its line goes on to a second, or in large text a third, and the chip grows with it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppChip(selected: Boolean, onClick: () -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides com.brumeh.pocketbolts.ui.theme.ChipRipple) {
        androidx.compose.material3.FilterChip(
            selected, onClick,
            { Text(label, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
            Modifier.focusRing(24).then(modifier).heightIn(min = Dimens.control),
            enabled = enabled,
            leadingIcon = if (selected) ({ CheckMark() }) else null,
            shape = androidx.compose.foundation.shape.CircleShape,
            colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                labelColor = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            interactionSource = source,
        )
    }
}

/**
 * The width [label] takes whole, on one line, in an [AppChip], selected or not, so a chip keeps its size and place when
 * chosen: Material 3's filter chip (8 dp, the 18 dp check, the label padded 8 dp on each side, 8 dp: 50 dp) and 6 dp for rounding.
 */
@Composable
fun chipWidth(label: String): Dp {
    val width = androidx.compose.ui.text.rememberTextMeasurer().measure(label, MaterialTheme.typography.labelLarge, softWrap = false).size.width
    return with(LocalDensity.current) { width.toDp() } + 56.dp
}

/** The mark of a selected choice, on chips and option tiles alike. */
@Composable
fun CheckMark() = androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))

/** A row whose value changes with each press of A: no menu to open with a D-pad. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CycleRow(label: String, value: String, onClick: () -> Unit, enabled: Boolean = true) {
    // The name and the value on one line when both fit, else the value under the name: neither is squeezed.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.focusRing(12).fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = Dimens.control).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 12.dp))
        // Non-breaking spaces: the arrow wraps with the last word, never alone.
        Text("$value\u00A0\u00A0›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
    }
}

/**
 * A dark panel holding one group of controls. Down from its last control while its end is still
 * cut off by the screen first scrolls that end (text under the last control) into view, focus
 * staying; the next Down leaves the panel. Without it such text could only be read by touch.
 */
@OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reveal = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // More than the panel's own padding hidden: a last button just brought into view leaves a few dp under the edge.
    val slack = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    Column(
        modifier
            .bringIntoViewRequester(reveal)
            // A control near the top brings the card's title in with it.
            .focusBand()
            .onGloballyPositioned { placed[0] = it }
            .focusProperties {
                exit = { dir ->
                    val c = placed[0]?.takeIf { it.isAttached }
                    // Bounds in the window are clipped by the scrolling parent: a shorter bottom means the end is hidden.
                    val hidden = c != null && c.boundsInWindow().bottom < c.localToWindow(androidx.compose.ui.geometry.Offset(0f, c.size.height.toFloat())).y - slack
                    if (dir == androidx.compose.ui.focus.FocusDirection.Down && hidden) {
                        val h = c!!.size.height.toFloat()
                        scope.launch { reveal.bringIntoView(androidx.compose.ui.geometry.Rect(0f, h - 1f, c.size.width.toFloat(), h)) }
                        androidx.compose.ui.focus.FocusRequester.Cancel
                    } else androidx.compose.ui.focus.FocusRequester.Default
                }
            }
            .focusGroup()
            .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(Dimens.group),
        verticalArrangement = Arrangement.spacedBy(Dimens.gap),
    ) {
        content()
        if (actions != null) {
            // The actions are last and pinned to the bottom: a panel given its row's height puts the
            // free space above them. With the gaps around it this spacer leaves 16 dp at least, as
            // a focused button's ring and growth reach 12 dp out.
            Spacer(Modifier.weight(1f))
            // Stacked, never wrapping: a card row sizes its cards by intrinsic height, which counts a wrapping
            // row as one line, so a second button was clipped out of the card (not drawn, not reachable).
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) { actions() }
        }
    }
}

/**
 * One row of cards or tiles: [columns] cells of equal width, every one as tall as the tallest
 * ([cell] gets a modifier with weight and fillMaxHeight); a short last row keeps the column widths.
 * Rows measure intrinsic heights, so cells must not use subcomposition (BoxWithConstraints, lazy lists).
 */
@Composable
fun <T> CardRow(cells: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Dimens.focusGap)) {
        cells.forEach { cell(it, Modifier.weight(1f).fillMaxHeight()) }
        repeat(columns - cells.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** [items] as [CardRow]s of [columns], [Dimens.focusGap] apart. */
@Composable
fun <T> CardGrid(items: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) { items.chunked(columns.coerceAtLeast(1)).forEach { CardRow(it, columns, cell) } }
}

/** The same in a lazy list: one item per row. */
fun <T> LazyListScope.cardRows(items: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
    items(items.chunked(columns.coerceAtLeast(1))) { CardRow(it, columns, cell) }
}

/** How many cells of at least [minCell] fit in [width], [Dimens.focusGap] apart. */
fun columnsFor(width: Dp, minCell: Dp): Int = ((width + Dimens.focusGap) / (minCell + Dimens.focusGap)).toInt().coerceAtLeast(1)

/** The launcher icon, drawn from the same vector on the launcher's background colour. */
@Composable
fun AppMark(size: Dp = 72.dp) {
    Image(
        painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = Modifier.size(size).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.background),
    )
}

/** The entries each window's open page has now, with that window's own [LocalPageEntry], the last one in use ([PageEntry]). */
private val liveEntries = mutableListOf<Pair<Any, androidx.compose.ui.focus.FocusRequester>>()

/** How many [ConfirmBlock]s are open: one screen shows at a time, so one count for the app. */
private val openConfirms = androidx.compose.runtime.mutableIntStateOf(0)

/** A confirm is open somewhere on the page: its Cancel is the place for the focus. */
fun confirmOpen() = openConfirms.intValue > 0

/** The buttons that work on this screen, at its foot; while a confirm is open, B cancels it. */
@Composable
fun HintBar(text: String, modifier: Modifier = Modifier) {
    Text(
        if (openConfirms.intValue > 0) stringResource(R.string.ui_hint_confirm) else text,
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
    )
}

/**
 * Makes [requester] the page's entry while [on]: focus goes there on arrival, when the page takes
 * focus back, and when [on] turns true with nothing focused, instead of the first control. An open
 * confirm keeps its Cancel as the entry.
 */
@Composable
fun PageEntry(requester: androidx.compose.ui.focus.FocusRequester, on: Boolean = true) {
    val entry = LocalPageEntry.current
    val refocus = LocalRefocusPage.current
    androidx.compose.runtime.DisposableEffect(requester, on) {
        if (on) liveEntries += entry to requester
        if (on && openConfirms.intValue == 0) entry.value = requester
        // The page's own entry comes back, if it is still there: with none, a control that waits for its focus would see it
        // pass by the page's top; one that is gone can take no focus, and a D-pad move into the page would crash.
        onDispose {
            if (on) liveEntries -= entry to requester
            if (entry.value === requester) entry.value = liveEntries.lastOrNull { it.first === entry }?.second
        }
    }
    // Enabled after arrival (the page came in busy, every control disabled): nothing took focus then,
    // so the page takes it now. A no-op while anything on the page holds focus.
    LaunchedEffect(requester, on) {
        if (!on) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        refocus()
    }
}

enum class StateKind { IN_USE, OUR_PICK, CHANGED }

/**
 * A state beside a name, never in the accent (that is for actions, selection and focus): in use is
 * green with the check; our pick (star) and changed by you (pencil) are neutral.
 */
@Composable
fun StateTag(text: String, kind: StateKind, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelMedium) {
    val (icon, color) = when (kind) {
        StateKind.IN_USE -> androidx.compose.material.icons.Icons.Rounded.CheckCircle to com.brumeh.pocketbolts.ui.theme.OkColor
        StateKind.OUR_PICK -> androidx.compose.material.icons.Icons.Rounded.Star to MaterialTheme.colorScheme.onSurfaceVariant
        StateKind.CHANGED -> androidx.compose.material.icons.Icons.Rounded.Edit to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        androidx.compose.material3.Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = color)
        Text(text, style = style, color = color, maxLines = 1)
    }
}

/** Every amber warning: the warning icon, then [text] in amber beside it. */
@Composable
fun WarnLine(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    fontWeight: androidx.compose.ui.text.font.FontWeight? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Rounded.WarningAmber, contentDescription = null,
            modifier = Modifier.padding(top = 1.dp).size(18.dp), tint = com.brumeh.pocketbolts.ui.theme.WarnColor,
        )
        Text(text, style = style, fontWeight = fontWeight, color = com.brumeh.pocketbolts.ui.theme.WarnColor)
    }
}

/**
 * What an action needs at the moment it runs. FILES: all-files access, or a shell to grant it.
 * RA_CFG: RetroArch's retroarch.cfg, through the shell or the folder grant. MOVE: no Move my library
 * under way (it moves files and paths under Bolts' folders).
 */
enum class Need { SHELL, FILES, RA_CFG, RETROARCH, MOVE }

/**
 * Why an action that needs [needs] cannot run now, or null: the first missing one in the order
 * system access, then RetroArch opened once. Rechecked when the screen resumes and when the shell
 * comes or goes, so the action re-enables by itself. Show it in amber above the disabled action.
 */
@Composable
fun missing(vararg needs: Need): String? {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.brumeh.pocketbolts.PocketBoltsApp
    val status by app.shell.status.collectAsStateWithLifecycle()
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val resumed = lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val wantsRa = Need.RETROARCH in needs
    val granted by app.retroArch.folder.granted.collectAsStateWithLifecycle()
    // A grant can be revoked in Android's settings while the app is away.
    LaunchedEffect(resumed) { if (resumed) app.retroArch.folder.refresh() }
    var raOpened by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(status.hasShell, granted, resumed) {
        if (!wantsRa || !resumed) return@LaunchedEffect
        // Only a shell or the folder grant can see RetroArch's config; unknown is not a reason to block.
        raOpened = if (!status.hasShell && !granted) null else try {
            app.retroArch.probe().firstRunDone
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    val files = remember(status, resumed) { android.os.Environment.isExternalStorageManager() }
    val move by app.mover.state.collectAsStateWithLifecycle()
    return when {
        Need.SHELL in needs && !status.hasShell -> stringResource(com.brumeh.pocketbolts.R.string.emu_needs_access)
        Need.RA_CFG in needs && !status.hasShell && !granted -> stringResource(com.brumeh.pocketbolts.R.string.emu_needs_access)
        Need.FILES in needs && !files && !status.hasShell -> stringResource(com.brumeh.pocketbolts.R.string.emu_needs_access)
        wantsRa && raOpened == false -> stringResource(com.brumeh.pocketbolts.R.string.folders_needs_ra)
        Need.MOVE in needs && move.underWay -> stringResource(com.brumeh.pocketbolts.R.string.move_busy_reason)
        else -> null
    }
}

/**
 * The gate for an action that needs [needs]: the reason in amber, as [missing] gives it, and without a shell the offers
 * that stand in for Shizuku: RetroArch's folder (a folder grant) and, when it needs [Need.FILES], all-files access
 * (Android's page for it). Each offer leaves once its access is there; the reason then points at them. True while the
 * action must stay disabled. Allowed through the folder grant alone, an action that [writes] RetroArch's config gets the
 * close-your-game line.
 */
@Composable
fun gated(vararg needs: Need, writes: Boolean = true): Boolean {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.brumeh.pocketbolts.PocketBoltsApp
    val status by app.shell.status.collectAsStateWithLifecycle()
    val granted by app.retroArch.folder.granted.collectAsStateWithLifecycle()
    val reason = missing(*needs)
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val resumed = lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    // Read again on resume: it is given on Android's own page, away from the app.
    val files = remember(status, resumed) { android.os.Environment.isExternalStorageManager() }
    val offerFolder = Need.RA_CFG in needs && Need.SHELL !in needs && !status.hasShell && !granted
    val offerFiles = Need.FILES in needs && Need.SHELL !in needs && !status.hasShell && !files
    // The last offer leaving while it held focus (its access given on Android's page): the action takes it.
    // Kept through leaving the app, which drops focus too; only a D-pad move away from an offer clears it.
    var offerHeld by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val offers = offerFolder || offerFiles
    androidx.compose.runtime.SideEffect { if (!offers && offerHeld) { offerHeld = false; GateHandoff.give() } }
    // Not taken (the action is still off, busy or waiting for something else): dropped, or the next page's first button would take it.
    LaunchedEffect(offers) {
        if (offers) return@LaunchedEffect
        repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        GateHandoff.take()
    }
    // One of two left while one held focus: the other takes it.
    val folderFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val filesFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var both by remember { mutableStateOf(offerFolder && offerFiles) }
    LaunchedEffect(offerFolder, offerFiles) {
        val wasBoth = both
        both = offerFolder && offerFiles
        if (!wasBoth || both || !offerHeld) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { (if (offerFolder) folderFocus else filesFocus).requestFocus() }
    }
    val track = Modifier
        .onPreviewKeyEvent { e ->
            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key in listOf(
                    androidx.compose.ui.input.key.Key.DirectionUp, androidx.compose.ui.input.key.Key.DirectionDown,
                    androidx.compose.ui.input.key.Key.DirectionLeft, androidx.compose.ui.input.key.Key.DirectionRight,
                )
            ) leaving = true
            false
        }
        .onFocusChanged { if (it.hasFocus) { offerHeld = true; leaving = false } else if (leaving) { offerHeld = false; leaving = false } }
    if (reason == null) {
        // Through the folder grant alone Bolts writes RetroArch's config without seeing whether a game is open.
        // Only once the shell's status is known: drawn and dropped at start, it moved the page under the arrival focus.
        if (writes && Need.RA_CFG in needs && Need.SHELL !in needs && status.checked && !status.hasShell) {
            Text(stringResource(com.brumeh.pocketbolts.R.string.close_game_no_access), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return false
    }
    WarnLine(if (Need.FILES in needs && (offerFolder || offerFiles)) stringResource(com.brumeh.pocketbolts.R.string.gate_allow_below) else reason, Modifier.textStop())
    if (offerFolder) {
        var wrong by remember { mutableStateOf(false) }
        val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { tree ->
            // Cancelled, or the picker would not allow the folder: the Shizuku reason stays.
            if (tree != null) wrong = !app.retroArch.folder.take(tree)
        }
        AppButton(stringResource(com.brumeh.pocketbolts.R.string.ra_folder_allow), { pick.launch(com.brumeh.pocketbolts.retroarch.RaFolder.initialUri()) }, track.focusRequester(folderFocus))
        if (wrong) ErrorNote(com.brumeh.pocketbolts.Failure(com.brumeh.pocketbolts.R.string.ra_folder_wrong, com.brumeh.pocketbolts.R.string.ra_folder_wrong_hint))
    }
    if (offerFiles) {
        val context = androidx.compose.ui.platform.LocalContext.current
        AppButton(stringResource(com.brumeh.pocketbolts.R.string.files_access_allow), { openAllFilesAccess(context) }, track.focusRequester(filesFocus))
    }
    return true
}

/** Focus handed from a gate's last access button, which left with its access given, to the action it gated ([keepsFocus]). */
internal object GateHandoff {
    private var pending = false
    fun give() { pending = true }
    fun take() = pending.also { pending = false }
}

/** Android's all-files access page for this app, or the list of apps where a device has no page per app. */
private fun openAllFilesAccess(context: android.content.Context) {
    val own = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
    try {
        context.startActivity(own)
    } catch (_: android.content.ActivityNotFoundException) {
        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }
}
