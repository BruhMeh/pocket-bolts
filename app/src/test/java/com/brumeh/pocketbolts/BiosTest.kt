package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.bios.Bios
import com.brumeh.pocketbolts.bios.BiosState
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

    @Test fun anyPs2DumpInItsFolderCounts() {
        val known = Bios.parse("""rom ( name "pcsx2/bios/ps2-0230a-20080220.bin" size 4194304 crc 286897C2 md5 21038400dc633070a78ad53090c53017 sha1 0 )""")
        // In BIOS/ps2 under any name: in place.
        val found = mapOf("21038400dc633070a78ad53090c53017" to listOf("/sdcard/BIOS/ps2/SCPH-70012_BIOS_V12_USA_200.BIN"))
        val ps2 = Bios.check(known, found, "/sdcard/BIOS").first { it.need.system == "ps2" }
        assertEquals(BiosState.OK, ps2.state)
        // Elsewhere (the old pcsx2/bios): copied into ps2/ under its own name.
        val old = Bios.check(known, mapOf("21038400dc633070a78ad53090c53017" to listOf("/sdcard/BIOS/pcsx2/bios/ps2-0230a-20080220.bin")), "/sdcard/BIOS").first { it.need.system == "ps2" }
        assertEquals(BiosState.FOUND_ELSEWHERE, old.state)
        assertEquals("ps2/ps2-0230a-20080220.bin", old.file)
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
