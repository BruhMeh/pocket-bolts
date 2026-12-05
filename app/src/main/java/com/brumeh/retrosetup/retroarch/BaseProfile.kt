package com.brumeh.retrosetup.retroarch

/**
 * The common RetroArch setup (from retro_arch_common_auto_config.sh) plus the default hotkeys.
 * Hotkeys use RetroArch's Android key names; the hotkey button itself comes from the controls step.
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

    /**
     * Select as the hotkey: Start quits, Y opens the menu, D-pad up shows FPS, R1/L1 save/load a
     * state, R2 toggles fast-forward, L2 rewinds. On Android RetroArch's button numbers are Android
     * keycodes (KEYCODE_BUTTON_SELECT = 109…).
     * shortcut: assumes L2/R2 send keys (104/105); pads that report them only as axes need the
     * controls step to write `*_axis` binds instead.
     */
    val hotkeys = linkedMapOf(
        "input_enable_hotkey_btn" to "109",
        "input_exit_emulator_btn" to "108",
        "input_menu_toggle_btn" to "100",
        "input_fps_toggle_btn" to "h0up",
        "input_save_state_btn" to "103",
        "input_load_state_btn" to "102",
        "input_toggle_fast_forward_btn" to "105",
        "input_rewind_btn" to "104",
    )
}
