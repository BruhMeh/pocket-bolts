package com.brumeh.retrosetup

import com.brumeh.retrosetup.bios.Bios
import com.brumeh.retrosetup.bios.BiosState
import org.junit.Assert.assertEquals
import org.junit.Test

class BiosTest {
    private val dat = """
        game (
        	comment "Sony - PlayStation"
        	rom ( name scph5501.bin size 524288 crc 8D8CB7E4 md5 490F666E1AFB15B7362B406ED1CEA246 sha1 0555c6fae8906f3f09baf5988f00e55f88e9f30b )
        	comment "Sega - Dreamcast"
        	rom ( name "dc/dc_boot.bin" size 2097152 crc 89F2B1A1 md5 e10c53c2f8b90bab96ead2d368858623 sha1 8951d1bb219ab2ff8583033d2119c899cc81f18c )
        )
    """.trimIndent()

    @Test fun parsesQuotedAndBareNames() {
        val k = Bios.parse(dat)
        assertEquals(listOf("scph5501.bin", "dc/dc_boot.bin"), k.map { it.name })
        assertEquals("490f666e1afb15b7362b406ed1cea246", k[0].md5)
        assertEquals(2097152L, k[1].size)
    }

    @Test fun statusByMd5WhereverTheFileIs() {
        val known = Bios.parse(dat)
        val found = mapOf(
            "490f666e1afb15b7362b406ed1cea246" to listOf("/sdcard/Download/PSX BIOS (USA).bin"),
            "e10c53c2f8b90bab96ead2d368858623" to listOf("/sdcard/BIOS/dc/dc_boot.bin"),
        )
        val s = Bios.check(known, found, "/sdcard/BIOS").associateBy { it.need.system }
        assertEquals(BiosState.FOUND_ELSEWHERE, s["psx"]!!.state)
        assertEquals("scph5501.bin", s["psx"]!!.file)
        assertEquals("/sdcard/Download/PSX BIOS (USA).bin", s["psx"]!!.source)
        assertEquals(BiosState.OK, s["dreamcast"]!!.state)
        assertEquals(BiosState.MISSING, s["segacd"]!!.state)
    }
}
