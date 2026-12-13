package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Follow
import com.brumeh.pocketbolts.folders.FollowDirs
import com.brumeh.pocketbolts.folders.GameName
import com.brumeh.pocketbolts.folders.RenameLog
import com.brumeh.pocketbolts.folders.Renamer
import com.brumeh.pocketbolts.folders.TextKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RenamerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val root by lazy { tmp.newFolder("sd") }
    private val vol get() = root.invariantSeparatorsPath
    private fun f(rel: String, text: String = "x") = File(root, rel).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun has(rel: String) = File(root, rel).exists()
    private val dirs get() = FollowDirs(
        saves = "$vol/Saves", states = "$vol/States", config = "$vol/RetroArch/config", remaps = "$vol/RetroArch/config/remaps",
        cheats = "$vol/RetroArch/cheats", playlists = "$vol/RetroArch/playlists", thumbnails = "$vol/RetroArch/thumbnails",
        esde = "$vol/ES-DE", esdeRoms = "$vol/ROMs",
    )

    @Test fun newNamesKeepTheExtensionAndDropIllegalCharacters() {
        assertEquals("Super Mario World (USA).sfc", Renamer.target("smw.sfc", GameName("Super Mario World (USA)")))
        assertEquals("Super Mario World (USA).smc", Renamer.target("smw.smc", GameName("Super Mario World (USA)")))
        assertEquals("Mario Kart DS (USA, Australia) (En,Fr,De,Es,It).zip", Renamer.target("mkds.zip", GameName("Mario Kart DS (USA, Australia) (En,Fr,De,Es,It)")))
        assertEquals("Ys - Ancient (Japan).gb", Renamer.target("ys.gb", GameName("Ys - Ancient (Japan)")))
        assertEquals("What- (USA).gb", Renamer.target("w.gb", GameName("What? (USA)")))
        assertEquals("A-B (USA).gb", Renamer.target("w.gb", GameName("A:B (USA)")))
        assertEquals("Game_ One_.png", Renamer.thumbnail("Game: One?") + ".png")
    }

    private val playlist get() = "$vol/RetroArch/playlists/Nintendo - Super Nintendo Entertainment System.lpl"

    private fun snesSetup() {
        f("ROMs/snes/smw.sfc", "ROM")
        f("ROMs/snes/smw.ips")
        f("Saves/snes/Snes9x/smw.srm", "SAVE")
        f("Saves/snes/Snes9x/smw2.srm", "OTHER GAME")
        f("States/snes/Snes9x/smw.state1")
        f("States/snes/Snes9x/smw.state1.png")
        f("States/snes/Snes9x/smw.state.auto")
        f("States/snes/Snes9x/smw.v2.state")
        f("RetroArch/config/Snes9x/smw.opt")
        f("RetroArch/config/remaps/Snes9x/smw.rmp")
        f("RetroArch/config/remaps/Snes9x/8BitDo/smw.rmp")
        f("RetroArch/cheats/Snes9x/smw.cht")
        f("RetroArch/playlists/logs/Snes9x/smw.lrtl")
        f("RetroArch/thumbnails/Nintendo - Super Nintendo Entertainment System/Named_Boxarts/smw.png")
        File(playlist).apply { parentFile!!.mkdirs() }.writeText(
            """{"version":"1.5","items":[{"path":"$vol/ROMs/snes/smw.sfc","label":"smw","core_name":"Snes9x","db_name":"Nintendo - Super Nintendo Entertainment System.lpl"},{"path":"$vol/ROMs/snes/other.sfc","label":"other"}]}""",
        )
        f("ES-DE/gamelists/snes/gamelist.xml", "<gameList><game><path>./smw.sfc</path><favorite>true</favorite></game></gameList>")
        f("ES-DE/downloaded_media/snes/covers/smw.png")
        f("ES-DE/collections/custom-Favs.cfg", "%ROMPATH%/snes/smw.sfc\n%ROMPATH%/snes/other.sfc\n")
    }

    @Test fun everythingThatFollowsTakesTheNewNameAndComesBack() {
        snesSetup()
        val rom = "$vol/ROMs/snes/smw.sfc"
        val plan = Renamer.plan(rom, "Super Mario World (USA).sfc", dirs)
        assertNull(plan.taken)
        assertEquals(1, plan.count(Follow.SAVE))
        assertEquals("state1, its png and auto; not smw.v2.state", 3, plan.count(Follow.STATE))
        assertEquals("opt, two remaps, cheats", 4, plan.count(Follow.SETTING))
        assertEquals(1, plan.count(Follow.PLAYLIST))
        assertEquals(listOf(TextKind.PLAYLIST, TextKind.GAMELIST, TextKind.COLLECTION), plan.rewrites.map { it.kind })

        val log = RenameLog(vol)
        assertEquals(Renamer.Outcome.DONE, Renamer.run(plan, log.backups))
        log.add(RenameLog.Entry(rom, plan.rom.to))
        val m = "Super Mario World (USA)"
        for (rel in listOf("ROMs/snes/$m.sfc", "ROMs/snes/$m.ips", "Saves/snes/Snes9x/$m.srm", "States/snes/Snes9x/$m.state1", "States/snes/Snes9x/$m.state1.png",
            "States/snes/Snes9x/$m.state.auto", "RetroArch/config/Snes9x/$m.opt", "RetroArch/config/remaps/Snes9x/$m.rmp", "RetroArch/config/remaps/Snes9x/8BitDo/$m.rmp",
            "RetroArch/cheats/Snes9x/$m.cht", "RetroArch/playlists/logs/Snes9x/$m.lrtl", "RetroArch/thumbnails/Nintendo - Super Nintendo Entertainment System/Named_Boxarts/$m.png",
            "ES-DE/downloaded_media/snes/covers/$m.png")) assertTrue(rel, has(rel))
        assertFalse(has("ROMs/snes/smw.sfc"))
        assertTrue("another game's save stays", has("Saves/snes/Snes9x/smw2.srm"))
        assertTrue("exact names only", has("States/snes/Snes9x/smw.v2.state"))
        val entries = Renamer.playlistEntries(File(playlist).readText())
        assertEquals("$vol/ROMs/snes/$m.sfc" to m, entries[0].first to entries[0].second)
        assertEquals("other" , entries[1].second)
        assertTrue(File(root, "ES-DE/gamelists/snes/gamelist.xml").readText().contains("<path>./$m.sfc</path><favorite>true</favorite>"))
        assertEquals("%ROMPATH%/snes/$m.sfc\n%ROMPATH%/snes/other.sfc\n", File(root, "ES-DE/collections/custom-Favs.cfg").readText())
        assertEquals("one backup per rewritten text file", 3, log.backups.listFiles()!!.size)

        // A state made after the rename comes back with the game.
        f("States/snes/Snes9x/$m.state2")
        assertEquals(1 to 0, log.putBack(dirs))
        for (rel in listOf("ROMs/snes/smw.sfc", "Saves/snes/Snes9x/smw.srm", "States/snes/Snes9x/smw.state2", "RetroArch/config/remaps/Snes9x/8BitDo/smw.rmp",
            "RetroArch/thumbnails/Nintendo - Super Nintendo Entertainment System/Named_Boxarts/smw.png", "ES-DE/downloaded_media/snes/covers/smw.png")) assertTrue(rel, has(rel))
        assertEquals("$vol/ROMs/snes/smw.sfc", Renamer.playlistEntries(File(playlist).readText())[0].first)
        assertTrue(File(root, "ES-DE/gamelists/snes/gamelist.xml").readText().contains("<path>./smw.sfc</path>"))
        assertTrue(log.entries().isEmpty())
    }

    @Test fun aTakenNameSkipsTheWholeGame() {
        snesSetup()
        f("States/snes/Snes9x/Super Mario World (USA).state1", "SOMEONE ELSE'S")
        val plan = Renamer.plan("$vol/ROMs/snes/smw.sfc", "Super Mario World (USA).sfc", dirs)
        assertEquals("Super Mario World (USA).state1", plan.taken)
        assertEquals(Renamer.Outcome.TAKEN, Renamer.run(plan, File(root, "b")))
        assertTrue(has("ROMs/snes/smw.sfc"))
        assertTrue(has("Saves/snes/Snes9x/smw.srm"))
        assertEquals("SOMEONE ELSE'S", File(root, "States/snes/Snes9x/Super Mario World (USA).state1").readText())
    }

    @Test fun aSaveAnotherRomStillUsesIsCopied() {
        f("ROMs/gb/game.gb")
        f("ROMs/gb/game.gbc")
        f("Saves/gb/Gambatte/game.srm", "SAVE")
        val plan = Renamer.plan("$vol/ROMs/gb/game.gb", "Tetris (World).gb", dirs, shared = true)
        assertTrue(plan.follows.all { it.copy })
        assertEquals(Renamer.Outcome.DONE, Renamer.run(plan, File(root, "b")))
        assertTrue(has("ROMs/gb/game.gbc"))
        assertEquals("SAVE", File(root, "Saves/gb/Gambatte/game.srm").readText())
        assertEquals("SAVE", File(root, "Saves/gb/Gambatte/Tetris (World).srm").readText())
        // Putting the name back leaves the copy where the shared save is.
        val log = RenameLog(vol)
        log.add(RenameLog.Entry("$vol/ROMs/gb/game.gb", plan.rom.to, shared = true))
        assertEquals(1 to 0, log.putBack(dirs))
        assertTrue(has("ROMs/gb/game.gb"))
        assertTrue(has("Saves/gb/Gambatte/game.srm"))
    }

    @Test fun dsSavesAndStatesBesideTheRomFollow() {
        f("ROMs/nds/pkm.nds")
        f("ROMs/nds/pkm.sav")
        f("ROMs/nds/pkm.nds.dsv")
        f("ROMs/nds/pkm_1.dss")
        f("ROMs/nds/pkm.ml2")
        f("ROMs/nds/pkm.opts")
        f("ROMs/nds/pkm2.sav")
        val plan = Renamer.plan("$vol/ROMs/nds/pkm.nds", "Pokemon - Platinum Version (USA).nds", dirs)
        assertEquals(Renamer.Outcome.DONE, Renamer.run(plan, File(root, "b")))
        val m = "Pokemon - Platinum Version (USA)"
        for (rel in listOf("$m.nds", "$m.sav", "$m.nds.dsv", "${m}_1.dss", "$m.ml2", "$m.opts", "pkm2.sav")) assertTrue(rel, has("ROMs/nds/$rel"))
    }

    @Test fun aCaseOnlyRenameGoesThroughATemporaryName() {
        f("ROMs/snes/super mario world (usa).sfc", "ROM")
        val plan = Renamer.plan("$vol/ROMs/snes/super mario world (usa).sfc", "Super Mario World (USA).sfc", dirs)
        assertNull("its own file is not taken", plan.taken)
        assertEquals(Renamer.Outcome.DONE, Renamer.run(plan, File(root, "b")))
        assertEquals(listOf("Super Mario World (USA).sfc"), File(root, "ROMs/snes").list()!!.toList())
    }

    @Test fun historyInPlaylistSubfoldersIsRewritten() {
        f("ROMs/gb/t.gb")
        val history = File(root, "RetroArch/playlists/builtin/content_history.lpl").apply { parentFile!!.mkdirs() }
        history.writeText("""{"items":[{"path":"$vol/ROMs/gb/t.gb","label":"t"}]}""")
        val plan = Renamer.plan("$vol/ROMs/gb/t.gb", "Tetris (World).gb", dirs)
        assertEquals(listOf(history.invariantSeparatorsPath), plan.rewrites.map { it.file })
        assertEquals(Renamer.Outcome.DONE, Renamer.run(plan, File(root, "b")))
        assertEquals("$vol/ROMs/gb/Tetris (World).gb", Renamer.playlistEntries(history.readText())[0].first)
    }

    @Test fun sharedFilesCountOnce() {
        f("ROMs/nds/Game.nds")
        f("ROMs/nds/Game.zip")
        f("ROMs/nds/Game.sav")
        File(root, "RetroArch/playlists/DS.lpl").apply { parentFile!!.mkdirs() }
            .writeText("""{"items":[{"path":"$vol/ROMs/nds/Game.nds","label":"Game"},{"path":"$vol/ROMs/nds/Game.zip","label":"Game"}]}""")
        val plans = listOf(
            Renamer.plan("$vol/ROMs/nds/Game.nds", "Game (USA).nds", dirs, shared = true),
            Renamer.plan("$vol/ROMs/nds/Game.zip", "Game (USA).zip", dirs, shared = true),
        )
        val c = com.brumeh.pocketbolts.folders.followCounts(plans)
        assertEquals("the save both ROMs share", 1, c[Follow.SAVE])
        assertEquals("one playlist with both games", 1, c[Follow.PLAYLIST])
    }

    @Test fun playlistPathsKeepTheirInnerFile() {
        val text = """{"items":[{"path":"/r/pack.zip#inner.sfc","label":"Inner Label"}]}"""
        val out = Renamer.rewrite(text, TextKind.PLAYLIST, "/r/pack.zip", "/r/Game (USA).zip", "pack", "Game (USA)")
        assertEquals("/r/Game (USA).zip#inner.sfc" to "Inner Label", Renamer.playlistEntries(out)[0].let { it.first to it.second })
        assertEquals("unchanged when nothing matches", text, Renamer.rewrite(text, TextKind.PLAYLIST, "/r/other.zip", "/r/x.zip"))
    }
}
