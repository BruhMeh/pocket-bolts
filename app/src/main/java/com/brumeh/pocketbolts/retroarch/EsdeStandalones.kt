package com.brumeh.pocketbolts.retroarch

import java.io.File

/**
 * ES-DE's own Android systems where Bolts sets up a standalone emulator (its es_systems.xml, master, read 2026-12-27):
 * what ES-DE opens when nothing is chosen, and its label for each standalone Bolts sets up. Bolts writes a standalone's
 * label only when that cannot put anything of the person's out of sight ([mayOpen]).
 */
object EsdeStandalones {
    /**
     * ES-DE's first entry for a system: a RetroArch core (its file in RetroArch's cores folder) or an app's packages.
     * [savesInFolders]: the core keeps its saves only in RetroArch's save and state folders, so they can be looked for there.
     * The others can keep them elsewhere (memory cards, NAND, a memory stick under RetroArch's system folder): when such a
     * core is installed, Bolts can't tell.
     */
    data class Default(val coreFile: String? = null, val packages: List<String> = emptyList(), val savesInFolders: Boolean = false)

    val DEFAULTS = mapOf(
        "psx" to Default(coreFile = "mednafen_psx_libretro_android.so", savesInFolders = true),
        "ps2" to Default(coreFile = "pcee2_libretro_android.so"),
        "psp" to Default(coreFile = "ppsspp_libretro_android.so"),
        "gc" to Default(coreFile = "dolphin_libretro_android.so"),
        "wii" to Default(coreFile = "dolphin_libretro_android.so"),
        "n3ds" to Default(coreFile = "azahar_libretro.so"),
        "nds" to Default(coreFile = "melondsds_libretro_android.so", savesInFolders = true),
        "xbox" to Default(packages = listOf("com.izzy2lost.x1box")),
    )

    /**
     * ES-DE's label for each standalone Bolts sets up, by system and [com.brumeh.pocketbolts.emulators.Standalone] name.
     * shortcut: ARMSX3 is left out, ES-DE has two labels for it (game serial, directory or ISO) and which one fits depends
     * on how the games are kept; add it when Bolts knows.
     */
    val LABELS = mapOf(
        "psx" to mapOf("DUCKSTATION" to "DuckStation (Standalone)", "ARMSX1" to "ARMSX1 (Standalone)"),
        "ps2" to mapOf("ARMSX2" to "ARMSX2 (Standalone)"),
        "psp" to mapOf("PPSSPP" to "PPSSPP (Standalone)"),
        "gc" to mapOf("DOLPHIN" to "Dolphin (Standalone)"),
        "wii" to mapOf("DOLPHIN" to "Dolphin (Standalone)"),
        "n3ds" to mapOf("AZAHAR" to "Azahar (Standalone)"),
        "nds" to mapOf("WATERMELONDS" to "WatermelonDS (Standalone)", "SEEDLESSDS" to "SeedlessDS (Standalone)"),
        "xbox" to mapOf("HAKUX" to "hakuX (Standalone)"),
    )

    fun label(system: String, emulator: String): String? = LABELS[system]?.get(emulator)

    /**
     * Whether ES-DE may open the standalone instead of its default for [system] without anything of the person's going out
     * of sight: the system is ES-DE's own (not in a custom_systems file, [custom]), and its default is an app that is not
     * installed, or a RetroArch core that is not installed or has no saves for the system. [installed] says whether a
     * package is installed (null: can't tell); [coreFiles] is RetroArch's cores folder (null: can't tell); [saves] says
     * whether the system has saves in RetroArch (null: can't tell). Can't tell: no.
     */
    fun mayOpen(system: String, custom: Boolean, installed: (String) -> Boolean?, coreFiles: Set<String>?, saves: () -> Boolean?): Boolean {
        if (custom) return false
        val d = DEFAULTS[system] ?: return false
        d.coreFile?.let { core ->
            val files = coreFiles ?: return false
            return core !in files || (d.savesInFolders && saves() == false)
        }
        return d.packages.all { installed(it) == false }
    }

    /** A custom_systems/es_systems.xml in the ES-DE data folder [esde] defines [system]: ES-DE uses that pack's commands. */
    fun custom(esde: File, system: String): Boolean =
        File(esde, "custom_systems/es_systems.xml").takeIf { it.isFile }?.readText()?.let { Regex("<name>\\s*${Regex.escape(system)}\\s*</name>").containsMatchIn(it) } == true

    /**
     * Whether RetroArch holds saves or states of [system] in [folders] (its save and state folders; null or "default":
     * beside the games, can't tell; so with [inContent], RetroArch's "beside the games" switches). A file right in a
     * folder, or in a subfolder named after anything but a known system ([systems]), can't be told apart: null. A subfolder
     * named after [system] with files: yes. Empty or missing: no.
     */
    fun saves(system: String, folders: List<String?>, systems: Set<String>, inContent: Boolean = false): Boolean? {
        if (inContent) return null
        var found = false
        for (path in folders) {
            val p = path?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() && it != "default" } ?: return null
            val dir = File(p)
            if (!dir.exists()) continue
            val inside = dir.listFiles() ?: return null
            for (f in inside) {
                if (f.isFile) return null
                val has = f.walkTopDown().any { it.isFile }
                if (!has) continue
                if (f.name == system) found = true else if (f.name !in systems) return null
            }
        }
        return found
    }
}
