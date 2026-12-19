package com.brumeh.pocketbolts.shaders

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.GameSystem
import com.brumeh.pocketbolts.retroarch.Tier

enum class ShaderStyle(@StringRes val label: Int, @StringRes val detail: Int) {
    OFF(R.string.style_off, R.string.style_off_detail),
    LIGHT(R.string.style_light, R.string.style_light_detail),
    BEST(R.string.style_best, R.string.style_best_detail),
    CUSTOM(R.string.style_custom, R.string.style_custom_detail),
}

/** A filter: a preset under the shaders folder (relative path), or none. */
data class ShaderOption(val id: String, @StringRes val label: Int, val preset: String?)

/**
 * Which filter each system gets. Paths are relative to [ROOT] (video_shader_dir): the official
 * slang pack in `shaders_slang/`, Retro Crisis in `shaders_slang/retro crisis/` (its presets
 * reach the CRT shaders through `../../../shaders_slang/`), ours in `pocketbolts/`.
 */
object ShaderPlan {
    const val ROOT = "/storage/emulated/0/RetroArch/shaders"
    const val SLANG_ZIP = "https://buildbot.libretro.com/assets/frontend/shaders_slang.zip"
    const val RC_REPO = "RetroCrisis/Retro-Crisis-GDV-NTSC"
    const val GB_PRESET = "pocketbolts/gb-lcd-transparency.slangp"
    const val GBC_PRESET = "pocketbolts/gbc-lcd-transparency-color.slangp"
    const val GRID_BLUR = "pocketbolts/lcd-grid-blur.slangp"
    const val GBC_BLUR = "pocketbolts/gbc-color-blur.slangp"
    const val GBA_BLUR = "pocketbolts/gba-color-blur.slangp"

    /**
     * Removes `retrosetup/` from the shaders folder [root]: this app's own folder under its old
     * name, superseded by `pocketbolts/`. Only when every file in it carries this app's marker
     * (old or new), so a folder a user filled is left alone.
     */
    fun removeOldOwnFolder(root: java.io.File) {
        val old = java.io.File(root, "retrosetup")
        if (!old.isDirectory) return
        val files = old.walkTopDown().filter { it.isFile }.toList()
        if (files.all { com.brumeh.pocketbolts.retroarch.Marks.ours(it.readText()) }) old.deleteRecursively()
    }
    /** Marks files we wrote, so Off removes ours and never the user's. */
    const val MARK = com.brumeh.pocketbolts.retroarch.Marks.MARK

    private val handhelds = setOf("gb", "gbc", "gba", "gamegear", "ngp", "wonderswan", "atarilynx")

    /** Retro Crisis has a preset per console. */
    private val retroCrisis = mapOf(
        "nes" to "NES - Clean", "snes" to "SNES - Clean", "megadrive" to "Mega Drive - Clean",
        "mastersystem" to "Master System - Clean", "segacd" to "Mega Drive - Clean", "sega32x" to "Mega Drive - Clean",
        "pcengine" to "PCE", "psx" to "PlayStation - Clean", "n64" to "N64", "dreamcast" to "Dreamcast - Clean",
        "arcade" to "Arcade - Clean", "atari2600" to "2600", "virtualboy" to "VB",
    )

    val OFF = ShaderOption("off", R.string.style_off, null)
    private val lcd3x = ShaderOption("lcd3x", R.string.filter_lcd, "shaders_slang/handheld/lcd3x.slangp")
    private val lcdGrid = ShaderOption("lcd-grid", R.string.filter_lcd_grid, "shaders_slang/handheld/lcd-grid-v2.slangp")
    private val gbLcd = ShaderOption("gb-lcd", R.string.filter_gb_lcd, GB_PRESET)
    private val gbcColor = ShaderOption("gbc-color", R.string.filter_gbc, "shaders_slang/presets/handheld-plus-color-mod/lcd-grid-v2-gbc-color.slangp")
    private val gbaColor = ShaderOption("gba-color", R.string.filter_gba, "shaders_slang/presets/handheld-plus-color-mod/lcd-grid-v2-sp101-color.slangp")
    private val gbcLcd = ShaderOption("gbc-lcd", R.string.filter_gbc_lcd, GBC_PRESET)
    private val gridBlur = ShaderOption("blur", R.string.filter_grid_blur, GRID_BLUR)
    private val gbcBlur = ShaderOption("blur", R.string.filter_gbc_blur, GBC_BLUR)
    private val gbaBlur = ShaderOption("blur", R.string.filter_gba_blur, GBA_BLUR)
    private val zfast = ShaderOption("zfast-crt", R.string.filter_zfast, "shaders_slang/crt/zfast-crt.slangp")
    private val geom = ShaderOption("crt-geom", R.string.filter_geom, "shaders_slang/crt/crt-geom.slangp")

    /** Retro Crisis folder for the screen: its masks are tuned per resolution. */
    fun rcFolder(screenHeight: Int, curved: Boolean = false): String {
        val res = when {
            screenHeight >= 2160 -> "4K"
            screenHeight >= 1440 -> "1440p"
            screenHeight >= 1080 -> "1080p"
            else -> return "720p Steam Deck"
        }
        return "$res ${if (curved) "Curved" else "Flat"}"
    }

    /** Every filter that makes sense for [system]. */
    /**
     * Every filter that makes sense for [system] on a [tier] chip. Retro Crisis only on high and max:
     * on an Adreno 650 (MICRO 2, medium) its presets ran software cores at 1.5-6 fps.
     */
    fun options(system: GameSystem, screenHeight: Int, tier: Tier): List<ShaderOption> = buildList {
        add(OFF)
        when (system.id) {
            // NDS, PSP: 3D and high-res output, where grids and CRTs look wrong. DOS, ScummVM: PC games, shown as drawn.
            "nds", "psp", "dos", "scummvm" -> return@buildList
            in handhelds -> {
                add(lcd3x); add(lcdGrid)
                when (system.id) {
                    "gb" -> { add(gbLcd); add(gridBlur) }
                    "gbc" -> { add(gbLcd); add(gbcColor); add(gbcLcd); add(gbcBlur) }
                    "gba" -> { add(gbaColor); add(gbaBlur) }
                    else -> add(gridBlur)
                }
            }
            else -> {
                add(zfast); add(geom)
                retroCrisis[system.id]?.takeIf { tier >= Tier.HIGH }?.let { name ->
                    add(rc(name, screenHeight, curved = false))
                    add(rc(name, screenHeight, curved = true))
                }
            }
        }
    }

    private fun rc(name: String, screenHeight: Int, curved: Boolean) = ShaderOption(
        if (curved) "rc-curved" else "rc",
        if (curved) R.string.filter_rc_curved else R.string.filter_rc,
        "shaders_slang/retro crisis/${rcFolder(screenHeight, curved)}/RC GDV-NTSC - $name.slangp",
    )

    /**
     * The filter a style gives [system]; Best falls back to Light on weak chips. Handhelds get the same
     * LCD look from both styles on every tier: it held 60 fps on the weakest chips measured. Motion
     * blur is only ever chosen by hand.
     */
    fun pick(style: ShaderStyle, system: GameSystem, tier: Tier, screenHeight: Int): ShaderOption {
        val opts = options(system, screenHeight, tier)
        fun byId(id: String) = opts.firstOrNull { it.id == id }
        val handheld = when (system.id) {
            "gb" -> byId("gb-lcd")
            "gbc" -> byId("gbc-lcd")
            "gba" -> byId("gba-color")
            else -> byId("lcd-grid")
        }
        val light = byId("zfast-crt") ?: OFF
        return when (style) {
            ShaderStyle.OFF, ShaderStyle.CUSTOM -> OFF
            ShaderStyle.LIGHT -> handheld ?: light
            ShaderStyle.BEST -> handheld ?: (if (tier == Tier.LOW) null else byId("rc")) ?: light
        }
    }

    /**
     * Preset files to write, relative to RetroArch's config folder. A content-directory preset
     * per system (named after its ROMs/<id> folder) and a core preset for the core's first system,
     * which also covers games kept outside the system folders.
     */
    fun files(choice: Map<String, ShaderOption>, tier: Tier): Map<String, String?> {
        val corePresets = linkedMapOf<String, String?>()
        val dirPresets = linkedMapOf<String, String?>()
        // Every installed core of the system gets it: a frontend may launch any of them.
        for (system in Catalog.systems) for (core in system.cores(tier)) {
            val dir = core.configDir
            val preset = forCore(core.lib, choice[system.id]?.preset, tier)
            corePresets.putIfAbsent("$dir/$dir.slangp", preset)
            dirPresets["$dir/${system.id}.slangp"] = preset
        }
        // A system left without a filter must not inherit the filter of its core's first system.
        for ((file, preset) in dirPresets) {
            val dir = file.substringBefore('/')
            if (preset == null && corePresets["$dir/$dir.slangp"] != null) dirPresets[file] = NEAREST
        }
        // Cores that run on the "gl" driver read only .glslp presets: the same files in GLSL beside them.
        val glDirs = Catalog.systems.flatMap { it.cores(tier) }.filter { it.lib in GL_CORES }.map { it.configDir }.toSet()
        val glsl = (corePresets + dirPresets).filterKeys { it.substringBefore('/') in glDirs }
            .entries.associate { (file, preset) -> file.removeSuffix(".slangp") + ".glslp" to glslFor(preset) }
        // Flycast ran on "gl" with GLSL copies of its presets: ours there are removed (null = remove ours).
        val glslGone = Catalog.systems.flatMap { sys -> sys.cores(tier).filter { it.lib in FORMER_GL }.flatMap { c ->
            listOf("${c.configDir}/${c.configDir}.glslp", "${c.configDir}/${sys.id}.glslp") } }.associateWith { null }
        return corePresets + dirPresets + glsl + glslGone
    }

    /**
     * Cores that ask RetroArch for an OpenGL context: it switches to the "gl" driver for them
     * (driver_switch_enable), which loads only .glslp presets, so a .slangp is ignored there
     * ("Stock GLSL shaders will be used"). Mupen64Plus-Next's GLES3 build is GL only; ParaLLEl N64
     * starts on its GL plugins too. Both presets sit side by side: each driver reads its own.
     */
    val GL_CORES = setOf("mupen64plus_next_gles3", "parallel_n64")

    /** Cores that once ran on the "gl" driver with GLSL presets this app wrote. */
    private val FORMER_GL = setOf("flycast")

    /**
     * The GLSL counterpart of a slang preset this plan writes, from libretro's glsl-shaders: the CRTs
     * GPU-rendered cores get. Anything else has no counterpart here and means no filter on "gl".
     */
    fun glslFor(slang: String?): String? = slang?.let { GLSL[it] }

    private val GLSL = mapOf(
        LIGHT_CRT to "shaders_glsl/crt/zfast-crt.glslp",
        "shaders_slang/crt/crt-easymode.slangp" to "shaders_glsl/crt/crt-easymode.glslp",
    )

    /**
     * The GLSL files those presets need, fetched one by one from libretro/glsl-shaders into
     * shaders_glsl/ (a whole GLSL pack for two shaders would be most of a download for nothing).
     */
    const val GLSL_BASE = "https://raw.githubusercontent.com/libretro/glsl-shaders/master/"
    val GLSL_FILES = listOf("crt/zfast-crt.glslp", "crt/shaders/zfast_crt.glsl", "crt/crt-easymode.glslp", "crt/shaders/crt-easymode.glsl")

    private const val NEAREST = "shaders_slang/nearest.slangp"

    /**
     * The preset [lib] actually gets for [preset]. Retro Crisis GDV-NTSC runs 18 passes, most of them
     * sized from the core's frame and several in float buffers widened 4x by the NTSC pass. A core
     * that renders on the GPU hands it a larger frame that also changes size, and Beetle PSX HW on
     * a 1440p screen asked the GPU for 9.4 GB in 5 s and got RetroArch killed. Those cores get the
     * one-pass CRT, sized to the screen, instead.
     */
    fun forCore(lib: String, preset: String?, tier: Tier): String? {
        if (preset == null) return null
        // Below high, never Retro Crisis (a choice kept from an older plan included): the one-pass CRT.
        if (preset.startsWith(RC_DIR) && tier < Tier.HIGH) return LIGHT_CRT
        if (lib !in com.brumeh.pocketbolts.retroarch.CoreTuning.hwRendered) return preset
        val tooHeavy = preset.startsWith(RC_DIR) || (lib in PSX_HW && preset in NEVER_ON_PSX_HW)
        return if (tooHeavy) hwCrt(tier) else preset
    }

    /**
     * The CRT GPU-rendered cores get in place of a heavy one. Measured with Beetle PSX HW on the
     * Pocket S and S2 Pro: crt-easymode ~450 MB at full speed, as zfast, with a fuller CRT; weaker
     * chips keep the one-pass zfast.
     */
    fun hwCrt(tier: Tier) = if (tier >= Tier.HIGH) "shaders_slang/crt/crt-easymode.slangp" else LIGHT_CRT

    /** PS1 cores that render on the GPU. */
    private val PSX_HW = setOf("mednafen_psx_hw", "swanstation")

    /** Fine on N64, but with Beetle PSX HW they asked the GPU for 3.7 and 5.8 GB: never paired with PSX_HW. */
    val NEVER_ON_PSX_HW = setOf("shaders_slang/crt/crt-guest-advanced-fast.slangp", "shaders_slang/crt/crt-geom-deluxe.slangp")

    /**
     * Raised when the presets this plan writes change for the same choices: filters written by an
     * older plan are applied again (2: no Retro Crisis on GPU-rendered cores; 3: crt-easymode for them on
     * strong chips; 4: GLSL presets for cores on the "gl" driver; 5: the Game Boy preset moved to pocketbolts/; 6: Retro Crisis only on high and max, no GLSL presets;
     * 7: GLSL presets for the cores that ask for a GL context, N64; 8: handheld LCD looks on every tier and
     * style, GBC with ghosting and colour).
     */
    const val PLAN = 8
    const val KEY_PLAN = "shader_plan"

    /** The one-pass CRT that stands in for Retro Crisis on GPU-rendered cores of weaker chips. */
    const val LIGHT_CRT = "shaders_slang/crt/zfast-crt.slangp"
    private const val RC_DIR = "shaders_slang/retro crisis/"

    /** A preset that only points at another one, marked as ours. */
    fun referencePreset(target: String) = "#reference \"$ROOT/$target\"\n$MARK\n"

    /** Our presets under [ROOT], by path: the ones the options above point at in `pocketbolts/`. */
    fun ownPresets(): Map<String, String> = mapOf(
        GB_PRESET to gbPreset(),
        GBC_PRESET to gbcPreset(),
        GRID_BLUR to blurPreset(null),
        GBC_BLUR to blurPreset(GBC_COLOUR),
        GBA_BLUR to blurPreset(SP101_COLOUR),
    )

    /** Bolts' pixel transparency tweaks (from sameboy_auto_config.sh). */
    private val PT_PARAMS = """
        PT_PALETTE = "2.000000"
        PT_BACKING_BRIGHTNESS = "0.500000"
        PT_POLARIZER = "0.000000"
        PT_SATURATION = "1.250000"
        PT_HIGHLIGHTS = "0.000000"
        PT_WHITE_BOOST = "1.000000"
        PT_SHADOW_MOTION = "0.000000"
        PT_SHADOW_OFFSET_X = "2.000000"
        PT_SHADOW_OFFSET_Y = "2.000000"
        PT_ACCEL_ENABLE = "0.000000"
    """.trimIndent()

    /**
     * The Game Boy look from sameboy_auto_config.sh: lcd-grid-v2 + pixel transparency with its
     * PT_* tweaks. The slang pack now ships that pair as a 5-pass preset, so we point at it; the
     * old lcd-grid parameters (RSUBPIX_R, gain…) no longer exist there.
     */
    fun gbPreset(): String = """
        #reference "../shaders_slang/presets/pixel_transparency/pixel_transparency-lcd-grid-v2.slangp"
        $MARK
    """.trimIndent() + "\n" + PT_PARAMS + "\n"

    /**
     * The Game Boy look plus the GBC panel's colours. Pixel transparency reads the core's frame
     * (Original), not the pass before it, so the colour passes come after it, on the finished image.
     */
    fun gbcPreset(): String = """
        $MARK
        shaders = 7
        shader0 = ../shaders_slang/handheld/shaders/pixel_transparency/pt-0-shadow-cache.slang
        filter_linear0 = false
        scale_type0 = source
        scale_x0 = 3.1
        scale_y0 = 1.1
        shader1 = ../shaders_slang/handheld/shaders/pixel_transparency/grids/lcd-grid-v2/cache_x.slang
        filter_linear1 = false
        scale_type_x1 = viewport
        scale_x1 = 1.0
        scale_type_y1 = absolute
        scale_y1 = 2
        shader2 = ../shaders_slang/handheld/shaders/pixel_transparency/grids/lcd-grid-v2/cache_y.slang
        filter_linear2 = false
        scale_type_y2 = viewport
        scale_y2 = 1.0
        scale_type_x2 = absolute
        scale_x2 = 1
        shader3 = ../shaders_slang/handheld/shaders/pixel_transparency/grids/lcd-grid-v2/input.slang
        filter_linear3 = false
        scale_type3 = viewport
        scale3 = 1.0
        alias3 = LCDInput
        shader4 = ../shaders_slang/handheld/shaders/pixel_transparency/grids/lcd-grid-v2/pixel_transparency.slang
        filter_linear4 = false
        scale_type4 = viewport
        scale4 = 1.0
    """.trimIndent() + "\n" + colourPasses(GBC_COLOUR, 5) + """
        RSUBPIX_R = "0.750000"
        GSUBPIX_G = "0.750000"
        BSUBPIX_B = "0.750000"
        gain = "1.500000"
        gamma = "2.200000"
        blacklevel = "0.000000"
    """.trimIndent() + "\n" + PT_PARAMS + "\n"

    /** A handheld colour profile from the slang pack: its LUT pass, colour pass, LUT images and grid parameters. */
    private class Colour(val lut: String, val shader: String, val lut1: String, val lut2: String, val extra: String, val bgr: Int)

    private val GBC_COLOUR = Colour(
        "handheld/shaders/color/lut/GBC-LUT.slang", "handheld/shaders/color/gbc-color.slang",
        "handheld/shaders/color/lut/gbc-grey1.png", "handheld/shaders/color/lut/gbc-grey2.png", "LUT_selector_param = \"2\"\n", 0,
    )
    private val SP101_COLOUR = Colour(
        "reshade/shaders/LUT/multiLUT.slang", "handheld/shaders/color/sp101-color.slang",
        "reshade/shaders/LUT/64.png", "handheld/shaders/color/lut/sp101-grey.png", "", 1,
    )

    /** [c]'s LUT and colour passes as passes [first] and [first]+1, at the size of the pass before, with their images. */
    private fun colourPasses(c: Colour, first: Int): String = (listOf(c.lut, c.shader).mapIndexed { i, shader ->
        val n = first + i
        "shader$n = ../shaders_slang/$shader\nfilter_linear$n = false\nscale_type$n = source\nscale$n = 1.0\n"
    }.joinToString("")) +
        "textures = SamplerLUT1;SamplerLUT2\n" +
        "SamplerLUT1 = ../shaders_slang/${c.lut1}\nSamplerLUT1_linear = true\n" +
        "SamplerLUT2 = ../shaders_slang/${c.lut2}\nSamplerLUT2_linear = true\n" + c.extra

    /**
     * LCD response-time blur first (it blends the core's last frames), then the colour passes, then the
     * grid: the order measured on the weakest chips. The grid keeps the parameters of the pack's own
     * preset for the same look without blur. No pixel transparency: it reads the core's frame, so the
     * blur would not reach it.
     */
    private fun blurPreset(c: Colour?): String {
        val grid = if (c == null) 1 else 3
        val params = if (c == null) {
            "RSUBPIX_R = \"0.750000\"\nGSUBPIX_G = \"0.750000\"\nBSUBPIX_B = \"0.750000\"\ngain = \"1.500000\"\ngamma = \"2.200000\"\nblacklevel = \"0.000000\"\n"
        } else {
            "RSUBPIX_R = \"1\"\nGSUBPIX_G = \"1\"\nBSUBPIX_B = \"1\"\ngain = \"1\"\ngamma = \"2.2\"\nblacklevel = \"0\"\nambient = \"0\"\nBGR = \"${c.bgr}\"\n"
        }
        return "$MARK\nshaders = ${grid + 1}\n" +
            "shader0 = ../shaders_slang/motionblur/shaders/response-time.slang\nfilter_linear0 = false\nscale_type0 = source\nscale0 = 1.0\n" +
            (c?.let { colourPasses(it, 1) } ?: "") +
            "shader$grid = ../shaders_slang/handheld/shaders/lcd-cgwg/lcd-grid-v2.slang\nfilter_linear$grid = false\nscale_type$grid = viewport\nscale$grid = 1.0\n" +
            params
    }
}
