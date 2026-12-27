package com.brumeh.pocketbolts.emulators

import com.brumeh.pocketbolts.retroarch.RetroArchCfg

/**
 * Cemu (the Android port with two-screen support). Its files are in
 * `Android/data/info.cemu.cemu/files` (mode 660, group ext_data_rw), so uid shell writes them.
 * It has no controller mapping of its own, and its touch overlay is off by default. The "show the
 * GamePad screen on the second display" switches are in its private DataStore (root only).
 */
object Cemu {
    const val FILES = "/storage/emulated/0/Android/data/info.cemu.cemu/files"
    const val APP_SETTINGS = "files/datastore/appSettings.json"

    /**
     * Release installed on two-screen bodies. Later ones only take a second display whose name
     * differs from the main one, and both Pocket DS panels are "Built-in Screen".
     * shortcut: pinned; move to the latest once the port accepts same-named displays.
     */
    const val DUAL_SCREEN_RELEASE = "0.3.1"

    /**
     * Release installed on one-screen bodies. The repository's latest release is now another app
     * under its own package (WatermelonU), which Android does not see as Cemu.
     */
    const val ONE_SCREEN_RELEASE = "0.5.2"

    /** The release tag installed on this body: every body is pinned, so Cemu has no newer version to offer. */
    fun release(dualScreen: Boolean) = if (dualScreen) DUAL_SCREEN_RELEASE else ONE_SCREEN_RELEASE

    /**
     * Wii U GamePad on player 1 from our RetroArch controller profile, by position: Wii U A =
     * right button, B = bottom, X = top, Y = left. [uuid] is the Android InputDevice descriptor,
     * which is how Cemu finds the pad. Button ids are Cemu's (VPADController::ButtonId); the
     * Android side uses keycodes for buttons and Cemu's axis ids (34..47) for the D-pad hat,
     * sticks and analog triggers. Without a left stick the D-pad drives it, as most games need it.
     */
    fun gamePadProfile(uuid: String, name: String, autoconfig: String): String {
        val v = RetroArchCfg.parse(autoconfig)
        fun key(role: String) = v["input_${role}_btn"]?.toIntOrNull()
        val leftStick = v["input_l_y_minus_axis"] != null
        val rightStick = v["input_r_y_minus_axis"] != null
        val map = linkedMapOf<Int, Int>()
        fun put(button: Int, androidId: Int?) { if (androidId != null) map[button] = androidId }
        put(1, key("a")); put(2, key("b")); put(3, key("x")); put(4, key("y"))
        put(5, key("l")); put(6, key("r"))
        // Cemu reads only LTRIGGER/RTRIGGER (RetroArch axes 6/7); AYANEO pads send BRAKE/GAS, so
        // there the trigger key is the one that works.
        put(7, if (v["input_l2_axis"] == "+6") AXIS_LT else key("l2"))
        put(8, if (v["input_r2_axis"] == "+7") AXIS_RT else key("r2"))
        put(9, key("start")); put(10, key("select"))
        if (leftStick) {
            put(11, HAT_UP); put(12, HAT_DOWN); put(13, HAT_LEFT); put(14, HAT_RIGHT)
            put(17, AXIS_LY_MINUS); put(18, AXIS_LY_PLUS); put(19, AXIS_LX_MINUS); put(20, AXIS_LX_PLUS)
        } else {
            put(17, HAT_UP); put(18, HAT_DOWN); put(19, HAT_LEFT); put(20, HAT_RIGHT)
        }
        put(15, key("l3")); put(16, key("r3"))
        if (rightStick) { put(21, AXIS_RY_MINUS); put(22, AXIS_RY_PLUS); put(23, AXIS_RX_MINUS); put(24, AXIS_RX_PLUS) }
        val entries = map.entries.joinToString("") { (m, b) -> "\t\t\t<entry>\n\t\t\t\t<mapping>$m</mapping>\n\t\t\t\t<button>$b</button>\n\t\t\t</entry>\n" }
        fun range(tag: String) = "\t\t<$tag>\n\t\t\t<deadzone>0.25</deadzone>\n\t\t\t<range>1</range>\n\t\t</$tag>\n"
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<emulated_controller>\n\t<type>Wii U GamePad</type>\n\t<toggle_display>0</toggle_display>\n" +
            "\t<controller>\n\t\t<api>Android</api>\n\t\t<uuid>$uuid</uuid>\n\t\t<display_name>${xml(name)}</display_name>\n" +
            range("axis") + range("rotation") + range("trigger") +
            "\t\t<mappings>\n$entries\t\t</mappings>\n\t</controller>\n</emulated_controller>\n"
    }

    /** GamePad screen shown, and on the second display (two-screen bodies). */
    fun dualScreen(json: String): String {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(json.ifBlank { "{}" }) as kotlinx.serialization.json.JsonObject
        val emu = (root["emulationSettings"] as? kotlinx.serialization.json.JsonObject).orEmpty()
        val on = kotlinx.serialization.json.JsonPrimitive(true)
        return kotlinx.serialization.json.JsonObject(
            root + ("emulationSettings" to kotlinx.serialization.json.JsonObject(emu + mapOf("isPadVisible" to on, "isPadOnExternalDisplay" to on))),
        ).toString()
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    // Cemu's Android axis ids, as Cemu itself saves them for an Xbox-style pad.
    private const val HAT_UP = 34
    private const val HAT_DOWN = 35
    private const val HAT_LEFT = 36
    private const val HAT_RIGHT = 37
    private const val AXIS_LX_PLUS = 38
    private const val AXIS_LY_PLUS = 39
    private const val AXIS_RX_PLUS = 40
    private const val AXIS_RY_PLUS = 41
    private const val AXIS_LT = 42
    private const val AXIS_RT = 43
    private const val AXIS_LX_MINUS = 44
    private const val AXIS_LY_MINUS = 45
    private const val AXIS_RX_MINUS = 46
    private const val AXIS_RY_MINUS = 47
}
