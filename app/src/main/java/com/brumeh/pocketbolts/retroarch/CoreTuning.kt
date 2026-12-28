package com.brumeh.pocketbolts.retroarch

/**
 * Run-ahead, rewind and frame delay per core, by how heavy the core is and how strong the chip is.
 * Written as per-core override files, so the base profile no longer forces run-ahead and rewind on
 * every core. Starting values from the libretro docs and sources; device measurements replace them
 * here, in [table], and nowhere else.
 */
object CoreTuning {
    /** How a core can take run-ahead and rewind (its libretro savestate support) and what it costs. */
    enum class CoreClass {
        /** Light deterministic: 8-bit and small handhelds. */
        LIGHT,
        /** Medium deterministic: 16-bit, GBA, FBNeo, Beetle PSX software. */
        MEDIUM,
        /** PCSX ReARMed: heavy, but cheap enough for run-ahead and rewind on strong chips. */
        HEAVY_ARM,
        /** Beetle PSX HW, current MAME: heavy; only rewind, on the strongest chips. */
        HEAVY,
        /** Savestates but no run-ahead (N64, DS): rewind on the strongest chips. */
        SERIALIZED_REWIND,
        /** Savestates but no run-ahead, state size not measured (Dreamcast, PSP, bsnes, Lynx, RACE). */
        SERIALIZED,
        /** Basic savestates only: neither. */
        BASIC,
    }

    /** One tier's values for one class. [rewind]: granularity (frames per step) to buffer size in MiB, or off. */
    data class Tuning(val runAhead: Boolean, val rewind: Pair<Int, Int>?, val frameDelayAuto: Boolean = false)

    private val off = Tuning(runAhead = false, rewind = null)

    /** RetroArch keeps rewind_buffer_size in bytes (its menu shows MB): 20 MiB is "20971520". */
    private const val MIB = 1_048_576L

    /** Per class, one entry per [Tier] in order. */
    val table: Map<CoreClass, List<Tuning>> = mapOf(
        CoreClass.LIGHT to listOf(Tuning(true, 15 to 20), Tuning(true, 15 to 20), Tuning(true, 8 to 32, true), Tuning(true, 4 to 32, true)),
        CoreClass.MEDIUM to listOf(off, Tuning(true, 15 to 20), Tuning(true, 8 to 32, true), Tuning(true, 6 to 32, true)),
        CoreClass.HEAVY_ARM to listOf(off, off, Tuning(true, 15 to 32), Tuning(true, 15 to 32)),
        CoreClass.HEAVY to listOf(off, off, off, Tuning(false, 15 to 32)),
        CoreClass.SERIALIZED_REWIND to listOf(off, off, off, Tuning(false, 15 to 32)),
        CoreClass.SERIALIZED to listOf(off, off, off, off),
        CoreClass.BASIC to listOf(off, off, off, off),
    )

    /** Every catalog core's class, by library (buildbot) name. */
    val classes: Map<String, CoreClass> = buildMap {
        fun put(c: CoreClass, vararg libs: String) = libs.forEach { put(it, c) }
        put(CoreClass.LIGHT, "mesen", "fceumm", "nestopia", "sameboy", "gambatte", "mednafen_pce_fast", "mednafen_pce", "stella", "mednafen_ngp", "mednafen_wswan", "mednafen_vb")
        put(CoreClass.MEDIUM, "snes9x", "snes9x2010", "genesis_plus_gx", "picodrive", "mgba", "gpsp", "vba_next", "fbneo", "mednafen_psx")
        put(CoreClass.HEAVY_ARM, "pcsx_rearmed")
        put(CoreClass.HEAVY, "mednafen_psx_hw", "mamearcade")
        put(CoreClass.SERIALIZED_REWIND, "mupen64plus_next_gles3", "parallel_n64", "melondsds", "desmume")
        put(CoreClass.SERIALIZED, "flycast", "ppsspp", "bsnes", "handy", "mednafen_lynx", "race")
        put(CoreClass.BASIC, "swanstation", "mame2003_plus", "dosbox_pure", "scummvm")
    }

    /**
     * Cores whose CD games make RetroArch drop run-ahead at boot ("Failed to save state": the core
     * reports its state size has increased). HuCards would take it, but Organizer and ES-DE keep
     * both in one folder, so no content-folder override can tell them apart.
     */
    val noRunAhead = setOf("mednafen_pce_fast", "mednafen_pce")

    fun tuning(lib: String, tier: Tier): Tuning = table.getValue(classes[lib] ?: CoreClass.BASIC)[tier.ordinal]
        .let { if (lib in noRunAhead) it.copy(runAhead = false) else it }

    /** The override's keys: every one written, so a core's file says all it changes. */
    fun keys(t: Tuning): Map<String, String> = linkedMapOf(
        "run_ahead_enabled" to t.runAhead.toString(),
        "run_ahead_frames" to "1",
        "rewind_enable" to (t.rewind != null).toString(),
    ) + (t.rewind?.let { (step, mb) -> mapOf("rewind_granularity" to step.toString(), "rewind_buffer_size" to (mb * MIB).toString()) } ?: emptyMap()) +
        ("video_frame_delay_auto" to t.frameDelayAuto.toString())

    /** Override files for [cores], path under RetroArch's config folder (`<core>/<core>.cfg`) to text. */
    fun files(cores: List<Core>, tier: Tier): Map<String, String> = cores.associate { c ->
        val all = keys(tuning(c.lib, tier)) + coreKeys[c.lib].orEmpty()
        "${c.configDir}/${c.configDir}.cfg" to (listOf(RetroArch.OWN_MARK) + all.map { (k, v) -> "$k = \"$v\"" }).joinToString("\n", postfix = "\n")
    }

    /**
     * Settings one core needs whatever the tier, beside the tuning. None today: Flycast ran on "gl"
     * for a slowdown that was the Retro Crisis filter on medium chips, not Vulkan.
     */
    val coreKeys: Map<String, Map<String, String>> = emptyMap()

    /**
     * Core options set with the profile (each core's options file, merged): SwanStation's PGXP
     * geometry correction (less wobbly polygons), which needs its hardware renderer, its default
     * ("Auto"). DOSBox Pure's mouse mode Auto ("true"), which takes the D-pad and a real mouse or
     * touchpad; Android builds default to the touchpad mode, which ignores a mouse. Keys from the
     * core's option list.
     */
    val coreOptions: Map<String, Map<String, String>> = mapOf(
        "swanstation" to mapOf("swanstation_GPU_PGXPEnable" to "true"),
        "dosbox_pure" to mapOf("dosbox_pure_mouse_input" to "true"),
    )

    /** [coreOptions] per options file (path under the config folder), for every core Bolts knows, a system that is off too. */
    val optionFiles: Map<String, Map<String, String>> = Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }
        .mapNotNull { c -> coreOptions[c.lib]?.let { "${c.configDir}/${c.configDir}.opt" to it } }.toMap()

    /**
     * Cores that render on the GPU (by default, with upscaling): heavy multi-pass filters sized from
     * the core's frame are not paired with them (ShaderPlan.forCore).
     */
    val hwRendered: Set<String> = setOf(
        "mednafen_psx_hw", "swanstation", "mupen64plus_next_gles3", "parallel_n64", "flycast", "ppsspp", "melondsds",
    )
}
