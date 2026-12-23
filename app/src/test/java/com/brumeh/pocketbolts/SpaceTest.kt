package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpaceTest {
    private val mb = 1L shl 20

    @Test fun missingCountsTheReserve() {
        assertEquals(0L, Space.missing(100 * mb, 100 * mb + Space.RESERVE))
        assertEquals(1L, Space.missing(100 * mb, 100 * mb + Space.RESERVE - 1))
        assertEquals(Space.RESERVE, Space.missing(0, 0))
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

    @Test fun unzippedSizeComesFromTheZipsDirectory() {
        val zip = Files.createTempFile("pack", ".zip").toFile()
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("a/")); z.closeEntry()
            z.putNextEntry(ZipEntry("a/one.bin")); z.write(ByteArray(3000)); z.closeEntry()
            z.putNextEntry(ZipEntry("__MACOSX/x")); z.write(ByteArray(500)); z.closeEntry()
        }
        assertEquals(3500L, Space.unzipped(zip))
        assertEquals(3000L, Space.unzipped(zip) { "__MACOSX" !in it })
        zip.delete()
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
