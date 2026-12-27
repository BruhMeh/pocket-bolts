package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.EmulatorsViewModel
import com.brumeh.pocketbolts.folders.Volume
import com.brumeh.pocketbolts.folders.questionPlace
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class KeptGamesFolderTest {
    private val volumes = listOf(Volume("Internal", "/storage/emulated/0", removable = false), Volume("SD", "/storage/1A2B-3C4D", removable = true))
    private fun place(p: String) = questionPlace(p, volumes) { "SD card · $it" }

    @Test fun placesReadAsInTheFoldersQuestion() {
        assertEquals("Games", place("/storage/emulated/0/Games"))
        assertEquals("SD card · Games", place("/storage/1A2B-3C4D/Games"))
        assertEquals("SD card · Games/PS2", place("/storage/1A2B-3C4D/Games/PS2"))
        assertEquals("/mnt/other/Games", place("/mnt/other/Games"))
    }

    @Test fun aReasonInBracketsLosesOnlyItsOwnFullStop() {
        assertEquals("Turn it off in Settings", EmulatorsViewModel.inBrackets("Turn it off in Settings."))
        assertEquals("no 'Next' in ARMSX2", EmulatorsViewModel.inBrackets("no 'Next' in ARMSX2"))
        assertEquals("v1.2", EmulatorsViewModel.inBrackets("v1.2. "))
    }

    @Test fun theArmsx2NoticeIsShort() {
        val want = mapOf(
            "values" to "Your choice in ARMSX2. Bolts goes on after you answer.",
            "values-pt-rBR" to "A escolha no ARMSX2 é sua. O Bolts continua depois da resposta.",
            "values-es" to "La elección en ARMSX2 es tuya. Bolts sigue después de tu respuesta.",
        )
        for ((dir, text) in want) {
            val xml = File("src/main/res/$dir/strings.xml").readText()
            assertEquals(dir, text, Regex("""<string name="emu_guided_your_choice">(.*?)</string>""").find(xml)!!.groupValues[1])
        }
    }

    @Test fun aKeptFolderInsideTheLibraryMovesWithIt() {
        val f = com.brumeh.pocketbolts.folders.Folders.under("/storage/emulated/0")
        assertEquals(true, f.leaves("/storage/emulated/0/Games"))
        assertEquals(true, f.leaves("/storage/emulated/0/ROMs2"))
        assertEquals(false, f.leaves("/storage/emulated/0/ROMs"))
        assertEquals(false, f.leaves("/storage/emulated/0/ROMs/gba/"))
    }
}
