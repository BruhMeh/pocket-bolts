package com.brumeh.retrosetup.bios

/** A known BIOS dump from libretro's System.dat: its path under the BIOS folder and its MD5. */
data class KnownBios(val name: String, val size: Long, val md5: String)

/**
 * What a system needs in the BIOS folder: any one of [names] (regions or revisions of the same
 * BIOS). [optional]: the core runs without it (built-in or HLE BIOS), it only helps.
 */
data class BiosNeed(val system: String, val label: String, val names: List<String>, val optional: Boolean = false)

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
        BiosNeed("psx", "PlayStation BIOS", listOf("scph5501.bin", "scph5500.bin", "scph5502.bin", "scph1001.bin", "scph7001.bin"), optional = true),
        BiosNeed("segacd", "Sega CD BIOS", listOf("bios_CD_U.bin", "bios_CD_E.bin", "bios_CD_J.bin")),
        BiosNeed("pcengine", "PC Engine CD System Card (CD games only)", listOf("syscard3.pce"), optional = true),
        BiosNeed("dreamcast", "Dreamcast boot ROM", listOf("dc/dc_boot.bin"), optional = true),
        BiosNeed("atarilynx", "Lynx boot ROM", listOf("lynxboot.img")),
        BiosNeed("arcade", "Neo Geo BIOS (Neo Geo games only)", listOf("neogeo.zip"), optional = true),
        BiosNeed("gba", "Game Boy Advance BIOS", listOf("gba_bios.bin"), optional = true),
        BiosNeed("nds", "Nintendo DS ARM7 BIOS", listOf("bios7.bin"), optional = true),
        BiosNeed("nds", "Nintendo DS ARM9 BIOS", listOf("bios9.bin"), optional = true),
        BiosNeed("nds", "Nintendo DS firmware", listOf("firmware.bin"), optional = true),
        BiosNeed("gb", "Game Boy boot ROM", listOf("gb_bios.bin"), optional = true),
        BiosNeed("gbc", "Game Boy Color boot ROM", listOf("gbc_bios.bin"), optional = true),
    )

    /**
     * Matches the files found ([md5 → paths], absolute) against [needs]. A file counts only when its
     * MD5 is a known good dump of one of the names, wherever it is and whatever it is called.
     */
    fun check(known: List<KnownBios>, found: Map<String, List<String>>, biosDir: String): List<BiosStatus> =
        needs.map { need ->
            val wanted = known.filter { it.name in need.names }
            val hits = wanted.flatMap { k -> found[k.md5].orEmpty().map { path -> k.name to path } }
            val inPlace = hits.firstOrNull { (name, path) -> path == "$biosDir/$name" }
            when {
                inPlace != null -> BiosStatus(need, BiosState.OK, inPlace.first)
                hits.isNotEmpty() -> BiosStatus(need, BiosState.FOUND_ELSEWHERE, hits.first().first, hits.first().second)
                else -> BiosStatus(need, BiosState.MISSING)
            }
        }
}
