package com.brumeh.retrosetup.controls

/**
 * RetroPad buttons, asked by position so labels (Xbox vs Nintendo) never matter: RetroPad uses
 * SNES positions (B bottom, A right, Y left, X top).
 */
enum class Role(
    val label: String,
    val key: String,
    val side: Char? = null,
    /** Usual axis of a stick direction (X/Y left, Z/RZ right), used when the user skips it. */
    val defaultAxis: String? = null,
) {
    UP("D-pad up", "up"),
    DOWN("D-pad down", "down"),
    LEFT("D-pad left", "left"),
    RIGHT("D-pad right", "right"),
    SOUTH("Bottom face button", "b"),
    EAST("Right face button", "a"),
    WEST("Left face button", "y"),
    NORTH("Top face button", "x"),
    L1("L1 (left shoulder)", "l"),
    R1("R1 (right shoulder)", "r"),
    L2("L2 (left trigger)", "l2"),
    R2("R2 (right trigger)", "r2"),
    LS_UP("Left stick up", "l_y_minus", 'l', "-1"),
    LS_DOWN("Left stick down", "l_y_plus", 'l', "+1"),
    LS_LEFT("Left stick left", "l_x_minus", 'l', "-0"),
    LS_RIGHT("Left stick right", "l_x_plus", 'l', "+0"),
    L3("Left stick click", "l3", 'l'),
    RS_UP("Right stick up", "r_y_minus", 'r', "-3"),
    RS_DOWN("Right stick down", "r_y_plus", 'r', "+3"),
    RS_LEFT("Right stick left", "r_x_minus", 'r', "-2"),
    RS_RIGHT("Right stick right", "r_x_plus", 'r', "+2"),
    R3("Right stick click", "r3", 'r'),
    SELECT("Select / View", "select"),
    START("Start / Menu", "start");

    val trigger get() = this == L2 || this == R2
    /** A stick direction (not its click). */
    val stick get() = side != null && this != L3 && this != R3
}

/**
 * A RetroArch bind on Android: a keycode ("96"), a hat direction ("h0up") or an axis ("+9").
 * Axis numbers follow RetroArch's android_input axes[]: 0 X, 1 Y, 2 Z, 3 RZ, 6 LTRIGGER,
 * 7 RTRIGGER, 8 BRAKE, 9 GAS.
 */
data class Bind(val value: String) {
    val isAxis get() = value.startsWith("+") || value.startsWith("-")

    companion object {
        fun key(keyCode: Int) = Bind("$keyCode")
        fun hat(dir: String) = Bind("h0$dir")
        fun axis(index: Int, positive: Boolean = true) = Bind((if (positive) "+" else "-") + index)

        /** Android MotionEvent axis id → RetroArch axis index, null when RetroArch ignores it. */
        fun raAxis(androidAxis: Int): Int? = when (androidAxis) {
            0 -> 0; 1 -> 1; 11 -> 2; 14 -> 3; 17 -> 6; 18 -> 7; 23 -> 8; 22 -> 9
            else -> null
        }
    }
}

data class PadMapping(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val binds: Map<Role, Bind>,
    val leftStick: Boolean,
    val rightStick: Boolean,
    /** The button held for hotkeys; null = Select. */
    val hotkey: Bind? = null,
    /** Xbox-style labels: the bottom button confirms in RetroArch's menu. */
    val bottomConfirms: Boolean = true,
) {
    /** RetroArch autoconfig file for this pad (written to joypad_autoconfig_dir/android/). */
    fun autoconfig(): String = buildString {
        appendLine("# Made by RetroSetup")
        appendLine("input_driver = \"android\"")
        appendLine("input_device = \"$deviceName\"")
        appendLine("input_vendor_id = \"$vendorId\"")
        appendLine("input_product_id = \"$productId\"")
        for ((role, bind) in binds) {
            appendLine("input_${role.key}_${if (bind.isAxis) "axis" else "btn"} = \"${bind.value}\"")
        }
        // Stick directions the user skipped get the usual axes.
        for (role in Role.entries) {
            val has = (role.side == 'l' && leftStick) || (role.side == 'r' && rightStick)
            if (role.defaultAxis != null && has && role !in binds) appendLine("input_${role.key}_axis = \"${role.defaultAxis}\"")
        }
    }

    /**
     * retroarch.cfg hotkeys: hotkey + Start quits, + top button opens the menu, + D-pad up shows
     * FPS, + R1/L1 save/load a state, + R2 toggles fast-forward, + L2 rewinds.
     */
    fun hotkeys(): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun put(name: String, bind: Bind?) {
            if (bind == null) return
            out["${name}_btn"] = if (bind.isAxis) "nul" else bind.value
            out["${name}_axis"] = if (bind.isAxis) bind.value else "nul"
        }
        put("input_enable_hotkey", hotkey ?: binds[Role.SELECT])
        put("input_exit_emulator", binds[Role.START])
        put("input_menu_toggle", binds[Role.NORTH])
        put("input_fps_toggle", binds[Role.UP])
        put("input_save_state", binds[Role.R1])
        put("input_load_state", binds[Role.L1])
        put("input_toggle_fast_forward", binds[Role.R2])
        put("input_rewind", binds[Role.L2])
        out["menu_swap_ok_cancel_buttons"] = if (bottomConfirms) "true" else "false"
        return out
    }

    /** File name RetroArch shows nowhere; only has to be unique and safe. */
    fun fileName() = "RetroSetup_" + deviceName.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_') + ".cfg"
}

/** Matches an official autoconfig file to [mapping]'s pad, so ours is the only one that fits it. */
fun sameDevice(cfgText: String, mapping: PadMapping): Boolean = sameDevice(cfgText, mapping.autoconfig())

/** Whether two autoconfig files describe the same pad (same ids or same name). */
fun sameDevice(cfgText: String, ours: String): Boolean {
    val v = com.brumeh.retrosetup.retroarch.RetroArchCfg.parse(cfgText)
    val o = com.brumeh.retrosetup.retroarch.RetroArchCfg.parse(ours)
    val sameIds = o["input_vendor_id"] != null && v["input_vendor_id"] == o["input_vendor_id"] && v["input_product_id"] == o["input_product_id"]
    return sameIds || (o["input_device"] != null && v["input_device"] == o["input_device"])
}
