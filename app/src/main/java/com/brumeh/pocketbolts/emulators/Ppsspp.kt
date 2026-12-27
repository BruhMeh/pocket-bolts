package com.brumeh.pocketbolts.emulators

import com.brumeh.pocketbolts.retroarch.Tier

/**
 * PPSSPP. The official APKs are listed on its download page (not on GitHub). Its `ppsspp.ini` is in
 * `PSP/SYSTEM` inside the memory stick folder chosen at its first start: shared storage, so uid
 * shell edits it. Android gamepads are mapped by default (Cross = bottom button).
 */
object Ppsspp {
    const val PAGE = "https://www.ppsspp.org/download/"

    /** Bolts' save, load and exit hotkeys, as PPSSPP names them in controls.ini. */
    private val HOTKEYS = mapOf(
        com.brumeh.pocketbolts.controls.HotkeyAction.SAVE_STATE to "Save State",
        com.brumeh.pocketbolts.controls.HotkeyAction.LOAD_STATE to "Load State",
        com.brumeh.pocketbolts.controls.HotkeyAction.QUIT to "Exit App",
    )

    /**
     * controls.ini's [ControlMapping] values for the Controls pad's hotkeys: a chord, hotkey button
     * first (`10-<keycode>:10-<keycode>`, device 10 = the first pad), empty = none. Null without a pad,
     * and when [controls] (the file now) has no [ControlMapping] yet: once that section exists PPSSPP
     * drops its default for every button it does not list, so Bolts only adds to the one PPSSPP wrote.
     */
    fun hotkeys(controls: String, autoconfig: String, hotkey: Int?, combos: com.brumeh.pocketbolts.controls.Combos): Map<String, Map<String, String>>? {
        if (controls.lines().none { it.trim().removePrefix("\uFEFF") == "[ControlMapping]" }) return null
        val (mod, keys) = ArmsxPad.chords(autoconfig, hotkey, combos, HOTKEYS) ?: return null
        return mapOf("ControlMapping" to keys.mapValues { (_, k) -> k?.let { "10-$mod:10-$it" } ?: "" })
    }

    /** Prints "<mtime> <path>" for each ppsspp.ini in the usual memory stick places (internal, SD card, its app folder). */
    const val FIND_CONFIG =
        "stat -c '%Y %n' /storage/emulated/0/PSP/SYSTEM/ppsspp.ini /storage/emulated/0/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/*-*/PSP/SYSTEM/ppsspp.ini /storage/*-*/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/emulated/0/Android/data/org.ppsspp.ppsspp/files/PSP/SYSTEM/ppsspp.ini 2>/dev/null"

    /** [FIND_CONFIG] plus the ini inside each folder PPSSPP holds a grant on ([granted] tree ids), at any depth (Saves/PPSSPP). */
    fun findConfig(granted: Set<String>): String =
        FIND_CONFIG.removeSuffix(" 2>/dev/null") + granted.mapNotNull(::iniIn).joinToString("") { " " + com.brumeh.pocketbolts.shell.sq(it) } + " 2>/dev/null"

    /** The ppsspp.ini a memory stick in the granted folder [treeId] would hold ("1A2B-3C4D:Saves/PPSSPP" → /storage/1A2B-3C4D/Saves/PPSSPP/PSP/SYSTEM/ppsspp.ini). */
    fun iniIn(treeId: String): String? {
        val (vol, rest) = treeId.split(':', limit = 2).takeIf { it.size == 2 && it[0].isNotEmpty() } ?: return null
        return (if (vol == "primary") "/storage/emulated/0" else "/storage/$vol") + rest.trim('/').let { if (it.isEmpty()) "" else "/$it" } + INI
    }

    /** Where PPSSPP keeps its memory stick choice (a path or a folder grant's URI), in its private files: root only. */
    const val MEMSTICK_FILE = "/data/data/org.ppsspp.ppsspp/files/memstick_dir.txt"

    private const val INI = "/PSP/SYSTEM/ppsspp.ini"

    /** The ini of the memory stick in its own app storage ("Skip for now"): it needs no folder grant. */
    const val APP_INI = "/storage/emulated/0/Android/data/org.ppsspp.ppsspp/files$INI"

    /** [FIND_CONFIG]'s output as path to mtime (seconds). */
    fun found(stat: String): Map<String, Long> = stat.lines().mapNotNull { l ->
        val (t, p) = l.trim().split(' ', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        t.toLongOrNull()?.let { p to it }
    }.toMap()

    /**
     * The memory stick folder [memstickDir] (memstick_dir.txt's text) names, when that choice must go before the guide:
     * it is [ours] (Bolts makes that folder again, empty, before the guide, so PPSSPP would take it and open past its
     * welcome screen), or a folder gone from a volume [isDir] shows. Null when it is the person's folder and there, on a
     * card not mounted now, outside shared storage or unreadable. Only asked when no ini was found.
     */
    suspend fun staleStick(memstickDir: String, ours: String, isDir: suspend (String) -> Boolean): String? {
        val dir = memstickIni(memstickDir)?.removeSuffix(INI) ?: return null
        if (dir == ours) return dir
        val volume = Regex("^/storage/(emulated/0|[^/]+)").find(dir)?.value ?: return null
        return dir.takeIf { isDir(volume) && !isDir(it) }
    }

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
     * Without root: among the [found] inis, only those PPSSPP can use now, inside a folder it holds a
     * persisted grant on ([granted] tree ids; its memory stick since scoped storage) or [APP_INI]. A
     * stick left by an earlier install has no grant: null rather than it (PPSSPP not set up yet).
     * Of several, the most recently saved (PPSSPP writes its ini on exit), internal storage on a tie.
     * shortcut: an old memory stick still granted and written after the real one (by an older Bolts)
     * can win; root reads PPSSPP's own choice instead.
     */
    fun pick(found: Map<String, Long>, granted: Set<String>): String? =
        found.filterKeys { p -> p == APP_INI || ArmsxFolders.treeId(p.removeSuffix(INI))?.let { UriGrants.covers(granted, it) } == true }.entries
            .maxWithOrNull(compareBy<Map.Entry<String, Long>> { it.value }.thenBy { it.key.startsWith("/storage/emulated/0/") })?.key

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
