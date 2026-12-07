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

    @Test fun gameFoldersByWhatTheyHold() {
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
}
