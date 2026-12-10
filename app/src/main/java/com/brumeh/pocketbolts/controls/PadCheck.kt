package com.brumeh.pocketbolts.controls

import android.view.KeyEvent

/**
 * A recognised model's pad wiring, taken from real presses: the profile Bolts writes for it when
 * the two-press check matches. [confirmed]: the same layout was read on two or more units; only
 * those are offered in release builds (a wrong layout is worse than none).
 */
data class PadLayout(
    /** devices.json profile id. */
    val model: String,
    val confirmed: Boolean,
    /** The pad as Android reports it on that model, for the check to apply. */
    val device: String,
    val vendorId: Int,
    val productId: Int,
    val binds: Map<Role, Bind>,
    val analog: Map<Role, Bind> = emptyMap(),
) {
    val bottom get() = binds.getValue(Role.SOUTH).value.toInt()
    val top get() = binds.getValue(Role.NORTH).value.toInt()

    /** The profile for [pad] (its sticks), tagged as set automatically for [model]. Hotkey: Select. */
    fun mapping(pad: Pad) = PadMapping(
        device, vendorId, productId,
        binds.filterKeys { r -> r.side == null || (r.side == 'l' && pad.leftStick) || (r.side == 'r' && pad.rightStick) },
        pad.leftStick, pad.rightStick, analog = analog, model = model, auto = true,
    )
}

object PadLayouts {
    /** Setup pref: the model id whose layout the check wrote; cleared when the user saves in Controls. */
    const val KEY_AUTO = "pad_auto"

    /** The model's name as the app shows it: without the brand ("Pocket S", "Pocket Block"). */
    fun shortName(name: String) = name.removePrefix("AYANEO ").removePrefix("Konkr ")

    private val dpadHat = mapOf(Role.UP to Bind.hat("up"), Role.DOWN to Bind.hat("down"), Role.LEFT to Bind.hat("left"), Role.RIGHT to Bind.hat("right"))
    private val sticks = mapOf(
        Role.LS_UP to Bind.axis(1, false), Role.LS_DOWN to Bind.axis(1), Role.LS_LEFT to Bind.axis(0, false), Role.LS_RIGHT to Bind.axis(0),
        Role.RS_UP to Bind.axis(3, false), Role.RS_DOWN to Bind.axis(3), Role.RS_LEFT to Bind.axis(2, false), Role.RS_RIGHT to Bind.axis(2),
    )

    val all: List<PadLayout> = listOf(
        // Pocket Air Mini: Controls capture by real presses on one unit (2026-12-07). A second unit is needed.
        PadLayout(
            "pocket_air_mini", confirmed = false, "AYANEO Controller", 16385, 1064,
            dpadHat + sticks + mapOf(
                Role.SOUTH to Bind.key(97), Role.EAST to Bind.key(96), Role.WEST to Bind.key(100), Role.NORTH to Bind.key(99),
                Role.L1 to Bind.key(102), Role.R1 to Bind.key(103), Role.L2 to Bind.key(104), Role.R2 to Bind.key(105),
                Role.L3 to Bind.key(106), Role.R3 to Bind.key(107), Role.SELECT to Bind.key(109), Role.START to Bind.key(108),
            ),
            analog = mapOf(Role.L2 to Bind.axis(8), Role.R2 to Bind.axis(9)),
        ),
    )

    /** Layouts the check can pick from on [model] with [pad] connected: same model, same pad name and ids. */
    fun candidates(model: String?, pad: Pad?, withUnconfirmed: Boolean, from: List<PadLayout> = all): List<PadLayout> =
        if (model == null || pad == null) emptyList()
        else from.filter { it.model == model && (it.confirmed || withUnconfirmed) && it.device == pad.name && it.vendorId == pad.vendorId && it.productId == pad.productId }
}

/**
 * "Press the bottom button, then the top one": two face-button presses pick one of [layouts].
 * Start skips; a press that is no face button (D-pad, shoulder, trigger, stick, Select) is wrong, and
 * the third wrong one ends it as no match. A face button that is not the expected one is still a
 * press: the pair then matches no layout. The UI ends it on a 20 s timeout per press.
 */
class PadCheck(private val layouts: List<PadLayout>) {
    sealed interface Outcome {
        data class Matched(val layout: PadLayout) : Outcome
        data object NoMatch : Outcome
        data object Skipped : Outcome
        data object TimedOut : Outcome
    }

    enum class Feedback { NONE, NEXT, WRONG, DONE }

    /** 0: asking for the bottom button, 1: the top one. */
    var step = 0
        private set
    var outcome: Outcome? = null
        private set
    private var bottom: Int? = null
    private var wrong = 0

    /** A key press (down, not a repeat). */
    fun onKey(keyCode: Int): Feedback {
        if (outcome != null) return Feedback.NONE
        if (keyCode == KeyEvent.KEYCODE_BUTTON_START) return end(Outcome.Skipped)
        if (keyCode !in FACE) return onWrong()
        if (step == 0) {
            bottom = keyCode
            step = 1
            return Feedback.NEXT
        }
        // The same button again counts once.
        if (keyCode == bottom) return Feedback.NONE
        return end(layouts.firstOrNull { it.bottom == bottom && it.top == keyCode }?.let { Outcome.Matched(it) } ?: Outcome.NoMatch)
    }

    /** A D-pad, stick or trigger movement away from rest. */
    fun onWrong(): Feedback {
        if (outcome != null) return Feedback.NONE
        return if (++wrong >= 3) end(Outcome.NoMatch) else Feedback.WRONG
    }

    fun timeOut() { if (outcome == null) outcome = Outcome.TimedOut }

    fun skip() { if (outcome == null) outcome = Outcome.Skipped }

    private fun end(o: Outcome): Feedback {
        outcome = o
        return Feedback.DONE
    }

    private companion object {
        /** A, B, C, X, Y, Z: the face buttons, whatever their labels. */
        val FACE = setOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_C,
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_Z,
        )
    }
}
