package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.Copy
import com.brumeh.pocketbolts.folders.Duplicates
import com.brumeh.pocketbolts.folders.GameName
import com.brumeh.pocketbolts.folders.GameNames
import com.brumeh.pocketbolts.folders.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OneVersionTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun copy(file: String, system: String = "snes", save: Boolean = false) = Copy("/r/$system/$file", listOf(Part("/r/$system/$file", 1, 0)), system, save)
    private fun v(name: String, group: String = "", system: String = "snes", save: Boolean = false) = copy("$name.sfc", system, save) to GameName(name, group)

    /** Which name stays among [names] (all the same game). */
    private fun stays(vararg names: String): String = Duplicates.regionGroups(names.map { v(it, group = "Game") }).single().let { it.names[it.stays].name }

    @Test fun americanFirstThenEuropeThenJapan() {
        assertEquals("Game (USA)", stays("Game (Japan)", "Game (Europe)", "Game (USA)"))
        assertEquals("World counts as American", "Game (World)", stays("Game (Europe)", "Game (World)"))
        assertEquals("a list with USA counts", "Game (USA, Europe)", stays("Game (Japan)", "Game (USA, Europe)"))
        assertEquals("Game (Europe)", stays("Game (Japan)", "Game (Europe)", "Game (Germany)"))
        assertEquals("Game (Japan)", stays("Game (Germany)", "Game (Japan)"))
    }

    @Test fun latestRevisionRetailAndEnglish() {
        assertEquals("Game (USA) (Rev 2)", stays("Game (USA)", "Game (USA) (Rev 2)", "Game (USA) (Rev 1)"))
        assertEquals("Game (USA) (v1.1)", stays("Game (USA) (v1.0)", "Game (USA) (v1.1)"))
        // A retail release beats a beta even from another region.
        assertEquals("Game (Europe)", stays("Game (USA) (Beta)", "Game (Europe)"))
        assertEquals("Game (USA)", stays("Game (USA) (Proto)", "Game (USA)", "Game (USA) (Demo)"))
        assertEquals("Game (Europe) (En,Fr)", stays("Game (Europe) (Fr,De)", "Game (Europe) (En,Fr)"))
    }

    @Test fun groupsJoinRetitlesAndLeaveOthersAlone() {
        val groups = Duplicates.regionGroups(listOf(
            v("Terranigma (Europe)"), v("Tenchi Souzou (Japan)", group = "Terranigma"),
            v("Lone Game (USA)"),
            v("Super Game (USA)"), v("Super Game (Asia) (Pirate)"),
            v("Tetris (World)", system = "gb"), v("Tetris (Japan)", system = "nes"),
        ))
        assertEquals("only Terranigma: a lone game, a pirate beside a retail one and two consoles make no group", 1, groups.size)
        val t = groups.single()
        assertEquals("Terranigma (Europe)", t.names[t.stays].name)
        assertEquals("Terranigma", t.game)
        assertTrue("no American release: the card says so", t.noAmerican)
        assertEquals(listOf("/r/snes/Tenchi Souzou (Japan).sfc"), t.going.map { it.path })
        assertFalse(Duplicates.regionGroups(listOf(v("Game (USA)", "Game"), v("Game (Japan)", "Game"))).single().noAmerican)
    }

    @Test fun aVersionThatWouldGoWithASaveKeepsAll() {
        val g = Duplicates.regionGroups(listOf(v("Game (USA)", "Game"), v("Game (Japan)", "Game", save = true))).single()
        assertTrue(g.keepAll && g.savesBoth)
        assertTrue("never zero versions, and nothing goes", g.going.isEmpty())
        // The save on the version that stays changes nothing.
        val h = Duplicates.regionGroups(listOf(v("Game (USA)", "Game", save = true), v("Game (Japan)", "Game"))).single()
        assertFalse(h.keepAll)
        assertEquals(1, h.going.size)
    }

    @Test fun recognizesCartridgesByChecksumOnly() {
        val rom = ByteArray(4096) { (it * 7).toByte() }
        val crc = "%08x".format(CRC32().apply { update(rom) }.value)
        val names = GameNames { p -> if (p == "names/snes.tsv") "$crc\t4096\tGame (USA)\t\n".byteInputStream() else null }
        val dir = tmp.newFolder("snes")
        val loose = File(dir, "anything.sfc").apply { writeBytes(rom) }
        val zip = File(dir, "z.zip").apply { ZipOutputStream(outputStream()).use { z -> z.putNextEntry(ZipEntry("x.sfc")); z.write(rom); z.closeEntry() } }
        val hack = File(dir, "hack.sfc").apply { writeBytes(rom.copyOf().also { it[0] = 1 }) }
        fun c(f: File, system: String = "snes") = Copy(f.invariantSeparatorsPath, listOf(Part(f.invariantSeparatorsPath, f.length(), 0)), system)
        assertEquals("Game (USA)", Duplicates.recognize(names, c(loose))?.name)
        assertEquals("a zip by its only entry", "Game (USA)", Duplicates.recognize(names, c(zip))?.name)
        assertNull("a hack is not recognized", Duplicates.recognize(names, c(hack)))
        assertNull("no table for disc systems", Duplicates.recognize(names, c(loose, "psx")))
    }
}
