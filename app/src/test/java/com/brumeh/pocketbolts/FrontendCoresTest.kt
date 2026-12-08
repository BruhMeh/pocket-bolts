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

    @Test fun leavingRetroArchPutsBackTheEsdeChoiceThatWasThere() {
        val duck = "DuckStation (Standalone)"
        val games = "<?xml version=\"1.0\"?>\n<gameList>\n\t<game><path>./a.chd</path></game>\n</gameList>\n"
        val start = FrontendCores.withLabel(games, duck)
        // The user picks RetroArch + PCSX ReARMed here: their pick replaces the ES-DE one, which is remembered.
        val toCore = FrontendCores.esdeChoice(current = duck, written = null, before = null, wanted = "PCSX ReARMed", wantedIsDefault = false, userPick = true)
        assertEquals(FrontendCores.EsdeChoice("PCSX ReARMed", "PCSX ReARMed", duck), toCore)
        val onCore = FrontendCores.withLabel(start, toCore.label!!)
        // Back to our picks (ARMSX1, a standalone): DuckStation is put back, nothing remembered.
        val back = FrontendCores.esdeChoice(current = "PCSX ReARMed", written = toCore.written, before = toCore.before, wanted = null, wantedIsDefault = false, userPick = false)
        assertEquals(FrontendCores.EsdeChoice(duck, null, null), back)
        assertEquals(start, FrontendCores.withLabel(onCore, back.label!!))
    }

    @Test fun noEarlierChoiceMeansEsdeDefaultAgain() {
        val games = "<?xml version=\"1.0\"?>\n<gameList>\n\t<game><path>./a.sfc</path></game>\n</gameList>\n"
        // Our pick bsnes is written where ES-DE had no choice...
        val first = FrontendCores.esdeChoice(null, null, null, "bsnes", wantedIsDefault = false, userPick = false)
        assertEquals(FrontendCores.EsdeChoice("bsnes", "bsnes", ""), first)
        // ...and our pick moves back to ES-DE's default Snes9x: the choice is cleared, the file as before.
        val back = FrontendCores.esdeChoice("bsnes", "bsnes", "", "Snes9x - Current", wantedIsDefault = true, userPick = false)
        assertEquals(FrontendCores.EsdeChoice("", null, null), back)
        assertEquals(games, FrontendCores.withoutLabel(FrontendCores.withLabel(games, "bsnes")))
        // A choice the user made in ES-DE after ours is theirs: left alone, nothing remembered.
        assertEquals(FrontendCores.EsdeChoice(null, null, null), FrontendCores.esdeChoice("Snes9x 2010", "bsnes", "", null, false, false))
        // A choice made in ES-DE stays when the user did not pick here.
        assertEquals(FrontendCores.EsdeChoice(null, null, null), FrontendCores.esdeChoice("Snes9x 2010", null, null, "bsnes", false, false))
    }

    @Test fun esdeRomDirectoryReadsItsSettingOrItsDefault() {
        val data = "/storage/6FFF-B826/ES-DE"
        // ES-DE for Android writes no ROMDirectory: ROMs beside its data folder.
        val android = """<?xml version="1.0"?>
<string name="MediaDirectory" value="" />
<string name="ApplicationUpdaterDownloadDirectory" value="" />"""
        assertEquals("/storage/6FFF-B826/ROMs", FrontendCores.esdeRomDirectory(android, data))
        assertEquals("/storage/9848-0049/ROMs", FrontendCores.esdeRomDirectory(android, "/storage/9848-0049/ESDE/"))
        assertEquals("/storage/6FFF-B826/ROMs", FrontendCores.esdeRomDirectory(null, data))
        // A plain path in the key wins; empty or with a variable, the default.
        assertEquals("/storage/emulated/0/Games", FrontendCores.esdeRomDirectory("""<string name="ROMDirectory" value="/storage/emulated/0/Games/" />""", data))
        assertEquals("/storage/6FFF-B826/ROMs", FrontendCores.esdeRomDirectory("""<string name="ROMDirectory" value="" />""", data))
        assertEquals("/storage/6FFF-B826/ROMs", FrontendCores.esdeRomDirectory("""<string name="ROMDirectory" value="%ESPATH%/ROMs" />""", data))
    }

    @Test fun biosFolderBesideTheGamesFolder() {
        val volume = tmp.newFolder("card")
        val roms = File(volume, "ROMs").apply { mkdirs() }
        assertEquals(null, FrontendCores.biosBeside(roms.path))
        val bios = File(volume, "BIOS").apply { mkdirs() }
        assertEquals(bios.path, FrontendCores.biosBeside(roms.path))
        assertEquals(bios.path, FrontendCores.biosBeside(roms.path + File.separator))
    }
}
