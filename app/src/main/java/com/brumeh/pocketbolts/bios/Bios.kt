package com.brumeh.pocketbolts.bios

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R
/** A known BIOS dump from libretro's System.dat: its path under the BIOS folder and its MD5. */
data class KnownBios(val name: String, val size: Long, val md5: String)

/**
 * What a system needs in the BIOS folder: any one of [names] (regions or revisions of the same
 * BIOS). [optional]: the core runs without it (built-in or HLE BIOS), it only helps.
 */
data class BiosNeed(
    val system: String,
    @StringRes val label: Int,
    val names: List<String>,
    val optional: Boolean = false,
    /** Any known dump whose System.dat name starts with this counts (PS2: dozens of regions and revisions). */
    val prefix: String? = null,
    /** Where such dumps go under the BIOS folder, under their own file names (PS2: ps2/). */
    val folder: String? = null,
)

enum class BiosState { OK, FOUND_ELSEWHERE, MISSING }

data class BiosStatus(val need: BiosNeed, val state: BiosState, val file: String? = null, val source: String? = null)

object Bios {
    const val SYSTEM_DAT = "https://raw.githubusercontent.com/libretro/libretro-database/master/dat/System.dat"

    private val romLine = Regex("""rom \( name (?:"([^"]+)"|(\S+)) size (\d+) .*?md5 ([0-9a-fA-F]{32})""")

    fun parse(dat: String): List<KnownBios> = romLine.findAll(dat).map { m ->
        KnownBios(m.groupValues[1].ifEmpty { m.groupValues[2] }, m.groupValues[3].toLong(), m.groupValues[4].lowercase())
    }.toList()

    /** Our systems and the BIOS their recommended cores read. */
    val needs = listOf(
        // SwanStation and Beetle PSX, our PS1 cores, start no game without it (PCSX ReARMed's HLE BIOS is not ours any more).
        BiosNeed("psx", R.string.bios_psx, listOf("scph5501.bin", "scph5500.bin", "scph5502.bin", "scph1001.bin", "scph7001.bin")),
        BiosNeed("segacd", R.string.bios_segacd, listOf("bios_CD_U.bin", "bios_CD_E.bin", "bios_CD_J.bin")),
        BiosNeed("pcengine", R.string.bios_pce, listOf("syscard3.pce"), optional = true),
        BiosNeed("dreamcast", R.string.bios_dreamcast, listOf("dc/dc_boot.bin"), optional = true),
        BiosNeed("atarilynx", R.string.bios_atarilynx, listOf("lynxboot.img")),
        BiosNeed("arcade", R.string.bios_neogeo, listOf("neogeo.zip"), optional = true),
        BiosNeed("gba", R.string.bios_gba, listOf("gba_bios.bin"), optional = true),
        BiosNeed("nds", R.string.bios_nds7, listOf("bios7.bin"), optional = true),
        BiosNeed("nds", R.string.bios_nds9, listOf("bios9.bin"), optional = true),
        BiosNeed("nds", R.string.bios_ndsfw, listOf("firmware.bin"), optional = true),
        BiosNeed("gb", R.string.bios_gb, listOf("gb_bios.bin"), optional = true),
        BiosNeed("gbc", R.string.bios_gbc, listOf("gbc_bios.bin"), optional = true),
        // ARMSX2 (standalone) is pointed at this folder in its own setup. System.dat lists the
        // dumps under pcsx2/bios/ (RetroArch's PS2 core); they live in BIOS/ps2 (ES-DE's name).
        BiosNeed("ps2", R.string.bios_ps2, emptyList(), prefix = "pcsx2/bios/", folder = PS2_BIOS_DIR),
    )

    const val PS2_BIOS_DIR = "ps2/"

    /**
     * Matches the files found ([md5 → paths], absolute) against [needs]. A file counts only when its
     * MD5 is a known good dump of one of the names, wherever it is and whatever it is called.
     */
    fun check(known: List<KnownBios>, found: Map<String, List<String>>, biosDir: String): List<BiosStatus> =
        needs.map { need ->
            val wanted = known.filter { it.name in need.names || (need.prefix != null && it.name.startsWith(need.prefix)) }
            // A dump kept in a folder of its own is named there by its file name.
            val hits = wanted.flatMap { k -> found[k.md5].orEmpty().map { path -> (need.folder?.let { f -> f + path.substringAfterLast('/') } ?: k.name) to path } }
            val inPlace = hits.firstOrNull { (name, path) -> path == "$biosDir/$name" }
            when {
                inPlace != null -> BiosStatus(need, BiosState.OK, inPlace.first)
                hits.isNotEmpty() -> BiosStatus(need, BiosState.FOUND_ELSEWHERE, hits.first().first, hits.first().second)
                else -> BiosStatus(need, BiosState.MISSING)
            }
        }
}
