package com.brumeh.pocketbolts.controls

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Tier

/**
 * Per-system remaps for bodies without sticks. RetroArch loads `<remap dir>/<core>/<folder>.rmp`
 * for games in a folder of that name (configuration.c, config_load_remap); keys left out keep
 * their default. A RetroPad button can drive an analog direction: ids 16-23 are
 * RARCH_ANALOG_LEFT_X_PLUS… RIGHT_Y_MINUS (input_defines.h).
 *
 * No right stick needs nothing: Mupen64Plus-Next already gives the C-buttons with R2 held plus a
 * face button (A right, Y left, B down, X up; inputGetKeys_default).
 */
object Remaps {
    const val MARK = com.brumeh.pocketbolts.retroarch.Marks.MARK

    /** Games that move with the analog stick and still work with the D-pad standing in for it. */
    val DPAD_AS_STICK = listOf("n64", "psp")

    /** The D-pad drives the left stick (up = LEFT_Y_MINUS 19, down 18, left = LEFT_X_MINUS 17, right 16). */
    fun dpadAsLeftStick(): String = """
        $MARK
        input_player1_btn_up = "19"
        input_player1_btn_down = "18"
        input_player1_btn_left = "17"
        input_player1_btn_right = "16"
    """.trimIndent() + "\n"

    /** Remap files relative to the remap folder: our text, or null to take ours away. */
    fun files(leftStick: Boolean, tier: Tier): Map<String, String?> =
        Catalog.systems.filter { it.id in DPAD_AS_STICK }.flatMap { s ->
            s.cores(tier).map { c -> "${c.configDir}/${s.id}.rmp" to if (leftStick) null else dpadAsLeftStick() }
        }.toMap()
}
