package com.brumeh.pocketbolts.looks

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.retroarch.RetroArchCfg

/**
 * How RetroArch fills the screen, for every system. Fit keeps the console's shape at full height,
 * with whole pixels where they nearly fill it ([ScreenFit]); Sharp pixels uses whole pixels for 2D;
 * Stretched fills the panel. The per-system part is written as override files ([ScreenFit.files]).
 */
enum class Aspect(@StringRes val label: Int, @StringRes val detail: Int) {
    FIT(R.string.aspect_fit, R.string.aspect_fit_detail),
    SHARP(R.string.aspect_sharp, R.string.aspect_sharp_detail),
    STRETCHED(R.string.aspect_stretched, R.string.aspect_stretched_detail),
    ;

    /** aspect_ratio_index: 22 = core provided, 24 = full (RetroArch 1.22 enum aspect_ratio). */
    fun cfg(): Map<String, String> = when (this) {
        FIT -> mapOf("aspect_ratio_index" to "22", "video_scale_integer" to "false")
        SHARP -> mapOf("aspect_ratio_index" to "22", "video_scale_integer" to "true")
        // Integer scale would leave bars, so stretching turns it off.
        STRETCHED -> mapOf("aspect_ratio_index" to "24", "video_scale_integer" to "false")
    }

    companion object {
        /** A saved choice; the old "Original" (whole pixels everywhere) is Fit now. */
        fun saved(name: String?): Aspect = entries.firstOrNull { it.name == name } ?: FIT
    }
}

/**
 * Colours for original Game Boy games, as core options of SameBoy (strong chips) or Gambatte
 * (weak chips). Values come from each core's option list.
 */
enum class GbPalette(
    @StringRes val label: Int,
    private val sameboy: Map<String, String>,
    private val gambatte: Map<String, String>,
    /**
     * Preview colours, darkest first. Mono ones are SameBoy's (Core/display.c: GREY, DMG = lime,
     * MGB = olive, GBL = teal). GBC and SGB pick colours per game: these are their defaults.
     */
    val preview: IntArray,
    /** The colours on screen depend on the game. */
    val perGame: Boolean = false,
) {
    GREY(R.string.palette_grey, mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "greyscale"), mapOf("gambatte_gb_colorization" to "disabled"),
        rgb(0x000000, 0x555555, 0xAAAAAA, 0xFFFFFF)),
    DMG(R.string.palette_dmg, mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "lime"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - DMG"),
        rgb(0x081810, 0x396139, 0x84A563, 0xC6DE8C)),
    POCKET(R.string.palette_pocket, mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "olive"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Pocket"),
        rgb(0x07100E, 0x3A4C3A, 0x818D66, 0xC2CE93)),
    LIGHT(R.string.palette_light, mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "teal"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Light"),
        rgb(0x0A1C15, 0x357862, 0x56B495, 0x7FE2C3)),
    GBC(R.string.palette_gbc, mapOf("sameboy_model" to "Game Boy Color"), mapOf("gambatte_gb_colorization" to "GBC"),
        rgb(0x000000, 0x0063C5, 0x7BFF31, 0xFFFFFF), perGame = true),
    SGB(R.string.palette_sgb, mapOf("sameboy_model" to "Auto (SGB)", "sameboy_auto_sgb_model" to "Super Game Boy"), mapOf("gambatte_gb_colorization" to "SGB"),
        rgb(0x301850, 0xA82820, 0xD89048, 0xF8E8C8), perGame = true),
    ;

    /** Options for the core RetroArch runs Game Boy games with; empty for any other core. */
    fun options(coreLib: String): Map<String, String> = when (coreLib) {
        "sameboy" -> sameboy
        "gambatte" -> gambatte
        else -> emptyMap()
    }

    /** A 4-shade Game Boy frame (black to white) in these colours. */
    fun recolor(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
        val grey = pixels[i] shr 16 and 0xFF
        preview[when { grey < 43 -> 0; grey < 120 -> 1; grey < 204 -> 2; else -> 3 }]
    }

    companion object {
        /**
         * Text of the `<core>/gb.opt` folder options file: RetroArch uses it instead of the core's
         * global options for games in ROMs/gb, so it starts from the global file to keep the rest.
         */
        fun folderOptions(globalOpt: String?, palette: GbPalette, coreLib: String): String =
            RetroArchCfg.merge(globalOpt.orEmpty(), palette.options(coreLib))
    }
}

private fun rgb(vararg c: Int) = IntArray(c.size) { 0xFF000000.toInt() or c[it] }

/** RetroArch menu look: a driver and one of its colour themes (indices from menu_defines.h). */
enum class MenuDriver(val id: String, val label: String, val themeKey: String, val themes: List<String>, val firstTheme: Int = 0) {
    OZONE(
        "ozone", "Ozone", "ozone_menu_color_theme",
        listOf("Basic White", "Basic Black", "Nord", "Gruvbox Dark", "Boysenberry", "Hacking the Kernel", "Twilight Zone",
            "Dracula", "Solarized Dark", "Solarized Light", "Gray Dark", "Gray Light", "Purple Rain", "Selenium"),
    ),
    XMB(
        "xmb", "XMB", "xmb_menu_color_theme",
        listOf("Legacy Red", "Dark Purple", "Midnight Blue", "Golden", "Electric Blue", "Apple Green", "Undersea",
            "Volcanic Red", "Dark", "Light", "Wallpaper", "Morning Blue", "Sunbeam", "Lime", "Pikachu Yellow",
            "Gamecube Purple", "Famicom Red", "Flaming Hot", "Ice Cold", "Midgar", "Gray Dark", "Gray Light"),
    ),
    RGUI(
        "rgui", "RGUI", "rgui_menu_color_theme",
        // Index 0 is "Custom" (needs a theme file): left out.
        listOf("Custom", "Classic Red", "Classic Orange", "Classic Yellow", "Classic Green", "Classic Blue", "Classic Violet",
            "Classic Grey", "Legacy Red", "Dark Purple", "Midnight Blue", "Golden", "Electric Blue", "Apple Green",
            "Volcanic Red", "Lagoon", "Brogrammer", "Dracula", "Fairyfloss", "Flat UI", "Gruvbox Dark", "Gruvbox Light",
            "Hacking the Kernel", "Nord", "Nova", "One Dark", "Palenight", "Solarized Dark", "Solarized Light",
            "Tango Dark", "Tango Light", "Zenburn", "Anti-Zenburn", "Flux", "Dynamic", "Gray Dark", "Gray Light"),
        firstTheme = 1,
    ),
    MATERIALUI(
        "glui", "Material UI", "materialui_menu_color_theme",
        listOf("Blue", "Blue Grey", "Dark Blue", "Green", "Red", "Yellow", "NVIDIA Shield", "Material UI", "Material UI Dark",
            "Ozone Dark", "Nord", "Gruvbox Dark", "Solarized Dark", "Cutie Blue", "Cutie Cyan", "Cutie Green", "Cutie Orange",
            "Cutie Pink", "Cutie Purple", "Cutie Red", "Virtual Boy", "Hacking the Kernel", "Gray Dark", "Gray Light"),
    ),
    ;

    fun nextTheme(current: Int) = if (current + 1 < themes.size) current + 1 else firstTheme

    fun cfg(theme: Int): Map<String, String> = mapOf("menu_driver" to id, themeKey to "${theme.coerceIn(firstTheme, themes.lastIndex)}")
}
