package com.brumeh.pocketbolts.emulators

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The newest version a source offers; [published] in epoch ms, null when the source gives no date. */
data class Latest(val version: String, val published: Long?)

/** One installed app on the Updates pane: [app] null is RetroArch. [latest] null: not checked (or not checkable); a pinned app's is the installed one. */
data class UpdateRow(val app: Standalone?, val label: String, val installed: String, val latest: String?, val newer: Boolean, val store: Boolean) {
    val id get() = app?.name ?: RETROARCH

    /** Checked and as new as its source: nothing to update. */
    val current get() = !store && !newer && latest != null
}

/** Compares an installed versionName with what its source offers. */
object Updates {
    /** Apps installed from a fixed release: never offered an update, whatever an earlier check saved. */
    val PINNED = setOf(Standalone.CEMU)

    /** [app]'s row (null: RetroArch) from what the last check saved for it ([saved], null: not checked). */
    fun row(app: Standalone?, label: String, installed: String, saved: Latest?, installedAt: Long): UpdateRow {
        // Pinned: whatever is installed counts as up to date, so its card leads with Open, not with an Update that changes nothing.
        val latest = if (app in PINNED) Latest(installed, null) else saved
        return UpdateRow(app, label, installed, latest?.version, latest != null && newer(installed, latest, installedAt), store = false)
    }

    /** The version without a leading name or "v": "XenDroid-0b11201" → "0b11201", "v1.3.0" → "1.3.0". */
    fun clean(v: String) = v.trim().dropWhile { !it.isDigit() }

    /** Same release: equal once cleaned, or the installed name adds a build suffix ("1.22.2_GIT"). */
    fun same(installed: String, latest: String): Boolean {
        val i = clean(installed)
        val l = clean(latest)
        return i == l || (l.isNotEmpty() && i.startsWith(l) && !i[l.length].isDigit() && i[l.length] != '.')
    }

    /**
     * A dotted version's numbers and whether a pre-release suffix follows ("0.7.0.rc5" → [0, 7, 0],
     * true); null for tags that are not versions (XenDroid's commit tags, Dolphin's build numbers).
     */
    fun parse(v: String): Pair<List<Int>, Boolean>? {
        val m = Regex("""^(\d+(?:\.\d+)+)(.*)$""").find(clean(v)) ?: return null
        val rest = m.groupValues[2].lowercase()
        return m.groupValues[1].split('.').map { it.toInt() } to Regex("""(alpha|beta|rc|pre|dev)""").containsMatchIn(rest)
    }

    /** Above zero when [a] is the later version; both must [parse]. */
    fun compare(a: Pair<List<Int>, Boolean>, b: Pair<List<Int>, Boolean>): Int {
        for (i in 0 until maxOf(a.first.size, b.first.size)) {
            val d = a.first.getOrElse(i) { 0 } - b.first.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        // Same numbers: the release comes after its pre-releases.
        return (if (a.second) 0 else 1) - (if (b.second) 0 else 1)
    }

    /**
     * Another, later version. Versions on both sides are compared as versions, so an older app
     * installed by hand is offered the update. A tag that is not a version (XenDroid's commit tags)
     * counts only when published after this install, so it does not read as newer forever.
     */
    fun newer(installed: String, latest: Latest, installedAt: Long): Boolean {
        if (same(installed, latest.version)) return false
        val i = parse(installed)
        val l = parse(latest.version)
        return if (i != null && l != null) compare(l, i) > 0 else latest.published == null || latest.published > installedAt
    }

    /** A release as GitHub or Forgejo (tag_name, published_at) or Dolphin's feed (shortrev, date) give it. */
    fun fromJson(json: String): Latest? {
        val o = Json.parseToJsonElement(json).jsonObject
        val version = (o["tag_name"] ?: o["shortrev"])?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
        return of(version, (o["published_at"] ?: o["date"])?.jsonPrimitive?.content)
    }

    /** [version] published at [date] (ISO-8601, null when unknown). */
    fun of(version: String, date: String?) =
        Latest(version, date?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() })

    /** PPSSPP's version from its APK address: `files/1_20_4/ppsspp.apk` → 1.20.4. */
    fun ppssppVersion(url: String) = Regex("""/files/(\d+(?:_\d+)*)/""").find(url)?.groupValues?.get(1)?.replace('_', '.')
}
