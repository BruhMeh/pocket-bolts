package com.brumeh.retrosetup.emulators

import com.brumeh.retrosetup.retroarch.RetroArchCfg
import com.brumeh.retrosetup.retroarch.Tier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Eden (Switch). Releases come from its own Forgejo; the Android APKs are the standard build, a
 * "Genshin spoof" build and a legacy build with another package name. Its settings are a Qt-style
 * `config.ini` in `Android/data/dev.eden.eden_emulator/files/config` (group ext_data_rw: uid shell
 * edits it). Every key has a `key\default` twin that must be false, or the stored value is ignored.
 */
object Eden {
    const val FEED = "https://git.eden-emu.dev/api/v1/repos/eden-emu/eden/releases/latest"
    const val CONFIG = "/storage/emulated/0/Android/data/dev.eden.eden_emulator/files/config/config.ini"

    fun apkUrl(feedJson: String): String? =
        Json.parseToJsonElement(feedJson).jsonObject["assets"]?.jsonArray?.map { it.jsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith("-standard.apk") == true }
            ?.get("browser_download_url")?.jsonPrimitive?.content

    /**
     * Vulkan; on strong chips docked mode at 1.5x as the Pocket DS owner runs it, 1x handheld on
     * mid chips, 0.75x on weak ones (ResolutionSetup: 1 = 3/4x, 2 = 1x, 3 = 3/2x). Touch overlay off.
     * shortcut: MID and LOW are not measured yet.
     */
    fun recommended(tier: Tier): Map<String, Map<String, String>> = mapOf(
        "Renderer" to qt(
            "backend" to "1",
            "resolution_setup" to when (tier) { Tier.HIGH -> "3"; Tier.MID -> "2"; Tier.LOW -> "1" },
        ),
        "System" to qt("use_docked_mode" to if (tier == Tier.HIGH) "1" else "0"),
        "Overlay" to qt("show_input_overlay" to "false"),
    )

    /**
     * Player 1 as a Pro Controller from our RetroArch controller profile, by position: Switch A =
     * right button, B = bottom, X = top, Y = left. Eden finds the pad by vendor and product id.
     * shortcut: without a left stick it stays unbound (Eden's analog_from_button would cover it).
     */
    fun player1(vendorId: Int, productId: Int, name: String, autoconfig: String): Map<String, String> {
        val v = RetroArchCfg.parse(autoconfig)
        val head = "engine:android,port:0,guid:%016x%016x".format(productId, vendorId)
        val display = "display:$name 0"
        fun bind(role: String): String? {
            val b = (v["input_${role}_btn"] ?: v["input_${role}_axis"])?.takeIf { it != "nul" } ?: return null
            val body = when {
                b.startsWith("h0") -> when (b.removePrefix("h0")) {
                    "up" -> "axis:16,threshold:0.5,invert:-"; "down" -> "axis:16,threshold:0.5,invert:+"
                    "left" -> "axis:15,threshold:0.5,invert:-"; "right" -> "axis:15,threshold:0.5,invert:+"
                    else -> return null
                }
                b.startsWith("+") || b.startsWith("-") -> "axis:${androidAxis(b) ?: return null},threshold:0.5,invert:${b[0]}"
                else -> "button:${b.toIntOrNull() ?: return null}"
            }
            return "\"$head,$body,$display\""
        }
        fun stick(side: String): String? {
            val x = v["input_${side}_x_plus_axis"]?.let(::androidAxis) ?: return null
            val y = v["input_${side}_y_plus_axis"]?.let(::androidAxis) ?: return null
            return "\"$head,axis_x:$x,axis_y:$y,offset_x:0,offset_y:0,invert_x:+,invert_y:-,$display\""
        }
        val out = linkedMapOf<String, String>()
        fun put(key: String, value: String?) { if (value != null) out["player_0_$key"] = value }
        put("button_a", bind("a")); put("button_b", bind("b")); put("button_x", bind("x")); put("button_y", bind("y"))
        put("button_l", bind("l")); put("button_r", bind("r")); put("button_zl", bind("l2")); put("button_zr", bind("r2"))
        put("button_lstick", bind("l3")); put("button_rstick", bind("r3"))
        put("button_plus", bind("start")); put("button_minus", bind("select"))
        put("button_dup", bind("up")); put("button_ddown", bind("down")); put("button_dleft", bind("left")); put("button_dright", bind("right"))
        put("lstick", stick("l")); put("rstick", stick("r"))
        return qt(*out.toList().toTypedArray())
    }

    /** RetroArch's axis index ("+6") as the Android axis id (android_input.c order). */
    private fun androidAxis(bind: String): Int? =
        listOf(0, 1, 11, 14, 15, 16, 17, 18, 23, 22).getOrNull(bind.drop(1).toIntOrNull() ?: -1)

    /** Each value with its `\default=false` twin, so Eden uses it. */
    private fun qt(vararg pairs: Pair<String, String>): Map<String, String> =
        pairs.flatMap { (k, v) -> listOf("$k\\default" to "false", k to v) }.toMap()
}
