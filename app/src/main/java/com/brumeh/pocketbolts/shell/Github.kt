package com.brumeh.pocketbolts.shell

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Latest releases of official GitHub projects (RetroCrisis shaders, open-source emulators). */
object Github {
    @Serializable
    data class Release(val tag_name: String = "", val assets: List<Asset> = emptyList())

    @Serializable
    data class Asset(val name: String, val browser_download_url: String)

    private val json = Json { ignoreUnknownKeys = true }

    /** The latest non-prerelease of `owner/name`. Blocking: call off the main thread. */
    fun latest(repo: String): Release =
        json.decodeFromString(Release.serializer(), Apk.get("https://api.github.com/repos/$repo/releases/latest"))

    /** The newest release of `owner/name`, prereleases included (projects that only ship alphas). */
    fun newest(repo: String): Release =
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Release.serializer()), Apk.get("https://api.github.com/repos/$repo/releases?per_page=1")).first()

    /** The release tagged [tag]. Blocking: call off the main thread. */
    fun tagged(repo: String, tag: String): Release =
        json.decodeFromString(Release.serializer(), Apk.get("https://api.github.com/repos/$repo/releases/tags/$tag"))
}
