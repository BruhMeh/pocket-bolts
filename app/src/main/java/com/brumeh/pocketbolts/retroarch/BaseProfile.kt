package com.brumeh.pocketbolts.retroarch

/**
 * The common RetroArch setup (from retro_arch_common_auto_config.sh). Hotkeys come with the
 * controller mapping (PadMapping.hotkeys), since their binds depend on the pad. Run-ahead and
 * rewind are off here: each known core turns them on in its own override ([CoreTuning]), so a core
 * this app does not know never pays for them. Screen shape and menu are Looks' keys (Aspect.cfg,
 * MenuDriver.cfg): written here too, every rerun of the profile would undo the user's choice.
 */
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
        "savestate_auto_load" to "true",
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
