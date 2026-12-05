package com.brumeh.retrosetup.looks

import com.brumeh.retrosetup.retroarch.RetroArchCfg

/** Whole screen or the original shape (black bars), for every system. */
enum class Aspect(val label: String, val detail: String) {
    ORIGINAL("Original", "The shape the console had, with black bars"),
    STRETCHED("Stretched", "Fills the whole screen"),
    ;

    /** aspect_ratio_index: 22 = core provided, 24 = full (RetroArch 1.22 enum aspect_ratio). */
    fun cfg(): Map<String, String> = when (this) {
        ORIGINAL -> mapOf("aspect_ratio_index" to "22", "video_scale_integer" to "true")
        // Integer scale would leave bars, so stretching turns it off.
        STRETCHED -> mapOf("aspect_ratio_index" to "24", "video_scale_integer" to "false")
    }
}

/**
 * Colours for original Game Boy games, as core options of SameBoy (strong chips) or Gambatte
 * (weak chips). Values come from each core's option list.
 */
enum class GbPalette(val label: String, private val sameboy: Map<String, String>, private val gambatte: Map<String, String>) {
    GREY("Greyscale", mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "greyscale"), mapOf("gambatte_gb_colorization" to "disabled")),
    DMG("Game Boy green", mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "lime"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - DMG")),
    POCKET("Game Boy Pocket", mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "olive"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Pocket")),
    LIGHT("Game Boy Light", mapOf("sameboy_model" to "Auto", "sameboy_mono_palette" to "teal"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Light")),
    GBC("Game Boy Color colours", mapOf("sameboy_model" to "Game Boy Color"), mapOf("gambatte_gb_colorization" to "GBC")),
    SGB("Super Game Boy", mapOf("sameboy_model" to "Auto (SGB)", "sameboy_auto_sgb_model" to "Super Game Boy"), mapOf("gambatte_gb_colorization" to "SGB")),
    ;

    /** Options for the core RetroArch runs Game Boy games with; empty for any other core. */
    fun options(coreLib: String): Map<String, String> = when (coreLib) {
        "sameboy" -> sameboy
        "gambatte" -> gambatte
        else -> emptyMap()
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
