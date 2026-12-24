package com.brumeh.pocketbolts.retroarch

/**
 * The common RetroArch setup (from retro_arch_common_auto_config.sh). Hotkeys come with the
 * controller mapping (PadMapping.hotkeys), since their binds depend on the pad. Run-ahead and
 * rewind are off here: each known core turns them on in its own override ([CoreTuning]), so a core
 * this app does not know never pays for them. Screen shape and menu are Looks' keys (Aspect.cfg,
 * MenuDriver.cfg): written here too, every rerun of the profile would undo the user's choice.
 */
/**
 * RetroArch's automatic state load, off in [BaseProfile]. Setup asks those who had it on from an older setup ([notice]);
 * a person who keeps it on ([KEEP]) has the key left alone by every later write of the profile and by imports ([respect]).
 */
object AutoLoad {
    const val KEY = "savestate_auto_load"

    /** Bolts' pref: the person chose to keep the automatic load on. */
    const val KEEP = "keep_auto_load"

    /** Setup's notice: Bolts did the Settings step, RetroArch's config loads the automatic state, and the person has not chosen to keep it. */
    fun notice(settingsDone: Boolean, cfg: Map<String, String>?, kept: Boolean) = settingsDone && !kept && cfg?.get(KEY)?.trim() == "true"

    /** [values] to write into retroarch.cfg, without the key when the person keeps the load on. */
    fun respect(values: Map<String, String>, kept: Boolean) = if (kept) values - KEY else values
}

object BaseProfile {
    val settings = linkedMapOf(
        "video_driver" to "vulkan",
        "run_ahead_enabled" to "false",
        "run_ahead_frames" to "1",
        "run_ahead_secondary_instance" to "false",
        "rewind_enable" to "false",
        // Android's default; stronger chips take less delay without crackle.
        "audio_latency" to "128",
        "audio_rewind_mute" to "true",
        "input_overlay_enable" to "false",
        "sort_savefiles_by_content_enable" to "true",
        "sort_savestates_by_content_enable" to "true",
        "savestate_auto_index" to "true",
        // Off: after a forced close the automatic state from the last clean close would bring back an older save,
        // and saving there writes over the newer one. The game opens at its title with its own save.
        "savestate_auto_load" to "false",
        "savestate_auto_save" to "true",
        "savestate_max_keep" to "10",
        "quit_on_close_content" to "1",
        "quit_press_twice" to "false",
        "menu_shader_pipeline" to "1",
        "quick_menu_show_shaders" to "true",
        "video_shader_enable" to "true",
        "video_shader_preset_save_reference_enable" to "true",
        "auto_shaders_enable" to "true",
        "enable_device_vibration" to "true",
    )

    fun forTier(tier: Tier): Map<String, String> = settings + ("audio_latency" to listOf("128", "96", "64", "64")[tier.ordinal])
}
