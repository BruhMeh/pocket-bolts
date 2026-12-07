package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.bios.EmuFileKind
import com.brumeh.pocketbolts.bios.EmulatorFiles
import com.brumeh.pocketbolts.emulators.Standalone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorFilesTest {
    private val k1 = "d7b00402659ba2abd2cb0db27fa2b656"
    private val k2 = "805e6285cd487de0faffaa65a6985e17"

    @Test fun wiiUKeysAreMergedWithoutDuplicates() {
        assertTrue(EmulatorFiles.isWiiUKeys("$k1 # Game\n"))
        assertFalse(EmulatorFiles.isWiiUKeys("[Core]\nkey = 1\n"))
        val have = "$k1 # A\n"
        assertEquals("$k1 # A\n${k2.uppercase()} # B\n", EmulatorFiles.mergeKeys(have, "${k1.uppercase()} # dup\n${k2.uppercase()} # B\n"))
        assertEquals(have, EmulatorFiles.mergeKeys(have, "$k1\n"))
        assertEquals("$k2\n", EmulatorFiles.mergeKeys("", "$k2\n"))
    }

    @Test fun targetsAreWhereEachEmulatorReads() {
        assertEquals("/storage/emulated/0/Android/data/dev.eden.eden_emulator/files/keys/prod.keys", EmulatorFiles.target(EmuFileKind.SWITCH_PROD_KEYS, Standalone.EDEN, "prod.keys"))
        assertEquals("/storage/emulated/0/Android/data/info.cemu.cemu/files/keys.txt", EmulatorFiles.target(EmuFileKind.WIIU_KEYS, Standalone.CEMU, "keys (1).txt"))
        assertEquals("/storage/emulated/0/Android/data/com.nanodata.armsx/files/bios/scph5501.bin", EmulatorFiles.target(EmuFileKind.PS1_BIOS, Standalone.ARMSX1, "scph5501.bin"))
    }
}
