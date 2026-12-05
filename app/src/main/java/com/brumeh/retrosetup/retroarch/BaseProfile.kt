package com.brumeh.retrosetup.retroarch

/**
 * The common RetroArch setup (from retro_arch_common_auto_config.sh). Hotkeys come with the
 * controller mapping (PadMapping.hotkeys), since their binds depend on the pad.
 */
object BaseProfile {
    val settings = linkedMapOf(
        "video_driver" to "vulkan",
        "video_scale_integer" to "true",
        "run_ahead_enabled" to "true",
        "run_ahead_frames" to "1",
        "run_ahead_secondary_instance" to "false",
        "rewind_enable" to "true",
        "rewind_granularity" to "15",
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
        "menu_driver" to "ozone",
    )
}
