package com.brumeh.pocketbolts.shell

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Releases of official GitHub projects (RetroCrisis shaders, open-source emulators, Shizuku, this
 * app). Every lookup goes through [api]: answers are cached by ETag, and when the unauthenticated
 * limit (60 requests an hour per address) is used up the same answer is read from github.com's pages.
 */
object Github {
    @Serializable
    data class Release(val tag_name: String = "", val assets: List<Asset> = emptyList(), val prerelease: Boolean = false, val published_at: String? = null)

    @Serializable
    data class Asset(val name: String, val browser_download_url: String, val digest: String? = null) {
        /** The SHA-256 GitHub computed on upload ("sha256:<hex>"), null when the release data has none. */
        val sha256: String? get() = digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** The latest non-prerelease of `owner/name`. Blocking: call off the main thread. */
    fun latest(repo: String): Release = json.decodeFromString(Release.serializer(), api(repo, LATEST))

    /** The newest release of `owner/name`, prereleases included (projects that only ship alphas). */
    fun newest(repo: String): Release =
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Release.serializer()), api(repo, NEWEST)).first()

    /**
     * The newest stable release of `owner/name` with an asset [pick] takes, among the latest [RECENT]:
     * for projects whose latest release may be something else (a driver zip). Blocking: call off the main thread.
     */
    fun stable(repo: String, pick: (List<String>) -> String?): Release {
        val answer = answer(repo, RECENT)
        return firstStable(json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Release.serializer()), answer.body), pick)
            ?: throw noStable(repo, answer.limitedUntil)
    }

    /**
     * Nothing stable to install. Over the limit github.com's pages give only the newest release
     * (often a pre-release), so the limit is what to report then, with when it resets.
     */
    fun noStable(repo: String, limitedUntil: Long?): Exception =
        limitedUntil?.let { com.brumeh.pocketbolts.GithubLimit(it) } ?: IOException("no stable release with an APK for $repo")

    /** The first of [releases] (newest first) that is not a pre-release and has an asset [pick] takes. */
    fun firstStable(releases: List<Release>, pick: (List<String>) -> String?) =
        releases.firstOrNull { !it.prerelease && pick(it.assets.map { a -> a.name }) != null }

    /** The release tagged [tag]. Blocking: call off the main thread. */
    fun tagged(repo: String, tag: String): Release = json.decodeFromString(Release.serializer(), api(repo, "releases/tags/$tag"))

    const val LATEST = "releases/latest"
    const val NEWEST = "releases?per_page=1"
    const val RECENT = "releases?per_page=20"

    private class Cached(val etag: String, val body: String)

    // shortcut: kept for the process only; a 304 costs nothing, so a restart only re-asks once per release.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Cached>()

    /**
     * The REST answer for `repos/<repo>/<path>` ([LATEST], [NEWEST] or `releases/tags/<tag>`) as JSON.
     * Over the limit, the release's tag and assets come from github.com's pages in the same JSON shape
     * (no dates); when those fail too, [com.brumeh.pocketbolts.GithubLimit] says when it resets.
     */
    fun api(repo: String, path: String): String = answer(repo, path).body

    /** [api]'s answer, and when it came from github.com's pages, when the API limit resets (epoch seconds). */
    class Answer(val body: String, val limitedUntil: Long? = null)

    private fun answer(repo: String, path: String): Answer = com.brumeh.pocketbolts.download {
        val url = "https://api.github.com/repos/$repo/$path"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            cache[url]?.let { setRequestProperty("If-None-Match", it.etag) }
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            val code = conn.responseCode
            val cached = cache[url]
            when {
                code == 304 && cached != null -> Answer(cached.body)
                code in 200..299 -> Answer(conn.inputStream.bufferedReader().use { it.readText() }
                    .also { body -> conn.getHeaderField("ETag")?.let { cache[url] = Cached(it, body) } })
                else -> {
                    val reset = limitReset(code, conn.getHeaderField("X-RateLimit-Remaining"), conn.getHeaderField("X-RateLimit-Reset"),
                        conn.getHeaderField("Retry-After"), System.currentTimeMillis() / 1000) ?: throw IOException("HTTP $code for $url")
                    try { Answer(fromPages(repo, path), reset) } catch (e: IOException) {
                        throw com.brumeh.pocketbolts.GithubLimit(reset).apply { addSuppressed(e) }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * When the unauthenticated limit resets (epoch seconds) if [code] says it is used up: 403 with
     * no requests left, or 429 (also a secondary limit). Null for any other failure.
     */
    fun limitReset(code: Int, remaining: String?, reset: String?, retryAfter: String?, now: Long): Long? {
        if (code != 429 && !(code == 403 && remaining == "0")) return null
        return reset?.toLongOrNull() ?: retryAfter?.toLongOrNull()?.let { now + it } ?: (now + 3600)
    }

    /** [api]'s answer built from github.com's pages, which the API limit does not count. */
    private fun fromPages(repo: String, path: String): String {
        val tag = when {
            path == LATEST -> redirect("https://github.com/$repo/releases/latest")?.let(::tagOf)
            // Over the limit, a list of releases is only the newest one.
            path == NEWEST || path == RECENT -> atomTag(page("https://github.com/$repo/releases.atom"))
            path.startsWith("releases/tags/") -> path.removePrefix("releases/tags/")
            else -> null
        } ?: throw IOException("no release found for $repo")
        val segment = java.net.URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
        val release = releaseJson(repo, tag, assetsOf(page("https://github.com/$repo/releases/expanded_assets/$segment")))
        return if (path == NEWEST || path == RECENT) "[$release]" else release
    }

    private fun page(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 15_000 }
        return try { conn.inputStream.bufferedReader().use { it.readText() } } finally { conn.disconnect() }
    }

    /** Where [url] redirects to (releases/latest → releases/tag/<tag>), or null. */
    private fun redirect(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        return try { conn.responseCode.takeIf { it in 300..399 }?.let { conn.getHeaderField("Location") } } finally { conn.disconnect() }
    }

    private fun decode(s: String) = java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")

    /** The tag a `…/releases/tag/<tag>` address names; null for `…/releases` (no release yet). */
    fun tagOf(location: String): String? = Regex("""/releases/tag/([^?#"]+)""").find(location)?.groupValues?.get(1)?.let(::decode)

    /** The newest entry's tag in a `releases.atom` feed (prereleases included, newest first). */
    fun atomTag(feed: String): String? = feed.substringAfter("<entry", "").let(::tagOf)

    /** The release files an `expanded_assets/<tag>` page links (not the source archives), as API assets. */
    fun assetsOf(page: String): List<Asset> =
        Regex("""href="(/[^/"]+/[^/"]+/releases/download/[^"]+)"""").findAll(page).map { it.groupValues[1].replace("&amp;", "&") }.distinct()
            .map { Asset(decode(it.substringAfterLast('/')), "https://github.com$it") }.toList()

    /** A release in the REST API's shape: what this app's readers use. */
    fun releaseJson(repo: String, tag: String, assets: List<Asset>): String = buildJsonObject {
        put("tag_name", tag)
        put("html_url", "https://github.com/$repo/releases/tag/$tag")
        put("draft", false)
        put("prerelease", false)
        putJsonArray("assets") {
            assets.forEach { a -> addJsonObject { put("name", a.name); put("browser_download_url", a.browser_download_url) } }
        }
    }.toString()
}
