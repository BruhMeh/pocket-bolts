package com.brumeh.retrosetup.retroarch

/** 1 = Helio G / weak Mali, 2 = SD865 / Dimensity 1200 class, 3 = SD 8 Gen 2 and up. */
enum class Tier { LOW, MID, HIGH }

/**
 * A libretro core as the buildbot names it: `<lib>_libretro_android.so.zip`. [configDir] is the
 * core's library_name, the folder RetroArch reads its per-core presets and options from.
 */
data class Core(val lib: String, val name: String, val trait: String, val configDir: String = name)

/**
 * One system with the core we recommend. [heavy]/[light] are the accuracy or performance
 * alternative, picked by device tier.
 */
data class GameSystem(
    /** ES-DE folder name, also the ROMs/<id> folder. */
    val id: String,
    val name: String,
    val core: Core,
    val heavy: Core? = null,
    val light: Core? = null,
) {
    fun coreFor(tier: Tier): Core = when {
        tier == Tier.HIGH && heavy != null -> heavy
        tier == Tier.LOW && light != null -> light
        else -> core
    }
}

object Catalog {
    private val gpgx = Core("genesis_plus_gx", "Genesis Plus GX", "Accurate and light")

    val systems = listOf(
        GameSystem("nes", "NES", Core("mesen", "Mesen", "Most accurate"), light = Core("fceumm", "FCEUmm", "Lightest")),
        GameSystem("snes", "Super Nintendo", Core("snes9x", "Snes9x", "Fast, the standard"), heavy = Core("bsnes", "bsnes", "Cycle accurate, needs a strong chip")),
        GameSystem("gb", "Game Boy", Core("sameboy", "SameBoy", "Most accurate"), light = Core("gambatte", "Gambatte", "Lighter")),
        GameSystem("gbc", "Game Boy Color", Core("sameboy", "SameBoy", "Most accurate"), light = Core("gambatte", "Gambatte", "Lighter")),
        GameSystem("gba", "Game Boy Advance", Core("mgba", "mGBA", "Accurate and fast")),
        GameSystem("megadrive", "Mega Drive / Genesis", gpgx),
        GameSystem("mastersystem", "Master System", gpgx),
        GameSystem("gamegear", "Game Gear", gpgx),
        GameSystem("segacd", "Sega CD", gpgx),
        GameSystem("sega32x", "32X", Core("picodrive", "PicoDrive", "The 32X core")),
        GameSystem("pcengine", "PC Engine / TurboGrafx-16", Core("mednafen_pce_fast", "Beetle PCE Fast", "Fast and accurate")),
        GameSystem("psx", "PlayStation", Core("pcsx_rearmed", "PCSX ReARMed", "Fast, made for ARM", "PCSX-ReARMed"), heavy = Core("mednafen_psx_hw", "Beetle PSX HW", "Accurate, upscaling")),
        GameSystem("n64", "Nintendo 64", Core("mupen64plus_next_gles3", "Mupen64Plus-Next", "The standard")),
        GameSystem("nds", "Nintendo DS", Core("melondsds", "melonDS DS", "Accurate")),
        GameSystem("arcade", "Arcade", Core("fbneo", "FinalBurn Neo", "The standard")),
        GameSystem("dreamcast", "Dreamcast", Core("flycast", "Flycast", "The standard")),
        GameSystem("psp", "PSP", Core("ppsspp", "PPSSPP", "The standard")),
        GameSystem("atari2600", "Atari 2600", Core("stella", "Stella", "The standard")),
        GameSystem("atarilynx", "Atari Lynx", Core("handy", "Handy", "The standard")),
        GameSystem("ngp", "Neo Geo Pocket", Core("mednafen_ngp", "Beetle NeoPop", "The standard")),
        GameSystem("wonderswan", "WonderSwan", Core("mednafen_wswan", "Beetle Cygne", "The standard", "Beetle WonderSwan")),
        GameSystem("virtualboy", "Virtual Boy", Core("mednafen_vb", "Beetle VB", "The standard")),
    )

    fun coreUrl(lib: String) = "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/${lib}_libretro_android.so.zip"
}
