package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.Frames
import com.brumeh.pocketbolts.retroarch.Marks
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** Black lens: drawn around the handhelds' picture, black margin, two lines and a light; Black TV for the rest. */
class LensFramesTest {
    private val dir = kotlin.io.path.createTempDirectory().toFile()
    @After fun clean() { dir.deleteRecursively() }

    /** Screen and picture: wide, DMG, 960x640, GBA on the DMG, a taller screen. */
    private val cases = listOf(
        intArrayOf(2560, 1440, 1600, 1440), intArrayOf(1240, 1080, 1120, 1008), intArrayOf(960, 640, 640, 576),
        intArrayOf(1240, 1080, 1200, 800), intArrayOf(1440, 1600, 1440, 1296),
    )
    private fun hole(c: IntArray) = Frames.Hole((c[0] - c[2]) / 2, (c[1] - c[3]) / 2, c[2], c[3], false, false)

    private fun render(style: Frames.Style, system: String, c: IntArray, strength: Frames.Strength = Frames.Strength.VISIBLE): IntArray {
        val (sw, sh) = c[0] to c[1]
        val paint = style.painter(system, null, hole(c), sw, sh, strength)
        val out = IntArray(sw * sh)
        val row = IntArray(sw)
        for (y in 0 until sh) { paint(y, row); row.copyInto(out, y * sw) }
        return out
    }
    private fun rgb(p: Int) = intArrayOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
    private val lineA = 0xFF000000.toInt() or (92 shl 16) or (70 shl 8) or 190
    private val lineB = 0xFF000000.toInt() or (176 shl 16) or (52 shl 8) or 120

    @Test fun thePictureIsNeverCoveredAndTheMarginStaysBlack() {
        for (c in cases) for (system in listOf("gb", "gbc", "gba")) {
            val px = render(Frames.Style.BLACK_LENS, system, c)
            val h = hole(c)
            var margin = 0; var black = 0; var lit = 0
            for (y in 0 until c[1]) for (x in 0 until c[0]) {
                val p = px[y * c[0] + x]
                val inside = x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h
                if (inside) { assertEquals("${c.toList()} $system: picture untouched at $x,$y", 0, p); continue }
                assertEquals("opaque margin", 0xFF, p ushr 24)
                margin++
                if (p and 0xFFFFFF == 0) black++ else lit++
            }
            assertTrue("${c.toList()}: almost all black", lit < 0.02 * c[0] * c[1])
            assertTrue("${c.toList()}: the margin stays black", black > 0.90 * margin)
        }
    }

    @Test fun twoLinesBesideOrAboveAndALightInItsSize() {
        for (c in cases) {
            val (sw, sh) = c[0] to c[1]
            val px = render(Frames.Style.BLACK_LENS, "gbc", c)
            val h = hole(c)
            val u = sh / 1080.0
            if (h.x >= 40 * u) {
                val row = (h.x + h.w until sw).map { px[(h.y + h.h / 2) * sw + it] }
                assertTrue("${c.toList()}: both lines beside the picture", lineA in row && lineB in row)
                assertEquals("each line ${Math.max(2, Math.round(4 * u).toInt())} px", Math.max(2, Math.round(4 * u).toInt()), row.count { it == lineA })
                for (line in listOf(lineA, lineB)) {
                    val ys = px.indices.filter { px[it] == line }.map { it / sw }
                    assertEquals("${c.toList()}: a line as tall as the picture", h.y to h.y + h.h - 1, ys.min() to ys.max())
                }
            } else {
                val cy = h.y - (h.y * 0.45).toInt()
                val band = (cy - 12 * u.toInt() - 6..cy + 12 * u.toInt() + 6).flatMap { y -> (0 until sw).map { px[y * sw + it] } }
                assertTrue("${c.toList()}: both lines above the picture", lineA in band && lineB in band)
                assertEquals("${c.toList()}: a line up to the picture's right edge", h.x + h.w - 1, px.indices.filter { px[it] == lineA }.maxOf { it % sw })
            }
            // The light: its brightest red pixel, a dot of 9 to 18 px (at 1080 high), and nothing lit past 4 x the dot.
            val reds = px.indices.filter { rgb(px[it]).let { (r, g, b) -> r > 200 && g < 120 && b < 120 } }
            assertTrue("${c.toList()}: a red light", reds.isNotEmpty())
            assertTrue("${c.toList()}: the dot is at full red", reds.any { px[it] shr 16 and 0xFF == 255 })
            assertTrue("${c.toList()}: its centre stays warmer than white", px.none { it and 0xFF >= 200 && it != lineA })
            val cx = reds.map { it % sw }.average(); val cyL = reds.map { it / sw }.average()
            val dot = reds.map { it % sw }.let { it.max() - it.min() + 1 }
            assertTrue("${c.toList()}: dot $dot px", dot >= 9 * u - 2 && dot <= 18 * u + 2)
            val stray = px.indices.filter { px[it] and 0xFFFFFF != 0 && px[it] != lineA && px[it] != lineB && px[it] != 0 }
                .count { hypot(it % sw - cx, it / sw - cyL) > 4 * 18 * u + 2 }
            assertEquals("${c.toList()}: the glow ends near the light", 0, stray)
        }
    }

    @Test fun theLightKeepsItsBrightness() {
        // 1240x1080: the light is at 30, 338 and 12 px wide.
        val px = render(Frames.Style.BLACK_LENS, "gbc", cases[1])
        assertTrue("the dot's edge", rgb(px[338 * 1240 + 34]).let { (r, g, b) -> r == 255 && g in 76..100 && b in 60..90 })
        assertTrue("the glow, one dot from the centre", rgb(px[338 * 1240 + 42])[0] in 57..61)
    }

    @Test fun theOtherSystemsGetBlackTv() {
        val c = intArrayOf(1240, 1080, 1120, 840)
        assertTrue(render(Frames.Style.BLACK_LENS, "snes", c).contentEquals(render(Frames.Style.BLACK_TV, "snes", c)))
        assertEquals("black_tv", Frames.Style.BLACK_LENS.id("snes", null))
        assertEquals("lens", Frames.Style.BLACK_LENS.id("gb", null))
        assertEquals("lens", Frames.Style.BLACK_LENS.id("gba", null))
    }

    @Test fun oledStrengthChangesNothing() {
        val c = cases[1]
        assertTrue(render(Frames.Style.BLACK_LENS, "gb", c, Frames.Strength.DISCREET).contentEquals(render(Frames.Style.BLACK_LENS, "gb", c, Frames.Strength.VISIBLE)))
    }

    @Test fun offAfterTheLensRemovesOnlyOurFiles() {
        val config = File(dir, "config").apply { mkdirs() }
        val theirs = File(config, "Gambatte/My Game.cfg").apply { parentFile.mkdirs(); writeText("input_overlay = \"/mine.cfg\"\n") }
        val r = Frames.apply(config, Frames.Style.BLACK_LENS, Frames.Strength.VISIBLE, Aspect.FIT, true, 1240, 1080, { f, _, _, _ -> f.writeText("png") })
        assertTrue("some systems framed", r.framed.isNotEmpty())
        assertTrue("the handhelds' lens drawn", Frames.overlayDir(config).listFiles().orEmpty().any { it.name.startsWith("lens-") })
        Frames.off(config)
        assertFalse(Frames.overlayDir(config).exists())
        val ours = config.walkTopDown().filter { it.isFile && Marks.ours(it.readText()) && "input_overlay" in it.readText() }.toList()
        assertEquals(emptyList<File>(), ours)
        assertEquals("input_overlay = \"/mine.cfg\"\n", theirs.readText())
    }
}
