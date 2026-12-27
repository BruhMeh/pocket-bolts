package com.brumeh.pocketbolts.folders

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.brumeh.pocketbolts.retroarch.Catalog

/** A place the user can keep games on: internal storage or an SD card. */
data class Volume(val label: String, val path: String, val removable: Boolean)

/** Where games, BIOS, saves and states live. Each one can be moved on its own. */
data class Folders(val roms: String, val bios: String, val saves: String, val states: String) {

    /** retroarch.cfg keys for these folders. */
    fun retroArchKeys(): Map<String, String> = linkedMapOf(
        "system_directory" to bios,
        "savefile_directory" to saves,
        "savestate_directory" to states,
        "rgui_browser_directory" to roms,
    )

    /** Every folder to create, with one ROMs/<system> folder per system (ES-DE names). */
    /** The folders to make; a games folder for each of [systems] (default: every system). */
    fun toCreate(systems: List<String> = (Catalog.systems.map { it.id } + com.brumeh.pocketbolts.emulators.Standalone.systems).distinct()): List<String> =
        listOf(bios, "$bios/${com.brumeh.pocketbolts.bios.Bios.PS2_BIOS_DIR.trimEnd('/')}", saves, states) + systems.map { "$roms/$it" }

    /**
     * What Create folders and Set up everything ask about before writing these folders into retroarch.cfg ([cfg]), in the
     * order ROMs, BIOS, saves, states. A: a path someone chose (not the new one, not Bolts' last in [saved], not empty or
     * "default", not RetroArch's own place); a ROMs value equal to [romsAnswered] was kept before and is not asked again.
     * B: the saves or states key is RetroArch's own (a path in its folder or private data, or "default" / empty, which is
     * [DEFAULT_PLACES]) and that folder holds files or cannot be listed. [count] gives a folder's files (0: empty or missing, null: could not be listed, which is not empty); every
     * listed saves or states folder carries it. With "default" or empty, the files [beside] the games count too ([besideGames]):
     * a game opened from a frontend saves there.
     */
    fun keepRows(cfg: Map<String, String>, saved: Folders?, romsAnswered: String?, beside: Map<String, Int?> = emptyMap(), count: (String) -> Int?): List<KeepRow> {
        val new = retroArchKeys()
        val ours = saved?.retroArchKeys().orEmpty()
        return ORDER.mapNotNull { key ->
            val now = cfg[key]?.trim()?.trimEnd('/').orEmpty()
            val same = { p: String? -> p != null && p.trimEnd('/') == now }
            val files = key in DEFAULT_PLACES
            when {
                key == ROMS_KEY && same(romsAnswered) -> null
                same(new[key]) || same(ours[key]) -> null
                !retroArchsOwn(key, now) -> KeepRow(key, now, new.getValue(key), if (files) count(now) else null)
                !files -> null
                else -> {
                    // RetroArch's own saves or states folder: the path it names (inside its folder, its private data), else where "default" puts them.
                    val place = if (now.startsWith("/")) now else DEFAULT_PLACES.getValue(key)
                    if (place == new.getValue(key).trimEnd('/') || place == ours[key]?.trimEnd('/')) null
                    else {
                        val c = count(place)
                        val b = if (now.startsWith("/") || key !in beside) 0 else beside[key]
                        val total = if (c == null || b == null) null else c + b
                        if (total != null && total == 0) null else KeepRow(key, place, new.getValue(key), total, beside = b != 0, there = c != 0)
                    }
                }
            }
        }
    }

    /** These folders with the kept ones' places ([kept]: key to the place RetroArch uses) for BIOS, saves and states; ROMs stays. */
    fun keeping(kept: Map<String, String>) = copy(
        bios = kept["system_directory"] ?: bios,
        saves = kept["savefile_directory"] ?: saves,
        states = kept["savestate_directory"] ?: states,
    )

    /**
     * A folder [key] that RetroArch uses now ([now]) and that writing [new] would replace; [files] for saves and states (null: not counted).
     * [beside]: saves or states beside the games too ("default" from a frontend); [there]: files in [now] as well.
     */
    data class KeepRow(val key: String, val now: String, val new: String, val files: Int?, val beside: Boolean = false, val there: Boolean = true)

    /** Move my library leaves [path] where it is: it is not one of these folders, nor inside one. */
    fun leaves(path: String) = listOf(roms, bios, saves, states).none { path.trimEnd('/').let { p -> p == it || p.startsWith("$it/") } }

    companion object {
        fun under(root: String) = Folders("$root/ROMs", "$root/BIOS", "$root/Saves", "$root/States")

        const val ROMS_KEY = "rgui_browser_directory"

        /** Bolts' pref holding the ROMs folder kept at the question. */
        const val ROMS_KEPT = "folders_roms_kept"

        /**
         * [kept] with the ROMs folder kept at an earlier question ([romsKept]): the question leaves that row out from then
         * on, so without it the next apply would write the new ROMs folder over the kept one. Only while retroarch.cfg still
         * names it ([cfgRoms]): RetroArch installed again has no ROMs key, and Bolts' own folder is written then.
         */
        fun withKeptRoms(kept: Map<String, String>, romsKept: String?, cfgRoms: String?): Map<String, String> =
            if (romsKept == null || ROMS_KEY in kept || cfgRoms?.trim()?.trimEnd('/') != romsKept.trimEnd('/')) kept else kept + (ROMS_KEY to romsKept)
        private val ORDER = listOf(ROMS_KEY, "system_directory", "savefile_directory", "savestate_directory")

        /** RetroArch's own saves and states folders: where its "default" puts them on Android. */
        val DEFAULT_PLACES = mapOf("savefile_directory" to "/storage/emulated/0/RetroArch/saves", "savestate_directory" to "/storage/emulated/0/RetroArch/states")

        /**
         * Files under [path], subfolders included, by listing only: 0 when it is missing or empty; null when a folder
         * cannot be listed or the listing runs past [maxFiles] or [maxMs] (a huge folder must not hold up the press), and
         * for any folder without all-files access, where a listing shows the folders but hides the files.
         */
        fun countFiles(path: String, maxFiles: Int = 100_000, maxMs: Long = 1_500, access: Boolean = android.os.Environment.isExternalStorageManager()): Int? {
            val root = java.io.File(path)
            if (!root.isDirectory) return 0
            if (!access) return null
            val end = System.currentTimeMillis() + maxMs
            val stack = ArrayDeque(listOf(root))
            var n = 0
            while (stack.isNotEmpty()) {
                val kids = stack.removeLast().listFiles() ?: return null
                for (k in kids) if (k.isDirectory) stack += k else if (k.isFile) n++
                if (n > maxFiles || System.currentTimeMillis() > end) return null
            }
            return n
        }

        /** RetroArch's own places on a first run: nothing someone picked. The browser starts at a storage root. */
        private fun retroArchsOwn(key: String, path: String) =
            path.isEmpty() || path == "default" || path == "/storage/emulated/0/RetroArch" || path.startsWith("/storage/emulated/0/RetroArch/") ||
                path.startsWith("/data/") || "/Android/data/com.retroarch" in path ||
                (key == "rgui_browser_directory" && Regex("/storage/(emulated/0|[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})").matches(path))

        private val STATE = Regex("""\.state(\d+|\.auto)?$""")

        /**
         * Every games folder a game can be started from, for the saves beside the games: RetroArch's file browser ([cfgRoms]),
         * ES-DE's ([esde]: "default" saves beside the game when a frontend starts it) and Bolts' own ([bolts]: saved, kept at
         * the question, on the page), through [gamesRoots]. The question and Move both take this list.
         */
        fun gamesFolders(cfgRoms: String?, esde: String?, vararg bolts: String?): List<String> = gamesRoots(listOfNotNull(cfgRoms, esde, *bolts))

        /** [gamesFolders] as this device has them: ES-DE's settings and Bolts' saved and kept folders read here (call it off the main thread). */
        fun gamesFolders(context: Context, cfg: Map<String, String>, vararg page: String?): List<String> {
            val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
            val esde = com.brumeh.pocketbolts.retroarch.FrontendCores.esdeRoms(volumes(context).map { it.path })
            return gamesFolders(cfg[ROMS_KEY], esde, prefs.getString("roms", null), prefs.getString(ROMS_KEPT, null), *page)
        }

        /** The games folders worth walking for saves beside the games: not a storage root or RetroArch's own place, none inside another. */
        fun gamesRoots(games: List<String>): List<String> {
            val all = games.map { it.trim().trimEnd('/') }.filter { (it.startsWith("/") || java.io.File(it).isAbsolute) && !retroArchsOwn(ROMS_KEY, it) }.distinct()
            return all.filterNot { g -> all.any { o -> g != o && g.startsWith("$o/") } }
        }

        /** A name with a file extension (game.nes, Tilt.zip): not walked into. "Dr. Mario" or "FCEUmm" may be a folder. */
        private val EXT = Regex("""\.[A-Za-z0-9]{1,5}$""")

        /** ES-DE plays a folder named like a playlist ("Final Fantasy VII.m3u", the discs inside) as one game: RetroArch saves in it. */
        private val GAME_FOLDER = Regex("""\.m3u$""", RegexOption.IGNORE_CASE)

        /**
         * RetroArch's saves (.srm) and states under the games folders [games] ([gamesRoots]), one walk for both: where its
         * "default" files them for a game opened from a frontend. By names only (no stat per file, which a big library on a
         * slow card cannot afford): a name with an extension is a file, except a .m3u name (ES-DE's folder-as-game), which is
         * tried as a folder; the others are listed as folders. A save inside a folder whose name looks like a file ("Game.v2")
         * is missed. RetroArch's own folders are never counted. Null for both when a games folder cannot be listed, without
         * all-files access, or past [maxEntries] or [maxMs] (holds files, count unknown).
         */
        fun besideGames(games: List<String>, maxEntries: Int = 300_000, maxMs: Long = 4_000, access: Boolean = android.os.Environment.isExternalStorageManager()): Map<String, Int?> {
            val roots = gamesRoots(games).filter { java.io.File(it).isDirectory }
            if (roots.isEmpty()) return mapOf("savefile_directory" to 0, "savestate_directory" to 0)
            val unknown = mapOf<String, Int?>("savefile_directory" to null, "savestate_directory" to null)
            if (!access) return unknown
            val end = System.currentTimeMillis() + maxMs
            val stack = ArrayDeque(roots.map { it to true })
            var saves = 0; var states = 0; var seen = 0
            while (stack.isNotEmpty()) {
                val (dir, root) = stack.removeLast()
                // A games folder that cannot be listed is unknown; an inner name that does not list was a file without an extension.
                val names = java.io.File(dir).list() ?: if (root) return unknown else continue
                for (n in names) when {
                    n.endsWith(".srm") -> saves++
                    STATE.containsMatchIn(n) -> states++
                    EXT.containsMatchIn(n) && !GAME_FOLDER.containsMatchIn(n) -> Unit
                    !retroArchsOwn("", "$dir/$n") -> stack += "$dir/$n" to false
                }
                seen += names.size
                // Not seen to the end: a save may be further down. Asking costs one press; missing it hides saves without a word.
                if (seen > maxEntries || System.currentTimeMillis() > end) return unknown
            }
            return mapOf("savefile_directory" to saves, "savestate_directory" to states)
        }

        /** Internal storage first, then SD cards. */
        fun volumes(context: Context): List<Volume> =
            context.getSystemService(StorageManager::class.java).storageVolumes
                .mapNotNull { v ->
                    val dir = v.directory ?: return@mapNotNull null
                    Volume(v.getDescription(context), dir.path, v.isRemovable)
                }
                .sortedBy { it.removable }

        /**
         * Path of a folder picked with ACTION_OPEN_DOCUMENT_TREE on the external storage provider:
         * "primary:Games" is internal storage, "1A2B-3C4D:Games" an SD card. Downloads' own shortcut
         * names a real folder as "raw:<path>". Null for anything else (cloud providers, MediaStore ids).
         */
        fun pathOf(treeUri: Uri): String? {
            val id = DocumentsContract.getTreeDocumentId(treeUri)
            return when (treeUri.authority) {
                "com.android.externalstorage.documents" -> pathOfDocId(id)
                "com.android.providers.downloads.documents" -> rawPath(id)
                else -> null
            }
        }

        fun rawPath(docId: String): String? = docId.takeIf { it.startsWith("raw:/") }?.removePrefix("raw:")?.trimEnd('/')

        fun pathOfDocId(docId: String): String? {
            val volume = docId.substringBefore(':', "").ifEmpty { return null }
            val rest = docId.substringAfter(':').trim('/')
            val base = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
            return if (rest.isEmpty()) base else "$base/$rest"
        }
    }
}
