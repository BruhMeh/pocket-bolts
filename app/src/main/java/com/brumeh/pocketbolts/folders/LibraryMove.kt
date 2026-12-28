package com.brumeh.pocketbolts.folders

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * One folder of the library: everything under [from] is copied to the same relative path under [to].
 * [check]: BIOS, saves and states, whose files are compared by content in every check.
 */
@Serializable
data class MovePair(val from: String, val to: String, val check: Boolean = false)

/** A file (or, ending in "/", a folder that could not be listed) by the index of its [MovePair] and its path inside it. */
data class MoveItem(val folder: Int, val path: String)

/** Why a set of folders cannot be moved: one would be copied into itself, or two would share a place. */
enum class Refusal { NESTED_SOURCES, NESTED_TARGETS, TARGET_IN_SOURCE, SOURCE_IN_TARGET }

class MoveRefused(val reason: Refusal) : Exception(reason.name)

/** A volume of the move went away (an SD card taken out): the step stopped and deleted nothing more. */
class CardOut(val path: String) : IOException("volume gone: $path")

/** A copy still differs from its source after one more copy (a bad card): the delete stopped before deleting anything. */
class BadCopy(val path: String) : IOException("copy differs: $path")

/**
 * One journal line. [e]: pairs, pre (a file already at the target at the start), dir, begin, done, same,
 * conflict, big, failed, keep, back (a file brought back to the old place), abort, finished.
 */
@Serializable
internal data class MoveLine(
    val e: String,
    val r: Int = -1,
    val p: String = "",
    /** For begin: where the temp file is (t: target, s: source; b: beside) and whether it replaces a file (r). */
    val side: String = "",
    /** The source as read before it was copied. */
    val size: Long = -1,
    val mtime: Long = -1,
    /** The target as read after it was written. */
    val tsize: Long = -1,
    val tmtime: Long = -1,
    /** SHA-1 of the bytes copied (for same: of the file found there, when compared). */
    val hash: String = "",
    val pairs: List<MovePair> = emptyList(),
    val path: String = "",
)

/**
 * The journal: one JSON line per step, flushed to the card before the next step starts. Read once,
 * then kept in memory and only appended to. A line a power loss cut, or one this version does not
 * know, is skipped; it never counts as done.
 */
internal class MoveJournal(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    val lines: MutableList<MoveLine> = load()

    private fun load(): MutableList<MoveLine> {
        if (!file.exists()) return mutableListOf()
        val text = file.readText()
        // A cut line would swallow the next one: it gets its own line end first.
        if (text.isNotEmpty() && !text.endsWith("\n")) file.appendText("\n")
        return text.lineSequence().mapNotNull { runCatching { json.decodeFromString(MoveLine.serializer(), it) }.getOrNull() }.toMutableList()
    }

    fun exists() = file.exists()

    fun delete() {
        file.delete()
        lines.clear()
    }

    fun add(vararg add: MoveLine) {
        FileOutputStream(file, true).use { out ->
            out.write(add.joinToString("") { json.encodeToString(MoveLine.serializer(), it) + "\n" }.toByteArray())
            out.fd.sync()
        }
        lines += add
    }
}

/**
 * Moves a library to another place by copying: the source files are only ever read, until
 * [deleteOld] deletes the ones whose copy was just compared equal. Every file Bolts writes goes to a
 * temp name first and is renamed once complete and flushed, so a kill at any point leaves no half file
 * under a real name; the journal says which files Bolts made, and only those are ever deleted at the
 * target. A different file already at the target is never overwritten.
 *
 * Changes are suspected by size or modification time and decided by content: FAT keeps local time, so
 * a time zone change moves every time on the card, and each file is only compared with its own reading
 * on the same file system. A file that cannot be read or written is listed and the move goes on; only
 * a volume gone ([CardOut]) or a full one ([com.brumeh.pocketbolts.NoSpace]) stops it.
 */
class LibraryMove(journalFile: File, private val present: () -> Boolean = { true }) {
    private val journal = MoveJournal(journalFile)

    /** Tests: called at named points of a file write ("open <name>", "temp", "renamed"). */
    internal var hook: (String) -> Unit = {}

    /** Lists a folder; null when it cannot be listed. Tests replace it. */
    internal var listDir: (File) -> Array<File>? = { it.listFiles() }

    /** FAT32's largest file; tests lower it. */
    internal var fat32Max = FAT32_MAX

    /** Same name and size up to this size is compared by content; tests lower it. */
    internal var compareMax = COMPARE_MAX

    var pairs: List<MovePair> = journal.lines.firstOrNull { it.e == "pairs" }?.pairs.orEmpty()
        private set

    val started get() = journal.exists()
    val finished get() = journal.lines.any { it.e == "finished" }

    data class Scan(val files: Int, val bytes: Long, val big: List<MoveItem>, val failed: List<MoveItem> = emptyList()) {
        /** Room needed at the target: the files plus half a gigabyte. */
        val needed get() = bytes + ROOM
    }

    /** What the move would copy. On FAT32 ([fat32]) files over 4 GB cannot go and are listed apart. */
    fun scan(pairs: List<MovePair>, fat32: Boolean): Scan {
        val unlisted = mutableListOf<MoveItem>()
        val files = pairs.flatMapIndexed { r, pair -> sources(r, pair, unlisted) }
        val (big, fits) = files.partition { fat32 && len(it.third) > fat32Max }
        return Scan(fits.size, fits.sumOf { len(it.third) }, big.map { MoveItem(it.first, it.second) }, unlisted)
    }

    /**
     * Starts a move of [pairs] (throws [MoveRefused] when a folder would go into itself or two share a
     * place) and records the files already at each target: going back leaves those alone.
     */
    fun start(pairs: List<MovePair>) {
        check(!journal.exists()) { "a move is already in the journal" }
        refusal(pairs)?.let { throw MoveRefused(it) }
        val unlisted = mutableListOf<MoveItem>()
        val pre = pairs.flatMapIndexed { r, pair ->
            files(r, File(pair.to), unlisted).map { MoveLine("pre", r, it.first) }
        }
        // A target folder that could not be listed: what is in it is not known, so going back leaves it alone.
        journal.add(MoveLine("pairs", pairs = pairs), *pre.toTypedArray(), *unlisted.map { MoveLine("unlisted", it.folder, it.path) }.toTypedArray())
        this.pairs = pairs
    }

    data class Copied(val stopped: Boolean, val conflicts: List<MoveItem>, val big: List<MoveItem>, val failed: List<MoveItem>)

    /**
     * Copies every file not done yet, in path order; also resumes after Stop or a kill. [stop] is
     * asked between files, so the file in hand is finished. A file already there with the same name
     * and size is compared by content when it is small or in a [MovePair.check] folder: different is
     * a conflict, listed, never overwritten.
     */
    fun copy(fat32: Boolean, stop: () -> Boolean = { false }, progress: (Long, Long, String) -> Unit = { _, _, _ -> }): Copied {
        resume()
        val known = latest()
        val failed = mutableListOf<MoveItem>()
        val unlisted = mutableListOf<MoveItem>()
        val files = pairs.flatMapIndexed { r, pair -> sources(r, pair, unlisted) }
        // A folder that could not be listed: its files are missing from the copy, said as failed. One that
        // failed before and was listed now is journaled as listed, so it no longer counts as failed.
        unlisted.forEach { failed += it; journal.add(MoveLine("failed", it.folder, it.path)) }
        journal.lines.filter { it.e == "failed" && folder(it.p) }.map { MoveItem(it.r, it.p) }.distinct()
            .filter { it !in unlisted }.forEach { journal.add(MoveLine("listed", it.folder, it.path)) }
        val total = files.sumOf { len(it.third) }
        var done = 0L
        for ((r, p, src) in files) {
            if (stop()) return copied(true, failed)
            progress(done, total, p)
            if (known[r to p] == null) perFile(r, p, src, failed) { copyOne(r, p, src, fat32) }
            done += len(src)
        }
        progress(total, total, "")
        return copied(false, failed)
    }

    private fun copied(stopped: Boolean, failed: List<MoveItem>): Copied {
        val l = latest().values
        return Copied(stopped, l.filter { it.e == "conflict" }.map { MoveItem(it.r, it.p) }, l.filter { it.e == "big" }.map { MoveItem(it.r, it.p) }, failed)
    }

    private fun copyOne(r: Int, p: String, src: File, fat32: Boolean) {
        val dst = target(r, p)
        val size = len(src)
        val mtime = time(src)
        fun there(e: String, hash: String = "") = journal.add(MoveLine(e, r, p, size = size, mtime = mtime, tsize = len(dst), tmtime = time(dst), hash = hash))
        when {
            fat32 && size > fat32Max -> journal.add(MoveLine("big", r, p, size = size, mtime = mtime))
            dst.isFile && len(dst) == size -> {
                // Saves have fixed sizes: an older one with the same name must not pass for the same file.
                if (!pairs[r].check && size > compareMax) there("same")
                else hash(dst).let { hd -> there(if (hash(src) == hd) "same" else "conflict", hd) }
            }
            dst.exists() -> there("conflict")
            else -> {
                makeDirs(r, dst.parentFile!!)
                journal.add(MoveLine("begin", r, p, side = "t"))
                val w = write(src, dst, replace = false)
                if (w == null) there("conflict") else journal.add(done(r, p, size, mtime, w))
            }
        }
    }

    /**
     * Quick check after the copy: each copied file by size, and in [MovePair.check] folders by content.
     * A file still as Bolts wrote it is copied once more; returns those that still differ (or failed).
     */
    fun quickCheck(): List<MoveItem> {
        val bad = mutableListOf<MoveItem>()
        for ((k, l) in latest()) {
            if (l.e != "done") continue
            val (r, p) = k
            val dst = target(r, p)
            fun ok(d: MoveLine) = len(dst) == d.tsize && (!pairs[r].check || hash(dst) == d.hash)
            perFile(r, p, dst, bad) {
                if (!ok(l)) {
                    val again = if (asWritten(dst, l)) rewrite(r, p) else null
                    if (again == null || !ok(again)) bad += MoveItem(r, p)
                }
            }
        }
        return bad
    }

    data class Newer(val copied: Int, val bothKept: List<MoveItem>, val changedAtTarget: List<MoveItem>, val failed: List<MoveItem> = emptyList(), val stopped: Boolean = false)

    /**
     * Before the delete: files changed at the old place since the copy are copied over (a target still
     * as Bolts wrote it is replaced; one changed too is kept, and the old file comes in beside it as
     * "<name> (old place)"), and files added there since are copied.
     */
    fun newerFiles(fat32: Boolean, stop: () -> Boolean = { false }, progress: (Long, Long, String) -> Unit = { _, _, _ -> }): Newer {
        resume()
        var copied = 0
        val both = mutableListOf<MoveItem>()
        val atTarget = mutableListOf<MoveItem>()
        val failed = mutableListOf<MoveItem>()
        val kept = kept()
        for ((k, l) in latest()) {
            if (l.e != "done" || k in kept) continue
            if (stop()) return Newer(copied, both, atTarget, failed, stopped = true)
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            perFile(r, p, src, failed) {
                val srcChanged = src.isFile && changed(src, l.size, l.mtime, l.hash)
                val dstChanged = dst.isFile && changed(dst, l.tsize, l.tmtime, l.hash)
                when {
                    srcChanged && !dst.exists() -> {
                        journal.add(MoveLine("begin", r, p, side = "t"))
                        val w = write(src, dst, replace = false)
                        if (w == null) journal.add(MoveLine("abort", r, p)) else { journal.add(done(r, p, src, w)); copied++ }
                    }
                    srcChanged && !dstChanged -> { rewrite(r, p); copied++ }
                    srcChanged -> {
                        val beside = File(dst.parentFile, besideName(dst.name, "old place"))
                        journal.add(MoveLine("begin", r, p, side = "b"))
                        if (!beside.exists()) write(src, beside, replace = false)
                        journal.add(MoveLine("keep", r, p, path = beside.path))
                        both += MoveItem(r, p)
                    }
                    dstChanged -> atTarget += MoveItem(r, p)
                }
            }
        }
        val before = latest().count { it.value.e == "done" }
        val c = copy(fat32, stop, progress)
        return Newer(copied + latest().count { it.value.e == "done" } - before, both, atTarget, failed + c.failed, c.stopped)
    }

    enum class Stays { NOT_COPIED, FAILED, DIFFERENT, CHANGED_AT_TARGET, BOTH_CHANGED, GONE_AT_TARGET, UNREADABLE, CHANGED_DURING, OLD_PLACE_DIFFERS }

    data class Deleted(val files: Int, val bytes: Long, val stays: Map<MoveItem, Stays>)

    /**
     * Deletes the old copy: every file is first compared by content with its copy; only then, and only
     * if nothing stopped, the files just compared equal (and not changed since) are deleted. Anything
     * else stays and is listed. Null when [stop] asked first: nothing deleted. Throws [BadCopy] when a
     * copy still differs after one more copy, [CardOut] when a volume goes away: nothing deleted.
     * Files changed at the target since the move stay but do not keep the delete from finishing.
     */
    fun deleteOld(stop: () -> Boolean = { false }, progress: (Int, Int) -> Unit = { _, _ -> }): Deleted? {
        resume()
        val stays = linkedMapOf<MoveItem, Stays>()
        val kept = kept()
        val entries = latest()
        entries.values.filter { it.e == "conflict" || it.e == "big" }.forEach { stays[MoveItem(it.r, it.p)] = Stays.NOT_COPIED }
        // The last outcome per file or folder: a folder listed fine by a later copy is no longer failed.
        val lastTry = linkedMapOf<Pair<Int, String>, String>()
        journal.lines.filter { it.e == "failed" || it.e == "listed" }.forEach { lastTry[it.r to it.p] = it.e }
        lastTry.filter { (k, e) -> e == "failed" && k !in entries }.keys.forEach { (r, p) -> stays[MoveItem(r, p)] = Stays.FAILED }
        kept.forEach { stays[MoveItem(it.first, it.second)] = Stays.BOTH_CHANGED }
        class Equal(val item: MoveItem, val src: File, val reading: Pair<Long, Long>, val dst: File, val copyReading: Pair<Long, Long>)
        val equal = mutableListOf<Equal>()
        val todo = entries.filter { (k, l) -> (l.e == "done" || l.e == "same") && k !in kept }
        var i = 0
        for ((k, l) in todo) {
            if (stop()) return null
            progress(i++, todo.size)
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            if (!present()) throw CardOut(src.path)
            if (!src.isFile) continue
            if (!dst.isFile) { stays[MoveItem(r, p)] = Stays.GONE_AT_TARGET; continue }
            val reading = len(src) to time(src)
            val hs = read(src) ?: run { stays[MoveItem(r, p)] = Stays.UNREADABLE; null } ?: continue
            val hd = read(dst) ?: run { stays[MoveItem(r, p)] = Stays.UNREADABLE; null } ?: continue
            if (hs != hd) {
                val why = when {
                    l.e == "same" -> Stays.DIFFERENT
                    !asWritten(dst, l) -> Stays.CHANGED_AT_TARGET
                    // The copy is intact: only a source really changed since (size or time) is copied again.
                    // Same size and time with other bytes is a failing old card: the copy stays as it is.
                    hd == l.hash && reading == (l.size to l.mtime) -> Stays.OLD_PLACE_DIFFERS
                    else -> null
                }
                if (why != null) { stays[MoveItem(r, p)] = why; continue }
                // A bad copy, or a source changed since: one more copy, then it must match.
                try {
                    if (rewrite(r, p) == null || read(dst) != read(src)) throw BadCopy(p)
                } catch (e: IOException) {
                    if (e is BadCopy || e is CardOut) throw e
                    if (!present()) throw CardOut(src.path)
                    if (full(e)) throw com.brumeh.pocketbolts.NoSpace()
                    stays[MoveItem(r, p)] = Stays.FAILED
                    continue
                }
            }
            equal += Equal(MoveItem(r, p), src, len(src) to time(src), dst, len(dst) to time(dst))
        }
        var files = 0
        var bytes = 0L
        val emptied = mutableSetOf<File>()
        for (e in equal) {
            if (!present()) throw CardOut(e.src.path)
            // Compared moments ago: changed since (an app saving), it stays.
            if (len(e.src) to time(e.src) != e.reading || len(e.dst) to time(e.dst) != e.copyReading) {
                stays[e.item] = Stays.CHANGED_DURING
                continue
            }
            val size = len(e.src)
            if (e.src.delete()) { files++; bytes += size; emptied += e.src.parentFile!! } else stays[e.item] = Stays.FAILED
        }
        pairs.forEach { pair -> emptied.forEach { removeEmpty(it, File(pair.from)) } }
        journal.add(MoveLine("finished"))
        return Deleted(files, bytes, stays)
    }

    /**
     * Cancel before the paths change: deletes the files the journal says Bolts made, if still as it made
     * them and their source is still there unchanged (or equal by content): a copy whose source went is
     * the last one and stays. Also the folders it made, if empty. Returns the files that stay.
     */
    fun cancel(): List<MoveItem> {
        resume()
        val stay = mutableListOf<MoveItem>()
        for ((k, l) in latest()) {
            if (l.e != "done") continue
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            if (!present()) throw CardOut(dst.path)
            if (!dst.isFile) continue
            val sourceThere = src.isFile && ((len(src) == l.size && time(src) == l.mtime) || read(src).let { it != null && it == read(dst) })
            if (sourceThere && unchanged(dst, l)) dst.delete() else stay += MoveItem(r, p)
        }
        removeMadeDirs()
        journal.delete()
        return stay
    }

    data class Back(val copied: Int, val beside: List<MoveItem>, val notBack: List<MoveItem>, val failed: List<MoveItem> = emptyList())

    /**
     * Going back to the old place: files changed at the new place since the move are copied back over
     * an old file still as it was copied, and files first made there (not there at the start, not
     * copied by Bolts) are copied back where the old place has none. An old file changed too is kept and
     * the new one comes in beside it as "<name> (new place)". Whatever is not brought back is listed.
     */
    fun copyBack(): Back {
        resume()
        var copied = 0
        val beside = mutableListOf<MoveItem>()
        val notBack = mutableListOf<MoveItem>()
        val failed = mutableListOf<MoveItem>()
        val entries = latest()
        val kept = kept()
        val pre = journal.lines.filter { it.e == "pre" }.map { it.r to it.p }.toSet()
        // "<name> (old place)" files the newer-files step made: the old place has those already.
        val besides = journal.lines.filter { it.e == "keep" }.map { File(it.path).path }.toSet()

        fun putBeside(r: Int, p: String, src: File, dst: File) {
            val b = File(src.parentFile, besideName(src.name, "new place"))
            journal.add(MoveLine("begin", r, p, side = "sb"))
            if (!b.exists()) write(dst, b, replace = false)
            journal.add(MoveLine("keep", r, p, path = b.path))
            beside += MoveItem(r, p)
        }

        for ((k, l) in entries) {
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            perFile(r, p, dst, failed) {
                when {
                    k in kept -> notBack += MoveItem(r, p)
                    // Deleted at the old place (a delete stopped half way): the copy is the one left, it goes back.
                    (l.e == "done" || l.e == "same") && !src.exists() && dst.isFile -> if (bringBack(r, p, src, dst, replace = false)) copied++ else notBack += MoveItem(r, p)
                    l.e == "same" -> if (dst.isFile && (len(dst) != l.tsize || time(dst) != l.tmtime)) {
                        if (!src.exists()) { if (bringBack(r, p, src, dst, replace = false)) copied++ else notBack += MoveItem(r, p) }
                        else if (read(dst) != read(src)) putBeside(r, p, src, dst)
                    }
                    l.e != "done" && l.e != "back" -> Unit
                    !dst.isFile || !changed(dst, l.tsize, l.tmtime, l.hash) -> Unit
                    src.isFile && changed(src, l.size, l.mtime, l.hash) -> putBeside(r, p, src, dst)
                    else -> { if (bringBack(r, p, src, dst, replace = src.exists())) copied++ else notBack += MoveItem(r, p) }
                }
            }
        }
        // Made at the new place: neither there at the start nor in the journal.
        val unlistedAtStart = journal.lines.filter { it.e == "unlisted" }
        for ((r, pair) in pairs.withIndex()) {
            val unlisted = mutableListOf<MoveItem>()
            for ((p, f) in files(r, File(pair.to), unlisted)) {
                if ((r to p) in pre || (r to p) in entries || f.path in besides) continue
                if (unlistedAtStart.any { it.r == r && p.startsWith(it.p) }) { notBack += MoveItem(r, p); continue }
                val src = source(r, p)
                perFile(r, p, f, failed) {
                    when {
                        !src.exists() -> if (bringBack(r, p, src, f, replace = false)) copied++ else notBack += MoveItem(r, p)
                        read(src) != read(f) -> notBack += MoveItem(r, p)
                    }
                }
            }
            failed += unlisted
        }
        return Back(copied, beside, notBack, failed)
    }

    /** Copies the new place's [dst] to the old place's [src]; journaled "back" so [deleteNew] knows both match. */
    private fun bringBack(r: Int, p: String, src: File, dst: File, replace: Boolean): Boolean {
        journal.add(MoveLine("begin", r, p, side = if (replace) "sr" else "s"))
        val w = write(dst, src, replace) ?: return false.also { journal.add(MoveLine("abort", r, p)) }
        journal.add(MoveLine("back", r, p, size = len(src), mtime = time(src), tsize = len(dst), tmtime = time(dst), hash = w.hash))
        return true
    }

    /**
     * After going back: deletes the new copy, only files Bolts made or brought back, still as they were,
     * whose content the old place holds too (compared now). Returns those that stay.
     */
    fun deleteNew(): List<MoveItem> {
        resume()
        val stay = mutableListOf<MoveItem>()
        val kept = kept()
        // At the new place before the move: not Bolts' to delete, even when it was brought back.
        val pre = journal.lines.filter { it.e == "pre" }.map { it.r to it.p }.toSet()
        for ((k, l) in latest()) {
            if (l.e != "done" && l.e != "back" || k in pre) continue
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            if (!present()) throw CardOut(dst.path)
            if (!dst.isFile) continue
            val hd = read(dst)
            if (k in kept || !src.isFile || hd == null || hd != l.hash || read(src) != hd) { stay += MoveItem(r, p); continue }
            if (!dst.delete()) stay += MoveItem(r, p)
        }
        removeMadeDirs()
        journal.add(MoveLine("finished"))
        return stay
    }

    // --- journal state

    /** What [deleteOld] removes when every file still compares equal: files and bytes per folder (pair index). */
    fun toDelete(only: (String) -> Boolean = { true }): Map<Int, Pair<Int, Long>> {
        val kept = kept()
        return latest().filter { (k, l) -> (l.e == "done" || l.e == "same") && k !in kept && only(k.second) }.keys
            .mapNotNull { (r, p) -> source(r, p).takeIf { it.isFile }?.let { r to len(it) } }
            .groupBy({ it.first }, { it.second }).mapValues { (_, sizes) -> sizes.size to sizes.sum() }
    }

    /** The old folders [gone] (from [toDelete]) takes files from, in the move's order. */
    fun deleteFolders(gone: Map<Int, Pair<Int, Long>> = toDelete()): List<String> = gone.keys.sorted().map { pairs[it].from }

    /** Files not copied (a different file there, too big for FAT32): they stay at the old place. */
    fun notCopied(): List<MoveItem> = latest().values.filter { it.e == "conflict" || it.e == "big" }.map { MoveItem(it.r, it.p) }

    private fun latest(): Map<Pair<Int, String>, MoveLine> {
        val out = linkedMapOf<Pair<Int, String>, MoveLine>()
        for (l in journal.lines) if (l.e in SETTLED) out[l.r to l.p] = l
        return out
    }

    private fun kept(): Set<Pair<Int, String>> = journal.lines.filter { it.e == "keep" }.map { it.r to it.p }.toSet()

    /**
     * After a kill: a temp file the journal names goes; a file under its real name with no "done" yet
     * is Bolts' only if its content equals the source, else someone else's, left and listed.
     */
    private fun resume() {
        val open = linkedMapOf<Pair<Int, String>, MoveLine>()
        for (l in journal.lines) {
            if (l.e in UNOPENED) continue
            if (l.e == "begin") open[l.r to l.p] = l else open.remove(l.r to l.p)
        }
        for ((k, l) in open) {
            val (r, p) = k
            val src = source(r, p)
            val dst = target(r, p)
            temp(if (l.side.startsWith("s")) src else dst).delete()
            if (l.side == "b") temp(File(dst.parentFile, besideName(dst.name, "old place"))).delete()
            if (l.side == "sb") temp(File(src.parentFile, besideName(src.name, "new place"))).delete()
            val hs = if (src.isFile) read(src) else null
            val hd = if (dst.isFile) read(dst) else null
            val same = hs != null && hs == hd
            fun line(e: String, hash: String = "") = journal.add(MoveLine(e, r, p, size = len(src), mtime = time(src), tsize = len(dst), tmtime = time(dst), hash = hash))
            when {
                // A new file: under its real name, ours only if it equals the source.
                l.side == "t" && dst.isFile -> if (same) line("done", hd!!) else line("conflict")
                // A copy again (over our own file) or a copy back, killed after its rename: both sides match now.
                l.side == "tr" && same -> line("done", hd!!)
                (l.side == "sr" || l.side == "s") && same -> line("back", hd!!)
                else -> journal.add(MoveLine("abort", r, p))
            }
        }
    }

    // --- files

    private class Written(val size: Long, val mtime: Long, val hash: String)

    private fun done(r: Int, p: String, size: Long, mtime: Long, w: Written) =
        MoveLine("done", r, p, size = size, mtime = mtime, tsize = w.size, tmtime = w.mtime, hash = w.hash)

    private fun done(r: Int, p: String, src: File, w: Written) = done(r, p, len(src), time(src), w)

    /** Copies Bolts' target of [r]/[p] again from its source, under a begin; null when it could not. */
    private fun rewrite(r: Int, p: String): MoveLine? {
        val src = source(r, p)
        val size = len(src)
        val mtime = time(src)
        journal.add(MoveLine("begin", r, p, side = "tr"))
        val w = write(src, target(r, p), replace = true) ?: return null
        return done(r, p, size, mtime, w).also { journal.add(it) }
    }

    /**
     * Writes [from] to a temp name beside [to], flushes it, gives it [from]'s time, then renames it.
     * Without [replace], a file that appeared at [to] meanwhile wins: null, and the temp goes.
     */
    private fun write(from: File, to: File, replace: Boolean): Written? {
        to.parentFile!!.mkdirs()
        if (to.parentFile!!.usableSpace < from.length()) throw com.brumeh.pocketbolts.NoSpace()
        val tmp = temp(to)
        val mtime = from.lastModified()
        val md = MessageDigest.getInstance("SHA-1")
        var count = 0L
        try {
            hook("open ${to.name}")
            FileOutputStream(tmp).use { out ->
                from.inputStream().use { input ->
                    val buf = ByteArray(1 shl 20)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                        count += n
                    }
                }
                out.fd.sync()
            }
            if (tmp.length() != count) throw com.brumeh.pocketbolts.CopyIncomplete()
            // Where the file system allows; FAT rounds to 2 s, and the time read back is what the journal keeps.
            tmp.setLastModified(mtime)
            hook("temp")
            if (!replace && to.exists()) { tmp.delete(); return null }
            if (replace) Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING) else Files.move(tmp.toPath(), to.toPath())
        } catch (e: FileAlreadyExistsException) {
            tmp.delete()
            return null
        } catch (t: Throwable) {
            if (t !is Killed) tmp.delete()
            throw t
        }
        syncDir(to.parentFile!!)
        hook("renamed")
        return Written(len(to), time(to), if (marker(to)) MARKER else hex(md.digest()))
    }

    /** Folders made at the target, journaled so Cancel removes them when empty. */
    private fun makeDirs(r: Int, dir: File) {
        val missing = generateSequence(dir) { it.parentFile }.takeWhile { !it.exists() }.toList().asReversed()
        for (d in missing) {
            journal.add(MoveLine("dir", r, path = d.path))
            d.mkdir()
        }
    }

    private fun removeMadeDirs() =
        journal.lines.filter { it.e == "dir" }.map { File(it.path) }.sortedByDescending { it.path.length }.forEach { it.delete() }

    /**
     * Runs [block] for one file. An I/O error lists the file in [failed] and the move goes on (its source
     * stays); a volume gone is a [CardOut] and a full one a NoSpace, which stop it.
     */
    private inline fun perFile(r: Int, p: String, f: File, failed: MutableList<MoveItem>, block: () -> Unit) {
        if (!present()) throw CardOut(f.path)
        try {
            block()
        } catch (e: IOException) {
            if (e is CardOut || e is BadCopy) throw e
            if (!present()) throw CardOut(f.path)
            if (full(e)) throw com.brumeh.pocketbolts.NoSpace()
            failed += MoveItem(r, p)
            journal.add(MoveLine("failed", r, p, path = e.toString().take(200)))
        }
    }

    private fun read(f: File): String? = try { hashOf(f) } catch (e: IOException) { if (!present()) throw CardOut(f.path) else null }

    /** Reads a file's content hash; replaceable in tests (a file the system refuses to read). */
    internal var hashOf: (File) -> String = { hash(it) }

    /** Length and time as the move counts them: a .nomedia is a marker, only that it exists counts ([marker]). */
    private fun len(f: File) = if (marker(f)) 0L else f.length()
    private fun time(f: File) = if (marker(f)) 0L else f.lastModified()

    /** Size or time differ from the reading, and the content from the hash: mtime alone never decides. */
    private fun changed(f: File, size: Long, mtime: Long, hash: String) =
        (len(f) != size || time(f) != mtime) && hash(f) != hash

    /** Still as Bolts wrote it, by size and time (the guard before copying over it). */
    private fun asWritten(dst: File, l: MoveLine) = len(dst) == l.tsize && time(dst) == l.tmtime

    /** Still as Bolts wrote it, by size and time, or (time moved) by content. */
    private fun unchanged(dst: File, l: MoveLine) = asWritten(dst, l) || (len(dst) == l.tsize && read(dst) == l.hash)

    private fun source(r: Int, p: String) = File(pairs[r].from, p)
    private fun target(r: Int, p: String) = File(pairs[r].to, p)

    private fun sources(r: Int, pair: MovePair, unlisted: MutableList<MoveItem>): List<Triple<Int, String, File>> {
        val root = File(pair.from)
        // A source folder that is not there is not "no files".
        if (!root.isDirectory) { if (!present()) throw CardOut(root.path); unlisted += MoveItem(r, ""); return emptyList() }
        return files(r, root, unlisted).map { Triple(r, it.first, it.second) }
    }

    /**
     * The files under [root] (relative path, file), sorted, without temp files; a folder that cannot be
     * listed goes to [unlisted] as "<path>/". The volume is checked before and after: a card taken out
     * gives an empty list, which must not read as "no files".
     */
    private fun files(r: Int, root: File, unlisted: MutableList<MoveItem>): List<Pair<String, File>> {
        if (!present()) throw CardOut(root.path)
        val out = mutableListOf<Pair<String, File>>()
        if (root.exists()) {
            val stack = ArrayDeque(listOf(root))
            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val kids = listDir(dir)
                if (kids == null) {
                    // The root itself is "", so every path in it starts with it.
                    val rel = dir.relativeTo(root).invariantSeparatorsPath
                    unlisted += MoveItem(r, if (rel.isEmpty()) "" else "$rel/")
                    continue
                }
                for (k in kids) {
                    if (k.isDirectory) stack += k
                    else if (k.isFile && !k.name.startsWith(TEMP)) out += k.relativeTo(root).invariantSeparatorsPath to k
                }
            }
        }
        if (!present()) throw CardOut(root.path)
        return out.sortedBy { it.first }
    }

    private fun removeEmpty(dir: File, root: File) {
        var d: File? = dir
        while (d != null && d.path.startsWith(root.path) && d != root && d.list()?.isEmpty() == true) {
            d.delete()
            d = d.parentFile
        }
    }

    /** Thrown by test hooks: a kill leaves the temp file behind, as a real one would. */
    internal class Killed : RuntimeException()

    companion object {
        /** An emulator's options or settings file kept beside the games ([path] relative): moved and deleted with them, not a game. */
        fun notAGame(path: String): Boolean {
            val name = path.substringAfterLast('/')
            return name.substringAfterLast('.', "").lowercase() in setOf("opt", "opts", "cfg", "ini")
        }

        const val TEMP = ".pbmove-"
        const val ROOM = 512L * 1024 * 1024
        /** FAT32's largest file: 4 GiB less one byte. */
        const val FAT32_MAX = 4L * 1024 * 1024 * 1024 - 1
        /** Same name and size, up to this size (any folder: .sav beside ROMs), is compared by content. */
        const val COMPARE_MAX = 64L * 1024 * 1024
        /**
         * A .nomedia is a marker: Android's media scanner writes the folder's path into an empty one, so its size,
         * time and content never count, only that it is there. Exactly that name: any other file that differs still counts.
         */
        internal fun marker(f: File) = f.name == ".nomedia"
        private const val MARKER = "nomedia"
        private val SETTLED = setOf("done", "same", "conflict", "big", "back")
        private val UNOPENED = setOf("dir", "pairs", "pre", "unlisted", "finished", "failed", "listed")

        /** A journaled path that names a folder: "" for a root, "<path>/" below it. */
        private fun folder(p: String) = p.isEmpty() || p.endsWith("/")

        /** The temp name beside [f]: short and plain whatever [f]'s name, so a card that takes the name takes it too. */
        internal fun temp(f: File) = File(f.parentFile, TEMP + sha1(f.name).take(16))

        /** "Save.srm" → "Save (old place).srm". */
        fun besideName(name: String, label: String): String {
            val dot = name.lastIndexOf('.')
            return if (dot <= 0) "$name ($label)" else "${name.substring(0, dot)} ($label)${name.substring(dot)}"
        }

        private fun full(e: IOException) = e is com.brumeh.pocketbolts.NoSpace ||
            e.message?.let { "ENOSPC" in it || "No space left" in it } == true

        // shortcut: a compare right after a write may read the page cache, not the card, which can hide a bad card;
        // dropping the cache needs posix_fadvise(DONTNEED) through our native library, and FUSE may keep its own copy.
        internal fun hash(f: File): String {
            if (marker(f)) return MARKER
            val md = MessageDigest.getInstance("SHA-1")
            f.inputStream().use { input ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return hex(md.digest())
        }

        private fun sha1(s: String) = hex(MessageDigest.getInstance("SHA-1").digest(s.toByteArray()))

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

        /** The rename reaches the card with its folder; not every file system lets a folder be flushed. */
        private fun syncDir(dir: File) {
            runCatching { java.nio.channels.FileChannel.open(dir.toPath(), java.nio.file.StandardOpenOption.READ).use { it.force(true) } }
        }

        /**
         * Why [pairs] cannot be moved, or null. A folder inside another (or the same one through two
         * paths, a link or /sdcard against /storage/emulated/0) is caught by comparing each parent.
         */
        fun refusal(pairs: List<MovePair>): Refusal? {
            val from = pairs.map { File(it.from) }
            val to = pairs.map { File(it.to) }
            for (i in pairs.indices) for (j in pairs.indices) {
                if (i < j && (within(from[i], from[j]) || within(from[j], from[i]))) return Refusal.NESTED_SOURCES
                if (i < j && (within(to[i], to[j]) || within(to[j], to[i]))) return Refusal.NESTED_TARGETS
                if (within(to[i], from[j])) return Refusal.TARGET_IN_SOURCE
                if (within(from[j], to[i])) return Refusal.SOURCE_IN_TARGET
            }
            return null
        }

        /**
         * Folds a folder that sits inside another moved folder and goes to the matching place inside its
         * target (saves kept in ROMs/saves): it is copied once, with its parent. What cannot be folded stays
         * for [refusal].
         */
        fun fold(pairs: List<MovePair>): List<MovePair> = pairs.filterIndexed { i, inner ->
            pairs.withIndex().none { (j, outer) ->
                j != i && File(inner.from).canonicalFile != File(outer.from).canonicalFile && within(File(inner.from), File(outer.from)) &&
                    File(inner.to).canonicalFile == File(outer.to, File(inner.from).canonicalFile.relativeTo(File(outer.from).canonicalFile).path).canonicalFile
            }
        }

        /** [a] is [b] or inside it. */
        private fun within(a: File, b: File): Boolean {
            val bc = b.canonicalFile
            var c: File? = a.canonicalFile
            while (c != null) {
                if (c == bc || (c.exists() && bc.exists() && runCatching { Files.isSameFile(c.toPath(), bc.toPath()) }.getOrDefault(false))) return true
                c = c.parentFile
            }
            return false
        }
    }
}
