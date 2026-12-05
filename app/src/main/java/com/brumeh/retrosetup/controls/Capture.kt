package com.brumeh.retrosetup.controls

/** What a press did to the capture. */
enum class CaptureResult { RECORDED, DUPLICATE, IGNORED }

/**
 * Asks for [roles] one by one and records what each press sends: a keycode, a D-pad hat
 * direction or a trigger axis. Pure, fed by the activity's key and motion events.
 */
class Capture(val roles: List<Role>) {
    val binds = linkedMapOf<Role, Bind>()
    var index = 0
        private set

    val current: Role? get() = roles.getOrNull(index)
    val done get() = index >= roles.size

    /** Axes that went past the threshold and must come back before they count again. */
    private val held = mutableSetOf<Int>()

    fun onKey(keyCode: Int): CaptureResult = record(Bind.key(keyCode))

    fun onHat(x: Float, y: Float): CaptureResult {
        val dir = when {
            y < -0.5f -> "up"
            y > 0.5f -> "down"
            x < -0.5f -> "left"
            x > 0.5f -> "right"
            else -> return CaptureResult.IGNORED
        }
        return record(Bind.hat(dir))
    }

    /** Only triggers are taken from axes: sticks drift and would fill any step. */
    fun onAxis(androidAxis: Int, value: Float): CaptureResult {
        if (androidAxis !in TRIGGER_AXES) return CaptureResult.IGNORED
        if (value < RELEASE) held.remove(androidAxis)
        if (value < PRESS || androidAxis in held) return CaptureResult.IGNORED
        held += androidAxis
        if (current != Role.L2 && current != Role.R2) return CaptureResult.IGNORED
        return record(Bind.axis(Bind.raAxis(androidAxis)!!))
    }

    fun skip() {
        if (!done) index++
    }

    fun back() {
        if (index > 0) binds.remove(roles[--index])
    }

    private fun record(bind: Bind): CaptureResult {
        val role = current ?: return CaptureResult.IGNORED
        if (binds.any { (r, b) -> r != role && b == bind }) return CaptureResult.DUPLICATE
        binds[role] = bind
        index++
        return CaptureResult.RECORDED
    }

    companion object {
        /** LTRIGGER, RTRIGGER, GAS, BRAKE. */
        val TRIGGER_AXES = setOf(17, 18, 22, 23)
        private const val PRESS = 0.6f
        private const val RELEASE = 0.3f

        /** Stick clicks only make sense with sticks. */
        fun rolesFor(leftStick: Boolean, rightStick: Boolean) = Role.entries.filter {
            (it != Role.L3 || leftStick) && (it != Role.R3 || rightStick)
        }
    }
}
