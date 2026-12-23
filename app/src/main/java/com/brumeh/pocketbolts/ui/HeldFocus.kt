package com.brumeh.pocketbolts.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/** Key presses the activity has seen (first downs, not repeats): a focus move asked by the app gives way once the user presses a key. */
object KeyPresses {
    @Volatile var count = 0
}

/**
 * A control that the app moves focus to after something changed (a run ended, a page came back, a
 * button went away). The page's own refocus, a control not laid out yet or one still disabled can
 * take or refuse focus in the first frames, so [take] asks again in every frame it does not hold,
 * for the whole window, and stops at the first key the user presses.
 *
 * Key the effect that calls [take] on a counter of events, never on a value the effect clears itself:
 * writing its own key cancels the effect at its next frame.
 */
class HeldFocus {
    val requester = FocusRequester()
    var focused = false
        private set
    val modifier: Modifier = Modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused }

    /** Asks for focus for [frames] frames; two frames after it holds (after the focus move's own scroll), [show] runs. */
    suspend fun take(frames: Int = 30, show: (suspend () -> Unit)? = null) {
        val presses = KeyPresses.count
        var held = 0
        repeat(frames) {
            withFrameNanos { }
            if (KeyPresses.count != presses) return
            if (focused) held++ else { held = 0; runCatching { requester.requestFocus() } }
            if (held == 2) show?.invoke()
        }
    }
}

@Composable
fun rememberHeldFocus() = remember { HeldFocus() }
