package com.brumeh.pocketbolts.emulators

import com.brumeh.pocketbolts.retroarch.Tier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Where an emulator comes from. */
sealed interface Source {
    /**
     * Open source: the newest release's APK from the project's GitHub; [pick] chooses among its assets.
     * [scan]: its latest release may hold no APK (a driver zip), so the newest stable release whose
     * assets [pick] matches is taken instead.
     */
    data class GitHub(val repo: String, val scan: Boolean = false, val pick: (List<String>) -> String?) : Source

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
enum class Standalone(
    val label: String,
    val systems: List<String>,
    val pkg: String,
    val source: Source,
    /** Lighter and less accurate: the main pick on weak chips. */
    val light: Boolean = false,
    /** Weakest chip tier it is offered on (measured too slow below it). */
    val minTier: Tier = Tier.LOW,
    /** Weakest tier it is our pick on; below it the system plays in RetroArch and this one is an alternative. */
    val mainFrom: Tier = Tier.LOW,
    /** Never our pick: the system stays on RetroArch (or its main standalone) on every chip and this one is offered beside it. */
    val optional: Boolean = false,
    /** Offered on Adreno GPUs only: its builds target them. */
    val adrenoOnly: Boolean = false,
) {
    // Below high, PS1 plays in RetroArch (SwanStation, RetroAchievements hardcore); the PS1 apps stay offered.
    ARMSX1("ARMSX1", listOf("psx"), "com.nanodata.armsx", Source.GitHub("ARMSX2/ARMSX1") { names -> names.firstOrNull { it.endsWith(".apk", true) } }, mainFrom = Tier.HIGH),
    DUCKSTATION(
        "DuckStation", listOf("psx"), "com.github.stenzek.duckstation",
        Source.Store(betaPage = "https://downloads.duckstation.org/android-testing/"),
        mainFrom = Tier.HIGH,
    ),
    // Fork of Mupen64Plus-Next for handhelds; RetroArch stays the N64 pick everywhere.
    JOEY64("Joey64", listOf("n64"), Joey64.PKG, Source.GitHub("JoeysRetroHandhelds/Joey64", pick = Joey64::pickAsset), optional = true),
    ARMSX2("ARMSX2", listOf("ps2"), "com.armsx2", Source.GitHub("ARMSX2/ARMSX2") { names -> Armsx2.pickAsset(names, Device.sdk, Device.armv82) }),
    // The lighter forks (MMJR, MMJR2) stopped in 2024: official Dolphin only.
    DOLPHIN("Dolphin", listOf("gc", "wii"), "org.dolphinemu.dolphinemu", Source.Feed(Dolphin.FEED, Dolphin::apkUrl)),
    // melonDS fork; DraStic itself is closed and Play-only, SeedlessDS is its open GPL rebuild.
    WATERMELONDS("WatermelonDS", listOf("nds"), "me.magnum.melondualds", Source.GitHub("SapphireRhodonite/WatermelonDS") { names -> names.firstOrNull { it.endsWith(".apk", true) } }),
    SEEDLESSDS("SeedlessDS", listOf("nds"), "com.seedlessds.app", Source.GitHub("SapphireRhodonite/SeedlessDS") { names -> names.firstOrNull { it.endsWith(".apk", true) } }, light = true),
    // Only 3DS emulator worth it: Citra MMJ is blocked by Play Protect (targets Android 10), Panda3DS ran slower on the KPA.
    AZAHAR("Azahar", listOf("n3ds"), "org.azahar_emu.azahar", Source.GitHub("azahar-emu/azahar", pick = Azahar::pickAsset)),
    // Azahar fork with Vulkan speed work and a Turnip built for Adreno 6xx/7xx; official Azahar stays the pick.
    AZAHAR_RF(
        "Azahar RF", listOf("n3ds"), AzaharRf.PKG, Source.GitHub("rfandango/azahar-rf", scan = true, pick = AzaharRf::pickAsset),
        optional = true, adrenoOnly = true,
    ),
    // The Android port with two-screen support (Cemu itself publishes no Android build).
    // Not on weak chips: Wind Waker HD ran its menus at 17 fps (of 30) on the KPA.
    CEMU("Cemu", listOf("wiiu"), "info.cemu.cemu", Source.GitHub("SapphireRhodonite/cemu") { names -> names.firstOrNull { it.endsWith(".apk", true) } }, minTier = Tier.MID),
    // Not on weak chips: even the 2D Ball x Pit stayed near 44 fps (of 60) on the KPA.
    EDEN("Eden", listOf("switch"), "dev.eden.eden_emulator", Source.Feed(Eden.FEED, Eden::apkUrl), minTier = Tier.MID),
    PPSSPP("PPSSPP", listOf("psp"), "org.ppsspp.ppsspp", Source.Feed(Ppsspp.PAGE, Ppsspp::apkUrl)),
    // RPCS3 port; same frontend and APK split as ARMSX2. shortcut: minTier not measured (no PS3
    // game on the test devices); weak chips are well below what RPCS3 needs.
    ARMSX3("ARMSX3", listOf("ps3"), "com.armsx3", Source.GitHub("ARMSX2/ARMSX3") { names -> Armsx2.pickAsset(names, Device.sdk, Device.armv82) }, minTier = Tier.MID),
    // hakuX and XenDroid need no settings: both hide their touch controls while a gamepad is
    // connected and map it themselves. shortcut: minTier not measured (no Xbox games here);
    // hakuX runs x86 on a JIT tuned for Adreno, XenDroid asks for Snapdragon 8 Gen 2 or newer.
    HAKUX("hakuX", listOf("xbox"), "com.rfandango.haku_x", Source.GitHub("rfandango/hakuX") { names -> names.firstOrNull { it.endsWith(".apk", true) } }, minTier = Tier.MID),
    XENDROID("XenDroid", listOf("xbox360"), "xendroid.compose", Source.GitHub("rfandango/XenDroid") { names -> names.firstOrNull { it.endsWith(".apk", true) } }, minTier = Tier.HIGH),
    ;

    companion object {
        /** Names of systems only standalones run (the rest come from the RetroArch catalog). */
        val SYSTEM_NAMES = mapOf("ps2" to "PlayStation 2", "gc" to "GameCube", "wii" to "Wii", "n3ds" to "Nintendo 3DS", "wiiu" to "Wii U", "switch" to "Switch", "ps3" to "PlayStation 3", "xbox" to "Xbox", "xbox360" to "Xbox 360")

        /** Systems that have standalone emulators, in the catalog's order. */
        val systems: List<String> get() = entries.flatMap { it.systems }.distinct()

        /** The emulators for [system], main pick first: on weak chips ([Tier.LOW]) the light one leads. */
        fun forSystem(system: String, tier: Tier? = null) =
            entries.filter { system in it.systems && (tier == null || tier >= it.minTier) && (!it.adrenoOnly || Device.adreno()) }
                .sortedByDescending { tier == Tier.LOW && it.light }

        /**
         * The emulator [system] uses when the user chose none: the first installed one in order (an
         * installed emulator is the user's own pick), else the main pick, else RetroArch.
         */
        fun defaultFor(system: String, tier: Tier, installed: (Standalone) -> Boolean): String {
            val list = forSystem(system, tier)
            return (list.firstOrNull(installed) ?: list.firstOrNull())?.name ?: RETROARCH
        }

        /** Our standalone for [system] at [tier]: the first offered that is a main pick there; null = RetroArch. */
        fun mainFor(system: String, tier: Tier): Standalone? = forSystem(system, tier).firstOrNull { !it.optional && tier >= it.mainFrom }

        /** Per group with no saved choice ([saved] by system), the installed emulator kept instead of the main pick. */
        fun kept(tier: Tier, saved: (String) -> String?, installed: (Standalone) -> Boolean): List<Pair<List<String>, Standalone>> =
            groupsFor(tier).mapNotNull { g ->
                val list = forSystem(g.first(), tier)
                list.firstOrNull(installed)?.takeIf { saved(g.first()) == null && it != mainFor(g.first(), tier) }?.let { g to it }
            }

        /** [groups] that have an emulator for this chip tier. */
        fun groupsFor(tier: Tier) = groups.filter { forSystem(it.first(), tier).isNotEmpty() }

        /** Where [e]'s systems are in [groupsFor]; -1 when the tier is not offered it. */
        fun groupOf(e: Standalone, tier: Tier) = groupsFor(tier).indexOfFirst { e.systems.first() in it }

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
    /**
     * ARMSX1's "Custom folder" (the guided setup picks it): memory cards (psxlab/cards), covers and
     * controller profiles (inputprofiles, NAME.pad.json files it reads back when dropped there) outside
     * Android/data. Its settings and the BIOS it boots stay in its own folders whatever is chosen.
     */
    const val DATA = "/storage/emulated/0/ARMSX1"

    val SETTINGS_FILES = listOf("settings.toml", "settings.global.toml")

    /**
     * Measured on the Pocket S (SG8275): Vulkan hardware renderer at 4x with PGXP runs Tron Bonne
     * cleanly. Mid chips get 2x; weak ones keep the software renderer ARMSX1 starts with.
     * shortcut: MID and LOW are not measured yet; tune them when tested on those chips.
     */
    fun recommended(tier: Tier): Map<String, String> = when (tier) {
        Tier.HIGH, Tier.MAX -> mapOf("gpu_backend" to "\"vulkan\"", "renderer" to "\"hardware\"", "internal_scale" to "4", "pgxp" to "true")
        Tier.MID -> mapOf("gpu_backend" to "\"vulkan\"", "renderer" to "\"hardware\"", "internal_scale" to "2", "pgxp" to "true")
        Tier.LOW -> mapOf("gpu_backend" to "\"software\"", "renderer" to "\"software\"", "internal_scale" to "1", "pgxp" to "false")
    }

    /**
     * The emulated DualShock starts in analog mode: handheld pads have no button for its ANALOG
     * toggle, and many PS1 games only read the sticks after it. ARMSX1's settings store writes this
     * key under [input] in every settings.toml; shortcut: a file without the line is left as is.
     */
    val BOOT_ANALOG = mapOf("analog_mode_default" to "true")

    /**
     * ARMSX1's shader chain on, with [preset] (an absolute path to a RetroArch slang preset): keys of
     * the `config.global` JSON in shared_prefs/ARMSX2.xml (ShaderChainSection), the file both the
     * root and the backup/restore routes write. The chain needs Vulkan, which high and max chips have.
     */
    fun shaderChain(prefs: String, preset: String): String =
        Armsx2.applyToPrefs(prefs, mapOf("shaderChainEnabled" to JsonPrimitive(true), "shaderChainPreset" to JsonPrimitive(preset)))

    /** Sets [values] on the lines that already hold those keys; the file keeps its own layout. */
    fun apply(toml: String, values: Map<String, String>): String =
        toml.lines().joinToString("\n") { line ->
            val m = Regex("""^(\s*)([A-Za-z0-9_]+)(\s*)=.*$""").find(line) ?: return@joinToString line
            val key = m.groupValues[2]
            values[key]?.let { "${m.groupValues[1]}$key${m.groupValues[3]}= $it" } ?: line
        }
}

/**
 * ARMSX2 ships one APK per Android version for ARMv8.2 CPUs (a11, a13, a15) and a legacy build for
 * older CPUs; ARMSX3 does the same. Its settings live in shared_prefs `ARMSX2.xml` as the JSON string
 * `config.global`; ARMSX2 rewrites `PCSX2-Android.ini` from it whenever a game starts.
 */
object Armsx2 {
    const val PREFS = "shared_prefs/ARMSX2.xml"

    /**
     * The data folder we prepare and tell the user to pick as "Custom folder" in ARMSX2's first
     * setup: memory cards, saves and achievements.ini then live outside Android/data, across
     * reinstalls and reachable for backups. ARMSX2 mirrors its settings to armsx2-settings.json
     * there but restores from it only when it has no settings yet, and its setup always saves
     * some before that (OnboardingViewModel.finish), so the file cannot pre-set them.
     */
    const val DATA = "/storage/emulated/0/ARMSX2"

    /** By the Android label: the sdkNN in a name is the build's minimum and moves (ARMSX3's a11 went from sdk30 to sdk29). */
    fun pickAsset(names: List<String>, sdk: Int, armv82: Boolean): String? {
        val apks = names.filter { it.endsWith(".apk", true) }
        val label = if (!armv82) null else when {
            sdk >= 35 -> "-a15-"
            sdk >= 33 -> "-a13-"
            sdk >= 30 -> "-a11-"
            else -> null
        }
        return label?.let { l -> apks.firstOrNull { l in it } } ?: apks.firstOrNull { "legacy" in it }
    }

    /**
     * Measured on the Pocket S (SG8275, Turnip): Vulkan at 2x runs Disgaea at full speed
     * (1280x448). shortcut: MID and LOW keep ARMSX2's own defaults until measured.
     */
    fun recommended(tier: Tier): Map<String, JsonPrimitive> = when (tier) {
        Tier.HIGH, Tier.MAX -> mapOf("renderer" to JsonPrimitive("vulkan"), "upscaleFloat" to JsonPrimitive(2))
        Tier.MID, Tier.LOW -> mapOf("renderer" to JsonPrimitive("auto"), "upscaleFloat" to JsonPrimitive(1))
    }

    /** Sets [values] inside the `config.global` JSON of ARMSX2's shared_prefs XML; the rest stays. */
    fun applyToPrefs(xml: String, values: Map<String, JsonPrimitive>): String {
        val m = Regex("""(<string name="config\.global">)(.*?)(</string>)""", RegexOption.DOT_MATCHES_ALL).find(xml)
            ?: throw com.brumeh.pocketbolts.NeverOpened("ARMSX2")
        val json = Json.parseToJsonElement(unescape(m.groupValues[2])).jsonObject
        val merged = JsonObject(json + values)
        return xml.replaceRange(m.range, m.groupValues[1] + escape(merged.toString()) + m.groupValues[3])
    }

    private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/**
 * WatermelonDS keeps its settings in the default SharedPreferences (keys from its
 * SharedPreferencesSettingsRepository). The file appears once a ROM folder is set.
 */
object WatermelonDs {
    const val PREFS = "shared_prefs/me.magnum.melondualds_preferences.xml"

    /**
     * Measured on the Pocket S (SG8275): OpenGL at 4x runs Phantom Hourglass at 60 fps.
     * Touch controls never shown (the handhelds have buttons). On two-screen
     * bodies the DS bottom screen goes to the second display.
     * shortcut: MID and LOW are not measured yet (LOW uses SeedlessDS as the main pick).
     */
    fun recommended(tier: Tier, dualScreen: Boolean): Map<String, String> = buildMap {
        put("soft_input_behaviour", "always_invisible")
        put("video_renderer", if (tier == Tier.LOW) "software" else "opengl")
        put("video_internal_resolution", when (tier) { Tier.HIGH, Tier.MAX -> "4"; Tier.MID -> "2"; Tier.LOW -> "1" })
        if (dualScreen) put("dual_screen_preset", "internal_top_external_bottom")
    }

    fun apply(xml: String, values: Map<String, String>) = values.entries.fold(xml) { x, (k, v) -> SharedPrefsXml.putString(x, k, v) }

    /** Its settings mirror, read back from the ROM folder (melonDualDS.opts; SettingsBackupManager). */
    const val MIRROR = "melonDualDS.opts"

    /** [values] as a settings mirror: restoring it sets only these keys. */
    fun mirror(values: Map<String, String>): String =
        JsonObject(mapOf("version" to JsonPrimitive(1), "settings" to JsonObject(values.mapValues { JsonPrimitive(it.value) }))).toString()
}

/**
 * Azahar keeps its settings in `config/config.ini` inside the user folder picked in its first setup
 * (shared storage, so uid shell edits it). Controller bindings and the touch overlay switch live in
 * its private SharedPreferences instead.
 */
object Azahar {
    const val PREFS = "shared_prefs/org.azahar_emu.azahar_preferences.xml"

    /** Prints the config.ini of each Azahar user folder on internal storage and SD cards (Azahar RF's folder too: see [official]). */
    const val FIND_CONFIG =
        "for f in /storage/emulated/0/*/config/config.ini /storage/*-*/*/config/config.ini; do grep -l '^secondary_display_layout' \"\$f\" 2>/dev/null; done"

    /** The vanilla build: its own storage access, where the Play build needs SAF for every folder. */
    fun pickAsset(names: List<String>) = names.firstOrNull { it.startsWith("azahar-android-vanilla") && it.endsWith(".apk") }

    /** Official Azahar's config.ini among [FIND_CONFIG]'s lines: never the one in Azahar RF's own folder. */
    fun official(found: List<String>) = found.map { it.trim() }.firstOrNull { it.endsWith("config.ini") && !it.startsWith("${AzaharRf.DATA}/") }

    /**
     * Vulkan and resolution 4x on strong chips, native on weak ones (Luigi's Mansion and Dream Team
     * at full speed on the KPA). Medium chips get OpenGL at native resolution: on the MICRO 2 (Adreno
     * 650) Vulkan crashed in the driver's vkCreateGraphicsPipelines at game start, and OpenGL ran
     * Pilotwings at 45 fps at 1x, 32 at 2x. The tier table knows chips, not GPUs, so all of MID.
     * No right-eye 3D render. On two-screen bodies: top screen alone on the main display, bottom
     * screen on the second. [orientation]: Azahar's screen_orientation, or null for its default.
     * [vulkanOnMid]: Azahar RF, whose own Turnip ran Vulkan at 1x on the MICRO 2 as fast as OpenGL,
     * with no crash (official Azahar's Vulkan ran the same scenes at 10-11 fps there).
     */
    fun recommended(tier: Tier, dualScreen: Boolean, orientation: String? = null, vulkanOnMid: Boolean = false): Map<String, Map<String, String>> = buildMap {
        put(
            "Renderer",
            mapOf(
                "graphics_api" to if (tier == Tier.MID && !vulkanOnMid) "1" else "2",
                "async_shader_compilation" to "true",
                "resolution_factor" to when (tier) { Tier.HIGH, Tier.MAX -> "4"; Tier.MID, Tier.LOW -> "1" },
                "disable_right_eye_render" to "true",
            ),
        )
        val layout = buildMap {
            if (dualScreen) putAll(mapOf("layout_option" to "1", "swap_screen" to "false", "enable_secondary_display" to "true", "secondary_display_layout" to "2"))
            orientation?.let { put("screen_orientation", it) }
        }
        if (layout.isNotEmpty()) put("Layout", layout)
    }

    /**
     * Azahar's screen_orientation for the way this device is held, from the display's rotation now
     * (Bolts follows the system's): its default ("auto") turned a portrait-native panel (MICRO 2,
     * 640x960) to portrait while emulating. Landscape (0) or reverse landscape (8), whichever the
     * system uses; a body held upright (DMG, VERT) keeps the default (null).
     */
    fun orientation(rotation: Int, landscapeNow: Boolean): String? = when {
        !landscapeNow -> null
        rotation == android.view.Surface.ROTATION_180 || rotation == android.view.Surface.ROTATION_270 -> "8"
        else -> "0"
    }

    /** Bolts' save, load and exit hotkeys in Azahar's own model: one hotkey-enable button plus a button per action. */
    private val HOTKEYS = mapOf(
        com.brumeh.pocketbolts.controls.HotkeyAction.SAVE_STATE to "hotkey_quicksave",
        com.brumeh.pocketbolts.controls.HotkeyAction.LOAD_STATE to "hotkey_quickload",
        com.brumeh.pocketbolts.controls.HotkeyAction.QUIT to "hotkey_close",
    )

    /**
     * config.ini's [Controls] values for the Controls pad's hotkeys (`engine:gamepad,code:<keycode>`,
     * empty = none); null without a pad. The game still gets the hotkey button as its own 3DS button.
     */
    fun hotkeys(autoconfig: String, hotkey: Int?, combos: com.brumeh.pocketbolts.controls.Combos): Map<String, Map<String, String>>? {
        val (mod, keys) = ArmsxPad.chords(autoconfig, hotkey, combos, HOTKEYS) ?: return null
        fun code(k: Int?) = k?.let { "engine:gamepad,code:$it" } ?: ""
        return mapOf("Controls" to mapOf("hotkey_enable" to code(mod)) + keys.mapValues { code(it.value) })
    }

    /**
     * Private prefs: touch overlay off, and screens not swapped. The app's swap switch wins over the
     * config's `swap_screen`, so a swapped layout would put the bottom screen on the main display.
     */
    fun prefs(xml: String) = SharedPrefsXml.putBoolean(
        SharedPrefsXml.putBoolean(xml, "EmulationMenuSettings_ShowOverlay", false), "EmulationMenuSettings_SwapScreens", false,
    )
}

/**
 * Azahar RF: a fork of Azahar under its own package, so it installs beside it. It reads the same
 * config.ini keys and private prefs; Bolts gives it its own user folder ([DATA]) so it never shares
 * config, saves or shader caches with official Azahar's. Its release tags are commit hashes, with
 * `-rc` pre-releases and driver-only releases mixed in.
 */
object AzaharRf {
    const val PKG = "io.github.rfandango.azahar"
    const val PREFS = "shared_prefs/io.github.rfandango.azahar_preferences.xml"

    /** Its user folder, made at install and picked by the guided setup. */
    const val DATA = "/storage/emulated/0/AzaharRF"
    const val CONFIG = "$DATA/config/config.ini"

    /** The stable build (`azahar-rf-<hash>.apk`), never a release candidate. */
    fun pickAsset(names: List<String>) = names.firstOrNull { it.startsWith("azahar-rf-") && it.endsWith(".apk") && !it.endsWith("-rc.apk") }

    private const val ESDE_EMULATOR = "AZAHAR-RF"
    const val ESDE_LABEL = "Azahar RF (Standalone)"
    private const val ESDE_COMMAND = "<command label=\"$ESDE_LABEL\">%EMULATOR_$ESDE_EMULATOR% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>"

    // ES-DE's own n3ds system for Android, with Azahar RF after official Azahar's standalone line.
    private val ESDE_N3DS = """    <system>
        <name>n3ds</name>
        <fullname>Nintendo 3DS</fullname>
        <path>%ROMPATH%/n3ds</path>
        <extension>.3ds .3DS .3dsx .3DSX .app .APP .axf .AXF .cci .CCI .cxi .CXI .elf .ELF .z3dsx .Z3DSX .zcci .ZCCI .zcxi .ZCXI .7z .7Z .zip .ZIP</extension>
        <command label="Azahar">%EMULATOR_RETROARCH% %EXTRA_CONFIGFILE%=%EXTERNALDATA%/Android/data/%ANDROIDPACKAGE%/files/retroarch.cfg %EXTRA_LIBRETRO%=%INTERNALDATA%/%ANDROIDPACKAGE%/cores/azahar_libretro.so %EXTRA_ROM%=%ROM%</command>
        <command label="Azahar (Standalone)">%EMULATOR_AZAHAR% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        $ESDE_COMMAND
        <command label="AzaharPlus (Standalone)">%EMULATOR_AZAHARPLUS% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        <command label="Citra">%EMULATOR_RETROARCH% %EXTRA_CONFIGFILE%=%EXTERNALDATA%/Android/data/%ANDROIDPACKAGE%/files/retroarch.cfg %EXTRA_LIBRETRO%=%INTERNALDATA%/%ANDROIDPACKAGE%/cores/citra_libretro_android.so %EXTRA_ROM%=%ROM%</command>
        <command label="Citra 2018">%EMULATOR_RETROARCH% %EXTRA_CONFIGFILE%=%EXTERNALDATA%/Android/data/%ANDROIDPACKAGE%/files/retroarch.cfg %EXTRA_LIBRETRO%=%INTERNALDATA%/%ANDROIDPACKAGE%/cores/citra2018_libretro_android.so %EXTRA_ROM%=%ROM%</command>
        <command label="Citra (Standalone)">%EMULATOR_CITRA% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        <command label="Citra Canary (Standalone)">%EMULATOR_CITRA-CANARY% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        <command label="Citra MMJ (Standalone)">%EMULATOR_CITRA-MMJ% %EXTRA_GamePath%=%ROM%</command>
        <command label="Mandarine (Standalone)">%EMULATOR_MANDARINE% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        <command label="Lime3DS (Standalone)">%EMULATOR_LIME3DS% %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %DATA%=%ROMSAF%</command>
        <command label="Panda3DS (Standalone)">%EMULATOR_PANDA3DS% %DATA%=%ROMPROVIDER%</command>
        <platform>n3ds</platform>
        <theme>n3ds</theme>
    </system>
"""

    /** ES-DE has no Azahar RF entry: launched as ES-DE launches official Azahar, under RF's package. */
    val ESDE = EsdeCustom(
        ESDE_EMULATOR, "Nintendo 3DS emulator Azahar RF", "$PKG/org.citra.citra_emu.activities.EmulationActivity", ESDE_COMMAND, "n3ds", ESDE_N3DS,
    )
}

/**
 * Joey64 keeps its settings as small JSON files in its private `files/` (only what differs from its
 * defaults). With a data folder picked it also keeps a copy, `settings/Joey64 settings.zip`, and on
 * each launcher start brings in a copy whose entries (its manifest left out) differ from the last one
 * it wrote or read (SettingsMirror.sync). So without root Bolts writes that zip.
 */
object Joey64 {
    const val PKG = "com.joeysretro.joey64"

    /** The folder the guided setup picks as Joey64's data folder; made beforehand, as the picker can only pick one that exists. */
    const val DATA = "/storage/emulated/0/Joey64"

    const val ZIP = "settings/Joey64 settings.zip"
    private const val MANIFEST = "joey64-backup.json"

    /** Touch controls never shown (handhelds have buttons) and no card when a controller connects. */
    val SETTINGS = mapOf(
        "files/controls/touch/all.json" to mapOf("show" to "Never"),
        "files/controls/connecting.json" to mapOf("ask" to "Never"),
    )

    fun pickAsset(names: List<String>) = names.firstOrNull { it.startsWith("Joey64-") && it.endsWith(".apk") }

    /** Where the settings copy may be: the folders Joey64 holds a grant on ([trees], tree ids), then [DATA]. */
    fun zipCandidates(trees: Collection<String>): List<String> =
        (trees.mapNotNull(ArmsxFolders::pathOf) + DATA).distinct().map { "$it/$ZIP" }

    /** [json] (a settings file, maybe empty) with [values] set; its other keys stay. */
    fun json(json: String, values: Map<String, String>): String {
        val old = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        return JsonObject(old + values.mapValues { JsonPrimitive(it.value) }).toString()
    }

    /**
     * [zip] (a copy Joey64 wrote) with [settings] set: entries keep their order, times and bytes, a
     * missing settings file is added after them. Null when everything is set already.
     * Throws [com.brumeh.pocketbolts.NotSettingsFile] for a zip without Joey64's manifest.
     */
    fun settingsZip(zip: ByteArray, settings: Map<String, Map<String, String>> = SETTINGS): ByteArray? {
        val entries = mutableListOf<Triple<String, Long, ByteArray>>()
        java.util.zip.ZipInputStream(zip.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory) entries += Triple(e.name, e.time, z.readBytes())
            }
        }
        if (entries.none { it.first == MANIFEST }) throw com.brumeh.pocketbolts.NotSettingsFile()
        val time = entries.first().second
        var changed = false
        val out = entries.map { (name, t, bytes) ->
            val values = settings[name] ?: return@map Triple(name, t, bytes)
            val text = bytes.decodeToString()
            val now = json(text, values)
            if (now == text || Json.parseToJsonElement(now) == runCatching { Json.parseToJsonElement(text) }.getOrNull()) Triple(name, t, bytes)
            else { changed = true; Triple(name, t, now.toByteArray()) }
        } + settings.filterKeys { n -> entries.none { it.first == n } }.map { (name, values) ->
            changed = true
            Triple(name, time, json("", values).toByteArray())
        }
        if (!changed) return null
        val buf = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(buf).use { z ->
            for ((name, t, bytes) in out) {
                z.putNextEntry(java.util.zip.ZipEntry(name).apply { this.time = t })
                z.write(bytes)
                z.closeEntry()
            }
        }
        return buf.toByteArray()
    }

    /**
     * ES-DE has no Joey64 entry: a custom find rule names its app, and a custom `n64` system (which
     * replaces ES-DE's own) keeps ES-DE's commands with Joey64 added. Its games open as ES-DE opens
     * other SAF emulators: ACTION_VIEW with the ROM's content URI.
     */
    const val ESDE_EMULATOR = "JOEY64"
    const val ESDE_LABEL = "Joey64 (Standalone)"
    private const val ESDE_COMMAND = "<command label=\"$ESDE_LABEL\">%EMULATOR_$ESDE_EMULATOR% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%</command>"

    // ES-DE's own n64 system for Android (es_systems.xml), with Joey64 before its native port line.
    private val ESDE_N64 = """    <system>
        <name>n64</name>
        <fullname>Nintendo 64</fullname>
        <path>%ROMPATH%/n64</path>
        <extension>.app .APP .bin .BIN .d64 .D64 .n64 .N64 .ndd .NDD .u1 .U1 .v64 .V64 .z64 .Z64 .7z .7Z .zip .ZIP</extension>
        <command label="Mupen64Plus-Next">%EMULATOR_RETROARCH% %EXTRA_CONFIGFILE%=%EXTERNALDATA%/Android/data/%ANDROIDPACKAGE%/files/retroarch.cfg %EXTRA_LIBRETRO%=%INTERNALDATA%/%ANDROIDPACKAGE%/cores/mupen64plus_next_gles3_libretro_android.so %EXTRA_ROM%=%ROM%</command>
        <command label="M64Plus FZ (Standalone)">%EMULATOR_M64PLUS-FZ% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%</command>
        <command label="Mupen64Plus AE (Standalone)">%EMULATOR_MUPEN64PLUS-AE% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%</command>
        <command label="ParaLLEl N64">%EMULATOR_RETROARCH% %EXTRA_CONFIGFILE%=%EXTERNALDATA%/Android/data/%ANDROIDPACKAGE%/files/retroarch.cfg %EXTRA_LIBRETRO%=%INTERNALDATA%/%ANDROIDPACKAGE%/cores/parallel_n64_libretro_android.so %EXTRA_ROM%=%ROM%</command>
        $ESDE_COMMAND
        <command label="Native port">%ANDROIDAPP%=%FILEINJECT%</command>
        <platform>n64</platform>
        <theme>n64</theme>
    </system>
"""

    val ESDE = EsdeCustom(ESDE_EMULATOR, "Nintendo 64 emulator Joey64", "$PKG/.MainActivity", ESDE_COMMAND, "n64", ESDE_N64)

    fun esdeRules(old: String?) = ESDE.rules(old)

    fun esdeSystems(old: String?) = ESDE.systems(old)
}

/**
 * A standalone ES-DE has no entry for: a custom find rule names its app ([activity]), and a custom
 * [system] (which replaces ES-DE's own of that name) keeps ES-DE's commands with [command] added.
 * [defaultSystem] is ES-DE's own system block with [command] in it, used when the user has none.
 */
class EsdeCustom(
    private val emulator: String,
    private val comment: String,
    private val activity: String,
    private val command: String,
    private val system: String,
    private val defaultSystem: String,
) {
    private val rule = """    <emulator name="$emulator">
        <!-- $comment -->
        <rule type="androidpackage">
            <entry>$activity</entry>
        </rule>
    </emulator>
"""

    /** No file, a blank one, or one holding only an empty `<list />`: nothing of the person's to add into. */
    private fun empty(old: String?, list: String) =
        old == null || old.isBlank() || old.replace(Regex("""<\?xml[^>]*\?>|<$list\s*/>"""), "").isBlank()

    /**
     * This entry in the custom_systems folder [dir]. A file that changes is the person's: it is kept as a copy first
     * (`.before-pocketbolts`, numbered after the first), then written whole; a file already holding the entry stays as it is.
     */
    fun addTo(dir: java.io.File) {
        dir.mkdirs()
        for ((name, change) in listOf("es_find_rules.xml" to ::rules, "es_systems.xml" to ::systems)) {
            val f = java.io.File(dir, name)
            change(f.takeIf { it.isFile }?.readText())?.let { com.brumeh.pocketbolts.retroarch.writeSafely(f, it.toByteArray(), theirs = f.isFile) }
            // Without our rule (a rules file that can't be read) a system naming this emulator would not start its games.
            if ("name=\"$emulator\"" !in java.io.File(dir, "es_find_rules.xml").readText()) return
        }
    }

    /**
     * ES-DE's custom es_find_rules.xml ([old], null when there is none) with this rule; null when it has one, or when [old]
     * has content but no list to add to (cut or commented out): a file that can't be read is left as it is.
     */
    fun rules(old: String?): String? = when {
        empty(old, "ruleList") -> "<?xml version=\"1.0\"?>\n<ruleList>\n$rule</ruleList>\n"
        "</ruleList>" !in old!! || "name=\"$emulator\"" in old -> null
        else -> old.replaceFirst("</ruleList>", "$rule</ruleList>")
    }

    /**
     * ES-DE's custom es_systems.xml ([old], null when there is none) with the command in its [system]:
     * the user's own system of that name gets the command, else ours is added. Null when it is there already, or when
     * [old] has content but no list to add to (cut or commented out): a file that can't be read is left as it is.
     */
    fun systems(old: String?): String? {
        if (empty(old, "systemList")) return "<?xml version=\"1.0\"?>\n<systemList>\n$defaultSystem</systemList>\n"
        if ("</systemList>" !in old!! || "%EMULATOR_$emulator%" in old) return null
        val own = Regex("""<system>(?:(?!</system>).)*?<name>\s*${Regex.escape(system)}\s*</name>.*?</system>""", RegexOption.DOT_MATCHES_ALL).find(old)
            ?: return old.replaceFirst("</systemList>", "$defaultSystem</systemList>")
        val block = own.value
        val at = block.lastIndexOf("</command>").takeIf { it >= 0 }?.plus("</command>".length) ?: block.indexOf("</name>") + "</name>".length
        return old.replaceRange(own.range, block.substring(0, at) + "\n        $command" + block.substring(at))
    }
}

/** Android SharedPreferences XML, edited while its app is stopped. */
object SharedPrefsXml {
    fun putBoolean(xml: String, name: String, value: Boolean): String {
        val entry = "<boolean name=\"$name\" value=\"$value\" />"
        val existing = Regex("""<boolean name="${Regex.escape(name)}" value="(true|false)" />""")
        return if (existing.containsMatchIn(xml)) xml.replace(existing, entry) else xml.replace("</map>", "    $entry\n</map>")
    }

    /** Sets a `<string>` entry, adding it when missing. Values here are plain words (no XML escaping). */
    fun putString(xml: String, name: String, value: String): String {
        val entry = "<string name=\"$name\">$value</string>"
        val existing = Regex("""<string name="${Regex.escape(name)}">[^<]*</string>""")
        return if (existing.containsMatchIn(xml)) xml.replace(existing, Regex.escapeReplacement(entry)) else xml.replace("</map>", "    $entry\n</map>")
    }

    /** Removes an `<int>` entry and its line. */
    fun removeInt(xml: String, name: String): String =
        xml.replace(Regex("[ \\t]*<int name=\"${Regex.escape(name)}\" value=\"-?\\d+\" />\\r?\\n?"), "")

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

/** A card's tags: whether its emulator is the one in use for the system, and whether it is our pick. */
object PickTags {
    fun of(id: String, chosen: String?, ours: String?): Pair<Boolean, Boolean> = (id == chosen) to (id == ours)
}

/**
 * Folder grants apps hold, read from `dumpsys activity permissions`: a grant is a line
 * `UriPermission{… content://…/tree/<id>}` followed by lines with `targetPkg=<pkg>` and, for one
 * that survives a restart, `persistedModeFlags` other than 0x0. A folder listed in an app's own
 * settings can outlive its grant (a reinstall, settings written by hand): then nothing opens.
 */
object UriGrants {
    private val uriRe = Regex("""content://[^\s}]+""")
    private val persistedRe = Regex("""persistedModeFlags=(0x[0-9a-fA-F]+)""")

    /** Tree document ids (`5E6F-7A8B:ROMs/ps2`) [pkg] holds a persisted grant on. */
    fun persistedTrees(dumpsys: String, pkg: String): Set<String> {
        val out = mutableSetOf<String>()
        val target = Regex("""\btargetPkg=${Regex.escape(pkg)}(\s|$)""")
        var uri: String? = null
        var mine = false
        var persisted = true
        fun close() {
            val id = uri?.substringAfter("/tree/", "")
            if (!id.isNullOrEmpty() && mine && persisted) out += id
            uri = null; mine = false; persisted = true
        }
        for (line in dumpsys.lines()) {
            if ("UriPermission{" in line) {
                close()
                uri = uriRe.find(line)?.value?.let { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
                continue
            }
            if (uri == null) continue
            if (target.containsMatchIn(line)) mine = true
            persistedRe.find(line)?.let { persisted = it.groupValues[1].removePrefix("0x").toInt(16) != 0 }
        }
        close()
        return out
    }

    /** A grant on [treeId] itself or on a folder above it (a tree grant reaches everything below). */
    fun covers(trees: Set<String>, treeId: String): Boolean =
        trees.any { t -> t == treeId || treeId.startsWith(if (t.endsWith(":")) t else "$t/") }
}

/**
 * The games folders ARMSX1/ARMSX2 hold a grant for: `romsDirs` in ARMSX2.xml, a JSON array
 * (XML-escaped) of tree URIs (`content://…/tree/5E6F-7A8B%3AROMs%2Fpsx`) or plain paths.
 */
object ArmsxFolders {
    private val entry = Regex("""<string name="romsDirs">([^<]*)</string>""")

    /** Whether [xml] lists the folder [path] itself (not a parent or a sibling like ROMs/psx2). */
    fun listed(xml: String, path: String): Boolean = listedAsTree(xml, path) != null

    /**
     * How [xml] lists [path]: true as a tree URI (read through a folder grant, which must still be
     * there), false as a plain path (file access), null not at all.
     */
    fun listedAsTree(xml: String, path: String): Boolean? {
        val raw = entry.find(xml)?.groupValues?.get(1) ?: return null
        val json = raw.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        val dirs = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonArray }.getOrNull() ?: return null
        val want = path.trimEnd('/')
        val id = treeId(want)
        var plain = false
        for (d in dirs) {
            val s = (d as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            val decoded = java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8").trimEnd('/')
            if (id != null && decoded.substringAfter("/tree/", "") == id) return true
            if (decoded == want) plain = true
        }
        return if (plain) false else null
    }

    /** The folder of a tree document id ([treeId] the other way round); null for one that is not a volume path. */
    fun pathOf(treeId: String): String? {
        val volume = treeId.substringBefore(':', "").ifEmpty { return null }
        val rest = treeId.substringAfter(':').trim('/')
        val root = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return if (rest.isEmpty()) root else "$root/$rest"
    }

    /** A path's tree document id: /storage/emulated/0/X → primary:X, /storage/5E6F-7A8B/X → 5E6F-7A8B:X. */
    fun treeId(path: String): String? {
        val p = path.trimEnd('/')
        if (p.startsWith("/storage/emulated/0/")) return "primary:" + p.removePrefix("/storage/emulated/0/")
        val m = Regex("""^/storage/([^/]+)/(.+)$""").find(p) ?: return null
        return m.groupValues[1] + ":" + m.groupValues[2]
    }
}

/**
 * The controller saved in Controls (a RetroArch autoconfig, buttons asked by position) as ARMSX1/2/3
 * pad settings: `pad.map.<button>` = physical keycode, and RetroArch's hotkeys as two-button combos
 * (`pad.<action>.keycode` + `.mod` = the hotkey button). Only keycode binds carry over; a hat or an
 * axis leaves ARMSX's default for that button.
 */
object ArmsxPad {
    private val BUTTONS = mapOf(
        "up" to "dpad_up", "down" to "dpad_down", "left" to "dpad_left", "right" to "dpad_right",
        "b" to "cross", "a" to "circle", "y" to "square", "x" to "triangle",
        "l" to "l1", "r" to "r1", "l2" to "l2", "r2" to "r2", "l3" to "l3", "r3" to "r3",
        "select" to "select", "start" to "start",
    )

    private fun keys(autoconfig: String): Map<String, Int> {
        val v = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(autoconfig)
        return BUTTONS.keys.mapNotNull { k -> v["input_${k}_btn"]?.toIntOrNull()?.let { k to it } }.toMap()
    }

    /** The button mapping, as ARMSX stores it and as its profiles carry it. */
    fun buttons(autoconfig: String): Map<String, Int> = keys(autoconfig).map { (k, code) -> "pad.map.${BUTTONS.getValue(k)}" to code }.toMap()

    /**
     * The hotkeys ARMSX has (Controls' Most used), held with [hotkey] (a keycode; Select when null),
     * on the buttons [combos] gives them. Only keycode binds carry over: on a hat or axis button the
     * action keeps ARMSX's own default.
     */
    fun hotkeys(autoconfig: String, hotkey: Int?, combos: com.brumeh.pocketbolts.controls.Combos = com.brumeh.pocketbolts.controls.Hotkeys.DEFAULTS): Map<String, Int> {
        val keys = keys(autoconfig)
        val mod = hotkey ?: keys["select"] ?: return emptyMap()
        return com.brumeh.pocketbolts.controls.HotkeyAction.entries.mapNotNull { a ->
            val action = a.armsx ?: return@mapNotNull null
            combos[a]?.let { keys[it.key] }?.takeIf { it != mod }?.let { action to it }
        }.flatMap { (action, code) -> listOf("pad.$action.keycode" to code, "pad.$action.keycode.mod" to mod) }.toMap()
    }

    /**
     * RetroArch's hotkeys for another emulator: the hotkey button's keycode ([hotkey]; Select when
     * null) and, per action in [names], its button's keycode, or null where the user set no button
     * (the emulator's action is cleared). An action on a hat or axis button is left out, so the
     * emulator keeps its own. Null when the pad has no hotkey button by keycode.
     */
    fun chords(
        autoconfig: String, hotkey: Int?, combos: com.brumeh.pocketbolts.controls.Combos,
        names: Map<com.brumeh.pocketbolts.controls.HotkeyAction, String>,
    ): Pair<Int, Map<String, Int?>>? {
        val keys = keys(autoconfig)
        val mod = hotkey ?: keys["select"] ?: return null
        return mod to names.entries.mapNotNull { (a, name) ->
            val role = combos[a] ?: return@mapNotNull name to null
            keys[role.key]?.takeIf { it != mod }?.let { name to it }
        }.toMap()
    }

    /** The prefs keys of ARMSX hotkeys the user set to no button: removed. */
    fun cleared(combos: com.brumeh.pocketbolts.controls.Combos): List<String> =
        com.brumeh.pocketbolts.controls.HotkeyAction.entries.filter { it.armsx != null && combos[it] == null }
            .flatMap { listOf("pad.${it.armsx}.keycode", "pad.${it.armsx}.keycode.mod") }

    /** [prefs] (ARMSX2.xml) with the mapping and hotkeys set. */
    fun apply(prefs: String, autoconfig: String, hotkey: Int?, combos: com.brumeh.pocketbolts.controls.Combos = com.brumeh.pocketbolts.controls.Hotkeys.DEFAULTS): String {
        val set = (buttons(autoconfig) + hotkeys(autoconfig, hotkey, combos)).entries.fold(prefs) { x, (k, v) -> SharedPrefsXml.putInt(x, k, v) }
        return cleared(combos).fold(set) { x, k -> SharedPrefsXml.removeInt(x, k) }
    }

    /** A profile file ARMSX lists when dropped in its `inputprofiles` folder (as NAME.pad.json). */
    fun profile(name: String, autoconfig: String): String =
        JsonObject(mapOf("name" to JsonPrimitive(name), "values" to JsonObject(buttons(autoconfig).mapValues { JsonPrimitive(it.value) }))).toString()

    const val PROFILE = "Bolts"
}

/** Facts about this device that pick an emulator build. */
object Device {
    val sdk: Int get() = android.os.Build.VERSION.SDK_INT

    /** An Adreno GPU, from the GL renderer. A var so tests can set it. */
    var adreno: () -> Boolean = { Gpu.renderer?.contains("Adreno", ignoreCase = true) == true }

    val armv82: Boolean by lazy { armv82(runCatching { java.io.File("/proc/cpuinfo").readText() }.getOrDefault("")) }

    /** FP16 and DotProd, which ARMSX2's and ARMSX3's armv8.2 builds are compiled for: both are optional in ARMv8.2. */
    internal fun armv82(cpuinfo: String) = cpuinfo.lineSequence().firstOrNull { it.startsWith("Features") }.orEmpty()
        .let { "asimdhp" in it && "asimddp" in it }
}
