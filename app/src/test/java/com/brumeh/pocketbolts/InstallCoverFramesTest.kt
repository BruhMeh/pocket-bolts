package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.InstallCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InstallCoverFramesTest {
    // Unit tests run in the module folder (app/).
    private val assets = File("src/main/assets")

    @Test fun everyFrameIsBundledAndEveryBundledScreenshotIsShown() {
        InstallCover.FRAMES.forEach { assertTrue(it.asset, File(assets, it.asset).isFile) }
        val bundled = File(assets, "preview/screens").listFiles().orEmpty().map { "preview/screens/${it.name}" }.toSet()
        assertEquals(bundled, InstallCover.FRAMES.filter { !it.pixelArt }.map { it.asset }.toSet())
    }

    @Test fun everyScreenshotIsCreditedInNoticeAndAbout() {
        val notice = File("../NOTICE").readText()
        for (f in InstallCover.FRAMES.filter { !it.pixelArt }) {
            val credit = f.credit!!
            assertTrue(credit, credit in notice)
            assertTrue(credit, credit in InstallCover.credits)
            // Title, author, licence and link.
            assertTrue(credit, Regex("""^.+ \(.+\): .+\. .+\. https://\S+$""").matches(credit))
        }
        assertTrue("Copyright (c) 2024 tibonev" in notice && "Copyright (c) 2024 Logan Campbell" in notice)
    }

    @Test fun screenshotsStayUnderAMegabyte() {
        val size = File(assets, "preview/screens").listFiles().orEmpty().sumOf { it.length() }
        assertTrue("$size bytes", size < 1_000_000)
    }

    @Test fun fourshadeFramesComeFirstThenTheHomebrewOnes() {
        assertEquals(5_000L, InstallCover.FRAME_MS)
        assertEquals(listOf("preview/forty.png", "preview/ramrush.png", "preview/nightshift.png"), InstallCover.FRAMES.take(3).map { it.asset })
        assertTrue(InstallCover.FRAMES.drop(3).none { it.pixelArt })
    }
}
