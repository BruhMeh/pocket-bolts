package com.brumeh.pocketbolts.retroarch

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.GbPalette
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.looks.ScreenFit

/** The picks Looks applied last, from the setup preferences (its defaults before any). */
data class LooksPicks(val aspect: Aspect, val crop: Boolean, val palette: GbPalette, val menu: MenuDriver, val theme: Int) {
    companion object {
        fun saved(prefs: Map<String, *>) = LooksPicks(
            Aspect.saved(prefs["aspect"] as? String),
            prefs["crop_overscan"] as? Boolean ?: true,
            GbPalette.entries.firstOrNull { it.name == prefs["gb_palette"] } ?: GbPalette.DMG,
            MenuDriver.entries.firstOrNull { it.name == prefs["menu_driver"] } ?: MenuDriver.OZONE,
            prefs["menu_theme"] as? Int ?: 1,
        )
    }
}

/**
 * Looks' settings as the settings question counts them: some are one choice in two keys (the screen shape, a core's
 * overscan, a palette), others need a name for their value (the menu's colours). Each is shown, kept and given back as one
 * setting with a key of its own ([SettingNames]), which is never written.
 */
object LooksSettings {
    /** What Looks writes for [p] on this [tier], per file: retroarch.cfg, each core's overscan, the Game Boy folder's palette. */
    fun writes(p: LooksPicks, tier: Tier): Map<String, Map<String, String>> =
        mapOf(WrittenRecord.CFG to p.aspect.cfg() + p.menu.cfg(p.theme)) +
            dirs.entries.associate { (dir, lib) -> "$dir/$dir.opt" to ScreenFit.cropOptions(lib, p.crop) }.filterValues { it.isNotEmpty() } +
            Catalog.systems.first { it.id == "gb" }.cores(tier).associate { "${it.configDir}/gb.opt" to p.palette.options(it.lib) }.filterValues { it.isNotEmpty() }

    /**
     * The core files as Looks left them in a version without the record, shown. Those versions never wrote bsnes' overscan,
     * so it is the core's own value (cropped), which RetroArch saves by itself: nobody's choice.
     */
    fun beforeRecord(p: LooksPicks, tier: Tier): Map<String, Map<String, String>> =
        (writes(p, tier) - WrittenRecord.CFG + ("bsnes/bsnes.opt" to ScreenFit.cropOptions("bsnes", true)))
            .mapValues { (file, values) -> shown(file, values, p) }

    /** The settings of Looks in [file], each with the keys it is written in. */
    fun groups(file: String, p: LooksPicks): Map<String, Set<String>> {
        if (file == WrittenRecord.CFG) return mapOf(SettingNames.LOOKS_SHAPE to setOf("aspect_ratio_index", ScreenFit.KEY), SettingNames.LOOKS_COLOURS to setOf(p.menu.themeKey))
        val dir = file.substringBefore('/')
        val lib = dirs[dir] ?: return emptyMap()
        return when (file) {
            "$dir/gb.opt" -> mapOf(SettingNames.LOOKS_GB to p.palette.options(lib).keys)
            "$dir/$dir.opt" -> mapOf(SettingNames.LOOKS_CROP to ScreenFit.cropOptions(lib, p.crop).keys)
            else -> emptyMap()
        }.filterValues { it.isNotEmpty() }
    }

    /** [values] of [file] with Looks' settings in it added under their own keys, where the file sets them. */
    fun shown(file: String, values: Map<String, String>, p: LooksPicks): Map<String, String> =
        values + groups(file, p).mapNotNull { (setting, keys) -> value(setting, file, keys, values.mapValues { it.value.trim() }, p)?.let { setting to it } }

    private fun value(setting: String, file: String, keys: Set<String>, values: Map<String, String>, p: LooksPicks): String? {
        val lib = dirs[file.substringBefore('/')].orEmpty()
        fun holds(options: Map<String, String>) = options.isNotEmpty() && options.all { (k, v) -> values[k] == v }
        return when (setting) {
            SettingNames.LOOKS_SHAPE -> if (keys.any { it !in values }) null
                else Aspect.entries.firstOrNull { holds(it.cfg()) }?.name ?: keys.joinToString(" · ") { values.getValue(it) }
            SettingNames.LOOKS_COLOURS -> values[p.menu.themeKey]?.let { v -> v.toIntOrNull()?.let(p.menu.themes::getOrNull) ?: v }
            SettingNames.LOOKS_CROP -> listOf(true, false).firstOrNull { holds(ScreenFit.cropOptions(lib, it)) }?.toString()
                ?: keys.mapNotNull(values::get).joinToString(" · ").ifEmpty { null }
            // A palette Looks does not offer: the core's own name for it.
            else -> GbPalette.entries.firstOrNull { holds(it.options(lib)) }?.name
                ?: if (lib == "gambatte") values["gambatte_gb_colorization"]?.let { if (it == "internal") values["gambatte_gb_internal_palette"] ?: it else it } else values["sameboy_model"]
        }
    }

    /** Core folder → lib, for every core Bolts sets up. */
    private val dirs: Map<String, String> = Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }.associate { it.configDir to it.lib }
}
