package com.brumeh.retrosetup.emulators

import com.brumeh.retrosetup.retroarch.Tier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Where an emulator comes from. */
sealed interface Source {
    /** Open source: the newest release's APK from the project's GitHub; [pick] chooses among its assets. */
    data class GitHub(val repo: String, val pick: (List<String>) -> String?) : Source

    /** An official update feed (JSON) that names the newest APK; [pick] reads its address from it. */
    data class Feed(val url: String, val pick: (String) -> String?) : Source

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
    ARMSX1("ARMSX1", listOf("psx"), "com.nanodata.armsx", Source.GitHub("ARMSX2/ARMSX1") { names -> names.firstOrNull { it.endsWith(".apk", true) } }),
    DUCKSTATION(
        "DuckStation", listOf("psx"), "com.github.stenzek.duckstation",
        Source.Store(betaPage = "https://downloads.duckstation.org/android-testing/"),
    ),
    ARMSX2("ARMSX2", listOf("ps2"), "com.armsx2", Source.GitHub("ARMSX2/ARMSX2") { names -> Armsx2.pickAsset(names, Device.sdk, Device.armv82) }),
    // The lighter forks (MMJR, MMJR2) stopped in 2024: official Dolphin only.
    DOLPHIN("Dolphin", listOf("gc", "wii"), "org.dolphinemu.dolphinemu", Source.Feed(Dolphin.FEED, Dolphin::apkUrl)),
    FLYCAST("Flycast", listOf("dreamcast"), "com.flycast.emulator", Source.GitHub("flyinghead/flycast") { names -> names.firstOrNull { it.endsWith(".apk", true) } }),
    ;

    companion object {
        /** Names of systems only standalones run (the rest come from the RetroArch catalog). */
        val SYSTEM_NAMES = mapOf("ps2" to "PlayStation 2", "gc" to "GameCube", "wii" to "Wii")

        /** Systems that have standalone emulators, in the catalog's order. */
        val systems: List<String> get() = entries.flatMap { it.systems }.distinct()

        fun forSystem(system: String) = entries.filter { system in it.systems }

        /** [systems] grouped when the same emulators serve them, in order. */
        val groups: List<List<String>> get() = systems.groupBy { forSystem(it) }.values.toList()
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

/**
 * ARMSX2 ships one APK per Android level for ARMv8.2 CPUs (a11 sdk30, a13 sdk33, a15 sdk35) and a
 * legacy ARMv8.0 build. Its settings live in shared_prefs `ARMSX2.xml` as the JSON string
 * `config.global`; ARMSX2 rewrites `PCSX2-Android.ini` from it whenever a game starts.
 */
object Armsx2 {
    const val PREFS = "shared_prefs/ARMSX2.xml"

    fun pickAsset(names: List<String>, sdk: Int, armv82: Boolean): String? {
        val apks = names.filter { it.endsWith(".apk", true) }
        if (!armv82) return apks.firstOrNull { "legacy" in it }
        val level = listOf(35, 33, 30).firstOrNull { sdk >= it } ?: return apks.firstOrNull { "legacy" in it }
        return apks.firstOrNull { "sdk$level" in it } ?: apks.firstOrNull { "legacy" in it }
    }

    /**
     * Measured on the Pocket S (SG8275, Turnip): Vulkan at 2x runs Disgaea at full speed
     * (1280x448). shortcut: MID and LOW keep ARMSX2's own defaults until measured.
     */
    fun recommended(tier: Tier): Map<String, JsonPrimitive> = when (tier) {
        Tier.HIGH -> mapOf("renderer" to JsonPrimitive("vulkan"), "upscaleFloat" to JsonPrimitive(2))
        Tier.MID, Tier.LOW -> mapOf("renderer" to JsonPrimitive("auto"), "upscaleFloat" to JsonPrimitive(1))
    }

    /** Sets [values] inside the `config.global` JSON of ARMSX2's shared_prefs XML; the rest stays. */
    fun applyToPrefs(xml: String, values: Map<String, JsonPrimitive>): String {
        val m = Regex("""(<string name="config\.global">)(.*?)(</string>)""", RegexOption.DOT_MATCHES_ALL).find(xml)
            ?: error("ARMSX2 has no settings yet: open it once and finish its setup")
        val json = Json.parseToJsonElement(unescape(m.groupValues[2])).jsonObject
        val merged = JsonObject(json + values)
        return xml.replaceRange(m.range, m.groupValues[1] + escape(merged.toString()) + m.groupValues[3])
    }

    private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/** Android SharedPreferences XML, edited while its app is stopped. */
object SharedPrefsXml {
    /** Sets an `<int>` entry, adding it when missing. */
    fun putInt(xml: String, name: String, value: Int): String {
        val entry = "<int name=\"$name\" value=\"$value\" />"
        val existing = Regex("""<int name="${Regex.escape(name)}" value="-?\d+" />""")
        return if (existing.containsMatchIn(xml)) xml.replace(existing, entry) else xml.replace("</map>", "    $entry\n</map>")
    }
}

/**
 * ARMSX1 and ARMSX2 share their frontend and its prefs file. On-screen controls:
 * `touch.visibilityMode` 0 = never show (meant for devices with physical controls), 11 = auto.
 */
object ArmsxTouch {
    const val PREFS = "shared_prefs/ARMSX2.xml"
    fun hide(xml: String) = SharedPrefsXml.putInt(xml, "touch.visibilityMode", 0)
}

/** Facts about this device that pick an emulator build. */
object Device {
    val sdk: Int get() = android.os.Build.VERSION.SDK_INT

    /** ARMv8.2: half-precision float and DC CVAP in the CPU features. */
    val armv82: Boolean by lazy {
        runCatching { java.io.File("/proc/cpuinfo").readText() }.getOrDefault("")
            .lineSequence().firstOrNull { it.startsWith("Features") }.orEmpty()
            .let { "fphp" in it && "dcpop" in it }
    }
}
