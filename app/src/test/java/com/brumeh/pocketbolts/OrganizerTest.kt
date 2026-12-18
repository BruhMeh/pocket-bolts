package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Found
import com.brumeh.pocketbolts.folders.Organizer
import com.brumeh.pocketbolts.folders.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrganizerTest {
    private fun identify(dir: String, files: Map<String, String>, zips: Map<String, List<String>> = emptyMap()) =
        Organizer.identify(dir, files.keys.toList(), { files[it] }, { zips[it] })

    @Test fun folderNamesPickTheLongestConsoleName() {
        assertEquals("ps2", Organizer.systemOf("PlayStation 2"))
        assertEquals("psx", Organizer.systemOf("Playstation"))
        assertEquals("wiiu", Organizer.systemOf("Wii U"))
        assertEquals("gbc", Organizer.systemOf("Game Boy Color"))
        assertEquals("ps2", Organizer.systemOf("PS2 Games"))
        assertEquals("ngp", Organizer.systemOf("Neo Geo Pocket"))
        assertNull(Organizer.systemOf("Download"))
        assertNull(Organizer.systemOf("Final Fantasy VII (USA)"))
    }

    @Test fun uniqueExtensionsNeedNoFolder() {
        val found = identify("/sd/Download", mapOf("Zelda.gba" to "", "photo.jpg" to "", "Mario.sfc" to "", "notes.zip" to ""))
        assertEquals(mapOf("/sd/Download/Zelda.gba" to "gba", "/sd/Download/Mario.sfc" to "snes"), found.associate { it.path to it.system })
    }

    @Test fun sharedDiscImagesUseTheFolderOrAsk() {
        val asked = identify("/sd/Download", mapOf("Game.iso" to "")).single()
        assertNull(asked.system)
        assertEquals("ps2", asked.candidates.first())
        assertEquals("gc", identify("/sd/Games/GameCube", mapOf("Game.iso" to "")).single().system)
        // A folder hint outside the extension's consoles does not count.
        assertNull(identify("/sd/GBA", mapOf("Game.iso" to "")).single().system)
    }

    @Test fun cueTakesItsTracksAndM3uItsDiscs() {
        val files = mapOf(
            "Game.m3u" to "Game (Disc 1).cue\nGame (Disc 2).cue\n",
            "Game (Disc 1).cue" to "FILE \"Game (Disc 1).bin\" BINARY\n",
            "Game (Disc 2).cue" to "FILE \"game (disc 2).BIN\" BINARY\n",
            "Game (Disc 1).bin" to "", "Game (Disc 2).bin" to "",
        )
        val found = identify("/sd/PSX", files).single()
        assertEquals("/sd/PSX/Game.m3u", found.path)
        assertEquals("psx", found.system)
        assertEquals(listOf("Game (Disc 1).cue", "Game (Disc 1).bin", "Game (Disc 2).cue", "Game (Disc 2).bin").map { "/sd/PSX/$it" }, found.parts)
    }

    @Test fun aSheetNamingFilesElsewhereIsLeftAlone() {
        val found = identify("/sd/Download", mapOf("Game.cue" to "FILE \"../Game.bin\" BINARY", "Other.gba" to ""))
        assertEquals(listOf("/sd/Download/Other.gba"), found.map { it.path })
    }

    @Test fun zipsByWhatIsInside() {
        val found = identify(
            "/sd/Download", mapOf("a.zip" to "", "fw.zip" to "", "b.zip" to "", "c.zip" to "", "README.md" to ""),
            mapOf("a.zip" to listOf("Game.nes", "readme.txt"), "fw.zip" to listOf("x.nca"), "b.zip" to listOf("readme.txt"), "c.zip" to listOf("scripts/", "scripts/a.sh", "Game.gba")),
        )
        assertEquals(mapOf("/sd/Download/a.zip" to "nes"), found.associate { it.path to it.system })
    }

    @Test fun dosGamesAreDoszOrZipsHoldingAProgram() {
        val found = identify(
            "/sd/Download", mapOf("Doom.dosz" to "", "Keen.zip" to "", "Win.zip" to "", "Mixed.zip" to "", "Data.zip" to "", "KEEN4E.EXE" to ""),
            mapOf(
                "Keen.zip" to listOf("KEEN4E.EXE", "EGAGRAPH.CK4", "readme.txt"),
                "Win.zip" to listOf("setup.exe", "x.nca"),
                "Mixed.zip" to listOf("GAME.EXE", "Zelda.gba"),
                "Data.zip" to listOf("level.dat"),
            ),
        )
        // A loose program is not a game: nothing says which files go with it.
        assertEquals(mapOf("/sd/Download/Doom.dosz" to "dos", "/sd/Download/Keen.zip" to "dos"), found.associate { it.path to it.system })
    }

    @Test fun dosNamesAFolderOnlyAsItsWholeName() {
        assertEquals("dos", Organizer.systemOf("DOS"))
        assertEquals("dos", Organizer.systemOf("MS-DOS"))
        assertEquals("dos", Organizer.systemOf("DOSBox"))
        assertEquals("dos", Organizer.systemOf("DOS Games"))
        assertEquals("scummvm", Organizer.systemOf("ScummVM"))
        assertNull(Organizer.systemOf("Jogos dos anos 90"))
        assertEquals("dos", identify("/sd/DOS", mapOf("Prince.zip" to ""), mapOf("Prince.zip" to listOf("PRINCE.DAT"))).single().system)
    }

    @Test fun gameFoldersByWhatTheyHold() {
        assertEquals("scummvm", Organizer.gameFolder(listOf("sky.scummvm", "sky.dnr", "sky.dsk")))
        assertNull(Organizer.gameFolder(listOf("sky.dnr", "sky.dsk")))
        assertEquals("wiiu", Organizer.gameFolder(listOf("code", "Content", "meta")))
        assertEquals("ps3", Organizer.gameFolder(listOf("PS3_GAME", "PS3_DISC.SFB")))
        assertNull(Organizer.gameFolder(listOf("code")))
    }

    @Test fun planPutsGamesUnderTheirConsoleAndMakesM3u() {
        val found = listOf(
            Found("/sd/Download/Zelda.gba", system = "gba"),
            Found("/sd/Download/FF7 (USA) (Disc 1).cue", listOf("/sd/Download/FF7 (USA) (Disc 1).bin"), "psx"),
            Found("/sd/Download/FF7 (USA) (Disc 2).chd", system = "psx"),
            Found("/sd/Download/Unknown.iso", system = null, candidates = listOf("ps2")),
            Found("/sd/Download/WW [Game]", system = "wiiu"),
        )
        val plan = Organizer.plan(found, "/sd/ROMs")
        assertEquals(
            listOf(
                Step("/sd/Download/FF7 (USA) (Disc 1).cue", "/sd/ROMs/psx/FF7 (USA).m3u/FF7 (USA) (Disc 1).cue"),
                Step("/sd/Download/FF7 (USA) (Disc 1).bin", "/sd/ROMs/psx/FF7 (USA).m3u/FF7 (USA) (Disc 1).bin"),
                Step("/sd/Download/FF7 (USA) (Disc 2).chd", "/sd/ROMs/psx/FF7 (USA).m3u/FF7 (USA) (Disc 2).chd"),
                Step("/sd/Download/Zelda.gba", "/sd/ROMs/gba/Zelda.gba"),
                Step("/sd/Download/WW [Game]", "/sd/ROMs/wiiu/WW [Game]"),
            ),
            plan.steps,
        )
        assertEquals(mapOf("/sd/ROMs/psx/FF7 (USA).m3u/FF7 (USA).m3u" to listOf("FF7 (USA) (Disc 1).cue", "FF7 (USA) (Disc 2).chd")), plan.playlists)
    }

    /** A file whose first bytes hold [text] at [at]. */
    private fun header(at: Int, text: String) = ByteArray(Organizer.HEAD).also { text.toByteArray(Charsets.ISO_8859_1).copyInto(it, at) }

    @Test fun megaDriveIsKnownByItsHeader() {
        val heads = mapOf(
            "Sonic.md" to header(0x100, "SEGA MEGA DRIVE "),
            "Streets of Rage.bin" to header(0x100, "SEGA GENESIS    "),
            "Shinobi.bin" to header(0x100, " SEGA MEGA DRIVE"),
            "Knuckles Chaotix.bin" to header(0x100, "SEGA 32X        "),
            "Sonic CD.bin" to header(0x10, "SEGADISCSYSTEM  "),
            "README.md" to "# Notes\nnothing here\n".toByteArray(),
            "Track 02.bin" to ByteArray(Organizer.HEAD),
        )
        val found = Organizer.identify("/sd/Download", heads.keys.toList(), { null }, { null }) { heads[it] }.associate { it.path.substringAfterLast('/') to it.system }
        assertEquals("megadrive", found["Sonic.md"])
        assertEquals("megadrive", found["Streets of Rage.bin"])
        assertEquals("megadrive", found["Shinobi.bin"])
        assertEquals("sega32x", found["Knuckles Chaotix.bin"])
        assertEquals("segacd", found["Sonic CD.bin"])
        // Markdown stays; a .bin with no header stays unless its folder says the console.
        assertEquals(setOf("Sonic.md", "Streets of Rage.bin", "Shinobi.bin", "Knuckles Chaotix.bin", "Sonic CD.bin"), found.keys)
        assertEquals("atari2600", Organizer.identify("/sd/Games/Atari 2600", listOf("Pitfall.bin"), { null }, { null }) { ByteArray(Organizer.HEAD) }.single().system)
        assertNull(Organizer.headerSystem(ByteArray(16)))
    }

    @Test fun aZipHoldingOneMdIsMegaDrive() {
        val found = identify("/sd/Download", mapOf("Sonic.zip" to "", "docs.zip" to ""), mapOf("Sonic.zip" to listOf("Sonic (USA).md"), "docs.zip" to listOf("a.txt", "b.pdf")))
        assertEquals(listOf("/sd/Download/Sonic.zip" to "megadrive"), found.map { it.path to it.system })
    }
}
