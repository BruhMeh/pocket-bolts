package com.brumeh.pocketbolts.retroarch

import com.brumeh.pocketbolts.controls.Pad

/**
 * Player 1 reserved for the built-in pad, as Preferred: a button set to Back reaches RetroArch as a second device
 * ("Virtual"), and pressed first it would take port 1 and the pad's hotkeys with it. Preferred, not Reserved: after a
 * controller-mode switch the name no longer matches, and Reserved would then keep player 1 from the pad. Written with the
 * profile; never part of a backup (no Backup section has these keys); Restore takes them away with the rest.
 */
object PadReservation {
    const val TYPE = "input_player1_device_reservation_type"
    const val DEVICE = "input_player1_reserved_device"

    /**
     * The built-in pad among [pads] on a handheld Bolts knows ([recognized]): the one named "AYANEO Controller", or, in Xbox
     * mode (and on the KPA), the one pad there with the Xbox 360 ids. Null when there is none or it can't be told which.
     */
    fun builtIn(recognized: Boolean, pads: List<Pad>): Pad? {
        if (!recognized) return null
        val named = pads.filter { it.name == "AYANEO Controller" }
        if (named.isNotEmpty()) return named.singleOrNull()
        return pads.singleOrNull()?.takeIf { it.vendorId == 0x045e && it.productId == 0x028e }
    }

    /** How RetroArch names a device it reserves: "vvvv:pppp Name". */
    fun name(pad: Pad) = "%04x:%04x %s".format(pad.vendorId, pad.productId, pad.name)

    /**
     * The two keys to write for [pad] (null: none), with retroarch.cfg [cfg] now and what Bolts last wrote into it
     * [recorded]. A reservation there that Bolts didn't write (a type other than 0, or a device named) is the person's:
     * nothing is written. Bolts' own follows the pad in use.
     */
    fun values(pad: Pad?, cfg: Map<String, String>, recorded: Map<String, String>): Map<String, String> {
        pad ?: return emptyMap()
        val type = cfg[TYPE]?.trim().orEmpty()
        val device = cfg[DEVICE]?.trim().orEmpty()
        val there = (type.isNotEmpty() && type != "0") || device.isNotEmpty()
        val ours = type == recorded[TYPE]?.trim() && device == recorded[DEVICE]?.trim()
        if (there && !ours) return emptyMap()
        return mapOf(TYPE to "1", DEVICE to name(pad))
    }
}
