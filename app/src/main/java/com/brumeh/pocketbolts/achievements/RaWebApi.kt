package com.brumeh.pocketbolts.achievements

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Serializable
data class RaGame(
    val ID: Int,
    val Title: String,
    val ConsoleID: Int = 0,
    val ConsoleName: String = "",
    val ImageIcon: String = "",
    val NumAchievements: Int = 0,
    val Hashes: List<String> = emptyList(),
)

@Serializable
data class RaProgress(
    val GameID: Int,
    val Title: String = "",
    val ImageIcon: String = "",
    val ConsoleID: Int = 0,
    val MaxPossible: Int = 0,
    val NumAwarded: Int = 0,
    val NumAwardedHardcore: Int = 0,
    val MostRecentAwardedDate: String? = null,
)

@Serializable
data class RaAchievement(
    val ID: Int,
    val Title: String = "",
    val Description: String = "",
    val Points: Int = 0,
    val BadgeName: String = "",
    val DisplayOrder: Int = 0,
    val DateEarned: String? = null,
    val DateEarnedHardcore: String? = null,
)

/**
 * RetroAchievements' public Web API, with the user's Web API key (from their settings page on the
 * site). Game lists with hashes are cached a week per console; progress is always fresh.
 */
/** RetroAchievements answered HTTP 429: too many requests; the run stops there. */
class RaRateLimited : java.io.IOException("RetroAchievements: HTTP 429")

class RaWebApi(private val key: String, private val userAgent: String, private val cacheDir: File, private val base: String = BASE, private val timeoutMs: Int = 30_000) {
    init { com.brumeh.pocketbolts.Secrets.add(key) }

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** Games with achievements on [console] and the hashes each one accepts. */
    fun games(console: Int): List<RaGame> {
        val cache = File(cacheDir, "ra-games-$console.json")
        if (cache.exists() && System.currentTimeMillis() - cache.lastModified() < WEEK) {
            runCatching { return json.decodeFromString(cache.readText()) }
        }
        val text = get("API_GetGameList.php", "i" to "$console", "h" to "1", "f" to "1")
        val games = json.decodeFromString<List<RaGame>>(text)
        cacheDir.mkdirs()
        cache.writeText(text)
        return games
    }

    /** Every game [user] has unlocked something in, with counts (paged by 500). */
    fun progress(user: String): List<RaProgress> {
        val out = mutableListOf<RaProgress>()
        while (true) {
            val page = json.parseToJsonElement(get("API_GetUserCompletionProgress.php", "u" to user, "c" to "500", "o" to "${out.size}")).jsonObject
            val results = page["Results"]?.let { json.decodeFromJsonElement<List<RaProgress>>(it) }.orEmpty()
            out += results
            val total = page["Total"]?.toString()?.toIntOrNull() ?: out.size
            if (results.isEmpty() || out.size >= total) return out
        }
    }

    /** [game]'s achievements, with the dates [user] unlocked them. */
    fun achievements(user: String, game: Int): List<RaAchievement> {
        val o = json.parseToJsonElement(get("API_GetGameInfoAndUserProgress.php", "u" to user, "g" to "$game")).jsonObject
        val map = o["Achievements"] as? JsonObject ?: return emptyList()
        return map.values.map { json.decodeFromJsonElement<RaAchievement>(it) }.sortedBy { it.DisplayOrder }
    }

    /**
     * One Web API request. The key rides in the URL (`y=`), and a failed request's exception text is
     * that URL, so failures are rethrown without it: the endpoint and the status only.
     */
    private fun get(endpoint: String, vararg params: Pair<String, String>): String = com.brumeh.pocketbolts.download {
        val query = (params.toList() + ("y" to key)).joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
        val conn = (URL("$base/$endpoint?$query").openConnection() as HttpURLConnection).apply {
            connectTimeout = minOf(15_000, timeoutMs)
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            pace()
            val code = conn.responseCode
            if (code == 429) throw RaRateLimited()
            if (code == 401 || code == 403) throw RaRejected("Web API key refused", webKey = true)
            if (code >= 400) throw java.io.IOException("RetroAchievements $endpoint: HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: java.io.IOException) {
            // A lost connection stays one (the offline note), with no address in it.
            throw if (com.brumeh.pocketbolts.offline(e)) java.net.ConnectException("RetroAchievements $endpoint: no answer")
            else if (e is RaRateLimited || e.message?.startsWith("RetroAchievements ") == true) e
            else java.io.IOException("RetroAchievements $endpoint: ${e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** RetroAchievements asks API users to go easy; RAOfflineProxy keeps 300 ms between calls. */
        private const val GAP_MS = 300L
        private var last = 0L

        @Synchronized private fun pace() {
            val wait = last + GAP_MS - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            last = System.currentTimeMillis()
        }

        private const val BASE = "https://retroachievements.org/API"
        private const val WEEK = 7L * 24 * 60 * 60 * 1000
        const val MEDIA = "https://media.retroachievements.org"

        fun badge(name: String, unlocked: Boolean) = "$MEDIA/Badge/$name${if (unlocked) "" else "_lock"}.png"
        fun icon(path: String) = MEDIA + path
    }
}
