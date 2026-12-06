package com.brumeh.retrosetup

import com.brumeh.retrosetup.retroarch.Catalog
import com.brumeh.retrosetup.retroarch.FrontendCores
import com.brumeh.retrosetup.retroarch.Tier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FrontendCoresTest {
    @get:Rule val tmp = TemporaryFolder()
    private val labels = File("src/main/assets/esde_cores.json").readText()

    @Test fun esdeChoicesBecomeCores() {
        val esde = tmp.newFolder("ESDE")
        File(esde, "gamelists/nes").mkdirs()
        File(esde, "gamelists/nes/gamelist.xml").writeText("<?xml version=\"1.0\"?>\n<alternativeEmulator>\n\t<label>Nestopia UE</label>\n</alternativeEmulator>\n<gameList/>")
        File(esde, "gamelists/psx").mkdirs()
        File(esde, "gamelists/psx/gamelist.xml").writeText("<alternativeEmulator><label>DuckStation (Standalone)</label></alternativeEmulator>")
        File(esde, "settings").mkdirs()
        assertEquals(listOf(esde), FrontendCores.esdeFolders(listOf(tmp.root.path)))
        assertEquals(mapOf("nes" to "nestopia"), FrontendCores.cores(FrontendCores.esdeChoices(esde), labels))
    }

    @Test fun esdeDefaultsAreInstalledOnEveryTier() {
        // ES-DE launches its first command when nothing was chosen: RetroArch hangs if that core is missing.
        val table = Json.parseToJsonElement(labels).jsonObject
        for (system in Catalog.systems) {
            val default = table[system.id]?.jsonObject?.values?.firstOrNull()?.jsonPrimitive?.content ?: continue
            for (tier in Tier.entries) assertTrue("${system.id} $tier lacks $default", system.cores(tier).any { it.lib == default })
        }
    }
}
