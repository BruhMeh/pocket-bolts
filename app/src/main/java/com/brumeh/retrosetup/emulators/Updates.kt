package com.brumeh.retrosetup.emulators

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The newest version a source offers; [published] in epoch ms, null when the source gives no date. */
data class Latest(val version: String, val published: Long?)

/** One installed app on the Updates pane: [app] null is RetroArch. [latest] null: not checked (or not checkable). */
data class UpdateRow(val app: Standalone?, val label: String, val installed: String, val latest: String?, val newer: Boolean, val store: Boolean) {
    val id get() = app?.name ?: RETROARCH
}

/** Compares an installed versionName with what its source offers. */
object Updates {
    /** The version without a leading name or "v": "XenDroid-0b11201" → "0b11201", "v1.3.0" → "1.3.0". */
    fun clean(v: String) = v.trim().dropWhile { !it.isDigit() }

    /** Same release: equal once cleaned, or the installed name adds a build suffix ("1.22.2_GIT"). */
    fun same(installed: String, latest: String): Boolean {
        val i = clean(installed)
        val l = clean(latest)
        return i == l || (l.isNotEmpty() && i.startsWith(l) && !i[l.length].isDigit() && i[l.length] != '.')
    }

    /**
     * Another version, published after this install when the source dates it: a tag that never
     * matches the app's versionName (XenDroid's commit tags) then does not read as newer forever.
     */
    fun newer(installed: String, latest: Latest, installedAt: Long) =
        !same(installed, latest.version) && (latest.published == null || latest.published > installedAt)

    /** A release as GitHub or Forgejo (tag_name, published_at) or Dolphin's feed (shortrev, date) give it. */
    fun fromJson(json: String): Latest? {
        val o = Json.parseToJsonElement(json).jsonObject
        val version = (o["tag_name"] ?: o["shortrev"])?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
        val date = (o["published_at"] ?: o["date"])?.jsonPrimitive?.content
        return Latest(version, date?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() })
    }

    /** PPSSPP's version from its APK address: `files/1_20_4/ppsspp.apk` → 1.20.4. */
    fun ppssppVersion(url: String) = Regex("""/files/(\d+(?:_\d+)*)/""").find(url)?.groupValues?.get(1)?.replace('_', '.')
}
