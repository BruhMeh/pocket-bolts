package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.EmulatorsViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Ps2BiosCheckTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stopsOnlyOnAnEmptyOrMissingFolder() {
        val ps2 = File(tmp.root, "ps2")
        assertEquals("missing", true, EmulatorsViewModel.noFiles(ps2))
        ps2.mkdirs()
        assertEquals("empty", true, EmulatorsViewModel.noFiles(ps2))
        File(ps2, "scph39001.bin").writeBytes(ByteArray(16))
        assertEquals("one file", false, EmulatorsViewModel.noFiles(ps2))
    }
}
