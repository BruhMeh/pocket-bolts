package com.brumeh.retrosetup.emulators

import com.brumeh.retrosetup.retroarch.Tier

/** Where an emulator comes from. */
sealed interface Source {
    /** Open source: the newest release's APK (asset name matching [asset]) from the project's GitHub. */
    data class GitHub(val repo: String, val asset: Regex) : Source

    /**
     * Only on Google Play, or its author asks not to redistribute the APK: the app opens the store
     * page and, if any, the official beta page, and never downloads it.
     */
    data class Store(val betaPage: String? = null) : Source
}

/**
 * Standalone emulators, in order of preference within each system (the first is the main pick).
 * Names are the emulators' own.
 */
enum class Standalone(val label: String, val systems: List<String>, val pkg: String, val source: Source) {
    ARMSX1("ARMSX1", listOf("psx"), "com.nanodata.armsx", Source.GitHub("ARMSX2/ARMSX1", Regex(""".*\.apk""", RegexOption.IGNORE_CASE))),
    DUCKSTATION(
        "DuckStation", listOf("psx"), "com.github.stenzek.duckstation",
        Source.Store(betaPage = "https://downloads.duckstation.org/android-testing/"),
    ),
    ;

    companion object {
        /** Systems that have standalone emulators, in the catalog's order. */
        val systems: List<String> get() = entries.flatMap { it.systems }.distinct()

        fun forSystem(system: String) = entries.filter { system in it.systems }
    }
}

/**
 * ARMSX1 keeps its PS1 settings in `files/settings.toml` (and `settings.global.toml`) inside its
 * private data, written after its first setup. Keys and values from ARMSX1's frontend/config.c:
 * gpu_backend software|opengl|vulkan, renderer software|hardware, internal_scale 1..8, pgxp.
 */
object Armsx1 {
    val SETTINGS_FILES = listOf("settings.toml", "settings.global.toml")

    /**
     * Measured on the Pocket S (SG8275): Vulkan hardware renderer at 4x with PGXP runs Tron Bonne
     * cleanly. Mid chips get 2x; weak ones keep the software renderer ARMSX1 starts with.
     * shortcut: MID and LOW are not measured yet; tune them when tested on those chips.
     */
    fun recommended(tier: Tier): Map<String, String> = when (tier) {
        Tier.HIGH -> mapOf("gpu_backend" to "\"vulkan\"", "renderer" to "\"hardware\"", "internal_scale" to "4", "pgxp" to "true")
        Tier.MID -> mapOf("gpu_backend" to "\"vulkan\"", "renderer" to "\"hardware\"", "internal_scale" to "2", "pgxp" to "true")
        Tier.LOW -> mapOf("gpu_backend" to "\"software\"", "renderer" to "\"software\"", "internal_scale" to "1", "pgxp" to "false")
    }

    /** Sets [values] on the lines that already hold those keys; the file keeps its own layout. */
    fun apply(toml: String, values: Map<String, String>): String =
        toml.lines().joinToString("\n") { line ->
            val m = Regex("""^(\s*)([A-Za-z0-9_]+)(\s*)=.*$""").find(line) ?: return@joinToString line
            val key = m.groupValues[2]
            values[key]?.let { "${m.groupValues[1]}$key${m.groupValues[3]}= $it" } ?: line
        }
}
