package com.brumeh.pocketbolts.controls

import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The saved Controls profile's binds, the hotkey button, the combos and the confirm button, as retroarch.cfg holds them. */
data class SavedHotkeys(val binds: Map<Role, Bind>, val hotkey: Bind?, val combos: Combos, val bottomConfirms: Boolean = true) {
    val hotkeyRole: Role? get() = Hotkeys.roleOf(hotkey, binds) ?: Role.SELECT.takeIf { hotkey == null }
}

object HotkeyStore {
    /** Null when there is no saved Controls profile for the pad (or nothing can be read). */
    suspend fun load(retroArch: RetroArch): SavedHotkeys? = runCatching {
        retroArch.grantOwnStorage()
        val profiles = withContext(Dispatchers.IO) { retroArch.ownAutoconfig().values }
        val pad = connectedPads().firstOrNull()
        val profile = profiles.firstOrNull { p ->
            pad != null && sameDevice(RetroArchCfg.merge("", mapOf("input_device" to pad.name, "input_vendor_id" to "${pad.vendorId}", "input_product_id" to "${pad.productId}")), p)
        } ?: profiles.singleOrNull() ?: return null
        parse(profile, runCatching { RetroArchCfg.parse(retroArch.readConfig()) }.getOrDefault(emptyMap()))
    }.getOrNull()

    /** [profile] is our autoconfig file's text, [cfg] retroarch.cfg's keys. */
    fun parse(profile: String, cfg: Map<String, String>): SavedHotkeys {
        val binds = Hotkeys.binds(profile)
        val hotkey = (cfg["input_enable_hotkey_btn"]?.takeIf { it != "nul" } ?: cfg["input_enable_hotkey_axis"]?.takeIf { it != "nul" })?.let(::Bind)
        return SavedHotkeys(binds, hotkey?.takeIf { it != binds[Role.SELECT] }, Hotkeys.fromCfg(cfg, binds), cfg["menu_swap_ok_cancel_buttons"] != "false")
    }
}
