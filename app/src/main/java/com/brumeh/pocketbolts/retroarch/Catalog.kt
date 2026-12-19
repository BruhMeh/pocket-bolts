package com.brumeh.pocketbolts.retroarch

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
data class Core(val lib: String, val name: String, @androidx.annotation.StringRes val trait: Int = 0, val configDir: String = name)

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
    /** How its games must look, where one plain file per game is wrong; 0 for the rest. */
    @androidx.annotation.StringRes val games: Int = 0,
    /** Off until the user turns it on (a large download few people need). */
    val startsOff: Boolean = false,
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
    private val gpgx = Core("genesis_plus_gx", "Genesis Plus GX", com.brumeh.pocketbolts.R.string.trait_accurate_light)
    private val pico = Core("picodrive", "PicoDrive", com.brumeh.pocketbolts.R.string.trait_light)
    private val sameboy = Core("sameboy", "SameBoy", com.brumeh.pocketbolts.R.string.trait_most_accurate)
    private val gambatte = Core("gambatte", "Gambatte", com.brumeh.pocketbolts.R.string.trait_lighter)
    private val mgba = Core("mgba", "mGBA", com.brumeh.pocketbolts.R.string.trait_accurate_fast)

    val systems = listOf(
        GameSystem("nes", "NES", Core("mesen", "Mesen", com.brumeh.pocketbolts.R.string.trait_most_accurate), light = Core("fceumm", "FCEUmm", com.brumeh.pocketbolts.R.string.trait_lightest),
            others = listOf(Core("nestopia", "Nestopia", com.brumeh.pocketbolts.R.string.trait_accurate))),
        GameSystem("snes", "Super Nintendo", Core("snes9x", "Snes9x", com.brumeh.pocketbolts.R.string.trait_fast_standard), heavy = Core("bsnes", "bsnes", com.brumeh.pocketbolts.R.string.trait_most_accurate_heavy),
            others = listOf(Core("snes9x2010", "Snes9x 2010", com.brumeh.pocketbolts.R.string.trait_lighter))),
        GameSystem("gb", "Game Boy", sameboy, light = gambatte, others = listOf(mgba)),
        GameSystem("gbc", "Game Boy Color", sameboy, light = gambatte, others = listOf(mgba)),
        GameSystem("gba", "Game Boy Advance", mgba,
            others = listOf(Core("gpsp", "gpSP", com.brumeh.pocketbolts.R.string.trait_lightest), Core("vba_next", "VBA Next", com.brumeh.pocketbolts.R.string.trait_light))),
        GameSystem("megadrive", "Mega Drive / Genesis", gpgx, others = listOf(pico)),
        GameSystem("mastersystem", "Master System", gpgx, others = listOf(pico)),
        GameSystem("gamegear", "Game Gear", gpgx, others = listOf(pico)),
        GameSystem("segacd", "Sega CD", gpgx, others = listOf(pico)),
        GameSystem("sega32x", "32X", Core("picodrive", "PicoDrive", com.brumeh.pocketbolts.R.string.trait_32x)),
        GameSystem("pcengine", "PC Engine / TurboGrafx-16", Core("mednafen_pce_fast", "Beetle PCE Fast", com.brumeh.pocketbolts.R.string.trait_fast_accurate),
            others = listOf(Core("mednafen_pce", "Beetle PCE", com.brumeh.pocketbolts.R.string.trait_cd_supergrafx))),
        // SwanStation below high: RetroAchievements supports it, and it boots games PCSX ReARMed hangs on.
        GameSystem("psx", "PlayStation", Core("swanstation", "SwanStation", com.brumeh.pocketbolts.R.string.trait_fast_upscaling), heavy = Core("mednafen_psx_hw", "Beetle PSX HW", com.brumeh.pocketbolts.R.string.trait_accurate_upscaling),
            others = listOf(Core("mednafen_psx", "Beetle PSX", com.brumeh.pocketbolts.R.string.trait_accurate_software), Core("pcsx_rearmed", "PCSX ReARMed", com.brumeh.pocketbolts.R.string.trait_fast_arm, "PCSX-ReARMed"))),
        GameSystem("n64", "Nintendo 64", Core("mupen64plus_next_gles3", "Mupen64Plus-Next", com.brumeh.pocketbolts.R.string.trait_standard),
            others = listOf(Core("parallel_n64", "ParaLLEl N64", com.brumeh.pocketbolts.R.string.trait_alternative))),
        GameSystem("nds", "Nintendo DS", Core("melondsds", "melonDS DS", com.brumeh.pocketbolts.R.string.trait_accurate),
            others = listOf(Core("desmume", "DeSmuME", com.brumeh.pocketbolts.R.string.trait_alternative))),
        GameSystem("arcade", "Arcade", Core("fbneo", "FinalBurn Neo", com.brumeh.pocketbolts.R.string.trait_standard),
            others = listOf(Core("mame2003_plus", "MAME 2003-Plus", com.brumeh.pocketbolts.R.string.trait_light_mame), Core("mamearcade", "MAME", com.brumeh.pocketbolts.R.string.trait_current_mame))),
        GameSystem("dreamcast", "Dreamcast", Core("flycast", "Flycast", com.brumeh.pocketbolts.R.string.trait_standard)),
        GameSystem("psp", "PSP", Core("ppsspp", "PPSSPP", com.brumeh.pocketbolts.R.string.trait_standard)),
        GameSystem("atari2600", "Atari 2600", Core("stella", "Stella", com.brumeh.pocketbolts.R.string.trait_standard)),
        GameSystem("atarilynx", "Atari Lynx", Core("handy", "Handy", com.brumeh.pocketbolts.R.string.trait_standard),
            others = listOf(Core("mednafen_lynx", "Beetle Lynx", com.brumeh.pocketbolts.R.string.trait_alternative))),
        GameSystem("ngp", "Neo Geo Pocket", Core("mednafen_ngp", "Beetle NeoPop", com.brumeh.pocketbolts.R.string.trait_standard),
            others = listOf(Core("race", "RACE", com.brumeh.pocketbolts.R.string.trait_light))),
        GameSystem("wonderswan", "WonderSwan", Core("mednafen_wswan", "Beetle Cygne", com.brumeh.pocketbolts.R.string.trait_standard, "Beetle WonderSwan")),
        GameSystem("virtualboy", "Virtual Boy", Core("mednafen_vb", "Beetle VB", com.brumeh.pocketbolts.R.string.trait_standard)),
        // configDir is the core's corename from its info file.
        GameSystem("dos", "DOS", Core("dosbox_pure", "DOSBox Pure", com.brumeh.pocketbolts.R.string.trait_mouse, "DOSBox-pure"), games = com.brumeh.pocketbolts.R.string.systems_games_dos),
        GameSystem("scummvm", "ScummVM", Core("scummvm", "ScummVM", com.brumeh.pocketbolts.R.string.trait_mouse), games = com.brumeh.pocketbolts.R.string.systems_games_scummvm, startsOff = true),
    )

    /**
     * Data files a core needs beside it, as RetroArch's Core System Files Downloader installs them:
     * the buildbot zip and the one folder it holds, unpacked into RetroArch's system folder. ScummVM's
     * engines stop without their data ("Unable to locate the 'sky.cpt' engine data file").
     */
    val systemFiles = mapOf("scummvm" to ("ScummVM.zip" to "scummvm"))

    fun systemFilesUrl(zip: String) = "https://buildbot.libretro.com/assets/system/$zip"

    fun coreUrl(lib: String) = "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/${lib}_libretro_android.so.zip"
}
