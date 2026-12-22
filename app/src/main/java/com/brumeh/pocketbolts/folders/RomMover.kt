package com.brumeh.pocketbolts.folders

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipFile

/** Finds games on disk, moves or copies them as planned and undoes the last run. Needs all-files access. */
class RomMover(private val logFile: File) {

    data class Scan(val found: List<Found>, val consoleFolders: List<String>)

    data class Result(val done: Int, val existed: Int, val failed: Int, val failedNames: List<String> = emptyList()) {
        /** Up to three of the failed files' names, then how many more: "a.zip, b.zip, c.zip +2". */
        fun failedList() = failedNames.take(3).joinToString(", ") + if (failedNames.size > 3) " +${failedNames.size - 3}" else ""
    }

    /** What an undo did: [files] put back, or with [copies] the copies it removed (the originals never moved). */
    data class Undone(val files: Int, val copies: Boolean)

    @Serializable
    data class Entry(val from: String, val to: String, val copied: Boolean)

    /** What the last run did, so it can be undone: written after every step. */
    @Serializable
    data class Log(val entries: List<Entry> = emptyList(), val playlists: List<String> = emptyList(), val dirs: List<String> = emptyList())

    /**
     * Games under [roots], [maxDepth] folders deep. [skip]: the app's own folders. Folders named
     * after a console are listed in [Scan.consoleFolders] and left out unless [includeConsoleFolders].
     * [skipNames]: folder names never entered (lowercase); [onFound] gets the count after each folder.
     */
    fun scan(roots: List<String>, skip: Set<String>, includeConsoleFolders: Boolean, maxDepth: Int = 4, skipNames: Set<String> = SKIP, onFound: (Int) -> Unit = {}): Scan {
        val found = mutableListOf<Found>()
        val consoleFolders = mutableListOf<String>()
        fun visit(dir: File, depth: Int) {
            val entries = dir.listFiles() ?: return
            for (d in entries.filter { it.isDirectory }.sortedBy { it.name.lowercase() }) {
                val name = d.name
                if (name.startsWith(".") || name.lowercase() in skipNames || d.invariantSeparatorsPath in skip || (depth == 0 && name.equals("Android", true))) continue
                // What a folder holds comes first: "Monkey Island (ScummVM)" is one game, not a console folder.
                val whole = whole(d)
                if (whole != null) { found += whole; continue }
                if (Organizer.systemOf(name) != null && !includeConsoleFolders) { consoleFolders += d.invariantSeparatorsPath; continue }
                // An .m3u folder that is not one game is left alone.
                if (!name.endsWith(".m3u", true) && depth + 1 < maxDepth) visit(d, depth + 1)
            }
            val files = entries.filter { it.isFile }.map { it.name }.sorted()
            found += Organizer.identify(
                dir.invariantSeparatorsPath, files,
                read = { n -> File(dir, n).takeIf { it.length() < 1_000_000 }?.readText() },
                zipNames = { n -> runCatching { ZipFile(File(dir, n)).use { z -> z.entries().asSequence().map { it.name }.toList() } }.getOrNull() },
                head = { n -> runCatching { java.io.RandomAccessFile(File(dir, n), "r").use { f -> ByteArray(minOf(Organizer.HEAD.toLong(), f.length()).toInt()).also(f::readFully) } }.getOrNull() },
            )
            onFound(found.size)
        }
        // A picked folder that is itself one game moves whole, as it would inside another folder.
        roots.distinct().map(::File).filter { it.isDirectory }.forEach { root -> whole(root)?.let { found += it } ?: visit(root, 0) }
        return Scan(found.map { f -> f.copy(size = (listOf(f.path) + f.parts).sumOf { sizeOf(File(it)) }) }, consoleFolders)
    }

    /** [d] as one game: ES-DE's multi-disc folder (Game.m3u holding the discs and its m3u) or a PS3, Wii U or Xbox game folder. */
    private fun whole(d: File): Found? {
        if (d.name.endsWith(".m3u", true)) {
            val inner = Organizer.identify(d.invariantSeparatorsPath, d.list().orEmpty().sorted(), { n -> File(d, n).readText() }, { null }).singleOrNull()
            return inner?.copy(path = d.invariantSeparatorsPath, parts = emptyList())
        }
        return Organizer.gameFolder(d.list().orEmpty().toList())?.let { Found(d.invariantSeparatorsPath, system = it) }
    }

    /**
     * Runs [plan]: moves (or copies, with [copy]) each file, never over an existing one. A move on
     * one volume is a rename; across volumes it copies, checks the size and only then deletes.
     */
    fun run(plan: Plan, copy: Boolean, onProgress: (Int, Int, String) -> Unit): Result {
        var log = Log()
        var done = 0
        var existed = 0
        val failed = mutableListOf<String>()
        plan.steps.forEachIndexed { i, step ->
            onProgress(i, plan.steps.size, step.from.substringAfterLast('/'))
            val from = File(step.from)
            val to = File(step.to)
            if (to.exists()) { existed++; return@forEachIndexed }
            val newDirs = generateSequence(to.parentFile) { it.parentFile }.takeWhile { !it.exists() }.map { it.path }.toList()
            log = log.copy(dirs = log.dirs + newDirs)
            if (runCatching { transfer(from, to, copy) }.isSuccess) {
                done++
                log = log.copy(entries = log.entries + Entry(step.from, step.to, copy))
            } else failed += step.from.substringAfterLast('/')
            save(log)
        }
        for ((path, lines) in plan.playlists) {
            val f = File(path)
            if (f.exists() || !f.parentFile!!.isDirectory) continue
            f.writeText(lines.joinToString("\n", postfix = "\n"))
            log = log.copy(playlists = log.playlists + path)
            save(log)
        }
        return Result(done, existed, failed.size, failed)
    }

    fun canUndo() = logFile.exists()

    /** Puts back what the last run moved, deletes what it copied or wrote. */
    fun undo(onProgress: (Int, Int, String) -> Unit): Undone {
        val log = runCatching { Json.decodeFromString(Log.serializer(), logFile.readText()) }.getOrNull() ?: return Undone(0, false)
        log.playlists.forEach { File(it).delete() }
        var restored = 0
        log.entries.asReversed().forEachIndexed { i, e ->
            onProgress(i, log.entries.size, e.to.substringAfterLast('/'))
            val ok = runCatching {
                if (e.copied) File(e.to).deleteRecursively()
                else if (!File(e.from).exists()) transfer(File(e.to), File(e.from), copy = false)
            }.isSuccess
            if (ok) restored++
        }
        // Folders the run made, deepest first, only if empty now.
        log.dirs.distinct().sortedByDescending { it.length }.forEach { File(it).delete() }
        logFile.delete()
        return Undone(restored, log.entries.isNotEmpty() && log.entries.all { it.copied })
    }

    private fun save(log: Log) = logFile.writeText(Json.encodeToString(Log.serializer(), log))

    private fun transfer(from: File, to: File, copy: Boolean) {
        to.parentFile!!.mkdirs()
        if (!copy && from.renameTo(to)) return
        val size = sizeOf(from)
        if (to.parentFile!!.usableSpace <= size) throw com.brumeh.pocketbolts.NoSpace()
        try {
            if (from.isDirectory) from.copyRecursively(to) else from.copyTo(to)
            if (sizeOf(to) != size) throw com.brumeh.pocketbolts.CopyIncomplete()
        } catch (t: Throwable) {
            to.deleteRecursively()
            throw t
        }
        if (!copy) check(from.deleteRecursively())
    }

    private fun sizeOf(f: File): Long = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()

    private companion object {
        /** Emulator data, frontends and media: never games to move. */
        val SKIP = setOf(
            "retroarch", "es-de", "es-de companion", "psp", "armsx2", "armsx3", "duckstation", "dolphin-emu",
            "citra-emu", "azahar", "azaharrf", "eden", "yuzu", "cemu", "dcim", "pictures", "music", "movies", "alarms",
            "notifications", "podcasts", "ringtones", "recordings", "audiobooks", "lost.dir", "bios",
            "saves", "states", "thumbnails", Duplicates.HOLDING.lowercase(),
        )
    }
}
