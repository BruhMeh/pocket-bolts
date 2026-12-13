package com.brumeh.pocketbolts.folders

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** What a file that follows a game is, for the preview's counts. */
enum class Follow { SAVE, STATE, SETTING, PLAYLIST, OTHER }

/** One rename (or, for a save another ROM still uses, a copy) in a game's plan. */
data class Move(val from: String, val to: String, val kind: Follow, val copy: Boolean = false)

/** A text file whose paths name the game: RetroArch playlists, ES-DE's gamelist and custom collections. */
enum class TextKind { PLAYLIST, GAMELIST, COLLECTION }

/** Replace [old] by [new] where [file] names the game ([oldLabel] → [newLabel] for playlist labels). */
data class Rewrite(val file: String, val kind: TextKind, val old: String, val new: String, val oldLabel: String? = null, val newLabel: String? = null)

/** What [plans] touch, each file once (a save two ROMs share, a playlist naming two games): files per kind, and in all. */
fun followCounts(plans: List<GamePlan>): Map<Follow, Int> {
    val follows = plans.flatMap { it.follows }.distinctBy { it.from }
    val texts = plans.flatMap { it.rewrites }.distinctBy { it.file }
    return Follow.entries.associateWith { k ->
        follows.count { it.kind == k } + when (k) {
            Follow.PLAYLIST -> texts.count { it.kind == TextKind.PLAYLIST }
            Follow.OTHER -> texts.count { it.kind != TextKind.PLAYLIST }
            else -> 0
        }
    }
}

/** Everything one game's rename touches. [taken]: the first target name already there; then nothing happens. */
data class GamePlan(val rom: Move, val follows: List<Move>, val rewrites: List<Rewrite>, val taken: String? = null) {
    fun count(kind: Follow) = follows.count { it.kind == kind } + if (kind == Follow.PLAYLIST) rewrites.count { it.kind == TextKind.PLAYLIST } else 0
    val files: Int get() = follows.size + rewrites.size
}

/**
 * Where RetroArch and ES-DE keep what follows a game; a null folder is not looked in. Saves and
 * states sort into the game's folder and the core's as retroarch.cfg says (Bolts turns both on).
 */
data class FollowDirs(
    val saves: String? = null,
    val savesByContent: Boolean = true,
    val savesByCore: Boolean = true,
    val states: String? = null,
    val statesByContent: Boolean = true,
    val statesByCore: Boolean = true,
    val config: String? = null,
    val remaps: String? = null,
    val cheats: String? = null,
    val playlists: String? = null,
    val thumbnails: String? = null,
    /** ES-DE's data folder and the games folder it reads. */
    val esde: String? = null,
    val esdeRoms: String? = null,
)

/**
 * Folder listings, text files and playlists read once for a whole scan or run: a game's rename
 * changes only its own entries, so what the others need stays true.
 */
class RenameIndex(private val dirs: FollowDirs) {
    private val lists = HashMap<String, List<File>>()
    private val texts = HashMap<String, String?>()

    fun list(dir: File): List<File> = lists.getOrPut(dir.path) { dir.listFiles()?.toList().orEmpty() }
    fun text(file: File): String? = texts.getOrPut(file.path) { runCatching { file.readText() }.getOrNull() }

    /** Each game path (before any "#inner") in RetroArch's playlists: the playlist, the item's label and db_name. */
    val playlists: Map<String, List<Triple<File, String?, String?>>> by lazy {
        val out = HashMap<String, MutableList<Triple<File, String?, String?>>>()
        dirs.playlists?.let { pl ->
            // Every playlist, in subfolders too: History is builtin/content_history.lpl.
            for (f in File(pl).walkTopDown().filter { it.isFile && it.name.endsWith(".lpl") }) {
                for ((path, label, db) in Renamer.playlistEntries(text(f) ?: continue)) out.getOrPut(path.substringBefore('#')) { mutableListOf() } += Triple(f, label, db)
            }
        }
        out
    }
}

/** Database names for game files, and every file that must take the new name with them. */
object Renamer {
    /** What FAT and exFAT refuse in a name. */
    private val ILLEGAL = Regex("""[\\/:*?"<>|]""")

    /** The new file name: the database name, the file's own extension, characters the storage refuses as "-". */
    fun target(oldFile: String, name: GameName): String {
        val ext = oldFile.substringAfterLast('.', "")
        return name.name.replace(ILLEGAL, "-") + if (ext.isEmpty()) "" else ".$ext"
    }

    /** RetroArch's thumbnail file name for a label. */
    fun thumbnail(label: String) = label.replace(Regex("""[&*/:`"<>?|\\]"""), "_")

    // Each matches what follows "<name>" in a companion's file name.
    private val SAVE = Regex("""\.(srm|rtc|ldci|dsv|sav|brm|flash)|_\d+_cart\.brm""", RegexOption.IGNORE_CASE)
    private val STATE = Regex("""\.(state\d*|state\.auto)(\.png)?|\.replay\d*""", RegexOption.IGNORE_CASE)
    private val BESIDE = Regex("""\.(ips\d*|bps|ups|xdelta)""", RegexOption.IGNORE_CASE)
    private val DS_STATE = Regex("""\.ml\d|\.opts|_\d+\.dss""", RegexOption.IGNORE_CASE)
    private val SETTING = Regex("""\.(cfg|opt|slangp|glslp|cgp|hlslp)""", RegexOption.IGNORE_CASE)
    private val MEDIA = Regex("""\.[A-Za-z0-9]+""")

    private fun kindBeside(rest: String) = when {
        SAVE.matches(rest) -> Follow.SAVE
        STATE.matches(rest) || DS_STATE.matches(rest) -> Follow.STATE
        BESIDE.matches(rest) -> Follow.OTHER
        else -> null
    }

    private fun p(f: File) = f.invariantSeparatorsPath

    /**
     * The plan for renaming [romPath] to [newFile] in its folder. Companions are found by exact
     * name, never "<name>.*", which would also catch "<name>.v2.*". [shared]: another ROM in the
     * folder has the same name, so its saves are copied, not moved. [undo]: putting a name back,
     * where a shared game's copies stay as they are.
     */
    fun plan(romPath: String, newFile: String, dirs: FollowDirs, shared: Boolean = false, undo: Boolean = false, index: RenameIndex = RenameIndex(dirs)): GamePlan {
        fun subdirs(path: String?) = path?.let { index.list(File(it)) }.orEmpty().filter { it.isDirectory }
        fun files(dir: File) = index.list(dir).filter { it.isFile }
        val rom = File(romPath)
        val folder = rom.parentFile!!
        val oldFile = rom.name
        val n = oldFile.substringBeforeLast('.')
        val m = newFile.substringBeforeLast('.')
        val follows = mutableListOf<Move>()
        fun add(from: File, toName: String, kind: Follow) {
            if (follows.none { it.from == p(from) }) follows += Move(p(from), p(File(from.parentFile, toName)), kind, copy = shared)
        }
        fun scan(dir: File, rule: (String) -> Follow?) {
            for (f in files(dir)) {
                if (!f.name.startsWith(n)) continue
                val rest = f.name.substring(n.length)
                rule(rest)?.let { add(f, m + rest, it) }
            }
        }

        // Beside the ROM: patches, saves where RetroArch's save folder is "default", DS emulators' saves and states.
        for (f in files(folder)) {
            if (f.name == oldFile) continue
            for ((stem, newStem) in listOf(oldFile to newFile, n to m)) {
                if (!f.name.startsWith(stem)) continue
                kindBeside(f.name.substring(stem.length))?.let { add(f, newStem + f.name.substring(stem.length), it) }
                break
            }
        }
        fun sorted(root: String?, byContent: Boolean, byCore: Boolean): List<File> {
            val base = File(root ?: return emptyList()).let { if (byContent) File(it, folder.name) else it }
            return if (byCore) listOf(base) + subdirs(p(base)) else listOf(base)
        }
        sorted(dirs.saves, dirs.savesByContent, dirs.savesByCore).forEach { d -> scan(d) { r -> Follow.SAVE.takeIf { SAVE.matches(r) } } }
        sorted(dirs.states, dirs.statesByContent, dirs.statesByCore).forEach { d -> scan(d) { r -> Follow.STATE.takeIf { STATE.matches(r) } } }
        subdirs(dirs.config).forEach { d -> scan(d) { r -> Follow.SETTING.takeIf { SETTING.matches(r) } } }
        subdirs(dirs.remaps).forEach { d -> (listOf(d) + subdirs(p(d))).forEach { scan(it) { r -> Follow.SETTING.takeIf { r.equals(".rmp", true) } } } }
        subdirs(dirs.cheats).forEach { d -> scan(d) { r -> Follow.SETTING.takeIf { r.equals(".cht", true) } } }
        dirs.playlists?.let { pl -> File(pl, "logs").let { logs -> (listOf(logs) + subdirs(p(logs))).forEach { scan(it) { r -> Follow.OTHER.takeIf { r == ".lrtl" } } } } }

        // RetroArch playlists: the entry's path, its label if it was the old name, and that label's box art.
        val rewrites = mutableListOf<Rewrite>()
        for ((f, hits) in index.playlists[romPath].orEmpty().groupBy { it.first }) {
            val renameLabel = hits.any { it.second == n }
            rewrites += Rewrite(p(f), TextKind.PLAYLIST, romPath, p(File(folder, newFile)), n.takeIf { renameLabel }, m.takeIf { renameLabel })
            val thumbs = dirs.thumbnails
            if (!renameLabel || thumbs == null) continue
            for (db in hits.map { it.third ?: f.name }.distinct()) {
                for (type in subdirs(p(File(thumbs, db.removeSuffix(".lpl"))))) {
                    val png = File(type, thumbnail(n) + ".png")
                    if (png.isFile) add(png, thumbnail(m) + ".png", Follow.OTHER)
                }
            }
        }

        // ES-DE: the gamelist entry (favourite, play count, chosen emulator), its media, custom collections.
        val esde = dirs.esde
        val esdeRoms = dirs.esdeRoms
        if (esde != null && esdeRoms != null && romPath.startsWith("$esdeRoms/")) {
            val rel = romPath.removePrefix("$esdeRoms/")
            val system = rel.substringBefore('/')
            val inSystem = rel.removePrefix("$system/")
            val newInSystem = inSystem.substringBeforeLast('/', "").let { if (it.isEmpty()) newFile else "$it/$newFile" }
            File(esde, "gamelists/$system/gamelist.xml").takeIf { index.text(it)?.contains("<path>./${xml(inSystem)}</path>") == true }?.let {
                rewrites += Rewrite(p(it), TextKind.GAMELIST, "./$inSystem", "./$newInSystem")
            }
            subdirs(p(File(esde, "downloaded_media/$system"))).forEach { d -> scan(d) { r -> Follow.OTHER.takeIf { MEDIA.matches(r) } } }
            val newRel = "$system/$newInSystem"
            index.list(File(esde, "collections")).filter { it.isFile && it.name.startsWith("custom-") && it.name.endsWith(".cfg") }.forEach { c ->
                val lines = index.text(c)?.lines().orEmpty()
                for ((old, new) in listOf(romPath to p(File(folder, newFile)), "%ROMPATH%/$rel" to "%ROMPATH%/$newRel")) {
                    if (old in lines) rewrites += Rewrite(p(c), TextKind.COLLECTION, old, new)
                }
            }
        }

        val romMove = Move(romPath, p(File(folder, newFile)), Follow.OTHER)
        val kept = if (undo && shared) follows.filterNot { taken(it) } else follows
        val first = (listOf(romMove) + kept).firstOrNull(::taken)
        return GamePlan(romMove, kept, rewrites, first?.to?.substringAfterLast('/'))
    }

    /** A target name already used by another file (a case-only rename's own file does not count). */
    private fun taken(m: Move) = File(m.to).exists() && !m.from.equals(m.to, ignoreCase = true)

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;").replace("\"", "&quot;")

    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** (path, label, db_name) of each item of a RetroArch playlist (JSON format; the old line format is not read). */
    fun playlistEntries(text: String): List<Triple<String, String?, String?>> = runCatching {
        val items = (Json.parseToJsonElement(text) as JsonObject)["items"] as? JsonArray ?: return emptyList()
        items.mapNotNull { (it as? JsonObject)?.let { o -> o["path"]?.jsonPrimitive?.contentOrNull?.let { path -> Triple(path, o["label"]?.jsonPrimitive?.contentOrNull, o["db_name"]?.jsonPrimitive?.contentOrNull) } } }
    }.getOrDefault(emptyList())

    /** [text] of a [kind] file with [old] paths as [new] (and the label). Unchanged text when nothing matched. */
    fun rewrite(text: String, kind: TextKind, old: String, new: String, oldLabel: String? = null, newLabel: String? = null): String = when (kind) {
        TextKind.PLAYLIST -> runCatching {
            val root = Json.parseToJsonElement(text) as JsonObject
            val items = root["items"] as? JsonArray ?: return text
            var changed = false
            val out = JsonArray(items.map { e ->
                val o = e as? JsonObject ?: return@map e
                val path = o["path"]?.jsonPrimitive?.contentOrNull ?: return@map e
                if (path != old && !path.startsWith("$old#")) return@map e
                changed = true
                val fields = o.toMutableMap()
                fields["path"] = JsonPrimitive(new + path.removePrefix(old))
                if (oldLabel != null && newLabel != null && o["label"]?.jsonPrimitive?.contentOrNull == oldLabel) fields["label"] = JsonPrimitive(newLabel)
                JsonObject(fields)
            })
            if (!changed) text else json.encodeToString(JsonObject.serializer(), JsonObject(root.toMutableMap().apply { put("items", out) })) + "\n"
        }.getOrDefault(text)
        TextKind.GAMELIST -> text.replace("<path>${xml(old)}</path>", "<path>${xml(new)}</path>")
        TextKind.COLLECTION -> text.lines().joinToString("\n") { if (it == old) new else it }
    }

    enum class Outcome { DONE, TAKEN, FAILED }

    /**
     * Runs [plan] whole or not at all: if any target name is taken, or a step fails, every file
     * done so far goes back. Text files are backed up into [backups] before they are rewritten.
     */
    fun run(plan: GamePlan, backups: File): Outcome {
        val moves = listOf(plan.rom) + plan.follows
        if (moves.any(::taken) || !File(plan.rom.from).exists()) return Outcome.TAKEN
        val done = mutableListOf<Move>()
        val written = mutableListOf<Pair<File, String>>()
        try {
            for (m in moves) {
                val from = File(m.from)
                val to = File(m.to)
                if (!from.exists()) continue
                if (m.copy) from.copyTo(to) else if (!rename(from, to)) throw java.io.IOException("rename ${from.name}")
                done += m
            }
            for (r in plan.rewrites) {
                val f = File(r.file)
                val before = f.readText()
                val after = rewrite(before, r.kind, r.old, r.new, r.oldLabel, r.newLabel)
                if (after == before) continue
                backups.mkdirs()
                File(backups, "${System.currentTimeMillis()}-${f.name}").writeText(before)
                f.writeText(after)
                written += f to before
            }
            return Outcome.DONE
        } catch (_: Exception) {
            written.asReversed().forEach { (f, text) -> runCatching { f.writeText(text) } }
            done.asReversed().forEach { m -> runCatching { if (m.copy) File(m.to).delete() else rename(File(m.to), File(m.from)) } }
            return Outcome.FAILED
        }
    }

    /** Same folder only; a case-only rename goes through a temporary name, which FAT and exFAT need. */
    private fun rename(from: File, to: File): Boolean {
        if (!from.path.equals(to.path, ignoreCase = true)) return from.renameTo(to)
        val tmp = File(from.parentFile, ".rename-${System.nanoTime()}")
        return from.renameTo(tmp) && (tmp.renameTo(to) || run { tmp.renameTo(from); false })
    }
}

/**
 * Bolts' own log of renamed games on one storage ([volume]), never the organizer's last-run log:
 * `.pocket-bolts-renames/log.json`, with the backups of rewritten text files beside it.
 */
class RenameLog(volume: String) {
    @Serializable
    data class Entry(val old: String, val new: String, val shared: Boolean = false)

    private val dir = File(volume, ".pocket-bolts-renames")
    private val file = File(dir, "log.json")
    val backups = File(dir, "backups")

    fun entries(): List<Entry> = runCatching { Json.decodeFromString(ListSerializer(Entry.serializer()), file.readText()) }.getOrDefault(emptyList())

    fun add(e: Entry) = save(entries() + e)

    fun save(list: List<Entry>) {
        if (list.isEmpty()) { file.delete(); return }
        dir.mkdirs()
        file.writeText(Json.encodeToString(ListSerializer(Entry.serializer()), list))
    }

    /**
     * Puts every logged game's old name back, planned again from its new name, so saves and states
     * made since come back with it. A game whose old name is taken now stays in the log.
     */
    fun putBack(dirs: FollowDirs, stop: () -> Boolean = { false }, onGame: (Int, Int, String) -> Unit = { _, _, _ -> }): Pair<Int, Int> {
        val list = entries()
        val index = RenameIndex(dirs)
        val left = mutableListOf<Entry>()
        var back = 0
        list.forEachIndexed { i, e ->
            if (stop() || !File(e.new).exists()) { if (File(e.new).exists()) left += e; return@forEachIndexed }
            onGame(i, list.size, e.old.substringAfterLast('/'))
            val plan = Renamer.plan(e.new, e.old.substringAfterLast('/'), dirs, shared = e.shared, undo = true, index = index)
            if (plan.taken == null && Renamer.run(plan, backups) == Renamer.Outcome.DONE) back++ else left += e
        }
        save(left)
        return back to left.size
    }
}
