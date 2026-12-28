package com.brumeh.pocketbolts.retroarch

import android.content.res.Resources
import com.brumeh.pocketbolts.R

/** The settings Bolts writes, by the names RetroArch's menu gives them, and their values as RetroArch shows them. */
object SettingNames {
    /** Each key Bolts writes and its name; a key without one is never asked about. */
    val NAMES: Map<String, Int> = mapOf(
        "video_driver" to R.string.setting_video_driver,
        "video_refresh_rate" to R.string.setting_video_refresh_rate,
        "run_ahead_enabled" to R.string.setting_run_ahead_enabled,
        "run_ahead_frames" to R.string.setting_run_ahead_frames,
        "run_ahead_secondary_instance" to R.string.setting_run_ahead_secondary_instance,
        "rewind_enable" to R.string.setting_rewind_enable,
        "rewind_granularity" to R.string.setting_rewind_granularity,
        "rewind_buffer_size" to R.string.setting_rewind_buffer_size,
        "video_frame_delay_auto" to R.string.setting_video_frame_delay_auto,
        "audio_latency" to R.string.setting_audio_latency,
        "audio_rewind_mute" to R.string.setting_audio_rewind_mute,
        "input_overlay_enable" to R.string.setting_input_overlay_enable,
        "sort_savefiles_by_content_enable" to R.string.setting_sort_savefiles_by_content_enable,
        "sort_savestates_by_content_enable" to R.string.setting_sort_savestates_by_content_enable,
        "savestate_auto_index" to R.string.setting_savestate_auto_index,
        "savestate_auto_load" to R.string.setting_savestate_auto_load,
        "savestate_auto_save" to R.string.setting_savestate_auto_save,
        "savestate_max_keep" to R.string.setting_savestate_max_keep,
        "quit_on_close_content" to R.string.setting_quit_on_close_content,
        "quit_press_twice" to R.string.setting_quit_press_twice,
        "menu_shader_pipeline" to R.string.setting_menu_shader_pipeline,
        "quick_menu_show_shaders" to R.string.setting_quick_menu_show_shaders,
        "video_shader_enable" to R.string.setting_video_shader_enable,
        "video_shader_preset_save_reference_enable" to R.string.setting_video_shader_preset_save_reference_enable,
        "auto_shaders_enable" to R.string.setting_auto_shaders_enable,
        "enable_device_vibration" to R.string.setting_enable_device_vibration,
        "swanstation_GPU_PGXPEnable" to R.string.setting_swanstation_gpu_pgxpenable,
        "dosbox_pure_mouse_input" to R.string.setting_dosbox_pure_mouse_input,
        "menu_driver" to R.string.setting_menu_driver,
        // Looks' own settings ([LooksSettings]), by the names its page gives them.
        LOOKS_COLOURS to R.string.setting_menu_colours,
        LOOKS_SHAPE to R.string.looks_shape,
        LOOKS_CROP to R.string.crop_overscan,
        LOOKS_GB to R.string.looks_gb,
    )

    const val LOOKS_SHAPE = "looks_shape"
    const val LOOKS_COLOURS = "looks_colours"
    const val LOOKS_CROP = "looks_crop"
    const val LOOKS_GB = "looks_gb"

    /** [value] of [key] as RetroArch's menu shows it: On or Off, a unit, a driver's or menu's name, else as it is. */
    fun value(res: Resources, key: String, value: String): String = when {
        value == "true" -> res.getString(R.string.value_on)
        value == "false" -> res.getString(R.string.value_off)
        key == "audio_latency" -> "$value ms"
        key == "video_driver" -> mapOf("vulkan" to "Vulkan", "gl" to "OpenGL", "glcore" to "OpenGL Core").getOrDefault(value, value)
        key == "menu_driver" -> com.brumeh.pocketbolts.looks.MenuDriver.entries.firstOrNull { it.id == value }?.label ?: value
        key == LOOKS_SHAPE -> com.brumeh.pocketbolts.looks.Aspect.entries.firstOrNull { it.name == value }?.let { res.getString(it.label) } ?: value
        key == LOOKS_GB -> com.brumeh.pocketbolts.looks.GbPalette.entries.firstOrNull { it.name == value }?.let { res.getString(it.label) } ?: value
        else -> value
    }

    /** One line of the question, with its cores: "Rewind (Gambatte): Off → On", "Run-ahead (Mesen, Snes9x and 9 more): Off → On". */
    fun line(res: Resources, l: KeepLines.Line): String {
        val name = res.getString(NAMES.getValue(l.key))
        val now = value(res, l.key, l.now)
        val new = value(res, l.key, l.new)
        if (l.cores.isEmpty()) return res.getString(R.string.settings_line, name, now, new)
        val cores = when (l.cores.size) {
            1 -> l.cores[0]
            2 -> l.cores.joinToString(", ")
            else -> res.getString(R.string.settings_cores_more, l.cores[0], l.cores[1], l.cores.size - 2)
        }
        return res.getString(R.string.settings_line_core, name, cores, now, new)
    }
}
