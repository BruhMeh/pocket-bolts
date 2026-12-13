package com.brumeh.pocketbolts.folders

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/** One file of a copy as the scan saw it, so a move or delete can tell it changed since. */
data class Part(val path: String, val size: Long, val modified: Long)

/**
 * One copy of a game, grouped as the organizer groups games: a file, a set (cue + bins, gdi +
 * tracks, m3u + discs) or a game folder ([isFolder], which moves as one). [files]: every file in it.
 */
data class Copy(val path: String, val files: List<Part>, val system: String?, val hasSave: Boolean = false, val isFolder: Boolean = false) {
    val size: Long get() = files.sumOf { it.size }

    /** What moves or is deleted: the folder itself, or each file. */
    val moved: List<String> get() = if (isFolder) listOf(path) else files.map { it.path }
}

/**
 * Copies with the same content, or with [regions] releases of one game from other regions ([names]
 * beside [copies], [game] its title). The copy at [stays] stays; with [keepAll] none goes.
 * [savesBoth]: it started as Keep all because a copy that would go has a save.
 */
data class Group(
    val copies: List<Copy>,
    val stays: Int,
    val keepAll: Boolean = false,
    val savesBoth: Boolean = false,
    val regions: Boolean = false,
    val names: List<GameName> = emptyList(),
    val game: String? = null,
) {
    /** No release of this game is American: the card says which region it keeps. */
    val noAmerican: Boolean get() = regions && names.none { it.regionRank == 0 }
    val going: List<Copy> get() = if (keepAll) emptyList() else copies.filterIndexed { i, _ -> i != stays }
    val system: String? get() = copies[stays].system ?: copies.firstNotNullOfOrNull { it.system }
}

/** Exact copies in the ROMs folder: which copies match, and which one stays by default. */
object Duplicates {
    /** The holding folder at the top of each storage. */
    const val HOLDING = "Pocket Bolts duplicates"

    /** Its log: one line per copy Bolts moved there, the copy's paths under the storage, tab-separated. */
    const val LOG = ".pocket-bolts-log"

    /** Sheets name their files: two copies of a set match on the data, whatever the files are called. */
    private val SHEETS = setOf("cue", "gdi", "m3u")

    /** What RetroArch writes next to a game's name: saves of the cores Bolts sets up, and states. */
    private val SAVE = Regex("""(srm|sav|rtc|eep|fla|sra|mpk|mcd|mcr|dsv|\d+\.mcr|state\d*(\.auto)?)(\.png)?""", RegexOption.IGNORE_CASE)

    /** [found] as a copy, with the size and date of every file and whether it has a save in [saveDirs]. */
    fun copyOf(found: Found, saveDirs: List<File>): Copy {
        val main = File(found.path)
        fun part(f: File) = Part(f.invariantSeparatorsPath, f.length(), f.lastModified())
        val folder = main.isDirectory
        val files = if (folder) main.walkTopDown().filter { it.isFile }.map(::part).toList() else (listOf(found.path) + found.parts).map { part(File(it)) }
        return Copy(found.path, files, found.system, hasSave(found.path, folder, saveDirs), folder)
    }

    /** What standalone emulators keep beside the ROM (WatermelonDS, SeedlessDS, melonDS): saves and states. */
    private val BESIDE = Regex("""(sav|dsv|srm|ml\d|dss|_\d+\.dss)""", RegexOption.IGNORE_CASE)

    /**
     * Whether a save or state exists for the game at [path]. RetroArch sorts both by content folder
     * and, as set up here, by core: <saves>/<folder the game is in>/<core>/<name>.srm; an m3u folder is
     * its own content folder. Standalone DS emulators keep theirs beside the ROM: <name>.sav, or <file name>.sav.
     */
    fun hasSave(path: String, isFolder: Boolean, saveDirs: List<File>): Boolean {
        val name = path.substringAfterLast('/')
        val folder = if (isFolder) name else path.substringBeforeLast('/').substringAfterLast('/')
        val base = name.substringBeforeLast('.')
        fun named(n: String, stem: String, rule: Regex): Boolean {
            if (!n.startsWith(stem, ignoreCase = true)) return false
            val rest = n.substring(stem.length)
            return (rest.startsWith(".") && rule.matches(rest.drop(1))) || (rest.startsWith("_") && rule.matches(rest))
        }
        // Sorted by content folder (Bolts' profile), and by core too when RetroArch's sort_*_enable is on:
        // <dir>/<folder>/ and <dir>/<folder>/<core>/. Other content folders are other copies' saves.
        fun has(d: File) = d.list()?.any { named(it, base, SAVE) } == true
        if (saveDirs.any { d -> val c = File(d, folder); has(c) || c.listFiles()?.any { it.isDirectory && has(it) } == true }) return true
        if (isFolder) return false
        return File(path).parentFile?.list()?.any { it != name && (named(it, base, BESIDE) || named(it, name, BESIDE)) } == true
    }

    /**
     * The default for copies with the same content: a copy with a save stays (two with saves: Keep
     * all), then the one in its console's own folder (ROMs/gba), then the shorter path.
     */
    fun choose(copies: List<Copy>, roms: String): Group {
        val order = copies.withIndex().sortedWith(
            compareBy<IndexedValue<Copy>>(
                { !it.value.hasSave },
                { !it.value.path.substringBeforeLast('/').equals("$roms/${it.value.system}", ignoreCase = true) },
                { it.value.path.length },
                { it.value.path },
            ),
        )
        val both = copies.count { it.hasSave } > 1
        return Group(copies, order.first().index, keepAll = both, savesBoth = both)
    }

    /** The release in [c], a single cartridge file or a zip of one, by checksum in the game names tables; null otherwise. */
    fun recognize(names: GameNames, c: Copy): GameName? {
        val system = c.system ?: return null
        if (c.isFolder || c.files.size != 1 || names.table(system) == null) return null
        val f = File(c.path)
        return runCatching {
            if (!f.extension.equals("zip", true)) names.identify(system, f)
            else ZipFile(f).use { z ->
                val e = z.entries().asSequence().filterNot { it.isDirectory }.toList().singleOrNull() ?: return null
                names.identify(system, e.size, e.crc.toInt()) { z.getInputStream(e) }
            }
        }.getOrNull()
    }

    /**
     * Which release of a game stays: a retail one before a beta, prototype, demo or re-release; then
     * USA or World (a list with USA counts), Europe, Japan, any other; the latest revision; one with
     * English; the shorter path.
     */
    val ORDER: Comparator<Pair<Copy, GameName>> = compareBy<Pair<Copy, GameName>>({ it.second.belowRetail }, { it.second.regionRank })
        .thenComparator { a, b -> GameName.compareRevisions(b.second.revision, a.second.revision) }
        .thenBy { !it.second.english }
        .thenBy { it.first.path.length }
        .thenBy { it.first.path }

    /**
     * Other regions: [versions] (one copy per content, with its release) of one console that are
     * the same game by the table's group. Pirate, unlicensed and aftermarket releases stay out. The
     * first in [ORDER] stays; if one that would go has a save, the group starts as Keep all.
     */
    fun regionGroups(versions: List<Pair<Copy, GameName>>): List<Group> =
        versions.filterNot { it.second.leaveAlone }
            .groupBy { (c, n) -> c.system to n.groupKey }.values
            .filter { g -> g.map { it.second.name }.distinct().size > 1 }
            .map { g ->
                val sorted = g.sortedWith(ORDER)
                val saved = sorted.drop(1).any { it.first.hasSave }
                Group(sorted.map { it.first }, 0, keepAll = saved, savesBoth = saved, regions = true, names = sorted.map { it.second }, game = sorted.first().second.title)
            }

    /** The SHA-1 of a CHD's raw data from its header (v3 to v5): two CHDs compare without reading them. */
    fun chdDataHash(head: ByteArray): String? {
        if (head.size < 124 || String(head, 0, 8, Charsets.ISO_8859_1) != "MComprHD") return null
        val version = (12..15).fold(0) { v, i -> (v shl 8) or (head[i].toInt() and 0xff) }
        val at = when (version) { 5 -> 64; 4 -> 88; 3 -> 80; else -> return null }
        val sha = head.copyOfRange(at, at + 20)
        return if (sha.all { it == 0.toByte() }) null else hex(sha)
    }

    internal fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** One file's share of a copy's content: a key known without reading (CHD), or bytes to hash (a file, or a zip's only entry). */
    internal class Piece(val file: File, val entry: String?, val size: Long, val crc: Long?, val known: String?) {
        val cacheKey: String get() = if (entry == null) file.invariantSeparatorsPath else "${file.invariantSeparatorsPath}!$entry"
    }

    internal fun pieces(c: Copy): List<Piece> {
        val data = c.files.filter { it.path.substringAfterLast('.').lowercase() !in SHEETS }.ifEmpty { c.files }
        return data.map { p ->
            val f = File(p.path)
            when (f.extension.lowercase()) {
                "chd" -> chdDataHash(head(f))?.let { Piece(f, null, p.size, null, "chd:$it") }
                "zip" -> if (c.files.size == 1) onlyEntry(f)?.let { e -> Piece(f, e.name, e.size, e.crc, null) } else null
                else -> null
            } ?: Piece(f, null, p.size, null, null)
        }
    }

    private fun head(f: File): ByteArray = runCatching {
        java.io.RandomAccessFile(f, "r").use { r -> ByteArray(minOf(124L, r.length()).toInt()).also(r::readFully) }
    }.getOrDefault(ByteArray(0))

    private fun onlyEntry(f: File) = runCatching {
        ZipFile(f).use { z -> z.entries().asSequence().filterNot { it.isDirectory }.toList().singleOrNull()?.takeIf { it.size >= 0 } }
    }.getOrNull()
}

/** Finds copies with the same content, reading only files that share a size with another. */
class DuplicateFinder(private val cacheFile: File) {
    @Serializable
    data class Hashed(val size: Long, val modified: Long, val sha1: String)

    private val serializer = MapSerializer(String.serializer(), Hashed.serializer())

    /**
     * Groups of copies with the same content: the same bytes, a zip's only entry against a loose
     * file (the zip's CRC and size first, then a full hash), CHDs by their data hash. Sets compare
     * as one unit. Hashes are cached by path, size and date, so the next scan reads only new or
     * changed files. [onProgress]: bytes read, bytes to read, the system being read; small files first.
     */
    suspend fun find(copies: List<Copy>, onProgress: (Long, Long, String?) -> Unit = { _, _, _ -> }): List<List<Copy>> {
        val pieces = copies.associateWith(Duplicates::pieces)
        fun sig(c: Copy) = pieces.getValue(c).map { it.known ?: "size:${it.size}" }.sorted()
        val buckets = copies.groupBy(::sig).values.filter { it.size > 1 }.flatMap { b ->
            // Zip entries carry their CRC: copies that are all zips (or CHDs) split by it without reading anything.
            if (b.all { c -> pieces.getValue(c).all { it.known != null || it.crc != null } })
                b.groupBy { c -> pieces.getValue(c).map { it.known ?: "crc:${it.crc}" }.sorted() }.values.filter { it.size > 1 }
            else listOf(b)
        }
        val old = load()
        val hashed = mutableMapOf<String, Hashed>()
        fun fresh(p: Duplicates.Piece) = old[p.cacheKey]?.takeIf { it.size == p.size && it.modified == p.file.lastModified() }
        val todo = buckets.flatten().flatMap { c -> pieces.getValue(c).filter { it.known == null }.map { it to c.system } }.distinctBy { it.first.cacheKey }
        todo.forEach { (p) -> fresh(p)?.let { hashed[p.cacheKey] = it } }
        val need = todo.filter { (p) -> p.cacheKey !in hashed }.sortedBy { it.first.size }
        val total = need.sumOf { it.first.size }
        var done = 0L
        try {
            for ((p, system) in need) {
                val modified = p.file.lastModified()
                try {
                    hashed[p.cacheKey] = Hashed(p.size, modified, sha1(p) { n -> done += n; onProgress(done, total, system) })
                } catch (_: IOException) {
                    // Gone or unreadable since the listing: that copy is left out.
                }
            }
        } finally {
            val listed = pieces.values.flatten().map { it.cacheKey }.toSet()
            runCatching { cacheFile.writeText(Json.encodeToString(serializer, old.filterKeys { it in listed } + hashed)) }
        }
        fun key(c: Copy): String? = pieces.getValue(c).map { p -> p.known ?: (hashed[p.cacheKey]?.sha1 ?: return null) + ":" + p.size }.sorted().joinToString("|")
        return buckets.flatMap { b -> b.mapNotNull { c -> key(c)?.let { it to c } }.groupBy({ it.first }, { it.second }).values.filter { it.size > 1 } }
    }

    private fun load(): Map<String, Hashed> = runCatching { Json.decodeFromString(serializer, cacheFile.readText()) }.getOrDefault(emptyMap())

    private suspend fun sha1(p: Duplicates.Piece, read: (Long) -> Unit): String {
        val md = MessageDigest.getInstance("SHA-1")
        val buf = ByteArray(1 shl 20)
        suspend fun drain(input: java.io.InputStream) {
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                read(n.toLong())
            }
        }
        if (p.entry == null) p.file.inputStream().use { drain(it) }
        else ZipFile(p.file).use { z -> z.getInputStream(z.getEntry(p.entry) ?: throw IOException("entry gone")).use { drain(it) } }
        return Duplicates.hex(md.digest())
    }
}

/**
 * The holding folder at the top of each storage in [volumes]: a copy moves there by rename, keeping
 * its path under it, and its log (not the organizer's last-run log) says what Bolts put there.
 */
class Holding(private val volumes: List<String>) {
    data class Done(val done: Int, val failed: Int, val bytes: Long)
    data class Held(val copies: Int, val bytes: Long, val volumes: List<String>)
    data class Back(val back: Int, val there: Int)

    private fun volume(path: String) = volumes.filter { path.startsWith("$it/") }.maxByOrNull { it.length }
    private fun dir(volume: String) = File(volume, Duplicates.HOLDING)

    /** A copy as the scan saw it: every file still there with the same size and date. */
    private fun unchanged(c: Copy) = c.files.all { p -> File(p.path).let { it.isFile && it.length() == p.size && it.lastModified() == p.modified } }

    /**
     * Moves [copies] into the holding folder of their own storage: a rename, never a copy, and never
     * over a file. A copy that changed since the scan, or whose rename fails, stays where it is.
     */
    fun move(copies: List<Copy>): Done {
        var done = 0
        var failed = 0
        var bytes = 0L
        for (c in copies) {
            val v = volume(c.path)
            if (v == null || !unchanged(c)) { failed++; continue }
            val rel = c.moved.map { it.removePrefix(v) }
            val pairs = rel.map { File(v + it) to File(dir(v).invariantSeparatorsPath + it) }
            if (pairs.any { it.second.exists() }) { failed++; continue }
            val ok = mutableListOf<Pair<File, File>>()
            for ((from, to) in pairs) {
                to.parentFile!!.mkdirs()
                if (from.renameTo(to)) ok += from to to else break
            }
            if (ok.size < pairs.size) {
                ok.forEach { (from, to) -> to.renameTo(from) }
                failed++
                continue
            }
            File(dir(v), Duplicates.LOG).appendText(rel.joinToString("\t", postfix = "\n"))
            done++
            bytes += c.size
        }
        return Done(done, failed, bytes)
    }

    /** Deletes [copies] for good, each only if unchanged since the scan. */
    fun delete(copies: List<Copy>): Done {
        var done = 0
        var failed = 0
        var bytes = 0L
        for (c in copies) {
            if (!unchanged(c) || !c.moved.all { File(it).deleteRecursively() }) { failed++; continue }
            done++
            bytes += c.size
        }
        return Done(done, failed, bytes)
    }

    private fun log(d: File): List<List<String>> =
        File(d, Duplicates.LOG).takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }?.map { it.split('\t') }.orEmpty()

    private fun files(d: File) = d.walkTopDown().filter { it.isFile && it.name != Duplicates.LOG }.toList()

    /**
     * Everything in the holding folders: copies Bolts logged that are still there, plus each file
     * put there by hand; their size; the storages that have one.
     */
    fun held(): Held {
        var copies = 0
        var bytes = 0L
        val where = mutableListOf<String>()
        for (v in volumes) {
            val d = dir(v)
            val files = files(d)
            if (files.isEmpty()) continue
            val root = d.invariantSeparatorsPath
            val logged = log(d).filter { u -> u.any { File(root + it).exists() } }
            val paths = logged.flatten().map { root + it }
            copies += logged.size + files.count { f -> val p = f.invariantSeparatorsPath; paths.none { p == it || p.startsWith("$it/") } }
            bytes += files.sumOf { it.length() }
            where += v
        }
        return Held(copies, bytes, where)
    }

    /**
     * Puts every logged copy back where it was. A file whose place is taken now stays in the holding
     * folder, never overwriting; so does anything put there by hand.
     */
    fun putBack(): Back {
        var back = 0
        var there = 0
        for (v in volumes) {
            val d = dir(v)
            if (!d.isDirectory) continue
            val root = d.invariantSeparatorsPath
            val left = mutableListOf<List<String>>()
            for (u in log(d)) {
                val present = u.filter { File(root + it).exists() }
                if (present.isEmpty()) continue
                val stuck = present.filterNot { r ->
                    val to = File(v + r)
                    !to.exists() && to.parentFile!!.let { it.isDirectory || it.mkdirs() } && File(root + r).renameTo(to)
                }
                if (stuck.isEmpty()) back++ else { there++; left += stuck }
            }
            val log = File(d, Duplicates.LOG)
            if (left.isEmpty()) log.delete() else log.writeText(left.joinToString("") { it.joinToString("\t", postfix = "\n") })
            // Folders the moves left empty, deepest first, then the holding folder itself if nothing is left.
            d.walkBottomUp().filter { it.isDirectory }.forEach { it.delete() }
        }
        return Back(back, there)
    }

    /** Deletes everything in the holding folders, logged or not. Returns the bytes freed. */
    fun empty(): Long {
        var freed = 0L
        for (v in volumes) {
            val d = dir(v)
            if (!d.isDirectory) continue
            val size = files(d).sumOf { it.length() }
            if (d.deleteRecursively()) freed += size
        }
        return freed
    }
}
