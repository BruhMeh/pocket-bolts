package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.FrontendCores
import com.brumeh.pocketbolts.retroarch.Tier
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

    @Test fun aPickedCoreBecomesEsdesLabel() {
        assertEquals("bsnes", FrontendCores.label("snes", "bsnes", labels))
        assertEquals(true, FrontendCores.isDefault("snes", "snes9x", labels))
        assertEquals(false, FrontendCores.isDefault("snes", "bsnes", labels))
        assertEquals(null, FrontendCores.label("psx", "duckstation", labels))
        // No gamelist yet: a new one with only the choice.
        assertEquals("<?xml version=\"1.0\"?>\n<alternativeEmulator>\n\t<label>bsnes</label>\n</alternativeEmulator>\n<gameList />\n", FrontendCores.withLabel(null, "bsnes"))
        // ES-DE's own file: the choice goes after the declaration, the games stay.
        val games = "<?xml version=\"1.0\"?>\n<gameList>\n\t<game><path>./a.sfc</path></game>\n</gameList>\n"
        assertEquals(
            "<?xml version=\"1.0\"?>\n<alternativeEmulator>\n\t<label>bsnes</label>\n</alternativeEmulator>\n<gameList>\n\t<game><path>./a.sfc</path></game>\n</gameList>\n",
            FrontendCores.withLabel(games, "bsnes"),
        )
        // A choice already there is replaced, nothing else changes.
        val chosen = FrontendCores.withLabel(games, "Snes9x 2010")
        assertEquals(FrontendCores.withLabel(games, "bsnes"), FrontendCores.withLabel(chosen, "bsnes"))
        assertEquals(mapOf("snes" to "Snes9x 2010"), run {
            val esde = tmp.newFolder("E2"); File(esde, "gamelists/snes").mkdirs(); File(esde, "gamelists/snes/gamelist.xml").writeText(chosen)
            FrontendCores.esdeChoices(esde)
        })
    }
}
