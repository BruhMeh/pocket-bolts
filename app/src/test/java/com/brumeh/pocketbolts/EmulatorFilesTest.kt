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

    @Test fun keysAreFoundDeepInABiosFolderOnly() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        fun file(rel: String) = java.io.File(root, rel).apply { parentFile!!.mkdirs(); writeText("x") }
        val base = root.path
        // 4 deep inside BIOS (seen on the MICRO 2): found.
        file("BIOS/QA-copied/switch/prod.keys")
        assertEquals("$base/BIOS/QA-copied/switch/prod.keys".replace('/', java.io.File.separatorChar), EmulatorFiles.find(listOf(base))[EmuFileKind.SWITCH_PROD_KEYS])
        // As deep elsewhere: not looked at (a whole SD card of game folders would be walked).
        file("Games/a/b/title.keys")
        file("Games/a/title.keys2")
        assertEquals(null, EmulatorFiles.find(listOf(base))[EmuFileKind.SWITCH_TITLE_KEYS])
        file("Games/a/title.keys")
        assertTrue(EmulatorFiles.find(listOf(base))[EmuFileKind.SWITCH_TITLE_KEYS]!!.endsWith("title.keys"))
        // Android/ and hidden folders stay skipped, also under BIOS depth rules.
        file("Android/data/x/PS3UPDAT.PUP")
        file(".hidden/PS3UPDAT.PUP")
        assertEquals(null, EmulatorFiles.find(listOf(base))[EmuFileKind.PS3_FIRMWARE])
        root.deleteRecursively()
    }
}
