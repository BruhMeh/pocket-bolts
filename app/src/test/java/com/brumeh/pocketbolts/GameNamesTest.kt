package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.GameName
import com.brumeh.pocketbolts.folders.GameNames
import com.brumeh.pocketbolts.folders.NameTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32

class GameNamesTest {
    private fun crc(b: ByteArray) = CRC32().apply { update(b) }.value.toInt()
    private fun hex(b: ByteArray) = "%08x".format(crc(b))
    private fun rom(size: Int, seed: Int) = ByteArray(size) { (it * 31 + seed).toByte() }

    @Test fun readsNoIntroNames() {
        val zelda = GameName("Legend of Zelda, The - A Link to the Past (USA)")
        assertEquals("Legend of Zelda, The - A Link to the Past", zelda.title)
        assertEquals(0, zelda.regionRank)
        assertTrue(zelda.english)
        val pokemon = GameName("Pokemon - Red Version (USA, Europe) (SGB Enhanced)")
        assertEquals(listOf("USA", "Europe"), pokemon.regions)
        assertEquals(0, pokemon.regionRank)
        assertEquals(0, GameName("Tetris (World) (Rev 1)").regionRank)
        val terranigma = GameName("Terranigma (Europe) (En,De,Es,It)")
        assertEquals(1, terranigma.regionRank)
        assertEquals(listOf("En", "De", "Es", "It"), terranigma.languages)
        assertTrue(terranigma.english)
        assertEquals(2, GameName("Tenchi Souzou (Japan)").regionRank)
        assertFalse(GameName("Tenchi Souzou (Japan)").english)
        assertEquals("single countries rank as anything else", 3, GameName("Terranigma (Germany)").regionRank)
        assertEquals("title before a bracket tag", "Game", GameName("Game [b] (USA)").title)
    }

    @Test fun revisionsCompareHighestFirst() {
        fun rev(n: String) = GameName(n).revision
        assertEquals(emptyList<Int>(), rev("Street Fighter II (USA)"))
        assertEquals(listOf(1), rev("Street Fighter II (USA) (Rev 1)"))
        assertEquals(listOf(2), rev("Game (Japan) (Rev B)"))
        assertEquals(listOf(1), rev("Game (Japan) (REV-A)"))
        assertEquals(listOf(1, 1), rev("Game (Europe) (v1.1)"))
        val sorted = listOf("G (USA) (v1.1)", "G (USA)", "G (USA) (Rev 2)", "G (USA) (v1.0)").map(::rev).sortedWith(GameName::compareRevisions)
        assertEquals(listOf(emptyList(), listOf(1, 0), listOf(1, 1), listOf(2)), sorted)
    }

    @Test fun flagsBelowRetailAndLeaveAlone() {
        assertTrue(GameName("Game (USA) (Beta)").belowRetail)
        assertTrue(GameName("Game (USA) (Proto 2)").belowRetail)
        assertTrue(GameName("Game (World) (Demo)").belowRetail)
        assertTrue(GameName("Mega Man (USA) (Virtual Console)").belowRetail)
        assertTrue(GameName("Contra (USA) (Castlevania Anniversary Collection)").belowRetail)
        assertFalse(GameName("Game (USA) (Rev 1)").belowRetail)
        assertTrue(GameName("Super Mario 14 (Asia) (Pirate)").leaveAlone)
        assertTrue(GameName("BLOX (World) (v1.1) (Aftermarket) (Unl)").leaveAlone)
        assertTrue(GameName("Game (USA) (Unl)").leaveAlone)
        assertFalse(GameName("Game (USA)").leaveAlone)
    }

    @Test fun tableLooksUpByCrcAndSizeWithGroups() {
        val table = NameTable(
            sequenceOf(
                "# header",
                "974523ff\t4194304\tTerranigma (Europe)\t",
                "3cc7fdf4\t4194304\tTenchi Souzou (Japan)\tTerranigma",
                "deadbeef\t1024\tSame Crc (USA)\t",
                "deadbeef\t2048\tSame Crc, Other Size (USA)\t",
            ),
        )
        assertEquals(4, table.size)
        val eu = table[0x974523ff.toInt(), 4194304]!!
        val jp = table[0x3cc7fdf4, 4194304]!!
        assertEquals("a group joins two titles", eu.groupKey, jp.groupKey)
        assertEquals("Same Crc, Other Size (USA)", table[0xdeadbeef.toInt(), 2048]!!.name)
        assertNull("size must match too", table[0x974523ff.toInt(), 1024])
        assertNull("unknown: left alone", table[0x12345678, 4194304])
    }

    private fun names(vararg rows: Pair<ByteArray, String>) = GameNames { path ->
        val system = path.removePrefix("names/").removeSuffix(".tsv")
        rows.filter { it.second.startsWith("$system:") }
            .joinToString("\n") { (b, n) -> "${hex(b)}\t${b.size}\t${n.substringAfter(':')}\t" }.byteInputStream()
    }

    @Test fun matchesFilesWithTheHeadersTheTablesLeaveOut() {
        val nes = rom(40976, 1)
        val fds = rom(65500, 2)
        val snes = rom(524288, 3)
        val z64 = byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40) + rom(4092, 4)
        val gb = rom(32768, 5)
        val names = names(nes to "nes:Nes Game (USA)", fds to "nes:Disk Game (Japan)", snes to "snes:Snes Game (USA)", z64 to "n64:N64 Game (USA)", gb to "gb:Gb Game (World)")
        fun id(system: String, b: ByteArray) = names.identify(system, b.size.toLong(), null) { b.inputStream() }?.name

        assertEquals("Gb Game (World)", id("gb", gb))
        assertEquals("Nes Game (USA)", id("nes", "NES\u001A".toByteArray() + ByteArray(12) + nes))
        assertEquals("Disk Game (Japan)", id("nes", "FDS\u001A".toByteArray() + ByteArray(12) + fds))
        assertEquals("Snes Game (USA)", id("snes", ByteArray(512) + snes))
        val n64 = z64.toList().chunked(4).flatMap { it.reversed() }.toByteArray()
        assertEquals("N64 Game (USA)", id("n64", n64))
        // A zip's directory gives the CRC: no read on a hit.
        assertEquals("Gb Game (World)", names.identify("gb", gb.size.toLong(), crc(gb)) { error("read") }?.name)
        assertNull("a hack of a known game", id("gb", gb.copyOf().also { it[100] = 0 }))
        assertNull("no table for disc systems", id("psx", gb))
    }

    @Test fun everyBundledTableLoadsWithItsSources() {
        val dir = File("src/main/assets/names")
        val systems = dir.list()!!.map { it.removeSuffix(".tsv") }.toSet()
        assertEquals(setOf("nes", "snes", "gb", "gbc", "gba", "n64", "nds", "virtualboy", "megadrive", "mastersystem", "gamegear", "sega32x", "pcengine", "atari2600", "atarilynx", "ngp", "wonderswan"), systems)
        val names = GameNames { File(dir.parentFile, it).takeIf { f -> f.isFile }?.inputStream() }
        for (s in systems) {
            val head = File(dir, "$s.tsv").useLines { it.takeWhile { l -> l.startsWith("#") }.joinToString("\n") }
            assertTrue("$s: sources and licence in the header", "libretro-database" in head && "CC BY-SA 4.0" in head && "Retool" in head)
            assertTrue("$s loads", names.table(s)!!.size > 50)
        }
        assertEquals("Tetris (World) (Rev 1)", names.lookup("gb", 0x46df91ad, 32768)?.name)
        val tenchi = names.lookup("snes", 0x3cc7fdf4, 4194304)!!
        assertEquals("a regional retitle is the same game", GameName("Terranigma (Europe)").groupKey, tenchi.groupKey)
    }
}
