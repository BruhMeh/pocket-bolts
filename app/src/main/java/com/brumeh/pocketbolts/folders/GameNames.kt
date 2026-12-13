package com.brumeh.pocketbolts.folders

import java.io.File
import java.io.InputStream
import java.util.zip.CRC32

/**
 * One No-Intro cartridge release, as the bundled tables name it, e.g.
 * "Legend of Zelda, The - A Link to the Past (USA) (Rev 1)". [group]: the Retool group that joins
 * the same game under other titles (a regional retitle); empty when the title is the group.
 */
data class GameName(val name: String, val group: String = "") {
    /** The name up to its first tag: "Legend of Zelda, The - A Link to the Past". */
    val title: String get() = listOf(name.indexOf(" ("), name.indexOf(" [")).filter { it >= 0 }.minOrNull()?.let { name.substring(0, it) } ?: name

    /** Releases with the same key are the same game. */
    val groupKey: String get() = group.ifEmpty { title }.lowercase()

    private val tags: List<String> get() = TAG.findAll(name.substring(title.length)).map { it.groupValues[1] }.toList()

    /** The region tag's entries ("USA", "Europe"), empty when the name has none. */
    val regions: List<String> get() = tags.firstOrNull()?.split(", ")?.takeIf { r -> r.all { it in REGIONS } }.orEmpty()

    /** The language tag's entries ("En", "Fr"), empty when the name has none. */
    val languages: List<String> get() = tags.firstOrNull { LANGUAGES.matches(it) }?.split(',').orEmpty()

    /** American first (USA, World, or a list with USA), then Europe, then Japan, then anything else. */
    val regionRank: Int get() = when {
        regions.any { it == "USA" || it == "World" } -> 0
        "Europe" in regions -> 1
        "Japan" in regions -> 2
        else -> 3
    }

    /** English among its languages; with no language tag, an English-speaking region. */
    val english: Boolean get() = "En" in languages || (languages.isEmpty() && regions.any { it in ENGLISH_REGIONS })

    /** The revision as numbers to compare ((Rev 1) [1], (Rev B) [2], (v1.1) [1, 1]); empty for the first release. */
    val revision: List<Int> get() = tags.mapNotNull { t ->
        val rev = REVISION.matchEntire(t)?.groupValues?.get(1) ?: VERSION.matchEntire(t)?.groupValues?.get(1) ?: return@mapNotNull null
        rev.split('.').map { p -> p.toIntOrNull() ?: p.uppercase().fold(0) { n, ch -> n * 26 + (ch - 'A' + 1) } }
    }.maxWithOrNull(::compareRevisions).orEmpty()

    /** A beta, prototype, demo, sample or re-release, which a retail release beats. */
    val belowRetail: Boolean get() = tags.any { t -> BELOW_RETAIL.matches(t) || RERELEASE.any { t.contains(it, ignoreCase = true) } }

    /** Pirate, unlicensed or aftermarket: can share a title with a retail game without being it. */
    val leaveAlone: Boolean get() = tags.any { it in LEAVE_ALONE }

    companion object {
        private val TAG = Regex("""\(([^)]*)\)""")
        private val REGIONS = setOf(
            "World", "USA", "Europe", "Japan", "Asia", "Korea", "China", "Taiwan", "Hong Kong", "Brazil", "Australia", "Canada",
            "Germany", "France", "Spain", "Italy", "Netherlands", "Sweden", "Denmark", "Norway", "Finland", "UK", "Russia",
            "Poland", "Portugal", "Greece", "Mexico", "Argentina", "Scandinavia", "Latin America", "India", "Israel", "Unknown",
        )
        private val ENGLISH_REGIONS = setOf("USA", "World", "Europe", "Australia", "UK", "Canada")
        private val LANGUAGES = Regex("""[A-Z][a-z](-[A-Z][a-z]+)?(,[A-Z][a-z](-[A-Z][a-z]+)?)*""")
        private val REVISION = Regex("""(?:Rev |REV-?)([0-9A-Za-z.]+)""")
        private val VERSION = Regex("""v(\d+(?:\.\d+)*)[a-z]?""")
        private val BELOW_RETAIL = Regex("""(Beta|Proto|Demo|Sample|Kiosk|Promo|Debug)( \d+)?""")
        private val RERELEASE = listOf("Virtual Console", "Switch Online", "Classic Mini", "Collection", "e-Reader")
        private val LEAVE_ALONE = setOf("Pirate", "Unl", "Aftermarket")

        /** Higher revision wins: [1, 1] beats [1], [] is the first release. */
        fun compareRevisions(a: List<Int>, b: List<Int>): Int {
            for (i in 0 until maxOf(a.size, b.size)) {
                val d = (a.getOrNull(i) ?: -1).compareTo(b.getOrNull(i) ?: -1)
                if (d != 0) return d
            }
            return 0
        }
    }
}

/** One console's table: CRC32 and size to the release. Lines as the build script writes them. */
class NameTable(lines: Sequence<String>) {
    private val byKey = HashMap<Long, MutableList<Pair<Long, GameName>>>()

    init {
        for (line in lines) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val c = line.split('\t')
            if (c.size < 3) continue
            val crc = c[0].toLongOrNull(16) ?: continue
            byKey.getOrPut(crc) { mutableListOf() } += (c[1].toLongOrNull() ?: continue) to GameName(c[2], c.getOrElse(3) { "" })
        }
    }

    val size: Int get() = byKey.values.sumOf { it.size }

    operator fun get(crc: Int, size: Long): GameName? = byKey[crc.toLong() and 0xffffffffL]?.firstOrNull { it.first == size }?.second
}

/**
 * The bundled game names (assets/names/<system>.tsv), for cartridge systems only: one console's
 * table is read the first time it is asked for. [open] opens an asset by path.
 */
class GameNames(private val open: (String) -> InputStream?) {
    private val tables = HashMap<String, NameTable?>()

    @Synchronized
    fun table(system: String): NameTable? = tables.getOrPut(system) {
        runCatching { open("names/$system.tsv")?.bufferedReader()?.useLines { NameTable(it) } }.getOrNull()
    }

    fun lookup(system: String, crc: Int, size: Long): GameName? = table(system)?.get(crc, size)

    /** The release in [file], with the header fallbacks of [identify]. */
    fun identify(system: String, file: File): GameName? = identify(system, file.length(), null) { file.inputStream() }

    /**
     * The release whose bytes [open] gives ([size] bytes; [crc] when already known, as a zip's
     * directory has it). On a miss, the forms the tables leave out: an iNES or fwNES header (16
     * bytes), a SNES copier header (512 bytes), an N64 ROM in little-endian .n64 order. Null for
     * anything else: hacks, translations, homebrew, trimmed or unknown dumps.
     */
    fun identify(system: String, size: Long, crc: Int?, open: () -> InputStream): GameName? {
        val table = table(system) ?: return null
        table[crc ?: open().use { crc32(it, 0, false) }, size]?.let { return it }
        val head = open().use { s -> ByteArray(4).also { b -> if (fill(s, b, 4) < 4) return null } }
        fun headed(magic: String) = String(head, Charsets.ISO_8859_1) == magic
        val (skip, swap) = when {
            system == "nes" && (headed("NES\u001A") || headed("FDS\u001A")) -> 16L to false
            system == "snes" && size % 1024 == 512L -> 512L to false
            system == "n64" && head.contentEquals(byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte())) -> 0L to true
            else -> return null
        }
        return table[open().use { crc32(it, skip, swap) }, size - skip]
    }

    companion object {
        /** CRC32 of [input] after [skip] bytes; with [swap32], each 4-byte word reversed (.n64 to .z64 order). */
        fun crc32(input: InputStream, skip: Long, swap32: Boolean): Int {
            var left = skip
            while (left > 0) {
                val n = input.skip(left)
                if (n <= 0) { if (input.read() < 0) break; left-- } else left -= n
            }
            val crc = CRC32()
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = fill(input, buf, buf.size)
                if (n <= 0) break
                if (swap32) for (i in 0 until n - n % 4 step 4) {
                    buf[i] = buf[i + 3].also { buf[i + 3] = buf[i] }
                    buf[i + 1] = buf[i + 2].also { buf[i + 2] = buf[i + 1] }
                }
                crc.update(buf, 0, n)
                if (n < buf.size) break
            }
            return crc.value.toInt()
        }

        /** Reads up to [len] bytes into [buf]; fewer only at the end of the stream. */
        private fun fill(input: InputStream, buf: ByteArray, len: Int): Int {
            var n = 0
            while (n < len) {
                val r = input.read(buf, n, len - n)
                if (r < 0) break
                n += r
            }
            return n
        }
    }
}
