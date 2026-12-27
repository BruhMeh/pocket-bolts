package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.FrontendCores
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EsdeGamelistTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    private val file = File(dir, "gamelist.xml")
    private val copy = File(dir, "gamelist.xml.before-pocketbolts")

    @After fun clean() { dir.deleteRecursively() }

    private val games = """<?xml version="1.0"?>
<gameList>
	<folder>
		<path>./Hacks</path>
		<name>Hacks &amp; Translations</name>
	</folder>
	<game>
		<path>./Zelda.sfc</path>
		<name>Zelda &amp; Link</name>
		<favorite>true</favorite>
		<playcount>12</playcount>
		<lastplayed>20261201T203000</lastplayed>
		<hidden>false</hidden>
	</game>
</gameList>
"""

    private fun label(l: String) = FrontendCores.writeGamelist(file) { FrontendCores.withLabel(it, l) }
    private fun unlabel() = FrontendCores.writeGamelist(file) { it?.let(FrontendCores::withoutLabel) }

    @Test fun onlyTheBlockChangesAndTakingItOutGivesTheFileBack() {
        for (original in listOf(games, games.replace("\n", "\r\n"), games.substringAfter("?>\n"), "<?xml version=\"1.0\"?>\n<gameList />\n")) {
            file.writeText(original)
            copy.delete()
            label("Snes9x - Current")
            val written = file.readText()
            assertTrue("<label>Snes9x - Current</label>" in written)
            assertEquals("every other byte the same", original, FrontendCores.withoutLabel(written))
            unlabel()
            assertEquals("the label out again", original, file.readText())
        }
    }

    @Test fun aMissingFileIsMadeWithNoCopy() {
        label("Snes9x - Current")
        assertTrue("<gameList />" in file.readText())
        assertFalse(copy.exists())
    }

    @Test fun oneCopyFromBeforeTheFirstChangeNeverReplaced() {
        file.writeText(games)
        label("Snes9x - Current")
        label("bsnes")
        unlabel()
        assertEquals(games, copy.readText())
        assertEquals(listOf("gamelist.xml", "gamelist.xml.before-pocketbolts"), dir.list()!!.sorted())
    }

    @Test fun aLabelFromAnEarlierVersionIsCopiedAsItIsBeforeTheNextChange() {
        val earlier = FrontendCores.withLabel(games, "Snes9x - Current")
        file.writeText(earlier)
        label("bsnes")
        assertEquals(earlier, copy.readText())
    }

    @Test fun nothingUnreadableIsEverWritten() {
        // The original can't be read as ES-DE reads it: left alone, with no copy.
        val broken = games.replace("</gameList>", "")
        file.writeText(broken)
        label("bsnes")
        assertEquals(broken, file.readText())
        assertFalse(copy.exists())
        // The new text would not read: the person's file stays.
        file.writeText(games)
        FrontendCores.writeGamelist(file) { "$it<oops" }
        assertEquals(games, file.readText())
        // The write itself fails part way: the person's file stays.
        runCatching { FrontendCores.writeGamelist(file, move = { _, _ -> false }) { FrontendCores.withLabel(it, "bsnes") } }
        assertEquals(games, file.readText())
    }
}
