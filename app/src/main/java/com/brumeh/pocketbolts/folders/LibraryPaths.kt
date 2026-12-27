package com.brumeh.pocketbolts.folders

import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * Points paths at a moved library and back: RetroArch's four folder keys, the game paths in its playlists
 * (history and favourites are playlists too), and Bolts' own files that name games by path. A path moves when
 * it is an old folder or lies under one; the longest folder wins. Going back moves the paths of the new folders
 * back, except those that already named the new place before the move (recorded per file).
 */
class LibraryPaths(private val record: File) {

    @Serializable
    data class Record(
        /** Old folder to new folder. */
        val roots: Map<String, String>,
        /** RetroArch key to (old value, value written). */
        val keys: Map<String, List<String>> = emptyMap(),
        /** Every file the switch touched, with the paths in it that named the new place already (often none). */
        val before: Map<String, List<String>> = emptyMap(),
        /** Set last: everything points at the new place. */
        val complete: Boolean = false,
        /** Going back has started: it is finished, never shown as moved. */
        val undoing: Boolean = false,
    )

    enum class Stage { NONE, SWITCHING, MOVED, UNDOING }

    /**
     * What the switch writes besides its files: RetroArch's keys and Bolts' saved folders ([moveFolders]
     * must write them for good before it returns: commit, not apply).
     */
    interface Sink {
        suspend fun cfg(): Map<String, String>
        suspend fun writeKeys(keys: Map<String, String>)
        fun moveFolders(roots: Map<String, String>, back: Boolean)

        /** The copies kept of RetroArch's config (before the first change, before an import) with their folder keys moved by [roots]. */
        suspend fun moveCopies(roots: Map<String, String>) {}
    }

    fun read(): Record? = runCatching { Json.decodeFromString(Record.serializer(), record.readText()) }.getOrNull()

    val stage: Stage get() = read()?.let { when { it.undoing -> Stage.UNDOING; it.complete -> Stage.MOVED; else -> Stage.SWITCHING } } ?: Stage.NONE

    /**
     * Points everything at the new place, in an order a kill or an error can stop at any step: the record
     * first (merged with one a stopped switch left, so what that one moved still goes back), then the files,
     * RetroArch's keys and the saved folders, and the record's complete mark last. Run again, it finishes.
     * Returns the files left unchanged because they are not JSON (RetroArch's old playlist format).
     */
    suspend fun switch(roots: Map<String, String>, files: List<File>, sink: Sink): List<File> {
        check(stage != Stage.UNDOING) { "going back is not finished" }
        val old = read()
        val r = old?.roots ?: roots
        val cfg = sink.cfg()
        val newRoots = r.values.associateWith { it }
        val keys = old?.keys.orEmpty() + keys(cfg, r).filterKeys { it !in old?.keys.orEmpty() }.mapValues { (k, v) -> listOf(cfg[k].orEmpty(), v) }
        val before = old?.before.orEmpty() + files.filter { it.isFile && it.path !in old?.before.orEmpty() }
            .associate { f -> f.path to strings(f.readText()).filter { moved(it, newRoots) != null } }
        val rec = Record(r, keys, before)
        write(record, Json.encodeToString(Record.serializer(), rec))
        val skipped = files.filterNot { rewriteFile(it, r, emptySet()) }
        sink.writeKeys(keys.mapValues { it.value[1] })
        // Putting one back later (Undo import, Restore my config) must not point RetroArch at the old folders, deleted by then.
        sink.moveCopies(r)
        sink.moveFolders(r, back = false)
        write(record, Json.encodeToString(Record.serializer(), rec.copy(complete = true)))
        return skipped
    }

    /**
     * Going back, in the same safe order: the record marked first, then the files (paths of the new folders
     * back, except those named there before the move), each key still as written back to its old value, the
     * saved folders, and the record deleted last. Run again, it finishes. Returns the files not JSON.
     */
    suspend fun back(files: List<File>, sink: Sink): List<File> {
        val r = read() ?: return emptyList()
        if (!r.undoing) write(record, Json.encodeToString(Record.serializer(), r.copy(undoing = true)))
        val back = r.roots.entries.associate { (o, n) -> n to o }
        val skipped = files.filterNot { rewriteFile(it, back, r.before[it.path].orEmpty().toSet()) }
        val cfg = sink.cfg()
        sink.writeKeys(r.keys.filter { (k, v) -> cfg[k] == v[1] }.mapValues { it.value[0] })
        sink.moveCopies(back)
        sink.moveFolders(back, back = true)
        record.delete()
        return skipped
    }

    /**
     * After the switch, RetroArch's keys that name an old folder again (set back in RetroArch, or never
     * written) point at the new place; each goes into the record first, so going back puts it back too.
     * Returns the keys still naming an old folder afterwards (none, unless the write failed).
     */
    suspend fun fixKeys(sink: Sink): List<String> {
        val r = read()?.takeIf { it.complete && !it.undoing } ?: return emptyList()
        val cfg = sink.cfg()
        val stale = keys(cfg, r.roots)
        if (stale.isEmpty()) return emptyList()
        write(record, Json.encodeToString(Record.serializer(), r.copy(keys = r.keys + stale.mapValues { (k, v) -> listOf(cfg[k].orEmpty(), v) })))
        runCatching { sink.writeKeys(stale) }
        return keys(sink.cfg(), r.roots).keys.toList()
    }

    /** The move is over (the old copy deleted): nothing to go back to. */
    fun forget() { record.delete() }

    /** False when [f] is there but not JSON: left as it is. */
    private fun rewriteFile(f: File, roots: Map<String, String>, keep: Set<String>): Boolean {
        if (!f.isFile) return true
        val text = f.readText()
        if (runCatching { Json.parseToJsonElement(text) }.isFailure) return false
        val out = rewrite(text, roots, keep, pretty = f.name.endsWith(".lpl"))
        if (out != text) write(f, out)
        return true
    }

    companion object {
        /** The four retroarch.cfg keys that name Bolts' folders. */
        val KEYS = listOf("system_directory", "savefile_directory", "savestate_directory", "rgui_browser_directory")

        private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

        /** [path] under one of [roots] (old to new): the new path, else null. */
        fun moved(path: String, roots: Map<String, String>): String? {
            val root = roots.keys.filter { path == it || path.startsWith("$it/") }.maxByOrNull { it.length } ?: return null
            return roots.getValue(root) + path.removePrefix(root)
        }

        /**
         * The four keys of [cfg] that name a moved folder, with their new values. A saves or states key left at "default"
         * (or unset) names RetroArch's own folder ([Folders.DEFAULT_PLACES]), kept at the folders question: it moves too.
         */
        fun keys(cfg: Map<String, String>, roots: Map<String, String>): Map<String, String> = KEYS.mapNotNull { k ->
            val v = cfg[k]?.trim().orEmpty()
            (if (v.isEmpty() || v == "default") Folders.DEFAULT_PLACES[k] else v)?.let { moved(it, roots) }?.let { k to it }
        }.toMap()

        /** A retroarch.cfg [text] with its four folder keys moved by [roots]; null when none names a moved folder. */
        fun movedCfg(text: String, roots: Map<String, String>): String? =
            keys(RetroArchCfg.parse(text), roots).takeIf { it.isNotEmpty() }?.let { RetroArchCfg.merge(text, it) }

        /** [text] (JSON) with every string, keys too, that names a moved path moved; [keep] stays. Unchanged text when nothing moved or it is not JSON. */
        fun rewrite(text: String, roots: Map<String, String>, keep: Set<String> = emptySet(), pretty: Boolean = false): String = runCatching {
            var changed = false
            fun s(v: String): String = if (v in keep) v else moved(v, roots)?.also { changed = true } ?: v
            fun walk(e: JsonElement): JsonElement = when (e) {
                is JsonObject -> JsonObject(e.entries.associate { (k, v) -> s(k) to walk(v) })
                is JsonArray -> JsonArray(e.map(::walk))
                is JsonPrimitive -> if (e.isString) JsonPrimitive(s(e.content)) else e
                else -> e
            }
            val out = walk(Json.parseToJsonElement(text))
            if (!changed) text else if (pretty) this.pretty.encodeToString(JsonElement.serializer(), out) + "\n" else Json.encodeToString(JsonElement.serializer(), out)
        }.getOrDefault(text)

        /** Every string in [text] (JSON), keys too; none when it is not JSON. */
        fun strings(text: String): List<String> = runCatching {
            val out = mutableListOf<String>()
            fun walk(e: JsonElement) {
                when (e) {
                    is JsonObject -> e.forEach { (k, v) -> out += k; walk(v) }
                    is JsonArray -> e.forEach(::walk)
                    is JsonPrimitive -> if (e.isString) out += e.content
                    else -> Unit
                }
            }
            walk(Json.parseToJsonElement(text))
            out
        }.getOrDefault(emptyList())

        /** Temp file, then rename: a cut write leaves the old file. */
        private fun write(f: File, text: String) {
            val tmp = File(f.parentFile, ".${f.name}.tmp")
            tmp.writeText(text)
            java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
