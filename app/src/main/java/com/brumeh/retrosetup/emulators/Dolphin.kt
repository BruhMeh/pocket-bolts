package com.brumeh.retrosetup.emulators

import com.brumeh.retrosetup.retroarch.RetroArchCfg
import com.brumeh.retrosetup.retroarch.Tier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Dolphin (official builds). Its user folder is `Android/data/org.dolphinemu.dolphinemu/files`; the
 * INI files in `Config/` are mode 660 group ext_data_rw, so uid shell edits them without root, and
 * Dolphin keeps what is written there (measured: ShowFPS and InternalResolution took effect).
 * Game folders are SAF trees (`ISOPath0 = content://…`): only its own "Add Games" picker grants them.
 */
object Dolphin {
    /** Official update feed: the latest release with one artifact per platform. */
    const val FEED = "https://dolphin-emu.org/update/latest/beta/"
    const val CONFIG = "/storage/emulated/0/Android/data/org.dolphinemu.dolphinemu/files/Config"

    fun apkUrl(feedJson: String): String? =
        Json.parseToJsonElement(feedJson).jsonObject["artifacts"]?.jsonArray
            ?.map { it.jsonObject }
            ?.firstOrNull { it["system"]?.jsonPrimitive?.content == "Android" }
            ?.get("url")?.jsonPrimitive?.content

    /**
     * Vulkan everywhere; 2x on strong chips (Geist ran at 60 fps on the Pocket S), native elsewhere.
     * Shaders compile in the background with ubershaders; weak chips skip drawing until ready.
     * shortcut: MID and LOW are not measured yet.
     */
    fun recommended(tier: Tier): Map<String, Map<String, Map<String, String>>> = mapOf(
        // The handhelds have physical controls: no touch overlay.
        "Dolphin.ini" to mapOf("Core" to mapOf("GFXBackend" to "Vulkan"), "Android" to mapOf("ShowInputOverlay" to "False")),
        "GFX.ini" to mapOf(
            "Settings" to mapOf(
                "InternalResolution" to if (tier == Tier.HIGH) "2" else "1",
                "ShaderCompilationMode" to if (tier == Tier.LOW) "3" else "2",
                "WaitForShadersBeforeStarting" to "True",
            ),
        ),
    )

    /**
     * GameCube pad 1 from our RetroArch controller profile, by button position: GC A = bottom,
     * B = left, X = right, Y = top, Z = R1, L/R = the triggers. Without a left stick the D-pad
     * drives the main stick. Input names are Dolphin's Android ones (ControllerInterface/Android).
     */
    fun gcPad(autoconfig: String): Map<String, String> {
        val v = RetroArchCfg.parse(autoconfig)
        fun bind(key: String): String? = (v["input_${key}_btn"] ?: v["input_${key}_axis"])?.takeIf { it != "nul" }?.let(::control)
        val out = linkedMapOf<String, String>()
        fun put(name: String, key: String) { bind(key)?.let { out[name] = it } }
        put("Buttons/A", "b"); put("Buttons/B", "y"); put("Buttons/X", "a"); put("Buttons/Y", "x")
        put("Buttons/Z", "r"); put("Buttons/Start", "start")
        put("Triggers/L", "l2"); put("Triggers/R", "r2")
        // The analog half takes the trigger axis when the profile has one (pressure range).
        fun analog(key: String) = (v["input_${key}_axis"]?.takeIf { it != "nul" }?.let(::control)) ?: bind(key)
        analog("l2")?.let { out["Triggers/L-Analog"] = it }
        analog("r2")?.let { out["Triggers/R-Analog"] = it }
        val stick = v["input_l_y_minus_axis"] != null
        if (stick) {
            put("Main Stick/Up", "l_y_minus"); put("Main Stick/Down", "l_y_plus")
            put("Main Stick/Left", "l_x_minus"); put("Main Stick/Right", "l_x_plus")
            put("D-Pad/Up", "up"); put("D-Pad/Down", "down"); put("D-Pad/Left", "left"); put("D-Pad/Right", "right")
        } else {
            put("Main Stick/Up", "up"); put("Main Stick/Down", "down"); put("Main Stick/Left", "left"); put("Main Stick/Right", "right")
        }
        if (v["input_r_y_minus_axis"] != null) {
            put("C-Stick/Up", "r_y_minus"); put("C-Stick/Down", "r_y_plus")
            put("C-Stick/Left", "r_x_minus"); put("C-Stick/Right", "r_x_plus")
        }
        return out
    }

    /** A RetroArch Android bind ("96", "h0up", "+1") as a Dolphin Android control. */
    fun control(bind: String): String? {
        val name = when {
            bind.startsWith("h0") -> when (bind.removePrefix("h0")) {
                "up" -> "Axis 16-"; "down" -> "Axis 16+"; "left" -> "Axis 15-"; "right" -> "Axis 15+"; else -> null
            }
            bind.startsWith("+") || bind.startsWith("-") -> {
                // RetroArch's axis index back to the Android axis id (android_input.c order).
                val android = listOf(0, 1, 11, 14, 15, 16, 17, 18, 23, 22).getOrNull(bind.drop(1).toIntOrNull() ?: -1)
                android?.let { "Axis $it${bind[0]}" }
            }
            else -> KEYS[bind.toIntOrNull()]
        }
        return name?.let { "`$it`" }
    }

    /** Android keycodes Dolphin names (its KEYCODE_NAMES table) for the gamepad keys we bind. */
    private val KEYS = mapOf(
        19 to "Up", 20 to "Down", 21 to "Left", 22 to "Right",
        96 to "Button A", 97 to "Button B", 98 to "Button C", 99 to "Button X", 100 to "Button Y", 101 to "Button Z",
        102 to "Button L1", 103 to "Button R1", 104 to "Button L2", 105 to "Button R2", 106 to "Button L3", 107 to "Button R3",
        108 to "Start", 109 to "Select", 110 to "Mode",
    )
}

/**
 * Flycast (official GitHub releases). Its `emu.cfg` sits in `Android/data/com.flycast.emulator/files`
 * (mode 660, group ext_data_rw): uid shell edits it without root, like Dolphin's INI. Game folders
 * are SAF (`Dreamcast.ContentPath = content://…`), added with its own Add Game Folder. It boots games
 * with its HLE BIOS when there is none, and maps Android gamepads by itself (A = bottom button).
 */
object Flycast {
    const val CONFIG = "/storage/emulated/0/Android/data/com.flycast.emulator/files"

    /**
     * Vulkan (pvr.rend 4); internal resolution in lines: 1440 = 3x on strong chips (Crazy Taxi at
     * 60 fps on the Pocket S), 960 = 2x, 480 = native. The touch gamepad has no off switch: its
     * opacity is (100 - VirtualGamepadTransparency) %, so 100 hides it (core/ui/vgamepad.cpp).
     * shortcut: MID and LOW are not measured yet.
     */
    fun recommended(tier: Tier): Map<String, Map<String, Map<String, String>>> = mapOf(
        "emu.cfg" to mapOf(
            "config" to mapOf(
                "pvr.rend" to "4",
                "rend.Resolution" to when (tier) { Tier.HIGH -> "1440"; Tier.MID -> "960"; Tier.LOW -> "480" },
            ),
            "input" to mapOf("VirtualGamepadTransparency" to "100"),
        ),
    )
}

/** Dolphin-style INI: `[Section]` and `Key = Value`. Keys are set in place, missing ones appended to their section. */
object Ini {
    fun merge(text: String, values: Map<String, Map<String, String>>): String {
        val lines = text.lines().filter { it.isNotEmpty() }.toMutableList()
        for ((section, keys) in values) {
            var start = lines.indexOfFirst { it.trim() == "[$section]" }
            if (start < 0) { lines += "[$section]"; start = lines.lastIndex }
            for ((k, v) in keys) {
                val end = (start + 1 until lines.size).firstOrNull { lines[it].trimStart().startsWith("[") } ?: lines.size
                val at = (start + 1 until end).firstOrNull { lines[it].substringBefore('=').trim() == k }
                if (at != null) lines[at] = "$k = $v" else lines.add(end, "$k = $v")
            }
        }
        return lines.joinToString("\n") + "\n"
    }
}
