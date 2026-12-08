package com.brumeh.pocketbolts.achievements

import com.brumeh.pocketbolts.folders.Organizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipFile

/** RetroAchievements console ids (rc_consoles.h) for the ROMs/<system> folders. */
object RaConsoles {
    private val BY_FOLDER = mapOf(
        "megadrive" to 1, "n64" to 2, "snes" to 3, "gb" to 4, "gba" to 5, "gbc" to 6, "nes" to 7,
        "pcengine" to 8, "segacd" to 9, "sega32x" to 10, "mastersystem" to 11, "psx" to 12,
        "atarilynx" to 13, "ngp" to 14, "gamegear" to 15, "gc" to 16, "nds" to 18, "wii" to 19,
        "ps2" to 21, "atari2600" to 25, "arcade" to 27, "virtualboy" to 28, "dreamcast" to 40,
        "psp" to 41, "wonderswan" to 53, "n3ds" to 62,
    )
    private val DISC = setOf("cue", "chd", "iso", "m3u", "ccd", "img", "pbp")

    /** The console of [file] in the ROMs/[folder] folder; PC Engine discs and FDS have their own ids. */
    fun of(folder: String, file: String): Int? {
        val ext = file.substringAfterLast('.', "").lowercase()
        return when {
            folder == "pcengine" && ext in DISC -> 76
            folder == "nes" && ext == "fds" -> 81
            else -> BY_FOLDER[folder]
        }
    }
}

/** A game file and the hash RetroAchievements knows it by (null: could not be hashed). */
@Serializable
data class HashedGame(val path: String, val console: Int, val size: Long, val modified: Long, val hash: String?)

/**
 * Hashes the games under ROMs with rcheevos, one entry per game (a cue with its bins, an m3u with
 * its discs, an ES-DE Game.m3u folder). Hashes are kept by path, size and date, so only new or
 * changed files are read again.
 */
class RaLibrary(private val cacheFile: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun cached(): List<HashedGame> =
        runCatching { json.decodeFromString<List<HashedGame>>(cacheFile.readText()) }.getOrDefault(emptyList())

    /** Every game under [romsRoot]; [onProgress] gets (done, total, file name). */
    fun scan(romsRoot: String, onProgress: (Int, Int, String) -> Unit): List<HashedGame> {
        val old = cached().associateBy { it.path }
        val games = (File(romsRoot).listFiles() ?: emptyArray()).filter { it.isDirectory }.flatMap { dir ->
            if (RaConsoles.of(dir.name, "") == null) return@flatMap emptyList()
            entries(dir).mapNotNull { f -> RaConsoles.of(dir.name, f.name)?.let { f to it } }
        }
        val out = games.mapIndexed { i, (f, console) ->
            onProgress(i, games.size, f.name)
            val size = f.length()
            val modified = f.lastModified()
            old[f.path]?.takeIf { it.size == size && it.modified == modified && it.console == console }
                ?: HashedGame(f.path, console, size, modified, runCatching { hash(console, f) }.getOrNull())
        }
        cacheFile.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(HashedGame.serializer()), out))
        return out
    }

    /** The files to hash in one console folder (2 levels: subfolders hold multi-disc sets). */
    private fun entries(dir: File): List<File> {
        val out = mutableListOf<File>()
        fun visit(d: File, depth: Int) {
            val list = d.listFiles() ?: return
            for (sub in list.filter { it.isDirectory && !it.name.startsWith(".") }) {
                // ES-DE "directory as file": the m3u inside stands for the game.
                if (sub.name.endsWith(".m3u", true)) File(sub, sub.name).takeIf { it.isFile }?.let { out += it }
                else if (depth < 2) visit(sub, depth + 1)
            }
            val names = list.filter { it.isFile && !it.name.startsWith(".") }.map { it.name }
            // The sheets' tracks and an m3u's discs are part of one game, not games of their own.
            val sets = Organizer.identify(d.path, names, { n -> File(d, n).takeIf { it.length() < 1_000_000 }?.readText() }, { null })
            val inSets = sets.flatMap { it.parts }.toSet()
            names.map { File(d, it) }.filter { it.path !in inSets && it.extension.lowercase() !in SKIP }.forEach { out += it }
        }
        visit(dir, 0)
        return out
    }

    private fun hash(console: Int, f: File): String? {
        // Arcade hashes the zip's name; other zipped cartridges are hashed from the game inside.
        if (f.extension.equals("zip", true) && console != 27) {
            ZipFile(f).use { z ->
                val e = z.entries().asSequence().filter { !it.isDirectory && it.size in 1..MAX_ZIPPED }.maxByOrNull { it.size } ?: return null
                return RaHash.hashBytes(console, z.getInputStream(e).use { it.readBytes() })
            }
        }
        return RaHash.hash(console, f.path)
    }

    private companion object {
        const val MAX_ZIPPED = 64L * 1024 * 1024
        /** Never games: covers, saves, sheets' tracks are handled as sets. */
        val SKIP = setOf("txt", "nfo", "jpg", "jpeg", "png", "xml", "srm", "sav", "state", "dat", "ini", "cfg", "bak", "pdf", "mp4", "json", "db")
    }
}

/**
 * A game on the device that has achievements, with the user's progress in it. [lastAwarded]: the
 * newest unlock ("2026-12-07 21:14:03", RetroAchievements' MostRecentAwardedDate), null for none.
 */
data class MyGame(val game: RaGame, val path: String, val awarded: Int, val awardedHardcore: Int, val lastAwarded: String? = null) {
    val total get() = game.NumAchievements
    val completed get() = total > 0 && awarded >= total
}

/** My achievements' sections: games being played and finished (newest unlock first), and the rest by system, A–Z. */
data class GameSections(val inProgress: List<MyGame>, val completed: List<MyGame>, val notStarted: Map<String, List<MyGame>>)

object RaMatch {
    /**
     * Games of [hashed] whose hash RetroAchievements knows ([lists] per console), once per game,
     * most progressed first. [progress] has only games the user unlocked something in.
     */
    fun myGames(hashed: List<HashedGame>, lists: Map<Int, List<RaGame>>, progress: List<RaProgress>): List<MyGame> {
        val byHash = lists.values.flatten().flatMap { g -> g.Hashes.map { it.lowercase() to g } }.toMap()
        return withProgress(
            hashed.mapNotNull { h -> h.hash?.let { byHash[it.lowercase()] }?.let { MyGame(it, h.path, 0, 0) } }.distinctBy { it.game.ID },
            progress,
        )
    }

    /** [games] with the progress read now: unlocks happen while playing, so the list is re-read without hashing again. */
    fun withProgress(games: List<MyGame>, progress: List<RaProgress>): List<MyGame> {
        val done = progress.associateBy { it.GameID }
        return games.map { g -> done[g.game.ID].let { p -> g.copy(awarded = p?.NumAwarded ?: 0, awardedHardcore = p?.NumAwardedHardcore ?: 0, lastAwarded = p?.MostRecentAwardedDate) } }
            .sortedWith(compareByDescending<MyGame> { it.awarded.toFloat() / maxOf(1, it.total) }.thenBy { it.game.Title })
    }

    /** A game's achievements as its page lists them: unlocked first, newest first, then locked in set order. */
    fun unlockedFirst(list: List<RaAchievement>): Pair<List<RaAchievement>, List<RaAchievement>> =
        list.filter { it.DateEarned != null }.sortedByDescending { it.DateEarnedHardcore ?: it.DateEarned } to
            list.filter { it.DateEarned == null }.sortedBy { it.DisplayOrder }

    fun sections(games: List<MyGame>): GameSections {
        // The date reads as "yyyy-MM-dd HH:mm:ss": its text order is its time order.
        val recent = compareByDescending<MyGame> { it.lastAwarded.orEmpty() }.thenBy { it.game.Title }
        return GameSections(
            inProgress = games.filter { it.awarded > 0 && !it.completed }.sortedWith(recent),
            completed = games.filter { it.completed }.sortedWith(recent),
            notStarted = games.filter { it.awarded == 0 }.groupBy { it.game.ConsoleName }.toSortedMap()
                .mapValues { (_, g) -> g.sortedBy { it.game.Title.lowercase() } },
        )
    }
}
