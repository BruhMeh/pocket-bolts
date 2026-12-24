package com.brumeh.pocketbolts.retroarch

/**
 * RetroArch's automatic state, load and save, off in [BaseProfile], never without asking: while RetroArch loads it now, or
 * the person keeps it on ([KEEP]), no write of the profile and no import touches the two keys ([respect]); Setup's notice
 * asks ([notice]), and only its Turn it off writes them.
 */
object AutoLoad {
    const val KEY = "savestate_auto_load"
    const val SAVE = "savestate_auto_save"

    /** Both keys: Turn it off writes them false, Keep it on leaves them alone. */
    val KEYS = setOf(KEY, SAVE)

    /** Bolts' pref: the person chose to keep the automatic load on. */
    const val KEEP = "keep_auto_load"

    /** Setup's notice: Bolts did the Settings step, RetroArch's config loads the automatic state, and the person has not chosen to keep it. */
    fun notice(settingsDone: Boolean, cfg: Map<String, String>?, kept: Boolean) = settingsDone && !kept && cfg?.get(KEY)?.trim() == "true"

    /** [values] to write into retroarch.cfg, without both keys while [cfg] (RetroArch's now) loads the automatic state or it is [kept]. */
    fun respect(values: Map<String, String>, kept: Boolean, cfg: Map<String, String>?) =
        if (kept || cfg?.get(KEY)?.trim() == "true") values - KEYS else values
}

/**
 * RetroArch's sorting of saves and states by game folder, on in [BaseProfile]. Turned on or off, RetroArch looks in another
 * subfolder (saves/<game folder>/<core>/ against saves/<core>/), so saves already there would seem gone. A key is written
 * only where the folder RetroArch uses now for that kind is empty; one that holds files, or cannot be listed, keeps the value
 * it has, on or off ([respect]). A folder key at "default" or empty is never paired with a written sort key: from a frontend
 * those saves sit beside the games in <core>/, and turning by game folder on would hide them there too.
 */
object SortKeys {
    /** Each sort key and the folder key it sorts. */
    val FOLDER = mapOf("sort_savefiles_by_content_enable" to "savefile_directory", "sort_savestates_by_content_enable" to "savestate_directory")

    /**
     * [values] without each sort key that would change the value in [cfg] (RetroArch's config now) while that kind's folder
     * holds files, cannot be listed ([count] null), or is "default" or unset. A config that cannot be read: both left alone.
     * The sort keys in [brings] (an import that copies files of that kind, laid out by the file's own value) always go through.
     */
    fun respect(values: Map<String, String>, cfg: Map<String, String>?, brings: Set<String> = emptySet(), count: (String) -> Int?): Map<String, String> =
        values.filterKeys { k ->
            val dirKey = FOLDER[k] ?: return@filterKeys true
            if (k in brings) return@filterKeys true
            if (cfg == null) return@filterKeys false
            if (cfg[k]?.trim() == values[k]) return@filterKeys true
            val v = cfg[dirKey]?.trim()?.trimEnd('/').orEmpty()
            v.isNotEmpty() && v != "default" && count(v) == 0
        }
}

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
        // Off: after a forced close the automatic state from the last clean close would bring back an older save,
        // and the newer save can then be replaced even without a new save (save memory in the state is written back to the
        // .srm every 10 s and on close). The game opens at its title with its own save.
        "savestate_auto_load" to "false",
        // Off too: with the load off, a clean close would write the title screen over the last automatic state, the only
        // progress of a game with no save of its own. The last one stays on disk.
        "savestate_auto_save" to "false",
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
