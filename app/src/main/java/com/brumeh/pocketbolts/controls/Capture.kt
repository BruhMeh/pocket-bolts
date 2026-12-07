package com.brumeh.pocketbolts.controls

/** What a press did to the capture. */
enum class CaptureResult { RECORDED, DUPLICATE, IGNORED }

/**
 * Asks for [roles] one by one and records what each press sends: a keycode, a D-pad hat
 * direction, a trigger axis or a stick direction. Pure, fed by the activity's key and motion events.
 *
 * One physical press can send several things at once (AYANEO triggers: BUTTON_L2 and BRAKE, in
 * either order), so a new press only counts when everything is released.
 */
class Capture(roles: List<Role>) {
    val roles = roles.toMutableList()
    val binds = linkedMapOf<Role, Bind>()

    /**
     * Trigger axes that came with a trigger key in the same press (AYANEO: BUTTON_L2 and BRAKE):
     * kept next to the key for emulators with analog triggers (GameCube).
     */
    val analog = linkedMapOf<Role, Bind>()

    /** The role this press was recorded for, until everything is released. */
    private var pressRole: Role? = null
    var index = 0
        private set

    val current: Role? get() = roles.getOrNull(index)
    val done get() = index >= roles.size

    private val keysDown = mutableSetOf<Int>()
    /** Axes past the press threshold, until they come back near rest. */
    private val held = mutableSetOf<Int>()
    private var hatDown = false

    private val busy get() = keysDown.isNotEmpty() || held.isNotEmpty() || hatDown

    fun onKeyDown(keyCode: Int): CaptureResult {
        val wasBusy = busy
        keysDown += keyCode
        if (!wasBusy) return record(Bind.key(keyCode))
        // The axis came first this press (seen on the Pocket S R2): the key becomes the bind, the
        // axis its analog side. Emulators that cannot read BRAKE/GAS (Cemu) need the key.
        val r = pressRole
        val axis = r?.let { binds[it] }
        if (r != null && r.trigger && axis != null && axis.isAxis && binds.none { (o, b) -> o != r && b == Bind.key(keyCode) }) {
            binds[r] = Bind.key(keyCode)
            analog[r] = axis
        }
        return CaptureResult.IGNORED
    }

    fun onKeyUp(keyCode: Int) {
        keysDown -= keyCode
        settle()
    }

    fun onHat(x: Float, y: Float): CaptureResult {
        val dir = when {
            y < -0.5f -> "up"
            y > 0.5f -> "down"
            x < -0.5f -> "left"
            x > 0.5f -> "right"
            else -> null
        }
        if (dir == null) {
            hatDown = false
            settle()
            return CaptureResult.IGNORED
        }
        val wasBusy = busy
        hatDown = true
        return if (wasBusy) CaptureResult.IGNORED else record(Bind.hat(dir))
    }

    /**
     * Trigger axes only count on trigger steps and stick axes only on stick steps: a resting stick
     * drifts and would fill any other step.
     */
    fun onAxis(androidAxis: Int, value: Float): CaptureResult {
        val ra = Bind.raAxis(androidAxis) ?: return CaptureResult.IGNORED
        val magnitude = if (androidAxis in TRIGGER_AXES) value else kotlin.math.abs(value)
        if (magnitude < RELEASE && held.remove(androidAxis)) settle()
        if (magnitude < PRESS || androidAxis in held) return CaptureResult.IGNORED
        val wasBusy = busy
        held += androidAxis
        if (wasBusy) {
            val r = pressRole
            if (androidAxis in TRIGGER_AXES && r != null && r.trigger && binds[r]?.isAxis == false) analog.putIfAbsent(r, Bind.axis(ra))
            return CaptureResult.IGNORED
        }
        val role = current ?: return CaptureResult.IGNORED
        val fits = if (androidAxis in TRIGGER_AXES) role.trigger else role.stick
        if (!fits) return CaptureResult.IGNORED
        return record(Bind.axis(ra, positive = value > 0))
    }

    fun skip() {
        if (!done) index++
    }

    /** The device has no such stick ('l' or 'r'): its directions and click leave the list. */
    fun dropSide(side: Char) {
        index -= roles.take(index).count { it.side == side }
        roles.filter { it.side == side }.forEach { binds.remove(it) }
        roles.removeAll { it.side == side }
    }

    fun back() {
        if (index > 0) roles[--index].let { binds.remove(it); analog.remove(it) }
    }

    private fun settle() {
        if (!busy) pressRole = null
    }

    private fun record(bind: Bind): CaptureResult {
        val role = current ?: return CaptureResult.IGNORED
        if (binds.any { (r, b) -> r != role && b == bind }) return CaptureResult.DUPLICATE
        binds[role] = bind
        pressRole = role
        index++
        return CaptureResult.RECORDED
    }

    companion object {
        /** LTRIGGER, RTRIGGER, GAS, BRAKE. */
        val TRIGGER_AXES = setOf(17, 18, 22, 23)
        private const val PRESS = 0.6f
        private const val RELEASE = 0.3f

        /** Stick steps only for the sticks the pad has. */
        fun rolesFor(leftStick: Boolean, rightStick: Boolean) = Role.entries.filter {
            (it.side != 'l' || leftStick) && (it.side != 'r' || rightStick)
        }
    }
}
