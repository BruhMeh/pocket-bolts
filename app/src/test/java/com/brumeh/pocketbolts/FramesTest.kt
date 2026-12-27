package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceCatalog
import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.Frames
import com.brumeh.pocketbolts.looks.Frames.Strength
import com.brumeh.pocketbolts.looks.ScreenFit
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import java.io.File
import java.nio.file.Files
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

class FramesTest {
    /** The panels of the geometry table, landscape. */
    private val panels = listOf(2560 to 1440, 1920 to 1080, 1600 to 1440, 1280 to 960, 1240 to 1080, 960 to 720, 960 to 640, 1620 to 1080)

    @Test fun holeIsThePlacementRoundedInward() {
        var framed = 0
        for ((w, h) in panels) for ((s, libs) in Frames.cores) for (lib in libs) for (a in Aspect.entries) for (crop in listOf(true, false)) {
            val p = Frames.placement(s, a, w, h, crop, lib)
            val hole = Frames.hole(s, lib, a, crop, w, h)
            assertEquals("$s $lib $a $crop ${w}x$h", p != null && Frames.fits(p), hole != null)
            if (hole == null) continue
            framed++
            val left = (w - p!!.width * w) / 2
            val top = (h - p.height * h) / 2
            // The hole is inside the picture, less than a pixel short per side: never a line of black.
            assertTrue(hole.x >= left - 1e-6 && hole.y >= top - 1e-6)
            assertTrue(hole.x - left < 1 && hole.y - top < 1)
            assertEquals(w, 2 * hole.x + hole.w)
            assertEquals(h, 2 * hole.y + hole.h)
        }
        assertTrue(framed > 100)
        assertNull(Frames.hole("snes", "snes9x", Aspect.STRETCHED, true, 2560, 1440))
    }

    @Test fun holeMeetsThePicturesMeasuredOnDevices() {
        // Real sizes from RetroArch's statistics: the picture covers the hole, a pixel at most under the frame per side.
        fun fits(s: String, lib: String, w: Int, h: Int, pw: Int, ph: Int) =
            Frames.hole(s, lib, Aspect.FIT, true, w, h)!!.let { assertTrue("$s $lib $it", it.w in pw - 2..pw && it.h in ph - 2..ph) }
        fits("snes", "snes9x", 2560, 1440, 1792, 1344)
        fits("snes", "snes9x", 1240, 1080, 1196, 896)
        fits("megadrive", "genesis_plus_gx", 1240, 1080, 1172, 896)
        fits("gb", "gambatte", 1240, 1080, 1120, 1008)
        // PC Engine: the hole takes the core's whole 240-line window, not 224.
        fits("pcengine", "mednafen_pce_fast", 1240, 1080, 1168, 960)
        // PAM 1280x960: FCEUmm draws NES at its 8:7 pixel shape (1170, not 1195); Snes9x 1196.
        fits("nes", "fceumm", 1280, 960, 1170, 896)
        assertEquals(Frames.Hole(55, 32, 1170, 896, false, false), Frames.hole("nes", "fceumm", Aspect.FIT, true, 1280, 960))
        fits("snes", "snes9x", 1280, 960, 1196, 896)
        assertEquals(Frames.Hole(43, 32, 1194, 896, false, false), Frames.hole("snes", "snes9x", Aspect.FIT, true, 1280, 960))
        // PlayStation in PCSX ReARMed: 4:3 at full height, 1240x930 at 0,75 on the DMG (measured); Beetle PSX HW not yet.
        assertEquals(Frames.Hole(0, 75, 1240, 930, false, false), Frames.hole("psx", "pcsx_rearmed", Aspect.FIT, true, 1240, 1080))
        assertEquals(Frames.Hole(320, 0, 1920, 1440, false, false), Frames.hole("psx", "pcsx_rearmed", Aspect.FIT, true, 2560, 1440))
        // SwanStation draws the same 4:3 picture at full height (measured on the DMG).
        assertEquals(Frames.hole("psx", "pcsx_rearmed", Aspect.FIT, true, 1240, 1080), Frames.hole("psx", "swanstation", Aspect.FIT, true, 1240, 1080))
        assertNull(Frames.hole("psx", "mednafen_psx_hw", Aspect.FIT, true, 1240, 1080))
        // bsnes, 8:7 pixels: 1172x896 measured on the DMG with whole pixels.
        fits("snes", "bsnes", 1240, 1080, 1172, 896)
        // Mesen follows the crop: 224 lines (overscan 8 px top and bottom) or 240.
        assertEquals(896, Frames.hole("nes", "mesen", Aspect.FIT, true, 1240, 1080)!!.h)
        assertEquals(960, Frames.hole("nes", "mesen", Aspect.FIT, false, 1240, 1080)!!.h)
        assertEquals(mapOf("mesen_overscan_up" to "8px", "mesen_overscan_down" to "8px"), ScreenFit.cropOptions("mesen", true))
        assertEquals(960, Frames.hole("snes", "bsnes", Aspect.FIT, false, 1240, 1080)!!.h)
        // With whole pixels on RetroArch adds a viewport's x/y to its own centring: frames write none.
        assertTrue(Frames.KEYS.none { it.startsWith("custom_viewport") || it == "aspect_ratio_index" })
    }

    @Test fun onlyKnownCoresAndSystemsWithALookGetAFrame() {
        // 19 looks; Game Boy Color uses Game Boy's.
        assertEquals(20, Frames.looks.size)
        assertEquals(Frames.looks["gb"], Frames.looks["gbc"])
        assertTrue(Frames.cores.keys.all { it in Frames.looks })
        assertNull(Frames.hole("wonderswan", "mednafen_wswan", Aspect.FIT, true, 2560, 1440))
        assertNull(Frames.hole("atarilynx", "handy", Aspect.FIT, true, 2560, 1440))
        assertNull(Frames.hole("megadrive", "picodrive", Aspect.FIT, true, 2560, 1440))
        assertNull(Frames.hole("gb", "mgba", Aspect.FIT, true, 2560, 1440))
        assertNull(Frames.hole("mastersystem", "picodrive", Aspect.FIT, true, 2560, 1440))
        assertNull(Frames.hole("psx", "mednafen_psx_hw", Aspect.FIT, true, 2560, 1440))
        // No fit: Game Boy fills the VERT; GBA fills the MICRO 2.
        assertNull(Frames.hole("gb", "gambatte", Aspect.FIT, true, 1600, 1440))
        assertNull(Frames.hole("gba", "mgba", Aspect.FIT, true, 960, 640))
    }

    /** Draws a frame, checks nothing is drawn in the hole, returns (mean, max) luma of the frame and the picture. */
    private fun draw(look: String, st: Strength, w: Int, h: Int, hole: Frames.Hole) =
        draw(Frames.Painter(Frames.looks.getValue(look), st, w, h, hole)::row, w, h, hole)

    private fun draw(style: Frames.Style, st: Strength, w: Int, h: Int, hole: Frames.Hole) = draw(style.painter("snes", null, hole, w, h, st), w, h, hole)

    private fun draw(paint: (Int, IntArray) -> Unit, w: Int, h: Int, hole: Frames.Hole): Triple<Double, Int, IntArray> {
        val img = IntArray(w * h)
        val p = object { fun row(y: Int, out: IntArray) = paint(y, out) }
        val row = IntArray(w)
        var sum = 0.0
        var n = 0
        var max = 0
        for (y in 0 until h) {
            p.row(y, row)
            for (x in 0 until w) {
                val inside = x >= hole.x && x < hole.x + hole.w && y >= hole.y && y < hole.y + hole.h
                val c = row[x]
                assertEquals(if (inside) 0 else 255, c ushr 24)
                if (inside) { assertEquals(0, c); continue }
                val l = (0.299 * (c shr 16 and 255) + 0.587 * (c shr 8 and 255) + 0.114 * (c and 255)).toInt()
                sum += l; n++; max = maxOf(max, l)
            }
            row.copyInto(img, y * w)
        }
        return Triple(sum / n, max, img)
    }

    @Test fun everyLookDrawsNothingInsideTheHole() {
        for ((s, libs) in Frames.cores) for (st in Strength.entries) {
            val hole = Frames.hole(s, libs.first(), Aspect.FIT, true, 1620, 1080) ?: continue
            draw(s, st, 1620, 1080, hole)
        }
    }

    @Test fun brightnessStaysInTheProposalsLimits() {
        val out = File("build/frames-samples").apply { mkdirs() }
        val wide = Frames.hole("snes", "snes9x", Aspect.FIT, true, 2560, 1440)!!
        val dmg = Frames.hole("gb", "gambatte", Aspect.FIT, true, 1240, 1080)!!
        // 16:9: discreet means 31-33 and nothing above 56; more visible 65-67, brightest line 103.
        val (wideMean, wideMax, a) = draw("snes", Strength.DISCREET, 2560, 1440, wide)
        assertTrue("$wideMean", wideMean in 18.0..34.05); assertTrue("$wideMax", wideMax <= 60)
        val (vMean, vMax, b) = draw("snes", Strength.VISIBLE, 2560, 1440, wide)
        assertTrue("$vMean", vMean in 60.0..72.0); assertTrue("$vMax", vMax <= 110)
        // Thin borders: the dark well takes a larger share.
        val (dMean, dMax, c) = draw("gb", Strength.DISCREET, 1240, 1080, dmg)
        assertTrue("$dMean", dMean in 12.0..34.05); assertTrue("$dMax", dMax <= 60)
        val (dvMean, dvMax, d) = draw("gb", Strength.VISIBLE, 1240, 1080, dmg)
        assertTrue("$dvMean", dvMean in 40.0..72.0); assertTrue("$dvMax", dvMax <= 110)
        png(File(out, "2560x1440-snes-discreet.png"), 2560, 1440, a)
        png(File(out, "2560x1440-snes-visible.png"), 2560, 1440, b)
        png(File(out, "1240x1080-gb-discreet.png"), 1240, 1080, c)
        png(File(out, "1240x1080-gb-visible.png"), 1240, 1080, d)
        File(out, "luma.txt").writeText(
            "2560x1440 snes discreet mean %.1f max %d\n2560x1440 snes visible mean %.1f max %d\n1240x1080 gb discreet mean %.1f max %d\n1240x1080 gb visible mean %.1f max %d\n"
                .format(wideMean, wideMax, vMean, vMax, dMean, dMax, dvMean, dvMax),
        )
    }

    /** A plain RGBA PNG, for the sample pictures. */
    private fun png(file: File, w: Int, h: Int, argb: IntArray) {
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            for (y in 0 until h) {
                z.write(0)
                for (x in 0 until w) argb[y * w + x].let { c -> z.write(c shr 16 and 255); z.write(c shr 8 and 255); z.write(c and 255); z.write(c ushr 24) }
            }
        }
        val out = ByteArrayOutputStream()
        fun chunk(type: String, data: ByteArray) {
            val body = type.toByteArray() + data
            out.write(java.nio.ByteBuffer.allocate(4).putInt(data.size).array())
            out.write(body)
            out.write(java.nio.ByteBuffer.allocate(4).putInt(CRC32().apply { update(body) }.value.toInt()).array())
        }
        out.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(8).put(6).put(0).put(0).put(0).array())
        chunk("IDAT", raw.toByteArray())
        chunk("IEND", ByteArray(0))
        file.writeBytes(out.toByteArray())
    }

    /** The hole as the reference draws it: exactly the window, thin by the window's own share. */
    private fun window(w: Int, h: Int, pw: Int, ph: Int): Frames.Hole {
        val x = (w - pw) / 2
        val y = (h - ph) / 2
        val fx = x.toDouble() / w
        val fy = y.toDouble() / h
        return Frames.Hole(x, y, pw, ph, fx > 0 && fx < 0.03, fy > 0 && fy < 0.03)
    }

    private fun luma(c: Int) = 0.299 * (c shr 16 and 255) + 0.587 * (c shr 8 and 255) + 0.114 * (c and 255)

    @Test fun tvsKeepThePictureDarkAndStayInTheirBrightness() {
        val out = File("build/frames-samples").apply { mkdirs() }
        val cases = listOf(
            Triple("2560x1440-ps1", window(2560, 1440, 1920, 1440), Strength.VISIBLE),
            Triple("1240x1080-gbc", window(1240, 1080, 1120, 1008), Strength.DISCREET),
            Triple("1280x960-gbc", window(1280, 960, 960, 864), Strength.VISIBLE),
        )
        val lines = StringBuilder()
        for (style in listOf(Frames.Style.WOOD_TV, Frames.Style.BLACK_TV)) for ((name, hole, st) in cases) {
            val (w, h) = name.substringBefore('-').split('x').map(String::toInt)
            val (mean, max, img) = draw(style, st, w, h, hole)
            val u = h / 1080.0
            // Next to the picture: under 60 within 2 u, nothing over 90 within 4 u.
            for (y in 0 until h) for (x in 0 until w) {
                val d = Math.hypot(x + 0.5 - (x + 0.5).coerceIn(hole.x.toDouble(), (hole.x + hole.w).toDouble()), y + 0.5 - (y + 0.5).coerceIn(hole.y.toDouble(), (hole.y + hole.h).toDouble()))
                if (d > 0 && d <= 2 * u) assertTrue("$style $name band", luma(img[y * w + x]) < 60)
                if (d > 0 && d <= 4 * u) assertTrue("$style $name near", luma(img[y * w + x]) < 90)
            }
            val range = when {
                st == Strength.DISCREET -> 25.0..34.05
                style == Frames.Style.WOOD_TV -> 50.0..72.0
                else -> 40.0..56.0
            }
            assertTrue("$style $name mean $mean", mean in range)
            assertTrue("$style $name max $max", st == Strength.VISIBLE || max <= 110)
            val file = "$name-${style.name.lowercase()}-${if (st == Strength.DISCREET) "oled" else "lcd"}"
            png(File(out, "$file.png"), w, h, img)
            lines.append("%s mean %.1f max %d\n".format(file, mean, max))
        }
        File(out, "luma-tv.txt").writeText(lines.toString())
    }

    /** Next to the picture: under 60 within 2 u, nothing over 90 within 4 u. */
    private fun darkAtThePicture(what: String, img: IntArray, w: Int, h: Int, hole: Frames.Hole) {
        val u = h / 1080.0
        for (y in 0 until h) for (x in 0 until w) {
            val d = Math.hypot(x + 0.5 - (x + 0.5).coerceIn(hole.x.toDouble(), (hole.x + hole.w).toDouble()), y + 0.5 - (y + 0.5).coerceIn(hole.y.toDouble(), (hole.y + hole.h).toDouble()))
            if (d > 0 && d <= 2 * u) assertTrue("$what band", luma(img[y * w + x]) < 60)
            if (d > 0 && d <= 4 * u) assertTrue("$what near", luma(img[y * w + x]) < 90)
        }
    }

    @Test fun consolesKeepThePictureDarkAndStayInTheirBrightness() {
        val out = File("build/frames-samples").apply { mkdirs() }
        // Case, panel, picture, drawing, strength, the reference's mean luma (LCD; OLED is 34 for all).
        val cases = listOf(
            listOf("2560x1440-snes", 1792, 1344, "snes-us", 82.6), listOf("2560x1440-snes", 1792, 1344, "snes-sfc", 82.8),
            listOf("2560x1440-ps1", 1920, 1440, "psx", 115.2), listOf("2560x1440-gbc", 1600, 1440, "gb", 107.7),
            listOf("2560x1440-gbc", 1600, 1440, "gbc", 73.2), listOf("2560x1440-gba", 2160, 1440, "gba", 68.7),
            listOf("2560x1440-snes", 1792, 1344, "nes", 88.0), listOf("2560x1440-snes", 1792, 1344, "megadrive", 44.0),
            listOf("1240x1080-snes", 1195, 896, "snes-us", 0.0), listOf("1240x1080-snes", 1195, 896, "snes-sfc", 0.0),
            listOf("1240x1080-ps1", 1240, 930, "psx", 0.0), listOf("1240x1080-gbc", 1120, 1008, "gbc", 0.0),
            listOf("1240x1080-gbc", 1120, 1008, "gb", 0.0), listOf("1240x1080-gba", 1200, 800, "gba", 0.0),
            listOf("1240x1080-snes", 1195, 896, "nes", 0.0),
        )
        val lines = StringBuilder()
        for (case in cases) {
            val name = case[0] as String
            val key = case[3] as String
            val ref = case[4] as Double
            val (w, h) = name.substringBefore('-').split('x').map(String::toInt)
            val hole = window(w, h, case[1] as Int, case[2] as Int)
            val oled = ref == 0.0
            val (mean, max, img) = draw(com.brumeh.pocketbolts.looks.ConsolePainter(key, oled, w, h, hole)::row, w, h, hole)
            darkAtThePicture("$key $name", img, w, h, hole)
            if (oled) assertTrue("$key $name mean $mean max $max", mean in 22.0..34.05 && max <= 110)
            else assertTrue("$key $name mean $mean (reference $ref)", abs(mean - ref) <= 8)
            val file = "$name-console-$key-${if (oled) "oled" else "lcd"}"
            png(File(out, "$file.png"), w, h, img)
            lines.append("%s mean %.1f max %d\n".format(file, mean, max))
        }
        File(out, "luma-console.txt").writeText(lines.toString())
    }

    @Test fun theGbaLensRunsToTheSidesWhereTheyAreNarrow() {
        // PAM: 40 px beside the picture, under the lens bezel + 40 u: lens past the sides, light in its right strip.
        val hole = window(1280, 960, 1200, 800)
        val img = draw(com.brumeh.pocketbolts.looks.ConsolePainter("gba", false, 1280, 960, hole)::row, 1280, 960, hole).third
        for (y in listOf(100, 480, 860)) for (x in listOf(2, 1277)) assertTrue("no indigo shell at $x,$y", (img[y * 1280 + x] and 255) < 100)
        val light = (1240 until 1280).flatMap { x -> (300 until 360).map { y -> img[y * 1280 + x] shr 8 and 255 } }.max()
        assertTrue("light $light", light > 150)
        // 16:9 keeps its shell beside the lens.
        val wide = window(2560, 1440, 2160, 1440)
        val w = draw(com.brumeh.pocketbolts.looks.ConsolePainter("gba", false, 2560, 1440, wide)::row, 2560, 1440, wide).third
        assertTrue((w[720 * 2560 + 20] and 255) > 100)
    }

    @Test fun patternReachesIntoThinStrips() {
        // PAM NES: 32 px above and below. Wide sides faded the pattern out before 26 u; the strip now shows its lines.
        val hole = window(1280, 960, 1195, 896)
        val img = draw(Frames.Style.PATTERN.painter("nes", null, hole, 1280, 960, Strength.VISIBLE), 1280, 960, hole).third
        val top = (0 until 20).flatMap { y -> (hole.x until hole.x + hole.w).map { x -> luma(img[y * 1280 + x]) } }
        assertTrue("brightest in the strip ${top.max()}", top.max() > 90)
        // The well still darkens the rows at the picture.
        val edge = (hole.x until hole.x + hole.w).map { x -> luma(img[(hole.y - 1) * 1280 + x]) }
        assertTrue("at the picture ${edge.max()}", edge.max() < 60)
    }

    @Test fun aConsolesThinSideContinuesTheBarsWithNoStep() {
        val hole = window(1240, 1080, 1195, 896)
        for (key in listOf("snes-us", "snes-sfc", "nes")) {
            val (_, _, img) = draw(com.brumeh.pocketbolts.looks.ConsolePainter(key, true, 1240, 1080, hole)::row, 1240, 1080, hole)
            for ((inner, outer) in listOf(hole.y to hole.y - 1, hole.y + hole.h - 1 to hole.y + hole.h)) {
                val steps = (0 until hole.x).map { abs(luma(img[inner * 1240 + it]) - luma(img[outer * 1240 + it])) }
                assertTrue("$key ${steps.average()}", steps.average() <= 3 && steps.max() <= 12)
            }
        }
    }

    @Test fun theSnesLookChangesOnlyTheSnesFiles() {
        val (root, config) = retroArch()
        // A picture's file holds a checksum of every row, so a change in any pixel shows.
        val sum: (File, Int, Int, (Int, IntArray) -> Unit) -> Unit = { f, w, h, row ->
            val crc = java.util.zip.CRC32()
            val line = IntArray(w)
            for (y in 0 until h) { row(y, line); line.forEach { crc.update(it) } }
            f.writeText(crc.value.toString())
        }
        fun console(look: String): Map<String, String> {
            Frames.apply(config, Frames.Style.CONSOLE, Strength.VISIBLE, Aspect.FIT, true, 1280, 960, sum, mapOf("snes" to look))
            return tree(root)
        }
        val us = console("us")
        val sfc = console("sfc")
        val changed = (us.keys + sfc.keys).filter { us[it] != sfc[it] }
        assertTrue(changed.isNotEmpty())
        assertTrue(changed.toString(), changed.all { "snes" in it.lowercase() })
        assertTrue(changed.any { it.startsWith("overlays/pocketbolts/snes-sfc-") } && changed.any { it.startsWith("overlays/pocketbolts/snes-us-") })
        // Game Boy and Color have drawings of their own: two pictures, not one shared.
        assertTrue(sfc.keys.any { it.startsWith("overlays/pocketbolts/gb-") } && sfc.keys.any { it.startsWith("overlays/pocketbolts/gbc-") })
        // Game Gear has no drawing: Pattern's.
        assertTrue(sfc.keys.any { it.startsWith("overlays/pocketbolts/gamegear-") })
        root.deleteRecursively()
    }

    @Test fun aTvsThinSideContinuesTheBarsWithNoStep() {
        // SNES on the DMG: 22 px a side (under 3 %).
        val hole = window(1240, 1080, 1195, 896)
        for (style in listOf(Frames.Style.WOOD_TV, Frames.Style.BLACK_TV)) {
            val (_, _, img) = draw(style, Strength.DISCREET, 1240, 1080, hole)
            for ((inner, outer) in listOf(hole.y to hole.y - 1, hole.y + hole.h - 1 to hole.y + hole.h)) {
                val steps = (0 until hole.x).map { abs(luma(img[inner * 1240 + it]) - luma(img[outer * 1240 + it])) }
                assertTrue("$style ${steps.average()}", steps.average() <= 3 && steps.max() <= 12)
            }
            // A plain run top to bottom: no texture, no line.
            for (x in 0 until hole.x) for (y in hole.y + 9 until hole.y + hole.h - 9) for (k in listOf(16, 8, 0)) {
                val v = { yy: Int -> img[yy * 1240 + x] shr k and 255 }
                assertTrue("$style $x $y", abs(v(y - 1) - 2 * v(y) + v(y + 1)) <= 2)
            }
        }
    }

    @Test fun aThinSideIsOnePlainTone() {
        // SNES on the DMG: 22 px a side (under 3 %), 92 px top and bottom.
        val hole = Frames.hole("snes", "snes9x", Aspect.FIT, true, 1240, 1080)!!
        assertTrue(hole.thinX && !hole.thinY)
        val row = IntArray(1240)
        val p = Frames.Painter(Frames.looks.getValue("snes"), Strength.DISCREET, 1240, 1080, hole)
        p.row(540, row)
        // OLED: the plain tone through the blacks rule, dithered by at most one level.
        val v = doubleArrayOf(24.0, 24.0, 26.0).also { Frames.oledTone(it, 54.0) }
        assertTrue((0 until hole.x).all { x -> listOf(row[x] shr 16 and 255, row[x] shr 8 and 255, row[x] and 255).withIndex().all { (k, c) -> c - v[k].toInt() in 0..1 } })
        p.row(20, row)
        assertTrue((0 until 1240).any { row[it] != Frames.plain(Strength.DISCREET) })
    }

    @Test fun panelMarkPicksTheStrength() {
        val catalog = DeviceCatalog.parse(File("src/main/assets/devices.json").readText())
        val oled = setOf("pocket_dmg", "pocket_air", "pocket_evo", "pocket_ds")
        catalog.profiles.forEach { assertEquals(it.id, if (it.id in oled) "oled" else "lcd", it.panel) }
        assertEquals(Strength.DISCREET, Frames.strength(null))
        assertEquals(Strength.DISCREET, Frames.strength("oled"))
        assertEquals(Strength.VISIBLE, Frames.strength("lcd"))
        // A profile without the field and one with an unknown value both get the discreet strength.
        val odd = DeviceCatalog.parse(
            """{"version": 1, "profiles": [{"id": "a", "name": "A", "match": {"model": ["A1"]}},
               {"id": "b", "name": "B", "match": {"model": ["B1"]}, "panel": "amoled"}]}""",
        )
        odd.profiles.forEach { assertEquals(it.id, Strength.DISCREET, Frames.strength(it.panel)) }
    }

    // ---------- files ----------

    private val fakePng: (File, Int, Int, (Int, IntArray) -> Unit) -> Unit = { f, _, _, _ -> f.writeText("png") }

    private fun tree(root: File): Map<String, String> =
        root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

    private fun dirs(root: File): Set<String> = root.walkTopDown().filter { it.isDirectory }.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()

    private fun apply(config: File, crop: Boolean = true, w: Int = 2560, h: Int = 1440) =
        Frames.apply(config, Frames.Style.PATTERN, Strength.DISCREET, Aspect.FIT, crop, w, h, fakePng)

    private fun retroArch(): Pair<File, File> {
        val root = Files.createTempDirectory("frames").toFile()
        return root to File(root, "config").apply { mkdirs() }
    }

    @Test fun looksSamplesAndPreviewsDrawSmall() {
        // Looks draws its tiles at 240 px wide and its preview at 480 px: every style, nothing inside the hole.
        for ((w, h) in panels) {
            val sw = 240
            val sh = (sw.toLong() * h / w).toInt()
            val hole = Frames.sampleHole(sw, sh)
            assertEquals(sw, 2 * hole.x + hole.w + (sw - hole.w) % 2)
            assertEquals((0.62 * sh).toInt().toDouble(), hole.h.toDouble(), 1.0)
            for (style in Frames.Style.entries) for ((system, variant) in listOf("psx" to null, "gb" to null, "snes" to "sfc")) {
                val paint = style.painter(system, variant, hole, sw, sh, Strength.VISIBLE)
                val line = IntArray(sw)
                for (y in 0 until sh) {
                    paint(y, line)
                    for (x in 0 until sw) {
                        val inside = x in hole.x until hole.x + hole.w && y in hole.y until hole.y + hole.h
                        assertEquals("$style $system ${w}x$h $x,$y", inside, line[x] ushr 24 == 0)
                    }
                }
            }
        }
    }

    @Test fun aFrameFitsOnlyWhereAnInstalledCoreLeavesRoom() {
        assertTrue(Frames.fitsAny(Aspect.FIT, true, 1920, 1080, emptySet()))
        assertTrue(Frames.fitsAny(Aspect.FIT, true, 1920, 1080, setOf("snes9x")))
        // Stretched fills the screen; a core with no frame (Beetle PSX HW, not measured) leaves none.
        assertFalse(Frames.fitsAny(Aspect.STRETCHED, true, 1920, 1080, emptySet()))
        assertFalse(Frames.fitsAny(Aspect.FIT, true, 1920, 1080, setOf("mednafen_psx_hw")))
    }

    @Test fun eachFrameGoesToItsOwnSystemNeverANeighbours() {
        val (root, config) = retroArch()
        Frames.apply(config, Frames.Style.PATTERN, Strength.DISCREET, Aspect.FIT, true, 2560, 1440, fakePng)
        val written = config.walkTopDown().filter { it.isFile && it.name.endsWith(".cfg") && Frames.overlayDir(config).absolutePath !in it.absolutePath }
            .map { it.relativeTo(config).invariantSeparatorsPath }.toSet()
        fun dir(lib: String) = com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) + s.others }
            .first { it.lib == lib }.configDir
        // Pairs that share a core or a name: (games folder, core, frame expected). The file is the core's override for that folder only.
        val table = listOf(
            Triple("gb", "gambatte", true), Triple("gb", "sameboy", true), Triple("gb", "mgba", false),
            Triple("gbc", "gambatte", true), Triple("gbc", "sameboy", true), Triple("gbc", "mgba", false),
            Triple("mastersystem", "genesis_plus_gx", true), Triple("mastersystem", "picodrive", false),
            Triple("gamegear", "genesis_plus_gx", true), Triple("gamegear", "picodrive", false),
            Triple("sg1000", "genesis_plus_gx", false),
            Triple("nes", "mesen", true), Triple("nes", "fceumm", true), Triple("fds", "fceumm", false), Triple("fds", "mesen", false),
            Triple("snes", "snes9x", true), Triple("snes", "bsnes", true), Triple("sfc", "snes9x", false),
            Triple("atari2600", "stella", false), Triple("atari7800", "stella", false),
            Triple("megadrive", "genesis_plus_gx", true), Triple("megadrive", "picodrive", false),
            Triple("sega32x", "picodrive", true), Triple("segacd", "genesis_plus_gx", true), Triple("segacd", "picodrive", false),
            Triple("pcengine", "mednafen_pce_fast", true), Triple("pcenginecd", "mednafen_pce_fast", false),
        )
        for ((folder, lib, framed) in table) assertEquals("$folder in $lib", framed, "${dir(lib)}/$folder.cfg" in written)
        // Never a core's own override, which every system of that core would read; only folders of systems with a look.
        for (path in written) {
            val (d, f) = path.split('/')
            assertTrue(path, f != "$d.cfg" && f.removeSuffix(".cfg") in Frames.looks)
        }
        // Game Boy and Color: one picture with Pattern (one look), two drawings with Console; SNES' two shells are one system file.
        assertEquals(Frames.Style.PATTERN.id("gb", null), Frames.Style.PATTERN.id("gbc", null))
        assertTrue(Frames.Style.CONSOLE.id("gb", null) != Frames.Style.CONSOLE.id("gbc", null))
        assertTrue(Frames.Style.CONSOLE.id("snes", "us") != Frames.Style.CONSOLE.id("snes", "sfc"))
        root.deleteRecursively()
    }

    @Test fun offTakesOutExactlyWhatApplyWrote() {
        val (root, config) = retroArch()
        File(config, "Gambatte").mkdirs()
        File(config, "Gambatte/gb.cfg").writeText("${Marks.MARK}\nvideo_scale_integer = \"true\"\n")
        File(config, "Mesen").mkdirs()
        File(config, "Mesen/Mesen.cfg").writeText("${Marks.MARK}\nrun_ahead_enabled = \"true\"\n")
        val before = tree(root)
        val beforeDirs = dirs(root)
        val r = apply(config)
        assertTrue(r.framed.containsAll(setOf("snes", "nes", "gb", "gbc", "gba", "megadrive", "pcengine", "mastersystem", "segacd", "sega32x")))
        assertTrue(File(root, "overlays/pocketbolts").listFiles()!!.isNotEmpty())
        Frames.off(config)
        assertEquals(before, tree(root))
        assertEquals(beforeDirs, dirs(root))
        root.deleteRecursively()
    }

    @Test fun aTvIsOnePictureForEverySystemWithTheSameHole() {
        val (root, config) = retroArch()
        Frames.apply(config, Frames.Style.WOOD_TV, Strength.VISIBLE, Aspect.FIT, true, 1280, 960, fakePng)
        val pngs = File(root, "overlays/pocketbolts").listFiles()!!.map { it.name }.filter { it.endsWith(".png") }
        assertTrue(pngs.isNotEmpty() && pngs.all { it.startsWith("wood_tv-") })
        // Game Boy and Game Boy Color (and the Sega CD with the Mega Drive) share their hole: one picture each.
        assertEquals(pngs.size, pngs.toSet().size)
        assertEquals(RetroArchCfg.parse(File(config, "Gambatte/gb.cfg").readText())["input_overlay"], RetroArchCfg.parse(File(config, "Gambatte/gbc.cfg").readText())["input_overlay"])
        root.deleteRecursively()
    }

    @Test fun thePersonsOwnFilesAreLeftAloneAndCounted() {
        val (root, config) = retroArch()
        val own = mapOf(
            "Snes9x/Snes9x.cfg" to "input_overlay_enable = \"true\"\ninput_overlay = \"/sdcard/mine.cfg\"\n",
            "Gambatte/Some Game.cfg" to "input_overlay = \"/sdcard/mine.cfg\"\n",
            "Mesen/nes.cfg" to "video_smooth = \"true\"\n",
        )
        own.forEach { (p, t) -> File(config, p).apply { parentFile!!.mkdirs(); writeText(t) } }
        val r = apply(config)
        assertEquals(own.keys.sorted(), r.kept)
        // Mesen's own nes.cfg sets no overlay: only the systems whose overlay stays are named.
        assertEquals(setOf("snes", "gb", "gbc"), r.ownOverlay)
        own.forEach { (p, t) -> assertEquals(t, File(config, p).readText()) }
        assertFalse(File(config, "Snes9x/snes.cfg").exists())
        // Snes9x's folder is the person's own; bsnes still gets the SNES frame.
        assertTrue("snes" in r.framed && File(config, "bsnes/snes.cfg").exists())
        // A game's own overlay wins for that game only: the system still gets its frame.
        assertTrue(RetroArchCfg.parse(File(config, "Gambatte/gb.cfg").readText())["input_overlay_enable"] == "true")
        // Another NES core still gets one.
        assertTrue(File(config, "FCEUmm/nes.cfg").exists())
        assertFalse(File(config, "Mesen/nes.cfg.before-pocketbolts").exists())
        root.deleteRecursively()
    }

    @Test fun redrawAfterACropChangeLeavesOnlyTheNewFrames() {
        val (root, config) = retroArch()
        apply(config, crop = true)
        val nesCropped = RetroArchCfg.parse(File(config, "Mesen/nes.cfg").readText())["input_overlay"]!!
        // Looks rewrites the system files from scratch, then draws the frames again.
        File(config, "Mesen/nes.cfg").writeText("${Marks.MARK}\nvideo_scale_integer = \"true\"\n")
        apply(config, crop = false)
        val nes = RetroArchCfg.parse(File(config, "Mesen/nes.cfg").readText())
        assertTrue(nes["input_overlay"] != nesCropped && File(nes["input_overlay"]!!).isFile)
        assertFalse(File(nesCropped).exists())
        assertEquals("true", nes["video_scale_integer"])
        // Every overlay file is named by a system file, nothing left over.
        val named = ScreenFit.allPaths().mapNotNull { File(config, it).takeIf(File::isFile)?.let { f -> RetroArchCfg.parse(f.readText())["input_overlay"] } }.toSet()
        val cfgs = File(root, "overlays/pocketbolts").listFiles()!!.filter { it.name.endsWith(".cfg") }.map { it.path }.toSet()
        assertEquals(cfgs, named)
        root.deleteRecursively()
    }

    @Test fun theGlobalOverlayOffStaysUnderneathOurSystemFiles() {
        val (root, config) = retroArch()
        apply(config)
        // BaseProfile and the controls step write the touch overlay off in retroarch.cfg; system files stack on top.
        assertEquals("false", BaseProfile.settings["input_overlay_enable"])
        val global = RetroArchCfg.parse(RetroArchCfg.merge("", BaseProfile.settings + ("input_overlay_enable" to "false")))
        val gb = global + RetroArchCfg.parse(File(config, "Gambatte/gb.cfg").readText())
        assertEquals("true", gb["input_overlay_enable"])
        assertEquals("1.000000", gb["input_overlay_opacity"])
        // The overlay has no touch areas.
        assertTrue("overlay0_descs = 0" in File(gb["input_overlay"]!!).readText())
        // A system without a frame keeps the global off.
        assertFalse(File(config, "Mupen64Plus-Next/n64.cfg").exists())
        root.deleteRecursively()
    }

    @Test fun lcdFramesStayAsTheyWere() {
        // Every style at LCD strength on the PAM, byte for byte as before the OLED blacks.
        val nes = window(1280, 960, 1195, 896)
        val gba = window(1280, 960, 1200, 800)
        val gbc = window(1280, 960, 960, 864)
        val cases = mapOf(
            "6aa8ef19d8751f0b4633306475869be0" to Frames.Style.PATTERN.painter("nes", null, nes, 1280, 960, Strength.VISIBLE),
            "ed59bd8e17bef729c955b96b6800f5b1" to Frames.Style.CONSOLE.painter("snes", "us", nes, 1280, 960, Strength.VISIBLE),
            "00c66297725214d685c3365b7e107ad1" to Frames.Style.CONSOLE.painter("gba", null, gba, 1280, 960, Strength.VISIBLE),
            "3ef26e57c0301e23ddced637c282f64b" to Frames.Style.WOOD_TV.painter("gbc", null, gbc, 1280, 960, Strength.VISIBLE),
            "285891c97057ac7e07da06ed1e55b4f7" to Frames.Style.BLACK_TV.painter("gbc", null, gbc, 1280, 960, Strength.VISIBLE),
        )
        for ((want, paint) in cases) {
            val md = java.security.MessageDigest.getInstance("MD5")
            val line = IntArray(1280)
            val buf = java.nio.ByteBuffer.allocate(1280 * 4)
            for (y in 0 until 960) { paint(y, line); buf.clear(); buf.asIntBuffer().put(line); md.update(buf.array()) }
            assertEquals(want, md.digest().joinToString("") { "%02x".format(it) })
        }
    }

    @Test fun oledBlacksGoToExactZeroAndKeepLinesAndColour() {
        // Neutral darks at or under 0.3 P - 6 are 0, and a 0 stays 0 through the dither.
        for (l in listOf(0.0, 5.0, 10.2)) assertEquals(0.0, doubleArrayOf(l, l, l).also { Frames.oledTone(it, 54.0) }.max(), 1e-9)
        for (y in 0 until 64) for (x in 0 until 64) { val t = Frames.dither(x, y); assertTrue(t >= 0 && t < 1 && kotlin.math.floor(0 + t) == 0.0) }
        val mean = (0 until 64).flatMap { y -> (0 until 64).map { x -> Frames.dither(x, y) } }.average()
        assertEquals(0.5, mean, 0.02)
        // The line level stays; lights above it rise a little, under the cap; coloured parts keep their level.
        assertEquals(54.0, doubleArrayOf(54.0, 54.0, 54.0).also { Frames.oledTone(it, 54.0) }[1], 1e-6)
        val light = doubleArrayOf(100.0, 100.0, 100.0).also { Frames.oledTone(it, 54.0) }[1]
        assertTrue("$light", light in 100.0..110.0)
        val wood = doubleArrayOf(60.0, 38.0, 20.0)
        assertTrue(wood.copyOf().also { Frames.oledTone(it, 64.0) }.contentEquals(wood))
        // A drawn OLED frame: its black plastic is exactly 0 in places.
        val hole = window(1240, 1080, 1120, 1008)
        val img = draw(Frames.Style.BLACK_TV, Strength.DISCREET, 1240, 1080, hole).third
        val zero = img.indices.count { img[it] == (0xFF shl 24) }.toDouble() / img.count { it ushr 24 == 255 }
        assertTrue("share at 0: $zero", zero > 0.05)
    }
}
