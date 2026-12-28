package com.brumeh.pocketbolts.looks

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Marks
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.retroarch.writeOwnFile
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Frames around RetroArch games, drawn on the device at the panel's own size around the hole
 * [ScreenFit.placement] gives for the core that runs the system. One RetroArch overlay (PNG and cfg)
 * per system and hole, switched on in the system's content-folder file `<core>/<system>.cfg`.
 * Flat shapes, gradients and seeded grain only, so nothing ships in the APK.
 */
object Frames {
    /**
     * The frame styles, in the order Looks lists them: each draws a system's frame from its hole, the panel's size,
     * the strength and the system's variant (a second drawing of the same style: SNES "us" or "sfc"), row by row.
     */
    enum class Style {
        PATTERN {
            override fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength) =
                Painter(looks.getValue(system), strength, w, h, hole)::row
        },
        /** The system's own machine; Pattern for a system without a drawing. */
        CONSOLE {
            override fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength) =
                if (system in ConsolePainter.systems) ConsolePainter(key(system, variant), strength == Strength.DISCREET, w, h, hole)::row
                else PATTERN.painter(system, variant, hole, w, h, strength)

            override fun id(system: String, variant: String?) = if (system in ConsolePainter.systems) key(system, variant) else looks.getValue(system).id

            private fun key(system: String, variant: String?) =
                if (system == "snes") "snes-" + (variant?.takeIf { it in ConsolePainter.snesLooks } ?: ConsolePainter.snesLooks[0]) else system
        },
        WOOD_TV {
            override fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength) =
                TvPainter(black = false, discreet = strength == Strength.DISCREET, w, h, hole)::row

            override fun id(system: String, variant: String?) = name.lowercase()
        },
        BLACK_TV {
            override fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength) =
                TvPainter(black = true, discreet = strength == Strength.DISCREET, w, h, hole)::row

            override fun id(system: String, variant: String?) = name.lowercase()
        },
        /** A plain black lens for Game Boy, Game Boy Color and GBA; a style applies to every system, so the others get Black TV. */
        BLACK_LENS {
            override fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength) =
                if (system in LensPainter.SYSTEMS) LensPainter(w, h, hole)::row else BLACK_TV.painter(system, variant, hole, w, h, strength)

            override fun id(system: String, variant: String?) = if (system in LensPainter.SYSTEMS) "lens" else BLACK_TV.id(system, variant)
        };

        abstract fun painter(system: String, variant: String?, hole: Hole, w: Int, h: Int, strength: Strength): (Int, IntArray) -> Unit

        /** Names the picture: systems (and variants) that draw the same share one; a TV is one picture for every system. */
        open fun id(system: String, variant: String?): String = looks.getValue(system).id
    }

    /** Pattern's strength: discreet on OLED and unknown panels, more visible on LCD. */
    enum class Strength { DISCREET, VISIBLE }

    fun strength(panel: String?) = if (panel == "lcd") Strength.VISIBLE else Strength.DISCREET

    enum class Kind { PINSTRIPE, DOTS, CHEVRON, BRICKS, HEX, TRIGRID, WAVES }

    /** A system's pattern and accent colour; [id] names its files (Game Boy and Color share one). */
    data class Look(val id: String, val kind: Kind, val r: Int, val g: Int, val b: Int)

    private val gbLook = Look("gb", Kind.HEX, 104, 90, 150)

    /** Each system's pattern and accent; no two systems of one maker share a pattern (Game Boy and Color on purpose). */
    val looks: Map<String, Look> = mapOf(
        "psx" to Look("psx", Kind.PINSTRIPE, 70, 118, 118),
        "snes" to Look("snes", Kind.DOTS, 138, 112, 66),
        "megadrive" to Look("megadrive", Kind.CHEVRON, 78, 98, 140),
        "nes" to Look("nes", Kind.BRICKS, 128, 86, 78),
        "gb" to gbLook,
        "gbc" to gbLook,
        "gba" to Look("gba", Kind.TRIGRID, 136, 92, 70),
        "pcengine" to Look("pcengine", Kind.WAVES, 96, 124, 84),
        "mastersystem" to Look("mastersystem", Kind.DOTS, 150, 72, 70),
        "segacd" to Look("segacd", Kind.BRICKS, 90, 100, 130),
        "sega32x" to Look("sega32x", Kind.TRIGRID, 140, 70, 92),
        "gamegear" to Look("gamegear", Kind.HEX, 66, 112, 122),
        "dreamcast" to Look("dreamcast", Kind.PINSTRIPE, 160, 100, 60),
        "n64" to Look("n64", Kind.CHEVRON, 70, 120, 90),
        "virtualboy" to Look("virtualboy", Kind.PINSTRIPE, 140, 60, 60),
        "nds" to Look("nds", Kind.WAVES, 118, 118, 150),
        "psp" to Look("psp", Kind.DOTS, 84, 96, 124),
        "ngp" to Look("ngp", Kind.CHEVRON, 104, 92, 124),
        "wonderswan" to Look("wonderswan", Kind.TRIGRID, 88, 120, 140),
        "atarilynx" to Look("atarilynx", Kind.HEX, 128, 110, 64),
    )

    /**
     * Cores whose picture size is known for the system ([ScreenFit.frame] with the core): any other
     * core could draw past the hole, so it gets no frame. PicoDrive's Mega Drive switches width by game,
     * mGBA may add a Super Game Boy border, Snes9x 2010 is not measured, Lynx and WonderSwan games may turn the
     * picture upright. PlayStation: only cores measured at 4:3 full height ([placement]): PCSX ReARMed and SwanStation (Beetle PSX HW not yet). N64, Dreamcast, PSP and
     * DS have no placement: no frame.
     */
    val cores: Map<String, Set<String>> = mapOf(
        "nes" to setOf("mesen", "fceumm", "nestopia"),
        "snes" to setOf("snes9x", "bsnes"),
        "psx" to setOf("pcsx_rearmed", "swanstation"),
        "gb" to setOf("sameboy", "gambatte"),
        "gbc" to setOf("sameboy", "gambatte"),
        "gba" to setOf("mgba", "gpsp", "vba_next"),
        "megadrive" to setOf("genesis_plus_gx"),
        "pcengine" to setOf("mednafen_pce_fast", "mednafen_pce"),
        "mastersystem" to setOf("genesis_plus_gx"),
        "gamegear" to setOf("genesis_plus_gx"),
        "segacd" to setOf("genesis_plus_gx"),
        "sega32x" to setOf("picodrive"),
        "ngp" to setOf("mednafen_ngp"),
        "virtualboy" to setOf("mednafen_vb"),
    )

    /** The transparent hole in pixels; [thinX]/[thinY]: that axis's border is under 3 % and drawn plain. */
    data class Hole(val x: Int, val y: Int, val w: Int, val h: Int, val thinX: Boolean, val thinY: Boolean)

    /** One axis has 5 % or more free on each side, or both have at least 3 %. */
    fun fits(p: ScreenFit.Placement): Boolean {
        val fx = (1 - p.width) / 2
        val fy = (1 - p.height) / 2
        return max(fx, fy) >= 0.05 || min(fx, fy) >= 0.03
    }

    /**
     * The hole rounded inward to whole pixels, centred: RetroArch rounds the picture a pixel wider at times
     * (Snes9x 1196 for 1194.7), and a pixel under the frame does not show where a line of black would.
     */
    fun hole(p: ScreenFit.Placement, w: Int, h: Int): Hole {
        val x = max(0, ceil((w - p.width * w) / 2 - 1e-6).toInt())
        val y = max(0, ceil((h - p.height * h) / 2 - 1e-6).toInt())
        val fx = (1 - p.width) / 2
        val fy = (1 - p.height) / 2
        return Hole(x, y, w - 2 * x, h - 2 * y, fx > 0 && fx < 0.03, fy > 0 && fy < 0.03)
    }

    /**
     * Where [system]'s picture sits for a frame: [ScreenFit.placement], and for PlayStation 4:3 at full height on
     * every aspect but Stretched. Fit leaves PlayStation out (its games switch resolution); frames only.
     */
    fun placement(system: String, aspect: Aspect, w: Int, h: Int, crop: Boolean, lib: String): ScreenFit.Placement? {
        if (system != "psx") return ScreenFit.placement(system, aspect, w, h, crop, lib)
        if (aspect == Aspect.STRETCHED) return ScreenFit.Placement(1.0, 1.0)
        val drawn = min(h.toDouble(), w * 0.75)
        return ScreenFit.Placement(drawn * 4 / 3 / w, drawn / h)
    }

    /** [system]'s hole in core [lib] on a [w]×[h] panel, or null where it gets no frame. */
    fun hole(system: String, lib: String, aspect: Aspect, crop: Boolean, w: Int, h: Int): Hole? {
        if (system !in looks || lib !in cores[system].orEmpty()) return null
        val p = placement(system, aspect, w, h, crop, lib) ?: return null
        return if (fits(p)) hole(p, w, h) else null
    }

    /** Whether any system gets a frame on a [w]×[h] panel in one of the cores [installed] (none yet: every core counts). */
    fun fitsAny(aspect: Aspect, crop: Boolean, w: Int, h: Int, installed: Set<String>): Boolean =
        Catalog.systems.any { s ->
            Tier.entries.flatMap(s::cores).any { (installed.isEmpty() || it.lib in installed) && hole(s.id, it.lib, aspect, crop, w, h) != null }
        }

    /** Looks' tile sample: a 4:3 game at 62 % of the height, centred, on a [w]×[h] drawing. */
    fun sampleHole(w: Int, h: Int): Hole {
        val gh = (0.62 * h).roundToInt()
        val gw = (gh * 4 / 3.0).roundToInt()
        return Hole((w - gw) / 2, (h - gh) / 2, gw, gh, thinX = false, thinY = false)
    }

    // ---------- drawing (the reference maths: the Designer's gen011.py, style_pattern and style_vivid) ----------

    /** Colour of a thin side: one flat dark tone. */
    fun plain(strength: Strength): Int = if (strength == Strength.DISCREET) rgb(24, 24, 26) else rgb(30, 30, 32)

    /**
     * The OLED strength's blacks, one rule for every style: neutral darks spread down to 0 under the line level [p]
     * (black point 0.3 p, a quadratic toe of 6 levels, so no corner), the line level stays, lights above it rise a
     * little, coloured pixels keep their level (one gain for all three channels, so the hue stays), cap 110. [v] in place.
     */
    internal fun oledTone(v: DoubleArray, p: Double) {
        val l = 0.299 * v[0] + 0.587 * v[1] + 0.114 * v[2]
        val bk = 0.3 * p
        val g = p / (p - bk)
        val x = l - bk
        val toe = if (x <= -OLED_TOE) 0.0 else if (x < OLED_TOE) (x + OLED_TOE) * (x + OLED_TOE) / (4 * OLED_TOE) else x
        val t = if (l <= p) toe * g else p + (l - p) * (1 + (g - 1) * kotlin.math.exp(-max(l - p, 0.0) / p))
        val sat = (maxOf(v[0], v[1], v[2]) - minOf(v[0], v[1], v[2])) / max(l, 12.0)
        val gain = 1 - (1 - smooth(0.2, 0.38, sat)) * (1 - t / max(l, 1e-6))
        for (k in 0..2) v[k] = min(v[k] * gain, 110.0)
    }

    private const val OLED_TOE = 6.0

    /** Pattern's line level for [oledTone]: 0.8 x its line luma 60 + 0.2 x its base. */
    private const val OLED_PATTERN_P = 54.0

    /** Interleaved gradient noise, 0 until 1, added before writing to 8 bits on OLED: no bands near black, and 0 stays 0. */
    internal fun dither(x: Int, y: Int): Double {
        val a = 0.06711056 * x + 0.00583715 * y
        val b = 52.9829189 * (a - floor(a))
        return b - floor(b)
    }

    /** Free space per side (u) from which Pattern draws as on a wide screen: its fade ends at 90 u, plus 30 u of full pattern. */
    private const val FULL_U = 120.0

    /** Draws one frame row by row, so a caller holds one picture at most. */
    class Painter(private val look: Look, private val strength: Strength, private val w: Int, private val h: Int, private val hole: Hole) {
        private val u = h / 1080.0
        private val lw = max(1.0, 1.6 * u)
        private val vivid = strength == Strength.VISIBLE
        private val acc: DoubleArray
        private val accL: Double

        // Thin strips: per axis k = free space per side / 120 u (1 from 120 u on: today's drawing). The fade's distance
        // is scaled by k, the well's by k but never under half; motif cells shrink with the widest side that is not thin.
        private val fx = (w - hole.w) / 2.0
        private val fy = (h - hole.h) / 2.0
        private val kx = min(1.0, fx / u / FULL_U)
        private val ky = min(1.0, fy / u / FULL_U)
        private val wkx = max(kx, 0.5)
        private val wky = max(ky, 0.5)
        private val cs = listOfNotNull((fx / u).takeIf { fx / w >= 0.03 }, (fy / u).takeIf { fy / h >= 0.03 }).maxOrNull()
            ?.let { (it / FULL_U).coerceIn(0.6, 1.0) } ?: 1.0
        private val cu = cs * u

        init {
            var a = doubleArrayOf(look.r.toDouble(), look.g.toDouble(), look.b.toDouble())
            if (vivid) {
                val l = luma(a)
                a = DoubleArray(3) { (l + (a[it] - l) * 1.7).coerceIn(0.0, 255.0) }
            }
            acc = a
            accL = luma(a)
        }

        /** Fills [out] with row [y] as ARGB: 0 inside the hole. */
        fun row(y: Int, out: IntArray) {
            val inY = y < hole.y || y >= hole.y + hole.h
            for (x in 0 until w) {
                val inX = x < hole.x || x >= hole.x + hole.w
                out[x] = when {
                    !inX && !inY -> 0
                    (!inX || hole.thinX) && (!inY || hole.thinY) -> if (vivid) plain(strength) else oled(doubleArrayOf(24.0, 24.0, 26.0), x, y)
                    else -> pixel(x + 0.5, y + 0.5, x, y)
                }
            }
        }

        /** OLED: [v] through [oledTone] at Pattern's line level, dithered to 8 bits at pixel [x], [y]. */
        private fun oled(v: DoubleArray, x: Int, y: Int): Int {
            oledTone(v, OLED_PATTERN_P)
            val t = dither(x, y)
            val c = IntArray(3) { floor(v[it] + t).toInt().coerceIn(0, 255) }
            return rgb(c[0], c[1], c[2])
        }

        private fun pixel(px: Double, py: Double, x: Int, y: Int): Int {
            val vx = px - px.coerceIn(hole.x.toDouble(), (hole.x + hole.w).toDouble())
            val vy = py - py.coerceIn(hole.y.toDouble(), (hole.y + hole.h).toDouble())
            val d0 = sqrt(vx * vx + vy * vy)
            val d = if (kx >= 1 && ky >= 1) d0 else sqrt(sq(vx / max(kx, 1e-6)) + sq(vy / max(ky, 1e-6)))
            val dw = if (wkx >= 1 && wky >= 1) d0 else sqrt(sq(vx / wkx) + sq(vy / wky))
            val r = sqrt(sq((px - w / 2.0) / (w / 2.0)) + sq((py - h / 2.0) / (h / 2.0)))
            val fade = smooth(26 * u, 90 * u, d)                 // no pattern near the picture
            val m = if (fade > 0) mask(px, py) * fade else 0.0
            val baseL = (if (vivid) 72 - 10 * smooth(0.6, 1.4, r) else 36 - 8 * smooth(0.6, 1.4, r)) +
                noise(px, py, 1.6 * u, 3) * (if (vivid) 1.6 else 1.2)
            val tint = if (vivid) 0.35 to 0.65 else 0.72 to 0.28
            val lineL = if (vivid) 108.0 else 60.0
            val mix = (if (vivid) 0.85 else 0.8) * m
            val well = 1 - smooth(0.0, (if (vivid) 22 else 14) * u, dw)
            val dark = 1 - (if (vivid) 0.7 else 0.55) * well     // shaded well at the picture
            val v = DoubleArray(3) { i ->
                val base = baseL * (tint.first + tint.second * acc[i] / accL)
                (base * (1 - mix) + acc[i] * lineL / accL * mix) * dark
            }
            if (!vivid) return oled(v, x, y)
            return rgb(v[0].toInt().coerceIn(0, 255), v[1].toInt().coerceIn(0, 255), v[2].toInt().coerceIn(0, 255))
        }

        private fun lines(coord: Double, period: Double): Double =
            1 - smooth(lw * 0.5, lw * 0.5 + 1, period / 2 - abs(frac(coord / period) - 0.5) * period)

        private fun mask(x: Double, y: Double): Double = when (look.kind) {
            Kind.PINSTRIPE -> lines((x + y) / sqrt(2.0), 26 * cu)
            Kind.DOTS -> {
                val c = 30 * cu
                val row = floor(y / c)
                val xx = frac((x + (row % 2) * c / 2) / c) * c - c / 2
                val yy = frac(y / c) * c - c / 2
                1 - smooth(4.0 * cu, 5.4 * cu, sqrt(xx * xx + yy * yy))
            }
            Kind.CHEVRON -> {
                val c = 40 * cu
                lines(y + abs(frac(x / c) - 0.5) * c * 0.8, 28 * cu)
            }
            Kind.BRICKS -> {
                val c = 22 * cu
                val row = floor(y / c)
                max(lines(y, c), lines(x + (row % 2) * c, 2 * c))
            }
            Kind.TRIGRID -> {
                val p = 44 * cu * 0.866
                max(lines(y, p), max(lines(y * 0.5 + x * 0.866, p), lines(y * 0.5 - x * 0.866, p)))
            }
            Kind.WAVES -> lines(y + 7 * cu * sin(x / (24 * cu)), 24 * cu)
            Kind.HEX -> {
                // Pointy-top hexagon outlines: where the nearest and second-nearest cell centres are equally far.
                val s = 26 * cu
                val r3 = sqrt(3.0)
                val r0 = floor(y / (1.5 * s))
                var best = 1e9
                var second = 1e9
                for (dr in -1..2) {
                    val rr = r0 + dr
                    val off = frac(rr / 2) * 2 * 0.5
                    val c0 = floor(x / (r3 * s) - off)
                    for (dc in -1..2) {
                        val dd = sqrt(sq(x - (c0 + dc + off) * r3 * s) + sq(y - rr * 1.5 * s))
                        second = if (dd < best) best else min(second, dd)
                        best = min(best, dd)
                    }
                }
                1 - smooth(lw * 0.6, lw * 0.6 + 1.2, second - best)
            }
        }
    }

    private fun luma(c: DoubleArray) = 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun sq(v: Double) = v * v

    private fun frac(v: Double) = v - floor(v)

    internal fun smooth(e0: Double, e1: Double, v: Double): Double {
        val t = ((v - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    /** Seeded value noise, about unit spread, one sample every [cell] px, bilinear: fine grain. */
    private fun noise(x: Double, y: Double, cell: Double, seed: Int): Double = noise(x, y, cell, cell, seed)

    /** The same with cells [cellX] wide and [cellY] tall: streaks (wood figure, brushed metal). */
    internal fun noise(x: Double, y: Double, cellX: Double, cellY: Double, seed: Int): Double {
        val gx = x / cellX
        val gy = y / cellY
        val i = floor(gx).toInt()
        val j = floor(gy).toInt()
        val tx = gx - i
        val ty = gy - j
        val top = gauss(i, j, seed) * (1 - tx) + gauss(i + 1, j, seed) * tx
        val bottom = gauss(i, j + 1, seed) * (1 - tx) + gauss(i + 1, j + 1, seed) * tx
        return top * (1 - ty) + bottom * ty
    }

    /** Four hashed bytes summed: close to a normal value with spread 1. */
    private fun gauss(i: Int, j: Int, seed: Int): Double {
        var k = i * 374761393 + j * 668265263 + seed * 1274126177
        k = (k xor (k ushr 13)) * 1274126177
        k = k xor (k ushr 16)
        val sum = (k and 255) + (k ushr 8 and 255) + (k ushr 16 and 255) + (k ushr 24 and 255)
        return (sum / 255.0 - 2) / 0.577
    }

    // ---------- files ----------

    /** The keys a frame adds to a system file; Off takes exactly these out again. */
    val KEYS = listOf(
        "input_overlay_enable", "input_overlay", "input_overlay_opacity", "input_overlay_auto_scale",
        "input_overlay_hide_when_gamepad_connected", "input_overlay_hide_in_menu",
    )

    fun keys(overlay: String): Map<String, String> = KEYS.zip(listOf("true", overlay, "1.000000", "false", "false", "true")).toMap()

    /** RetroArch's overlay cfg: the whole screen, no touch areas (touch controls stay off). */
    fun overlayCfg(png: String) = "overlays = 1\noverlay0_overlay = \"$png\"\noverlay0_full_screen = true\noverlay0_descs = 0\n"

    /** Our overlay folder next to RetroArch's config folder; the folder is ours, so its name is the mark. */
    fun overlayDir(configDir: File) = File(configDir.absoluteFile.parentFile, "overlays/pocketbolts")

    /**
     * [framed]: systems that got a frame; [kept]: the person's own files left alone (overlays, or their own system file);
     * [ownOverlay]: systems where one of the person's overlays stays.
     */
    data class Result(val framed: Set<String>, val kept: List<String>, val ownOverlay: Set<String>)

    /**
     * Takes out the frames written before, then draws one for each system and core that has a hole on
     * a [w]×[h] panel. Each is skipped where the person has their own system file or an overlay in
     * the core file; an overlay in a game file is counted and left alone (it wins for that game).
     * [png] writes one picture from its rows; [variants] picks a system's second drawing (SNES: "us" or "sfc").
     */
    fun apply(
        configDir: File, style: Style, strength: Strength, aspect: Aspect, crop: Boolean, w: Int, h: Int,
        png: (File, Int, Int, (Int, IntArray) -> Unit) -> Unit,
        variants: Map<String, String> = emptyMap(),
    ): Result {
        val dir = overlayDir(configDir)
        off(configDir)
        val framed = mutableSetOf<String>()
        val kept = sortedSetOf<String>()
        val ownOverlay = mutableSetOf<String>()
        for (s in Catalog.systems) {
            val look = looks[s.id] ?: continue
            for (core in Tier.entries.flatMap(s::cores).distinctBy { it.lib }) {
                val hole = hole(s.id, core.lib, aspect, crop, w, h) ?: continue
                val coreDir = File(configDir, core.configDir)
                val own = ownOverlays(coreDir)
                own.forEach { kept += "${core.configDir}/${it.name}" }
                if (own.isNotEmpty()) ownOverlay += s.id
                val file = File(coreDir, "${s.id}.cfg")
                if (file.isFile && !Marks.ours(file.readText())) { kept += "${core.configDir}/${file.name}"; continue }
                if (own.any { it.name == "${core.configDir}.cfg" }) continue
                val name = "${style.id(s.id, variants[s.id])}-${hole.w}x${hole.h}"
                val cfg = File(dir, "$name.cfg")
                if (!cfg.isFile) {
                    dir.mkdirs()
                    png(File(dir, "$name.png"), w, h, style.painter(s.id, variants[s.id], hole, w, h, strength))
                    cfg.writeText(overlayCfg("$name.png"))
                }
                writeOwnFile(file, RetroArchCfg.merge(if (file.isFile) file.readText() else "${Marks.MARK}\n", keys(cfg.path)))
                framed += s.id
            }
        }
        return Result(framed, kept.toList(), ownOverlay)
    }

    /** Takes out exactly what [apply] wrote: the frame keys from our system files (the file goes when nothing else is left) and our overlay folder. */
    fun off(configDir: File) {
        for (path in ScreenFit.allPaths()) {
            val f = File(configDir, path)
            if (!f.isFile) continue
            val text = f.readText()
            if (!Marks.ours(text) || RetroArchCfg.parse(text).keys.none { it in KEYS }) continue
            val left = RetroArchCfg.without(text, KEYS.toSet())?.takeIf { RetroArchCfg.parse(it).isNotEmpty() }
            // A core folder left empty is the one apply made for this file.
            if (left == null) { f.delete(); f.parentFile?.delete() } else f.writeText(left)
        }
        // RetroArch keeps its own overlays in its private folder: an empty overlays folder here is the one apply made.
        overlayDir(configDir).let { d -> d.listFiles()?.forEach { it.delete() }; d.delete(); d.parentFile?.delete() }
    }

    /** The person's own cfg files in a core folder that set an overlay. */
    private fun ownOverlays(coreDir: File): List<File> =
        coreDir.listFiles { f -> f.isFile && f.name.endsWith(".cfg") }.orEmpty().filter { f ->
            val text = f.readText()
            !Marks.ours(text) && RetroArchCfg.parse(text).keys.any { it.startsWith("input_overlay") }
        }.sortedBy { it.name }
}
