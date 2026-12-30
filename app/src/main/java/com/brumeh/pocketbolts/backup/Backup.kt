package com.brumeh.pocketbolts.backup

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.Pad
import com.brumeh.pocketbolts.controls.PadMapping
import com.brumeh.pocketbolts.controls.sameDevice
import com.brumeh.pocketbolts.controls.Role
import com.brumeh.pocketbolts.folders.Folders
import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/** Parts of a settings file; the user picks which ones to import. */
enum class Section(@StringRes val label: Int) {
    SETTINGS(R.string.section_settings),
    CONTROLS(R.string.section_controls),
    FOLDERS(R.string.step_folders),
    FILES(R.string.section_files),
    SAVES(R.string.section_saves),
    SIGN_INS(R.string.section_sign_ins),
}

@Serializable
data class Manifest(
    val format: Int = 1,
    val app: String,
    val device: String,
    val created: String,
    /** This app's own choices (filter style, palette…), so its screens show what was imported. */
    val prefs: Map<String, JsonPrimitive> = emptyMap(),
)

/**
 * What a settings file holds and how it lands on another device. Only the retroarch.cfg keys this
 * app manages travel (plus sign-ins when asked): the rest of a cfg is tied to its device. Never
 * games or BIOS.
 */
object Backup {
    const val MANIFEST = "manifest.json"

    /** The device as a settings file names it: its known name (as About shows it), else the raw build values. */
    fun deviceName(known: com.brumeh.pocketbolts.device.DeviceProfile?, manufacturer: String, model: String) = known?.name ?: "$manufacturer $model"

    /** [deviceName] for this device. */
    fun thisDeviceName(context: android.content.Context) =
        deviceName(runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(context) }.getOrNull(), android.os.Build.MANUFACTURER, android.os.Build.MODEL)
    const val CFG = "retroarch.cfg"
    const val CONFIG = "config/"
    const val AUTOCONFIG = "autoconfig/"
    const val SAVES = "saves/"
    const val STATES = "states/"
    private const val INTERNAL = "/storage/emulated/0"

    /** Logins: anyone holding them can sign in as the user. */
    val SIGN_IN_KEYS = setOf(
        "cheevos_username", "cheevos_password", "cheevos_token",
        "netplay_nickname", "netplay_password", "netplay_spectate_password",
        "webdav_url", "webdav_username", "webdav_password",
    )

    val FOLDER_KEYS = Folders("", "", "", "").retroArchKeys().keys

    /** Hotkeys hold the source pad's button codes, so they travel with its profile. */
    val CONTROL_KEYS = PadMapping("", 0, 0, Role.entries.associateWith { Bind.key(0) }, true, true).hotkeys().keys +
        "joypad_autoconfig_dir"

    val SETTING_KEYS = BaseProfile.settings.keys + Aspect.entries.flatMap { it.cfg().keys } +
        MenuDriver.entries.flatMap { listOf("menu_driver", it.themeKey) } +
        listOf("video_shader_dir", "video_shader_enable", "auto_shaders_enable") - CONTROL_KEYS

    fun sectionOf(key: String): Section? = when (key) {
        in CONTROL_KEYS -> Section.CONTROLS
        in FOLDER_KEYS -> Section.FOLDERS
        in SIGN_IN_KEYS -> Section.SIGN_INS
        in SETTING_KEYS -> Section.SETTINGS
        else -> null
    }

    /** The part of [cfg] that travels; empty values are left out so they never wipe a login. */
    fun exportCfg(cfg: String, signIns: Boolean): String =
        RetroArchCfg.merge(
            "",
            RetroArchCfg.parse(cfg).filter { (k, v) ->
                val s = sectionOf(k)
                v.isNotEmpty() && s != null && (s != Section.SIGN_INS || signIns)
            },
        )

    /** Keys of an exported cfg for the chosen [sections], with folders moved to this device. */
    fun importValues(cfgText: String, sections: Set<Section>, sd: String?): Map<String, String> =
        RetroArchCfg.parse(cfgText)
            .filterKeys { sectionOf(it) in sections }
            .mapValues { (k, v) -> if (k in FOLDER_KEYS) remap(v, sd) else v }

    /** Which section each app pref belongs to; null = not exported (device facts like cores_installed). */
    fun prefSection(key: String): Section? = when {
        key in setOf("aspect", "crop_overscan", "gb_palette", "menu_driver", "menu_theme", "profile_applied", "looks_applied", "frame_style", "frame_snes_look") -> Section.SETTINGS
        key == "shaders_applied" || key.startsWith("shader_") -> Section.FILES
        key == "controls_saved" || key == com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO -> Section.CONTROLS
        key in setOf("roms", "bios", "saves", "states", "folders_applied") -> Section.FOLDERS
        else -> null
    }

    fun exportPrefs(all: Map<String, *>): Map<String, JsonPrimitive> =
        all.filterKeys { prefSection(it) != null }.mapNotNull { (k, v) ->
            when (v) {
                is String -> k to JsonPrimitive(v)
                is Boolean -> k to JsonPrimitive(v)
                is Int -> k to JsonPrimitive(v)
                else -> null
            }
        }.toMap()

    fun importPrefs(prefs: Map<String, JsonPrimitive>, sections: Set<Section>, sd: String?): Map<String, JsonPrimitive> =
        prefs.filterKeys { prefSection(it) in sections }.mapValues { (k, v) ->
            if (prefSection(k) == Section.FOLDERS && v.isString) JsonPrimitive(remap(v.content, sd)) else v
        }

    /**
     * A folder of the source device on this one: SD card paths go to this device's SD card (or
     * internal storage when it has none); internal storage paths stay as they are.
     */
    fun remap(path: String, sd: String?): String {
        val m = Regex("^/storage/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}(/.*)?$").find(path) ?: return path
        return (sd ?: INTERNAL) + m.groupValues[1]
    }

    /**
     * Whether controller profiles from a file fit none of the pads here. Same device, other pad:
     * AYANEO and Konkr handhelds show "AYANEO Controller" or "Microsoft X-box 360 pad" depending
     * on the controller mode in AyaSettings. False with no profiles or no pad to compare with.
     */
    fun padsDiffer(profiles: List<String>, here: List<Pad>): Boolean =
        profiles.isNotEmpty() && here.isNotEmpty() && profiles.none { p ->
            here.any { pad ->
                sameDevice(p, RetroArchCfg.merge("", mapOf("input_device" to pad.name, "input_vendor_id" to "${pad.vendorId}", "input_product_id" to "${pad.productId}")))
            }
        }

    /**
     * Pad profiles from a backup that fit [model]: one made on another model is left out (the same
     * pad ids can be wired differently there). Files from before the model tag stay.
     */
    fun padsFor(pads: Map<String, String>, model: String?): Map<String, String> =
        pads.filterValues { p -> PadMapping.modelOf(p).let { it == null || it == model } }

    /**
     * Controls prefs that still hold after [padsFor]: none when every profile of the backup was left
     * out, and "set by the check" only from this [model].
     */
    fun fitPrefs(prefs: Map<String, JsonPrimitive>, model: String?, padsLeft: Boolean): Map<String, JsonPrimitive> =
        prefs.filter { (k, v) -> prefSection(k) != Section.CONTROLS || (padsLeft && (k != com.brumeh.pocketbolts.controls.PadLayouts.KEY_AUTO || v.content == model)) }

    /**
     * A config file as it travels: without our frame keys, whose pictures are drawn for this device's panel (the person's
     * own overlay lines stay); null when nothing else is left in it.
     */
    fun portableConfig(text: String): String? {
        if (!com.brumeh.pocketbolts.retroarch.Marks.ours(text) || RetroArchCfg.parse(text).keys.none { it in com.brumeh.pocketbolts.looks.Frames.KEYS }) return text
        return RetroArchCfg.without(text, com.brumeh.pocketbolts.looks.Frames.KEYS.toSet())?.takeIf { RetroArchCfg.parse(it).isNotEmpty() }
    }

    /**
     * A system file imported without the file's settings, as it is written over the one [here]: with a frame of ours there,
     * the frame and the screen line it was drawn with stay, as this device's Looks do. Else [file] as it is; a person's own
     * file on either side too.
     */
    fun keepFrame(here: String?, file: String): String {
        val looks = com.brumeh.pocketbolts.looks.Frames.KEYS + com.brumeh.pocketbolts.looks.ScreenFit.KEY
        if (here == null || !com.brumeh.pocketbolts.retroarch.Marks.ours(here) || !com.brumeh.pocketbolts.retroarch.Marks.ours(file)) return file
        val stay = RetroArchCfg.parse(here).filterKeys { it in looks }
        if (stay.keys.none { it in com.brumeh.pocketbolts.looks.Frames.KEYS }) return file
        return RetroArchCfg.merge(RetroArchCfg.without(file, looks.toSet()) ?: "${com.brumeh.pocketbolts.retroarch.Marks.MARK}\n", stay)
    }

    /** The imported choices [prefs] pick a frame: Looks must draw it for this screen (an import never draws). */
    fun bringsFrame(prefs: Map<String, JsonPrimitive>) =
        prefs["frame_style"]?.takeIf { it.isString }?.content.let { v -> com.brumeh.pocketbolts.looks.Frames.Style.entries.any { it.name == v } }

    /**
     * After an import or its undo, from the frame pick [before] and the prefs [after]: Looks is due again when a frame is
     * picked (its pictures are drawn for this panel, never carried) or the pick changed (frames drawn here must go).
     */
    fun framesToDraw(before: Any?, after: Map<String, *>) =
        before != after["frame_style"] || com.brumeh.pocketbolts.looks.Frames.Style.entries.any { it.name == after["frame_style"] }

    /**
     * Where saves or states ([key]) are for a backup: retroarch.cfg's path ([cfg]), else Bolts' [saved] folder only when it is
     * RetroArch's own place (kept at the folders question with "default" left in the cfg); otherwise none, as before.
     */
    fun saveFolder(key: String, cfg: String?, saved: String?): String? =
        cfg?.takeIf { it.startsWith("/") } ?: saved?.takeIf { it == com.brumeh.pocketbolts.folders.Folders.DEFAULT_PLACES[key] }

    /** Files of RetroArch's config folder worth sharing: core options, overrides, remaps, presets. */
    fun isConfigFile(name: String) =
        name.substringAfterLast('.') in setOf("opt", "cfg", "rmp", "slangp", "glslp")

    /** This device's saves and states an import would put out of RetroArch's sight: how many, in which [folders]. */
    data class OutOfSight(val count: Int, val bySystem: Boolean, val folders: List<String>)

    /**
     * The sort keys whose kind of file the settings file [names] brings (saves, states), when [saves] are imported and [cfg]
     * has a folder to put them in: files that are skipped bring no sorting.
     */
    fun brings(names: List<String>, saves: Boolean, cfg: Map<String, String>): Set<String> = if (!saves) emptySet() else
        com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.filterValues { dirKey -> dirKey in cfg && names.any { it.startsWith(if (dirKey == "savefile_directory") SAVES else STATES) } }.keys

    /**
     * Files already in this device's saves and states folders ([cfgNow], RetroArch's config now) that RetroArch stops seeing
     * when an import brings the file's sorting ([backupCfg], for the sort keys it [brings]) and it differs from this device's:
     * RetroArch then looks in other subfolders. [count] counts a folder's files (null: cannot be listed, counted as none).
     * [OutOfSight.bySystem]: the file keeps saves in a folder per system. Null when none would be.
     */
    fun outOfSight(backupCfg: Map<String, String>, brings: Set<String>, cfgNow: Map<String, String>, count: (String) -> Int?): OutOfSight? {
        val hit = com.brumeh.pocketbolts.retroarch.SortKeys.FOLDER.filterKeys { it in brings }.mapNotNull { (k, dirKey) ->
            val theirs = backupCfg[k]?.trim() ?: return@mapNotNull null
            if ((cfgNow[k] ?: com.brumeh.pocketbolts.retroarch.RetroArchDefaults.ANDROID[k])?.trim() == theirs) return@mapNotNull null
            val dir = cfgNow[dirKey]?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() && it != "default" } ?: return@mapNotNull null
            Triple(dir, count(dir) ?: 0, theirs == "true")
        }.filter { it.second > 0 }.distinctBy { it.first }
        if (hit.isEmpty()) return null
        return OutOfSight(hit.sumOf { it.second }, hit.first().third, hit.map { it.first })
    }
}
