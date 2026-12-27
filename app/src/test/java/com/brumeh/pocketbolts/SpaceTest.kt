package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpaceTest {
    private val mb = 1L shl 20

    @Test fun theReserveIsOnlyForInstalls() {
        // A plain file (a BIOS-folder pack on a full SD card): its size only.
        assertEquals(0L, Space.missing(40 * mb, 50 * mb))
        assertEquals(1L, Space.missing(100 * mb, 100 * mb - 1))
        // An APK or a core: the reserve too.
        assertEquals(0L, Space.missing(100 * mb, 100 * mb + Space.RESERVE, reserve = true))
        assertEquals(1L, Space.missing(100 * mb, 100 * mb + Space.RESERVE - 1, reserve = true))
    }

    @Test fun freeSpaceThatCannotBeReadGoesOn() {
        // statvfs failed: usable and total read 0; nothing is refused that works today.
        assertEquals(0L, Space.missing(500 * mb, 0, reserve = true, total = 0))
    }

    @Test fun ensureStopsBeforeAnythingIsWrittenAndSaysHowMuch() {
        val dir = Files.createTempDirectory("space").toFile()
        Space.ensure(java.io.File(dir, "not/made/yet"), 1)
        val e = runCatching { Space.ensure(dir, Long.MAX_VALUE / 4) }.exceptionOrNull()
        assertTrue(e is NotEnoughSpace && e.missing > 0)
        // Not an IOException: download { } does not turn it into a network failure.
        assertTrue(runCatching { download { Space.ensure(dir, Long.MAX_VALUE / 4) } }.exceptionOrNull() is NotEnoughSpace)
        assertEquals(R.string.err_space_missing, Failure.of(e!!).title)
        dir.deleteRecursively()
    }

    @Test fun unzippedSizeComesFromTheZipsDirectoryAndCountsOnlyWhatIsNew() {
        val zip = Files.createTempFile("pack", ".zip").toFile()
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("a/")); z.closeEntry()
            z.putNextEntry(ZipEntry("a/one.bin")); z.write(ByteArray(3000)); z.closeEntry()
            z.putNextEntry(ZipEntry("a/two.bin")); z.write(ByteArray(1000)); z.closeEntry()
            z.putNextEntry(ZipEntry("__MACOSX/x")); z.write(ByteArray(500)); z.closeEntry()
        }
        assertEquals(4500L, Space.unzipped(zip))
        val dest = Files.createTempDirectory("dest").toFile()
        val into = { n: String -> if ("__MACOSX" in n) null else java.io.File(dest, n) }
        assertEquals(4000L, Space.unzipped(zip, into))
        // Unpacked once already: a second time over it needs nothing; a smaller old file counts the difference.
        java.io.File(dest, "a").mkdirs()
        java.io.File(dest, "a/one.bin").writeBytes(ByteArray(3000))
        java.io.File(dest, "a/two.bin").writeBytes(ByteArray(400))
        assertEquals(600L, Space.unzipped(zip, into))
        zip.delete(); dest.deleteRecursively()
    }

    @Test fun sizesReadRoundedUp() {
        val was = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.US)
        try {
            assertEquals("1 MB", Space.text(1))
            assertEquals("320 MB", Space.text(320 * mb))
            assertEquals("1.5 GB", Space.text((1.41 * (1L shl 30)).toLong()))
        } finally {
            java.util.Locale.setDefault(was)
        }
    }
}
