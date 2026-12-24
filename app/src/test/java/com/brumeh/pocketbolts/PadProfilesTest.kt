package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.PadProfiles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PadProfilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun pad(name: String, vendor: String, mark: Boolean = false) =
        (if (mark) Marks.MARK + "\n" else "") + "input_device = \"$name\"\ninput_vendor_id = \"$vendor\"\ninput_product_id = \"1\"\n"

    private val ours = mapOf("AYANEO Pad.cfg" to pad("AYANEO Pad", "100", mark = true))

    @Test fun aPersonsProfilesAreKeptAndOursFitsItsPad() {
        val dir = tmp.newFolder("android")
        // Saved from RetroArch's menu: one for another pad, one for the handheld's own pad under another name.
        val other = File(dir, "My 8BitDo.cfg").apply { writeText(pad("8BitDo", "200") + "input_a_btn = \"97\"\n") }
        val otherBytes = other.readBytes()
        val same = File(dir, "My AYANEO.cfg").apply { writeText(pad("AYANEO Pad", "100") + "input_b_btn = \"96\"\n") }
        val sameBytes = same.readBytes()
        // Our older profile for the pad, under the old file name: gives way.
        File(dir, "Old AYANEO.cfg").writeText(pad("AYANEO Pad", "100", mark = true))
        // An official profile already there (maybe edited) stays; a missing one is added; one for our pad is left out.
        val stock = File(dir, "Xbox.cfg").apply { writeText(pad("Xbox", "300") + "# edited\n") }
        val official = mapOf("Xbox.cfg" to pad("Xbox", "300"), "DualShock.cfg" to pad("DualShock", "400"), "AYANEO stock.cfg" to pad("AYANEO Pad", "100"))

        PadProfiles.install(dir, official, ours)

        assertArrayEquals(otherBytes, other.readBytes())
        assertFalse(same.exists())
        assertArrayEquals(sameBytes, File(dir, "My AYANEO.cfg" + Marks.KEEP).readBytes())
        assertEquals(ours.values.single(), File(dir, "AYANEO Pad.cfg").readText())
        assertFalse(File(dir, "Old AYANEO.cfg").exists())
        assertEquals(pad("Xbox", "300") + "# edited\n", stock.readText())
        assertTrue(File(dir, "DualShock.cfg").isFile)
        assertFalse(File(dir, "AYANEO stock.cfg").exists())
        assertFalse(dir.listFiles()!!.any { Marks.isTemp(it.name) })

        // A second run: no new copy, the same files.
        val before = dir.listFiles()!!.map { it.name to it.readText() }.toSet()
        PadProfiles.install(dir, official, ours)
        assertEquals(before, dir.listFiles()!!.map { it.name to it.readText() }.toSet())
    }

    @Test fun aPersonsFileUnderOurNameGoesAside() {
        val dir = tmp.newFolder("android2")
        val theirs = File(dir, "AYANEO Pad.cfg").apply { writeText(pad("AYANEO Pad", "100") + "# mine\n") }
        val bytes = theirs.readBytes()
        PadProfiles.install(dir, emptyMap(), ours)
        assertArrayEquals(bytes, File(dir, "AYANEO Pad.cfg" + Marks.KEEP).readBytes())
        assertEquals(ours.values.single(), theirs.readText())
        // Ours there now: the next run replaces it without a copy.
        PadProfiles.install(dir, emptyMap(), ours)
        assertEquals(listOf("AYANEO Pad.cfg", "AYANEO Pad.cfg" + Marks.KEEP), dir.listFiles()!!.map { it.name }.sorted())
    }

    @Test fun officialProfilesNeverCompeteWithOneAlreadyThere() {
        val dir = tmp.newFolder("android3")
        // Ours for the other controller mode, saved earlier, and a person's profile under its own name.
        val mode = File(dir, "AYANEO Xbox mode.cfg").apply { writeText(pad("Xbox mode", "500", mark = true)) }
        val mine = File(dir, "My 8BitDo.cfg").apply { writeText(pad("My pad", "200")) }
        PadProfiles.install(dir, mapOf("Xbox 360.cfg" to pad("Xbox 360", "500"), "8BitDo.cfg" to pad("8BitDo", "200"), "DualShock.cfg" to pad("DualShock", "400")), ours)
        assertTrue(mode.isFile && mine.isFile)
        assertEquals(listOf("AYANEO Pad.cfg", "AYANEO Xbox mode.cfg", "DualShock.cfg", "My 8BitDo.cfg"), dir.listFiles()!!.map { it.name }.sorted())
    }
}
