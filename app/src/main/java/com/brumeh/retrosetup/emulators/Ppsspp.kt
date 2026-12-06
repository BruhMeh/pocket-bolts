package com.brumeh.retrosetup.emulators

import com.brumeh.retrosetup.retroarch.Tier

/**
 * PPSSPP. The official APKs are listed on its download page (not on GitHub). Its `ppsspp.ini` is in
 * `PSP/SYSTEM` inside the memory stick folder chosen at its first start: shared storage, so uid
 * shell edits it. Android gamepads are mapped by default (Cross = bottom button).
 */
object Ppsspp {
    const val PAGE = "https://www.ppsspp.org/download/"

    /** Prints each ppsspp.ini in the usual memory stick places (internal, SD card, its app folder). */
    const val FIND_CONFIG =
        "ls /storage/emulated/0/PSP/SYSTEM/ppsspp.ini /storage/emulated/0/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/*-*/PSP/SYSTEM/ppsspp.ini /storage/*-*/*/PSP/SYSTEM/ppsspp.ini " +
            "/storage/emulated/0/Android/data/org.ppsspp.ppsspp/files/PSP/SYSTEM/ppsspp.ini 2>/dev/null"

    /** The newest `files/<version>/ppsspp.apk` on the download page. */
    fun apkUrl(page: String): String? =
        Regex("""https://www\.ppsspp\.org/files/(\d+(?:_\d+)*)/ppsspp\.apk""").findAll(page)
            .maxByOrNull(::version)?.value

    private fun version(m: MatchResult) = m.groupValues[1].split('_').map { it.toInt() }.let { p ->
        p.getOrElse(0) { 0 } * 1_000_000 + p.getOrElse(1) { 0 } * 1_000 + p.getOrElse(2) { 0 }
    }

    /**
     * Vulkan; internal resolution 4x on strong chips (the Pocket DS owner's choice), 3x mid, 2x
     * weak. Touch controls off.
     * shortcut: MID and LOW are not measured yet.
     */
    fun recommended(tier: Tier): Map<String, Map<String, String>> = mapOf(
        "Graphics" to mapOf(
            "GraphicsBackend" to "3 (VULKAN)",
            "InternalResolution" to when (tier) { Tier.HIGH -> "4"; Tier.MID -> "3"; Tier.LOW -> "2" },
        ),
        "Control" to mapOf("ShowTouchControls" to "False"),
    )
}
