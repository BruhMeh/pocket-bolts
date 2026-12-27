package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.CoreTuning
import com.brumeh.pocketbolts.retroarch.KeepCheck.Changed
import com.brumeh.pocketbolts.retroarch.KeepLines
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
            CoreTuning.coreOptions.values.flatMap { it.keys } + RefreshRate.KEY + "menu_driver" + SettingNames.LOOKS_SHAPE
        assertEquals("keys with no name", emptyList<String>(), written.distinct().filter { it !in SettingNames.NAMES })
        for (dir in listOf("values", "values-pt-rBR", "values-es")) {
            val xml = File("src/main/res/$dir/strings.xml").readText()
            val missing = SettingNames.NAMES.keys.filter { it != SettingNames.LOOKS_SHAPE && "name=\"setting_${it.lowercase()}\"" !in xml }
            assertEquals("$dir: names missing", emptyList<String>(), missing)
        }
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
    }

    @Test fun moreThanFourLinesShowThreeAndCountTheSettingsLeft() {
        val lines = KeepLines.group((1..5).map { Changed(CFG, "k$it", "a", "b") } + (1..11).map { core("C$it", "rewind_enable") })
        val (shown, more) = KeepLines.shown(lines)
        assertEquals(3, shown.size)
        assertEquals("two lines left, 13 settings in them", 13, more)
        assertEquals(null, KeepLines.shown(lines.take(4)).second)
    }
}
