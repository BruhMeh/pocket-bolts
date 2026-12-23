package com.brumeh.pocketbolts.looks

import com.brumeh.pocketbolts.looks.Frames.noise
import com.brumeh.pocketbolts.looks.Frames.smooth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Wood TV and Black TV around the game: a picture tube (unlit glass and its surround) with bowed sides, the
 * cabinet, and the parts that fit the side strips whole (knobs, keys, a standby light, speaker grilles). The
 * Designer's reference maths, one light from the top left, all sizes in u (panel height / 1080). Drawn whole
 * into one float canvas (the tube's soft edges and the OLED strength look at neighbours), then handed out row
 * by row. [discreet]: the OLED strength, darker with no halo.
 */
internal class TvPainter(private val black: Boolean, discreet: Boolean, sw: Int, sh: Int, hole: Frames.Hole) : FrameCanvas(sw, sh, hole, discreet) {
    private val sd = FloatArray(sw * sh)
    private val so = FloatArray(sw * sh)
    private var inner = 0.0 to 0.0
    private var glassMargin = 0.0 to 0.0

    init {
        tube(if (black) 20.0 else 26.0)
        base()
        if (black) blackParts() else woodParts()
        finish(if (black) col(22, 22, 23) else col(30, 20, 13))
    }

    // ---------- geometry ----------

    /** Picture tube: the glass outline [sd] and the surround's outer outline [so], each four bowed sides joined by a smooth maximum. */
    private fun tube(ringMax: Double) {
        fun sizes(fr: Double) = if (fr <= 0) Triple(0.0, 0.0, 0.0) else
            Triple((0.12 * fr).coerceIn(4 * u, 30 * u), (0.035 * fr).coerceIn(0.5 * u, 9 * u), (0.10 * fr).coerceIn(5 * u, ringMax * u))
        var (gx, bx, rx) = sizes(fpx)
        var (gy, by, ry) = sizes(fpy)
        if (tx < 0.03) { bx = 0.0; rx = ry }
        if (ty < 0.03) { by = 0.0; ry = rx }
        // Corner safe: a side with no room curves gently past the screen edge, a thin one runs straight to it.
        val want = 70 * u
        if (tx < 0.03) gx = if (tx <= 0) 0.6 * want else 2 * want
        if (ty < 0.03) gy = if (ty <= 0) 0.6 * want else 2 * want
        var rad = want
        while (rad > min(gx, gy) && hypot(max(rad - gx, 0.0), max(rad - gy, 0.0)) > rad - 3 * u) rad *= 0.95
        val k = max(0.5 * u, min(rad / 2.5, (min(gx, gy) - 3 * u) / ln(2.0)))
        val ko = k + 0.5 * min(rx, ry) / ln(2.0)
        for (y in 0 until sh) for (x in 0 until sw) {
            val p = y * sw + x
            sd[p] = bowed(x + 0.5, y + 0.5, gx, gy, k, bx, by).toFloat()
            so[p] = bowed(x + 0.5, y + 0.5, gx + rx, gy + ry, ko, bx, by).toFloat()
        }
        inner = (gx + bx + rx) to (gy + by + ry)
        glassMargin = gx to gy
    }

    private fun bowed(px: Double, py: Double, mx: Double, my: Double, k: Double, bx: Double, by: Double): Double {
        val x = px - (wx + ww / 2)
        val y = py - (wy + wh / 2)
        val hx = ww / 2 + mx
        val hy = wh / 2 + my
        fun side(c: Double, o: Double, half: Double, along: Double, s: Double): Double {
            if (s < 0.3) return c - half
            val r = (along * along + s * s) / (2 * s)                  // circle through the side's ends, sagitta s
            return hypot(c - (half - r), o) - r
        }
        val d0 = side(x, y, hx, hy, bx)
        val d1 = side(-x, y, hx, hy, bx)
        val d2 = side(y, x, hy, hx, by)
        val d3 = side(-y, x, hy, hx, by)
        val m = max(max(d0, d1), max(d2, d3))
        return m + k * ln(exp((d0 - m) / k) + exp((d1 - m) / k) + exp((d2 - m) / k) + exp((d3 - m) / k))
    }

    /** +1 where the outline [a] faces the light, -1 where it faces away (its gradient, as numpy's). */
    private fun litOf(a: FloatArray, x: Int, y: Int): Double {
        val p = y * sw + x
        val gx = when (x) { 0 -> a[p + 1] - a[p]; sw - 1 -> a[p] - a[p - 1]; else -> (a[p + 1] - a[p - 1]) / 2f }.toDouble()
        val gy = when (y) { 0 -> a[p + sw] - a[p]; sh - 1 -> a[p] - a[p - sw]; else -> (a[p + sw] - a[p - sw]) / 2f }.toDouble()
        return (gx * LX + gy * LY) / (hypot(gx, gy) + 1e-6)
    }

    // ---------- the cabinet, the tube, the glass ----------

    private fun base() {
        val trim = 3 * u
        val (gx, gy) = glassMargin
        val gmax = max(max(gx, gy), 1.0)
        for (y in 0 until sh) for (x in 0 until sw) {
            val p = y * sw + x
            val i = p * 3
            val px = x + 0.5
            val py = y + 0.5
            val vx = vx(px)
            val vy = vy(py)
            val d = hypot(vx, vy)
            val nx = vx / max(d, 1e-6)
            val ny = vy / max(d, 1e-6)
            val r = radial(px, py)
            val s = sd[p].toDouble()
            val o = so[p].toDouble()
            val face = 0.45 * nx + 0.89 * ny
            if (!black) {
                // Walnut veneer: grain along each strip (mitred at the corners), streaky figure, growth lines.
                val vert = abs(nx) >= abs(ny)
                val v = (if (vert) px else py) + if (vert) streak(px, py, 160 * u, 6 * u, 11, 9 * u) else streak(px, py, 6 * u, 160 * u, 12, 9 * u)
                val fig = 0.5 + 0.5 * sin(v / (4.2 * u) + if (vert) streak(px, py, 300 * u, 30 * u, 13, 2.5) else streak(px, py, 30 * u, 300 * u, 14, 2.5))
                val st = if (vert) streak(px, py, 60 * u, 1.4 * u, 15, 1.0) else streak(px, py, 1.4 * u, 60 * u, 16, 1.0)
                val t = (0.55 * fig * fig * fig + 0.22 * st + 0.22).coerceIn(0.0, 1.0)
                val k = 1.06 - 0.16 * smooth(0.5, 1.45, r)
                c[i] = ((128 * (1 - t) + 70 * t) * k).toFloat()
                c[i + 1] = ((84 * (1 - t) + 42 * t) * k).toFloat()
                c[i + 2] = ((50 * (1 - t) + 24 * t) * k).toFloat()
                // Black surround with champagne trim, its lit side, a soft shadow on the wood.
                shade(i, 1 - smooth(0.0, 10 * u, o - trim), 0.55)
                paint(i, aa(o - trim), 150.0, 134.0, 104.0)
                val lip = aa(abs(o - 2.2 * trim / 3) - 0.6 * u) * (-litOf(so, x, y)).coerceIn(0.0, 1.0) * 40
                add(i, lip, lip, lip)
                paint(i, aa(o), 24.0, 22.0, 21.0)
                val rim = (1 - aa(s)) * aa(s - 7 * u) * (10 + 10 * face)
                add(i, rim, rim, rim)
            } else {
                // Matte charcoal plastic, a moulded step round the tube.
                val k = 1.05 - 0.18 * smooth(0.5, 1.4, r) + 0.05 * (0.5 - py / sh) + noise(px, py, 1.3 * u, 1.3 * u, 31) * 0.03
                c[i] = (58 * k).toFloat(); c[i + 1] = (58 * k).toFloat(); c[i + 2] = (61 * k).toFloat()
                val step = (1 - aa(s)) * aa(o)
                shade(i, step, 0.78)
                add(i, step * 9 * face, step * 9 * face, step * 9 * face)
                shade(i, aa(abs(o - 2 * u) - 1.0 * u), 0.55)
                shade(i, aa(abs(o - 4.5 * u) - 0.8 * u), 1.2)
            }
            // Unlit CRT glass: lighter toward the tube's edge, one soft reflection top left, dark at the picture.
            var lum = 13 + 13 * smooth(-gmax, 0.0, s)
            val q = (1 - hypot((px - wx) / (0.45 * ww), (py - wy) / (0.7 * wh))).coerceIn(0.0, 1.0)
            lum += 22 * q.pow(1.5) * smooth(-gmax, -0.3 * gmax, s)
            lum *= 1 - (1 - smooth(0.0, 6 * u, d)) * 0.55
            val m = aa(s)
            paint(i, m, 0.0, 0.0, 0.0)
            add(i, m * lum * 0.94, m * lum * 1.04, m * lum)
        }
    }

    // ---------- the parts ----------

    private fun woodParts() {
        val trim = 3 * u
        val metal = doubleArrayOf(124.0, 114.0, 94.0)
        val cap = doubleArrayOf(30.0, 28.0, 26.0)
        val clothCol = doubleArrayOf(62.0, 48.0, 36.0)
        for ((side, b) in zones(inner.first + trim, inner.second + trim)) {
            val (x0, y0, x1, y1) = b.map { it.toDouble() }
            val w = x1 - x0
            val h = y1 - y0
            if (side == "left" || side == "right") {
                val pad = max(8 * u, 0.09 * w)
                val px0 = x0 + pad
                val px1 = x1 - pad
                val pw = px1 - px0
                if (pw < 30 * u) continue                                  // no room for a panel: wood only
                if (side == "right" && pw >= 90 * u) {
                    val top = 0.07 * h
                    val bot = 0.93 * h
                    val split = top + 0.46 * (bot - top)
                    plate(box(px0, y0 + top, px1, y0 + split), metal, 8 * u, 21)
                    val r = min(0.36 * pw, 0.085 * h)
                    val kx = (px0 + px1) / 2
                    knob(kx, y0 + top + 0.26 * (split - top), r, metal, cap, 12, -2.2)
                    knob(kx, y0 + top + 0.60 * (split - top), 0.74 * r, metal, cap, 0, -0.9)
                    val wy = y0 + top + 0.82 * (split - top)
                    recess(kx - 0.18 * pw, wy, 0.34 * pw, 0.08 * (split - top), 2.0, 0.3)   // channel window
                    button(kx + 0.2 * pw, wy, 0.22 * pw, 0.07 * (split - top), doubleArrayOf(52.0, 48.0, 44.0), 2.0)
                    cloth(box(px0, y0 + split + 0.03 * h, px1, y0 + bot), clothCol, 6 * u, 12 * u)
                } else cloth(box(px0, y0 + 0.07 * h, px1, y0 + 0.93 * h), clothCol, 6 * u, 12 * u)
            } else if (side == "bottom" && h >= 55 * u) {
                val py0 = y0 + 0.10 * h
                val py1 = y1 - 0.12 * h
                cloth(box(x0 + 0.04 * w, py0, x0 + 0.40 * w, py1), clothCol, 5 * u, 12 * u)
                plate(box(x0 + 0.60 * w, py0, x0 + 0.96 * w, py1), metal, 6 * u, 22)
                val r = 0.40 * (py1 - py0)
                if (r >= 14 * u) {                                         // smaller knobs would be crumbs: left out
                    knob(x0 + 0.70 * w, (py0 + py1) / 2, r, metal, cap, 12, -2.2)
                    knob(x0 + 0.85 * w, (py0 + py1) / 2, 0.76 * r, metal, cap, 0, -0.9)
                }
            }
        }
    }

    private class Part(val led: Boolean, val at: Double, val w: Double, val h: Double, val dx: Double = 0.0, val col: DoubleArray, val r: Double = 0.0)

    private fun blackParts() {
        val key = doubleArrayOf(66.0, 66.0, 70.0)
        val pkey = doubleArrayOf(70.0, 70.0, 74.0)
        val red = doubleArrayOf(230.0, 40.0, 30.0)
        for ((side, b) in zones(inner.first + 6 * u, inner.second + 6 * u)) {
            val (x0, y0, x1, y1) = b.map { it.toDouble() }
            val w = x1 - x0
            val h = y1 - y0
            if (side == "left" || side == "right") {
                val pad = max(8 * u, 0.16 * w)
                if (w - 2 * pad < 22 * u) continue
                holes(box(x0 + pad, y0 + 0.22 * h, x1 - pad, y0 + 0.64 * h), 7 * u, 2.3 * u, 14 * u)
                if (side == "right") {
                    // Keys and the power group stay inside the speaker's width, centred under it: four keys, two, or none.
                    val avail = (w - 2 * pad) / u
                    val n = if (avail >= 4 * 28) 4 else if (avail >= 2 * 28) 2 else 0
                    place(b, true, (0 until n).map { Part(false, 0.735, 24.0, 13.0, (it - (n - 1) / 2.0) * 28, key, 3.0) }, pad / u)
                    if (avail >= 72) place(b, true, listOf(Part(false, 0.84, 44.0, 26.0, -12.0, pkey, 8.0), Part(true, 0.84, 6.0, 6.0, 30.0, red)), pad / u)
                }
            } else if (side == "bottom" && h >= 40 * u) {
                val py0 = y0 + 0.22 * h
                val py1 = y1 - 0.22 * h
                holes(box(x0 + 0.03 * w, py0, x0 + 0.24 * w, py1), 7 * u, 2.3 * u, 10 * u)
                holes(box(x0 + 0.76 * w, py0, x0 + 0.97 * w, py1), 7 * u, 2.3 * u, 10 * u)
                place(b, false, listOf(
                    Part(false, 0.46, 24.0, 13.0, col = key, r = 3.0), Part(false, 0.50, 24.0, 13.0, col = key, r = 3.0),
                    Part(false, 0.54, 24.0, 13.0, col = key, r = 3.0), Part(false, 0.62, 40.0, 22.0, col = pkey, r = 7.0),
                    Part(true, 0.68, 6.0, 6.0, col = red),
                ), 6.0)
            }
        }
    }

    /** Puts each part where it says, or leaves it out whole when it does not fit its strip with [pad] u to spare. */
    private fun place(zone: IntArray, vert: Boolean, parts: List<Part>, pad: Double) {
        val (x0, y0, x1, y1) = zone.map { it.toDouble() }
        for (p in parts) {
            val pw = p.w * u
            val ph = p.h * u
            val cx = if (vert) (x0 + x1) / 2 + p.dx * u else x0 + p.at * (x1 - x0) + p.dx * u
            val cy = if (vert) p.at * sh else (y0 + y1) / 2
            val room = if (p.led) 4.0 * min(pw, ph) / 2 * 0.6 else 0.0
            if (cx - pw / 2 - room < x0 + pad * u || cx + pw / 2 + room > x1 - pad * u ||
                cy - ph / 2 - room < y0 + pad * u || cy + ph / 2 + room > y1 - pad * u) continue
            if (p.led) led(cx, cy, pw, ph, p.col, 0.25) else button(cx, cy, pw, ph, p.col, p.r)
        }
    }

    /** Grille cloth in a recessed rounded panel: fine weave, shadow at the top edge, thin wooden bars. */
    private fun cloth(b: IntArray, col: DoubleArray, rad: Double, bars: Double) {
        val (x0, y0, x1, y1) = b.map { it.toDouble() }
        val cx = (x0 + x1) / 2
        val cy = (y0 + y1) / 2
        val p = 3.2 * u
        each(b) { i, x, y ->
            val s = rr(x, y, cx, cy, (x1 - x0) / 2, (y1 - y0) / 2, rad)
            val m = aa(s)
            val weave = 1 + 0.10 * sign(sin(2 * PI * x / p)) * sign(sin(2 * PI * y / p))
            val k = weave * (1 - 0.45 * exp(-max(y - y0, 0.0) / (5 * u)))
            paint(i, m, 0.0, 0.0, 0.0)
            add(i, m * col[0] * k, m * col[1] * k, m * col[2] * k)
            val c2 = if (y1 - y0 >= x1 - x0) x - x0 else y - y0
            val t = abs(c2 % bars - bars / 2)
            shade(i, aa(t - 0.18 * bars) * m, 1.7)
            shade(i, aa(abs(t - 0.18 * bars - 0.8 * u) - 0.6 * u) * m, 0.6)
            if (y > (y0 + y1) / 2) shade(i, aa(abs(s + 0.8 * u) - 0.8 * u), 1.35)   // lit lower lip
        }
    }

    /** Raised brushed-metal plate: drop shadow, horizontal brushing, light top edge. */
    private fun plate(b: IntArray, col: DoubleArray, rad: Double, seed: Int) {
        val (x0, y0, x1, y1) = b.map { it.toDouble() }
        val cx = (x0 + x1) / 2
        val cy = (y0 + y1) / 2
        val hx = (x1 - x0) / 2
        val hy = (y1 - y0) / 2
        each(b) { i, x, y ->
            shade(i, 1 - smooth(-2 * u, 4 * u, rr(x, y, cx + 1.5 * u, cy + 3 * u, hx, hy, rad)), 0.55)
            val s = rr(x, y, cx, cy, hx - 2 * u, hy - 2 * u, rad)
            val m = aa(s)
            val k = 1.06 - 0.14 * (y - y0) / max(1.0, y1 - y0) + streak(x - x0, y - y0, 0.7 * u, 50 * u, seed, 0.05)
            paint(i, m, 0.0, 0.0, 0.0)
            add(i, m * col[0] * k, m * col[1] * k, m * col[2] * k)
            if (y < y0 + 6 * u) shade(i, aa(abs(s + 1.0 * u) - 0.7 * u), 1.3)
        }
    }

    /** Control knob: brushed metal skirt with engraved marks and a lit bevel, a knurled black cap, a pointer, a soft shadow. */
    private fun knob(cx: Double, cy: Double, r: Double, metal: DoubleArray, cap: DoubleArray, ticks: Int, angle: Double) {
        val la = atan2(LY, LX)
        val rc = 0.62 * r
        val px = cos(angle)
        val py = sin(angle)
        each(box(cx - 1.45 * r, cy - 1.45 * r, cx + 1.55 * r, cy + 1.6 * r)) { i, x, y ->
            val dx = x - cx
            val dy = y - cy
            val rad = hypot(dx, dy) + 1e-6
            val ang = atan2(dy, dx)
            shade(i, 1 - smooth(-0.15 * r, 0.3 * r, hypot(dx - 0.10 * r, dy - 0.16 * r) - r), 0.42)
            val radial = (dx * LX + dy * LY) / rad
            val k = 1 + 0.20 * cos(2 * (ang - la)) * (rad / r) + 0.03 * sin(rad / (0.8 * u)) + 0.55 * radial * smooth(r - 3.5 * u, r, rad)
            val m = aa(rad - r)
            paint(i, m, 0.0, 0.0, 0.0)
            add(i, m * metal[0] * k, m * metal[1] * k, m * metal[2] * k)
            if (ticks > 0) {
                val step = 2 * PI / ticks
                val t = abs(posMod(ang - la + PI, step) - step / 2) * rad
                val major = Math.rint((ang - la + PI) / step).toInt() % 3 == 0
                val inRing = rad > (if (major) 0.74 * r else 0.82 * r) && rad < r - 4 * u
                if (inRing) {
                    shade(i, aa(t - 0.8 * u), 0.35)
                    if (sin(ang - la) > 0) shade(i, aa(abs(t - 1.6 * u) - 0.5 * u), 1.25)
                }
            }
            shade(i, 1 - smooth(-u, 3 * u, hypot(dx - 0.06 * r, dy - 0.1 * r) - rc), 0.45)   // cap's shadow on the skirt
            val knurl = smooth(0.80 * rc, 0.86 * rc, rad)
            val tang = -sin(ang) * LX + cos(ang) * LY
            val kc = (1 + 0.55 * radial * sq(rad / rc) + knurl * 0.9 * cos(30 * ang) * tang).coerceIn(0.3, 3.0)
            val spec = exp(-(sq(dx + 0.32 * rc) + sq(dy + 0.36 * rc)) / sq(0.16 * rc)) * (1 - knurl) * 70
            val mc = aa(rad - rc)
            paint(i, mc, 0.0, 0.0, 0.0)
            add(i, mc * (cap[0] * kc + spec), mc * (cap[1] * kc + spec), mc * (cap[2] * kc + spec))
            val along = dx * px + dy * py
            val across = -dx * py + dy * px
            if (along > 0.2 * rc && along < 0.72 * rc) {
                shade(i, aa(abs(across - 0.9 * u) - 0.6 * u), 0.6)
                paint(i, aa(abs(across) - 0.9 * u), 205.0, 198.0, 182.0)
            }
        }
    }
}
