package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Organizer
import com.brumeh.pocketbolts.folders.RomMover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RomMoverTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun movesAsPlannedAndUndoesIt() {
        val root = tmp.newFolder("sd")
        fun file(rel: String, text: String = "x") = File(root, rel).apply { parentFile!!.mkdirs(); writeText(text) }
        file("Download/Zelda.gba")
        file("Download/Game (Disc 1).cue", "FILE \"Game (Disc 1).bin\" BINARY")
        file("Download/Game (Disc 1).bin")
        file("Download/Game (Disc 2).cue", "FILE \"Game (Disc 2).bin\" BINARY")
        file("Download/Game (Disc 2).bin")
        file("PSX/Kept.cue", "FILE \"Kept.bin\" BINARY")
        file("PSX/Kept.bin")
        file("ROMs/gba/Zelda.gba", "already here")
        file("ROMs/gba/Other.gba")

        val mover = RomMover(File(tmp.root, "log.json"))
        val roms = "${root.invariantSeparatorsPath}/ROMs"
        val scan = mover.scan(listOf(root.path), setOf(roms), includeConsoleFolders = false)
        assertEquals(listOf("${root.invariantSeparatorsPath}/PSX"), scan.consoleFolders)
        // Cue sets of a shared extension: the user picks PS1.
        val found = scan.found.map { if (it.system == null) it.copy(system = "psx") else it }
        val result = mover.run(Organizer.plan(found, roms), copy = false) { _, _, _ -> }

        assertEquals(RomMover.Result(done = 4, existed = 1, failed = 0), result)
        assertEquals("already here", File(roms, "gba/Zelda.gba").readText())
        assertTrue(File(root, "Download/Zelda.gba").exists())
        assertTrue(File(roms, "psx/Game.m3u/Game (Disc 2).bin").exists())
        assertEquals("Game (Disc 1).cue\nGame (Disc 2).cue\n", File(roms, "psx/Game.m3u/Game.m3u").readText())
        assertTrue(File(root, "PSX/Kept.bin").exists())

        assertEquals(RomMover.Undone(4, copies = false), mover.undo { _, _, _ -> })
        assertTrue(File(root, "Download/Game (Disc 1).bin").exists())
        assertFalse(File(roms, "psx").exists())
        assertFalse(mover.canUndo())
    }

    @Test fun copyLeavesTheOriginals() {
        val root = tmp.newFolder("int")
        File(root, "Download").mkdirs()
        File(root, "Download/Mario.sfc").writeText("rom")
        val mover = RomMover(File(tmp.root, "log2.json"))
        val roms = "${root.invariantSeparatorsPath}/ROMs"
        mover.run(Organizer.plan(mover.scan(listOf(root.path), emptySet(), false).found, roms), copy = true) { _, _, _ -> }
        assertTrue(File(root, "Download/Mario.sfc").exists())
        assertEquals("rom", File(roms, "snes/Mario.sfc").readText())
        assertEquals(RomMover.Undone(1, copies = true), mover.undo { _, _, _ -> })
        assertFalse(File(roms, "snes/Mario.sfc").exists())
        assertTrue(File(root, "Download/Mario.sfc").exists())
    }

    @Test fun failedFilesAreNamed() {
        val root = tmp.newFolder("gone")
        File(root, "Download").mkdirs()
        File(root, "Download/Mario.sfc").writeText("rom")
        val mover = RomMover(File(tmp.root, "log3.json"))
        val plan = Organizer.plan(mover.scan(listOf(root.path), emptySet(), false).found, "${root.invariantSeparatorsPath}/ROMs")
        // Gone between the scan and the run: that step fails.
        File(root, "Download/Mario.sfc").delete()
        val r = mover.run(plan, copy = false) { _, _, _ -> }
        assertEquals(RomMover.Result(done = 0, existed = 0, failed = 1, failedNames = listOf("Mario.sfc")), r)
        assertEquals("Mario.sfc", r.failedList())
        assertEquals("a, b, c +2", RomMover.Result(0, 0, 5, listOf("a", "b", "c", "d", "e")).failedList())
    }

    @Test fun aGameFolderNamedAfterAConsoleIsStillOneGame() {
        val root = tmp.newFolder("sd")
        fun file(rel: String, text: String = "x") = File(root, rel).apply { parentFile!!.mkdirs(); writeText(text) }
        file("Download/Monkey Island (ScummVM)/monkey.scummvm", "monkey")
        file("Download/Monkey Island (ScummVM)/MONKEY.000")
        file("Download/Demon's Souls (PS3)/PS3_GAME/PARAM.SFO")
        file("Download/Demon's Souls (PS3)/PS3_GAME/USRDIR/EBOOT.BIN")
        file("Download/SNES/Mario.sfc")
        val base = root.invariantSeparatorsPath
        val scan = RomMover(File(tmp.root, "log.json")).scan(listOf("$base/Download"), emptySet(), includeConsoleFolders = false)
        assertEquals(
            setOf("$base/Download/Monkey Island (ScummVM)" to "scummvm", "$base/Download/Demon's Souls (PS3)" to "ps3"),
            scan.found.map { it.path to it.system }.toSet(),
        )
        // A folder named after a console that is not one game stays a console folder.
        assertEquals(listOf("$base/Download/SNES"), scan.consoleFolders)
    }

    @Test fun aPickedFolderThatIsOneGameMovesWhole() {
        val root = tmp.newFolder("sd")
        fun file(rel: String, text: String = "x") = File(root, rel).apply { parentFile!!.mkdirs(); writeText(text) }
        file("Download/Demon's Souls/PS3_GAME/PARAM.SFO")
        file("Download/Demon's Souls/PS3_GAME/USRDIR/EBOOT.BIN")
        file("Download/FF7.m3u/FF7.m3u", "FF7 (Disc 1).cue\nFF7 (Disc 2).cue\n")
        file("Download/FF7.m3u/FF7 (Disc 1).cue", "FILE \"FF7 (Disc 1).bin\" BINARY")
        file("Download/FF7.m3u/FF7 (Disc 1).bin")
        file("Download/FF7.m3u/FF7 (Disc 2).cue", "FILE \"FF7 (Disc 2).bin\" BINARY")
        file("Download/FF7.m3u/FF7 (Disc 2).bin")
        val mover = RomMover(File(tmp.root, "log.json"))
        val base = root.invariantSeparatorsPath

        val ps3 = mover.scan(listOf("$base/Download/Demon's Souls"), emptySet(), includeConsoleFolders = false).found
        assertEquals(listOf("$base/Download/Demon's Souls" to "ps3"), ps3.map { it.path to it.system })
        val m3u = mover.scan(listOf("$base/Download/FF7.m3u"), emptySet(), includeConsoleFolders = false).found
        assertEquals(listOf("$base/Download/FF7.m3u"), m3u.map { it.path })

        val roms = "$base/ROMs"
        mover.run(Organizer.plan(ps3, roms), copy = false) { _, _, _ -> }
        assertTrue(File(roms, "ps3/Demon's Souls/PS3_GAME/USRDIR/EBOOT.BIN").exists())
        assertFalse(File(root, "Download/Demon's Souls").exists())
    }
}
