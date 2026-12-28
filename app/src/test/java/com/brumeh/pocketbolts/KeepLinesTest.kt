package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.GbPalette
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.CoreTuning
import com.brumeh.pocketbolts.retroarch.KeepCheck
import com.brumeh.pocketbolts.retroarch.KeepCheck.Changed
import com.brumeh.pocketbolts.retroarch.KeepLines
import com.brumeh.pocketbolts.retroarch.LooksPicks
import com.brumeh.pocketbolts.retroarch.LooksSettings
import com.brumeh.pocketbolts.retroarch.RefreshRate
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.SettingNames
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.retroarch.WrittenRecord.Companion.CFG
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class KeepLinesTest {
    @Test fun everyKeyBoltsWritesHasANameInEveryLanguage() {
        val cores = Catalog.systems.flatMap { s -> Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }
        val written = Tier.entries.flatMap { BaseProfile.forTier(it).keys } +
            Tier.entries.flatMap { t -> CoreTuning.files(cores, t).values.flatMap { RetroArchCfg.parse(it).keys } } +
            CoreTuning.coreOptions.values.flatMap { it.keys } + RefreshRate.KEY
        assertEquals("keys with no name", emptyList<String>(), written.distinct().filter { it !in SettingNames.NAMES })
        // Looks: every key it can write into a shared file, for every pick, is in one of its settings with a name. (Its
        // screen files per system are whole files of Bolts', and the core files' whole-pixel line follows the same rule:
        // neither is a line of the question.)
        val looks = picks.flatMap { p -> Tier.entries.flatMap { t -> LooksSettings.writes(p, t).flatMap { (file, values) ->
            val named = LooksSettings.groups(file, p).filterKeys { it in SettingNames.NAMES }.values.flatten()
            values.keys.filter { it !in SettingNames.NAMES && it !in named }.map { "$file $it" }
        } } }
        assertEquals("Looks' keys with no name", emptyList<String>(), looks.distinct())
        for (dir in listOf("values", "values-pt-rBR", "values-es")) {
            val xml = File("src/main/res/$dir/strings.xml").readText()
            // The rest have the names of Looks' own page.
            val missing = SettingNames.NAMES.keys.filter { !it.startsWith("looks_") && "name=\"setting_${it.lowercase()}\"" !in xml }
            assertEquals("$dir: names missing", emptyList<String>(), missing)
        }
    }

    /** Every choice on the Looks page. */
    private val picks = Aspect.entries.flatMap { a -> listOf(true, false).flatMap { c -> GbPalette.entries.flatMap { g -> MenuDriver.entries.map { LooksPicks(a, c, g, it, it.firstTheme) } } } }

    /** Each pick, written and read back, is the same single value per setting; another pick's is another value. */
    @Test fun looksSettingsReadBackAsTheyWereWritten() {
        for (p in picks) for (t in Tier.entries) for ((file, values) in LooksSettings.writes(p, t)) {
            val shown = LooksSettings.shown(file, values, p)
            assertEquals("$file: one value per setting", LooksSettings.groups(file, p).keys, shown.keys - values.keys)
            shown[SettingNames.LOOKS_CROP]?.let { assertEquals(file, "${p.crop}", it) }
            shown[SettingNames.LOOKS_GB]?.let { assertEquals(file, p.palette.name, it) }
            shown[SettingNames.LOOKS_SHAPE]?.let { assertEquals(p.aspect.name, it) }
            shown[SettingNames.LOOKS_COLOURS]?.let { assertEquals(p.menu.themes[p.theme], it) }
        }
    }

    @Test fun aValueLooksDoesNotOfferIsShownAsRetroArchNamesIt() {
        val p = LooksPicks.saved(emptyMap<String, Any>())
        fun gb(vararg v: Pair<String, String>) = LooksSettings.shown("Gambatte/gb.opt", mapOf(*v), p)[SettingNames.LOOKS_GB]
        assertEquals("TWB64 - Pack 1", gb("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "TWB64 - Pack 1"))
        assertEquals("custom", gb("gambatte_gb_colorization" to "custom", "gambatte_gb_internal_palette" to "GB - DMG"))
        assertEquals("not set in the file: nothing to lose", null, gb("gambatte_audio_resampler" to "sinc"))
        assertEquals("8px · None", LooksSettings.shown("Mesen/Mesen.opt", mapOf("mesen_overscan_up" to "8px", "mesen_overscan_down" to "None"), p)[SettingNames.LOOKS_CROP])
        assertEquals("99", LooksSettings.shown(CFG, mapOf("ozone_menu_color_theme" to "99"), p)[SettingNames.LOOKS_COLOURS])
    }

    /** Updated from a version that never wrote bsnes' overscan, edges shown: its saved default is not asked about, a value set by hand is. */
    @Test fun bsnesOwnOverscanValueIsNobodysChoiceAfterAnUpdate() {
        val p = LooksPicks.saved(mapOf("aspect" to "FIT", "crop_overscan" to false))
        val bsnes = "bsnes/bsnes.opt"
        val new = mapOf(bsnes to LooksSettings.shown(bsnes, LooksSettings.writes(p, Tier.MAX).getValue(bsnes), p))
        fun asked(now: String) = KeepCheck.changes(new, mapOf(bsnes to LooksSettings.shown(bsnes, mapOf("bsnes_ppu_overscan_v" to now), p))::get,
            null, LooksSettings.beforeRecord(p, Tier.MAX), SettingNames.NAMES.keys)
        assertEquals(emptyList<Changed>(), asked("8"))
        assertEquals(listOf(Changed(bsnes, SettingNames.LOOKS_CROP, "12", "false")), asked("12"))
    }

    private fun core(c: String, key: String, now: String = "false", new: String = "true") = Changed("$c/$c.cfg", key, now, new)

    @Test fun theSameSettingInSeveralCoresIsOneLineInOrder() {
        val lines = KeepLines.group(listOf(
            Changed(CFG, "menu_driver", "xmb", "ozone"),
            core("Mesen", "run_ahead_enabled"), core("Snes9x", "run_ahead_enabled"), core("Genesis Plus GX", "run_ahead_enabled"),
            Changed("SwanStation/SwanStation.opt", "swanstation_GPU_PGXPEnable", "false", "true"),
            Changed(CFG, "audio_latency", "32", "128"),
        ))
        assertEquals(listOf("audio_latency", "run_ahead_enabled", "swanstation_GPU_PGXPEnable", "menu_driver"), lines.map { it.key })
        assertEquals(listOf("Mesen", "Snes9x", "Genesis Plus GX"), lines[1].cores)
        assertEquals(3, lines[1].count)
        // The Game Boy palette names no core.
        val gb = KeepLines.group(listOf("Gambatte", "SameBoy").map { Changed("$it/gb.opt", SettingNames.LOOKS_GB, "POCKET", "DMG") }).single()
        assertEquals(emptyList<String>(), gb.cores)
    }

    @Test fun moreThanFourLinesShowThreeAndCountTheSettingsLeft() {
        val lines = KeepLines.group((1..5).map { Changed(CFG, "k$it", "a", "b") } + (1..11).map { core("C$it", "rewind_enable") })
        val (shown, more) = KeepLines.shown(lines)
        assertEquals(3, shown.size)
        assertEquals("two lines left, 13 settings in them", 13, more)
        assertEquals(null, KeepLines.shown(lines.take(4)).second)
    }
}
