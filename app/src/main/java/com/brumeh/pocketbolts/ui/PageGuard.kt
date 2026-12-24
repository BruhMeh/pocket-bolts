package com.brumeh.pocketbolts.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.foundation.onFocusedBoundsChanged

/**
 * A page change and the focus it places, so a click key pressed too soon after it (the second A of a
 * double press) does not press the new page's first control.
 */
object PageGuard {
    /** How long a click waits after focus lands on the new page. */
    const val SETTLE_MS = 350L

    /** A page that places no focus: how long after the change a click waits; focus placed later than this is not waited for. */
    const val CAP_MS = 500L

    private var changedAt = Long.MIN_VALUE / 2
    private var placedAt: Long? = null

    fun changed(now: Long = SystemClock.uptimeMillis()) {
        changedAt = now
        placedAt = null
    }

    /** Focus moved on the page: counted while the change is fresh, the last one wins. */
    fun placed(now: Long = SystemClock.uptimeMillis()) {
        if (now - changedAt <= CAP_MS) placedAt = now
    }

    /** A D-pad move: once focus was on the new page, whoever moved has seen it, so the wait ends. */
    fun moved() {
        if (!seen(changedAt, placedAt)) return
        changedAt = Long.MIN_VALUE / 2
        placedAt = null
    }

    fun tooEarly(now: Long) = tooEarly(now, changedAt, placedAt)

    /** Whether focus landed on the page after its change at [changedAt] ([placedAt]: last placed, null: none yet). */
    fun seen(changedAt: Long, placedAt: Long?) = placedAt != null && placedAt >= changedAt

    /** Whether a click at [now] is too early after a page change at [changedAt], with focus last placed at [placedAt] (null: none yet). */
    fun tooEarly(now: Long, changedAt: Long, placedAt: Long?): Boolean =
        now < if (seen(changedAt, placedAt)) placedAt!! + SETTLE_MS else changedAt + CAP_MS
}

/**
 * The page shown changes with [key]: a click waits until focus has settled on it. Marked when the composition is applied,
 * not in a coroutine: that runs in a later main-thread message, after keys that waited while a slow page composed.
 */
@Composable
fun NewPage(key: Any?) = DisposableEffect(key) {
    PageGuard.changed()
    onDispose { }
}

/** On a page's container: focus landing on one of its controls. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.placesPageFocus(): Modifier = onFocusedBoundsChanged { if (it != null) PageGuard.placed() }
