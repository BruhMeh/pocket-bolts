package com.brumeh.retrosetup.retroarch

/** Helio G / weak Mali; SD 855 to 8+ Gen 1, Dimensity 1200 to 9000; SD 8 Gen 2, 8s Gen 3, Dimensity 9200; SD 8 Gen 3 and up, Dimensity 9300 and up. */
enum class Tier {
    LOW, MID, HIGH, MAX;

    /** Standalone emulators have no values of their own for MAX yet: they take HIGH's until measured. */
    val standalone: Tier get() = if (this == MAX) HIGH else this
}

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
    /** Other cores frontends commonly launch for it (ES-DE's default among them): installed too. */
    val others: List<Core> = emptyList(),
) {
    fun coreFor(tier: Tier): Core = when {
        tier >= Tier.HIGH && heavy != null -> heavy
        tier == Tier.LOW && light != null -> light
        else -> core
    }

    /**
     * Every core installed for this system, the device's pick first. A frontend may launch any of
     * them, and RetroArch hangs on a black screen when told to load a core that is not there.
     */
    fun cores(tier: Tier): List<Core> = (listOf(coreFor(tier), core) + listOfNotNull(heavy, light) + others).distinctBy { it.lib }
}

object Catalog {
    private val gpgx = Core("genesis_plus_gx", "Genesis Plus GX", "Accurate and light")
    private val pico = Core("picodrive", "PicoDrive", "Light")
    private val sameboy = Core("sameboy", "SameBoy", "Most accurate")
    private val gambatte = Core("gambatte", "Gambatte", "Lighter")
    private val mgba = Core("mgba", "mGBA", "Accurate and fast")

    val systems = listOf(
        GameSystem("nes", "NES", Core("mesen", "Mesen", "Most accurate"), light = Core("fceumm", "FCEUmm", "Lightest"),
            others = listOf(Core("nestopia", "Nestopia", "Accurate"))),
        GameSystem("snes", "Super Nintendo", Core("snes9x", "Snes9x", "Fast, the standard"), heavy = Core("bsnes", "bsnes", "Cycle accurate, needs a strong chip"),
            others = listOf(Core("snes9x2010", "Snes9x 2010", "Lighter"))),
        GameSystem("gb", "Game Boy", sameboy, light = gambatte, others = listOf(mgba)),
        GameSystem("gbc", "Game Boy Color", sameboy, light = gambatte, others = listOf(mgba)),
        GameSystem("gba", "Game Boy Advance", mgba,
            others = listOf(Core("gpsp", "gpSP", "Lightest"), Core("vba_next", "VBA Next", "Light"))),
        GameSystem("megadrive", "Mega Drive / Genesis", gpgx, others = listOf(pico)),
        GameSystem("mastersystem", "Master System", gpgx, others = listOf(pico)),
        GameSystem("gamegear", "Game Gear", gpgx, others = listOf(pico)),
        GameSystem("segacd", "Sega CD", gpgx, others = listOf(pico)),
        GameSystem("sega32x", "32X", Core("picodrive", "PicoDrive", "The 32X core")),
        GameSystem("pcengine", "PC Engine / TurboGrafx-16", Core("mednafen_pce_fast", "Beetle PCE Fast", "Fast and accurate"),
            others = listOf(Core("mednafen_pce", "Beetle PCE", "Accurate, CD and SuperGrafx"))),
        GameSystem("psx", "PlayStation", Core("pcsx_rearmed", "PCSX ReARMed", "Fast, made for ARM", "PCSX-ReARMed"), heavy = Core("mednafen_psx_hw", "Beetle PSX HW", "Accurate, upscaling"),
            others = listOf(Core("mednafen_psx", "Beetle PSX", "Accurate, software"), Core("swanstation", "SwanStation", "Fast, upscaling"))),
        GameSystem("n64", "Nintendo 64", Core("mupen64plus_next_gles3", "Mupen64Plus-Next", "The standard"),
            others = listOf(Core("parallel_n64", "ParaLLEl N64", "Alternative"))),
        GameSystem("nds", "Nintendo DS", Core("melondsds", "melonDS DS", "Accurate"),
            others = listOf(Core("desmume", "DeSmuME", "Alternative"))),
        GameSystem("arcade", "Arcade", Core("fbneo", "FinalBurn Neo", "The standard"),
            others = listOf(Core("mame2003_plus", "MAME 2003-Plus", "Light MAME"), Core("mamearcade", "MAME", "Current MAME"))),
        GameSystem("dreamcast", "Dreamcast", Core("flycast", "Flycast", "The standard")),
        GameSystem("psp", "PSP", Core("ppsspp", "PPSSPP", "The standard")),
        GameSystem("atari2600", "Atari 2600", Core("stella", "Stella", "The standard")),
        GameSystem("atarilynx", "Atari Lynx", Core("handy", "Handy", "The standard"),
            others = listOf(Core("mednafen_lynx", "Beetle Lynx", "Alternative"))),
        GameSystem("ngp", "Neo Geo Pocket", Core("mednafen_ngp", "Beetle NeoPop", "The standard"),
            others = listOf(Core("race", "RACE", "Light"))),
        GameSystem("wonderswan", "WonderSwan", Core("mednafen_wswan", "Beetle Cygne", "The standard", "Beetle WonderSwan")),
        GameSystem("virtualboy", "Virtual Boy", Core("mednafen_vb", "Beetle VB", "The standard")),
    )

    fun coreUrl(lib: String) = "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/${lib}_libretro_android.so.zip"
}
