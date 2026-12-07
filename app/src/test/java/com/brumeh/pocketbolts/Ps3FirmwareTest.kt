package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Ps3Firmware
import org.junit.Assert.assertEquals
import org.junit.Test

class Ps3FirmwareTest {
    // Sony's US list as served on 2026-12-07 (4.93).
    private val list = """
        # US
        Dest=84;CompatibleSystemSoftwareVersion=4.9300-;
        Dest=84;IncrementalUpdateVersion=00010b72-00010b72;ImageVersion=00010b94;SystemSoftwareVersion=4.9300;CDN=http://dus01.ps3.update.playstation.net/update/ps3/image/us/2026_0318_a2b60b6ac1d2e49e230144345616927c/PS3PATCH.PUP;CDN_Timeout=30;
        Dest=84;ImageVersion=00010b94;SystemSoftwareVersion=4.9300;CDN=http://dus01.ps3.update.playstation.net/update/ps3/image/us/2026_0318_a2b60b6ac1d2e49e230144345616927c/PS3UPDAT.PUP;CDN_Timeout=30;
    """.trimIndent()

    @Test fun fullImageNotThePatch() {
        assertEquals(
            "http://dus01.ps3.update.playstation.net/update/ps3/image/us/2026_0318_a2b60b6ac1d2e49e230144345616927c/PS3UPDAT.PUP",
            Ps3Firmware.imageUrl(list),
        )
        assertEquals(null, Ps3Firmware.imageUrl("<html>maintenance</html>"))
    }

    @Test fun pupHeader() {
        assertEquals(true, Ps3Firmware.isPup(byteArrayOf(0x53, 0x43, 0x45, 0x55, 0x46, 0, 0)))
        assertEquals(false, Ps3Firmware.isPup("<html".toByteArray()))
        assertEquals(false, Ps3Firmware.isPup(ByteArray(2)))
    }

    @Test fun spaceNeededCoversTheFileAndAMargin() {
        assertEquals(true, Ps3Firmware.needs(null) > Ps3Firmware.APPROX_SIZE)
        assertEquals(true, Ps3Firmware.needs(300_000_000) > 300_000_000)
    }

    @Test fun downloadsAskForTheFilesOwnBytes() {
        val conn = com.brumeh.pocketbolts.shell.Apk.connection("http://dus01.ps3.update.playstation.net/PS3UPDAT.PUP", "HEAD")
        assertEquals("identity", conn.getRequestProperty("Accept-Encoding"))
        assertEquals("HEAD", conn.requestMethod)
        fun length(n: Long, enc: String?) = com.brumeh.pocketbolts.shell.Apk.length(n, enc)
        assertEquals(206_197_916L, length(206_197_916L, null))
        assertEquals(206_197_916L, length(206_197_916L, "identity"))
        // A gzip answer's length is the compressed body's (Akamai's HEAD said 20): unknown, not the file's.
        assertEquals(null, length(20L, "gzip"))
        assertEquals(null, length(-1L, null))
    }
}
