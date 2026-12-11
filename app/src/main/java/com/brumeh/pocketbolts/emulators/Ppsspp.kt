package com.brumeh.pocketbolts.emulators

import com.brumeh.pocketbolts.retroarch.Tier

/**
 * PPSSPP. The official APKs are listed on its download page (not on GitHub). Its `ppsspp.ini` is in
 * `PSP/SYSTEM` inside the memory stick folder chosen at its first start: shared storage, so uid
 * shell edits it. Android gamepads are mapped by default (Cross = bottom button).
 */
object Ppsspp {
    const val PAGE = "https://www.ppsspp.org/download/"

    /** Prints "<mtime> <path>" for each ppsspp.ini in the usual memory stick places (internal, SD card, its app folder). */
    const val FIND_CONFIG =
        "stat -c '%Y %n' /storage/emulated/0/PSP/SYSTEM/ppsspp.ini /storage/emulated/0/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/*-*/PSP/SYSTEM/ppsspp.ini /storage/*-*/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/emulated/0/Android/data/org.ppsspp.ppsspp/files/PSP/SYSTEM/ppsspp.ini 2>/dev/null"

    /** Where PPSSPP keeps its memory stick choice (a path or a folder grant's URI), in its private files: root only. */
    const val MEMSTICK_FILE = "/data/data/org.ppsspp.ppsspp/files/memstick_dir.txt"

    private const val INI = "/PSP/SYSTEM/ppsspp.ini"

    /** [FIND_CONFIG]'s output as path to mtime (seconds). */
    fun found(stat: String): Map<String, Long> = stat.lines().mapNotNull { l ->
        val (t, p) = l.trim().split(' ', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        t.toLongOrNull()?.let { p to it }
    }.toMap()

    /**
     * The ppsspp.ini in the memory stick [memstickDir] (memstick_dir.txt's text) names: a path, or a
     * tree URI (`content://…/tree/primary%3APPSSPP` → /storage/emulated/0/PPSSPP). Null when unreadable.
     */
    fun memstickIni(memstickDir: String): String? {
        val t = memstickDir.trim()
        val dir = when {
            t.startsWith("/") -> t
            t.startsWith("content://") -> {
                val id = java.net.URLDecoder.decode(t.substringAfter("/tree/", "").substringBefore("/document/").replace("+", "%2B"), "UTF-8")
                val (vol, rest) = id.split(':', limit = 2).takeIf { it.size == 2 } ?: return null
                (if (vol == "primary") "/storage/emulated/0" else "/storage/$vol") + if (rest.isEmpty()) "" else "/$rest"
            }
            else -> return null
        }
        return dir.trimEnd('/').replace(Regex("^/sdcard(?=/|$)"), "/storage/emulated/0") + INI
    }

    /**
     * Without memstick_dir.txt (no root): among the [found] inis, those inside a folder PPSSPP holds a
     * persisted grant on ([granted] tree ids, its memory stick since scoped storage), else all; the
     * most recently saved (PPSSPP writes its ini on exit), internal storage first on a tie.
     * shortcut: an old memory stick still granted and written after the real one (by an older
     * Bolts) can win; root reads PPSSPP's own choice instead.
     */
    fun pick(found: Map<String, Long>, granted: Set<String>): String? {
        val inGrant = found.filterKeys { p -> ArmsxFolders.treeId(p.removeSuffix(INI))?.let { UriGrants.covers(granted, it) } == true }
        return (inGrant.ifEmpty { found }).entries
            .maxWithOrNull(compareBy<Map.Entry<String, Long>> { it.value }.thenBy { it.key.startsWith("/storage/emulated/0/") })?.key
    }

    /** The newest `files/<version>/ppsspp.apk` on the download page. */
    fun apkUrl(page: String): String? =
        Regex("""https://www\.ppsspp\.org/files/(\d+(?:_\d+)*)/ppsspp\.apk""").findAll(page)
            .maxByOrNull(::version)?.value

    private fun version(m: MatchResult) = m.groupValues[1].split('_').map { it.toInt() }.let { p ->
        p.getOrElse(0) { 0 } * 1_000_000 + p.getOrElse(1) { 0 } * 1_000 + p.getOrElse(2) { 0 }
    }

    /**
     * Vulkan; internal resolution 4x on strong chips, 3x mid, 2x
     * weak. Touch controls off.
     * shortcut: MID and LOW are not measured yet.
     */
    fun recommended(tier: Tier): Map<String, Map<String, String>> = mapOf(
        "Graphics" to mapOf(
            "GraphicsBackend" to "3 (VULKAN)",
            "InternalResolution" to when (tier) { Tier.HIGH, Tier.MAX -> "4"; Tier.MID -> "3"; Tier.LOW -> "2" },
        ),
        "Control" to mapOf("ShowTouchControls" to "False"),
    )
}
