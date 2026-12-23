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
internal class TvPainter(private val black: Boolean, private val discreet: Boolean, private val sw: Int, private val sh: Int, private val hole: Frames.Hole) {
    private val u = sh / 1080.0
    private val wx = hole.x.toDouble()
    private val wy = hole.y.toDouble()
    private val ww = hole.w.toDouble()
    private val wh = hole.h.toDouble()
    /** Free border per side in px and as a share of its axis. */
    private val fpx = (sw - ww) / 2
    private val fpy = (sh - wh) / 2
    private val tx = fpx / sw
    private val ty = fpy / sh
    private val c = FloatArray(sw * sh * 3)
    private val sd = FloatArray(sw * sh)
    private val so = FloatArray(sw * sh)
    private var inner = 0.0 to 0.0
    private var glassMargin = 0.0 to 0.0

    init {
        tube(if (black) 20.0 else 26.0)
        base()
        if (black) blackParts() else woodParts()
        if (discreet) darker()
        fillThin()
    }

    /** Row [y] as ARGB, 0 inside the hole. */
    fun row(y: Int, out: IntArray) {
        val inY = y >= hole.y && y < hole.y + hole.h
        for (x in 0 until sw) {
            if (inY && x >= hole.x && x < hole.x + hole.w) { out[x] = 0; continue }
            val i = (y * sw + x) * 3
            out[x] = (0xFF shl 24) or (ch(c[i]) shl 16) or (ch(c[i + 1]) shl 8) or ch(c[i + 2])
        }
    }

    private fun ch(v: Float) = v.coerceIn(0f, 255f).toInt()

    // ---------- geometry ----------

    private fun vx(x: Double) = x - x.coerceIn(wx, wx + ww)
    private fun vy(y: Double) = y - y.coerceIn(wy, wy + wh)
    private fun radial(x: Double, y: Double) = sqrt(sq((x - sw / 2.0) / (sw / 2.0)) + sq((y - sh / 2.0) / (sh / 2.0)))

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

    private inline fun lit(x: Double, y: Double, sdf: (Double, Double) -> Double): Double {
        val gx = (sdf(x + 1, y) - sdf(x - 1, y)) / 2
        val gy = (sdf(x, y + 1) - sdf(x, y - 1)) / 2
        return (gx * LX + gy * LY) / (hypot(gx, gy) + 1e-6)
    }

    // ---------- canvas ----------

    /** The pixel box of a region, as the reference rounds it: x0, y0, x1, y1. */
    private fun box(x0: Double, y0: Double, x1: Double, y1: Double) =
        intArrayOf(max(0, x0.toInt()), max(0, y0.toInt()), min(sw, ceil(x1).toInt()), min(sh, ceil(y1).toInt()))

    private inline fun each(b: IntArray, f: (Int, Double, Double) -> Unit) {
        for (y in b[1] until b[3]) for (x in b[0] until b[2]) f((y * sw + x) * 3, x + 0.5, y + 0.5)
    }

    private fun paint(i: Int, m: Double, r: Double, g: Double, b: Double) {
        if (m <= 0) return
        c[i] = (c[i] * (1 - m) + m * r).toFloat()
        c[i + 1] = (c[i + 1] * (1 - m) + m * g).toFloat()
        c[i + 2] = (c[i + 2] * (1 - m) + m * b).toFloat()
    }

    private fun shade(i: Int, m: Double, k: Double) {
        if (m == 0.0) return
        val f = (1 + (k - 1) * m).toFloat()
        c[i] *= f; c[i + 1] *= f; c[i + 2] *= f
    }

    private fun add(i: Int, r: Double, g: Double, b: Double) {
        c[i] = (c[i] + r).toFloat(); c[i + 1] = (c[i + 1] + g).toFloat(); c[i + 2] = (c[i + 2] + b).toFloat()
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

    /** Free strips beyond the tube, per side, only where the side is not thin. */
    private fun zones(ix: Double, iy: Double): List<Pair<String, IntArray>> {
        val z = mutableListOf<Pair<String, IntArray>>()
        if (tx >= 0.03 && wx - ix > 4 * u) {
            z += "left" to intArrayOf(0, 0, (wx - ix).toInt(), sh)
            z += "right" to intArrayOf(ceil(wx + ww + ix).toInt(), 0, sw, sh)
        }
        if (ty >= 0.03 && wy - iy > 4 * u) {
            z += "top" to intArrayOf(hole.x, 0, hole.x + hole.w, (wy - iy).toInt())
            z += "bottom" to intArrayOf(hole.x, ceil(wy + wh + iy).toInt(), hole.x + hole.w, sh)
        }
        return z
    }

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

    /** A recess: dark inside, its bottom-right inner wall catching the light, a fine lip on the far rim. */
    private inline fun sunk(i: Int, x: Double, y: Double, depth: Double, wall: Double, sdf: (Double, Double) -> Double) {
        val s = sdf(x, y)
        val m = aa(s)
        val l = lit(x, y, sdf)
        val k = depth + (0.85 - depth) * (-l).coerceIn(0.0, 1.0) * smooth(-wall * u, 0.0, s)
        shade(i, 1.0, 1 - m * (1 - k))
        shade(i, aa(abs(s - 0.9 * u) - 0.45 * u) * (-l).coerceIn(0.0, 1.0), 1.18)
    }

    /** A raised part: slightly domed top, bevel bright on the top-left edges, one thin shine line. */
    private inline fun raised(i: Int, x: Double, y: Double, col: DoubleArray, top: Double, bottom: Double, sdf: (Double, Double) -> Double) {
        val s = sdf(x, y)
        val m = aa(s)
        if (m <= 0) return
        val l = lit(x, y, sdf)
        val t = ((y - top) / max(1.0, bottom - top)).coerceIn(0.0, 1.0)
        val kk = 1 + 0.14 * (1 - 2 * t) + 0.6 * l * smooth(-2 * u, 0.0, s)
        val shine = aa(abs(s + 1.1 * u) - 0.45 * u) * l.coerceIn(0.0, 1.0) * 26
        paint(i, m, 0.0, 0.0, 0.0)
        add(i, m * (col[0] * kk + shine), m * (col[1] * kk + shine), m * (col[2] * kk + shine))
    }

    private fun rr(x: Double, y: Double, cx: Double, cy: Double, hx: Double, hy: Double, r0: Double): Double {
        val r = min(r0, min(hx, hy))
        val qx = abs(x - cx) - (hx - r)
        val qy = abs(y - cy) - (hy - r)
        return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r
    }

    private fun button(cx: Double, cy: Double, w: Double, h: Double, col: DoubleArray, r0: Double) {
        val hx = w / 2
        val hy = h / 2
        val r = min(r0 * u, min(hx, hy))
        val g = 1.6 * u
        each(box(cx - hx - 7 * u, cy - hy - 7 * u, cx + hx + 8 * u, cy + hy + 9 * u)) { i, x, y ->
            sunk(i, x, y, 0.3, 1.2) { a, b -> rr(a, b, cx, cy, hx + g, hy + g, r + g) }
            shade(i, 1 - smooth(-u, 1.6 * u, rr(x - 0.6 * u, y - 1.2 * u, cx, cy, hx, hy, r)), 0.55)   // soft shadow
            raised(i, x, y, col, cy - hy, cy + hy) { a, b -> rr(a, b, cx, cy, hx, hy, r) }
        }
    }

    private fun recess(cx: Double, cy: Double, w: Double, h: Double, r0: Double, depth: Double) {
        val hx = w / 2
        val hy = h / 2
        val r = min(r0 * u, min(hx, hy))
        each(box(cx - hx - 3 * u, cy - hy - 3 * u, cx + hx + 3 * u, cy + hy + 3 * u)) { i, x, y ->
            sunk(i, x, y, depth, 2.5) { a, b -> rr(a, b, cx, cy, hx, hy, r) }
        }
    }

    /** A small light in a recessed housing: lit lens with a hot centre, one glint, a dim glow. */
    private fun led(cx: Double, cy: Double, w: Double, h: Double, col: DoubleArray, glow: Double) {
        val r = min(w, h) / 2
        val big = r * 4.0
        each(box(cx - big, cy - big, cx + big, cy + big)) { i, x, y ->
            val d = hypot(x - cx, y - cy)
            sunk(i, x, y, 0.35, 1.0) { a, b -> hypot(a - cx, b - cy) - r - 1.2 * u }
            val hot = exp(-sq(d / (0.55 * r)))
            if (d > r) {
                val g = exp(-sq(max(d - r, 0.0) / (1.4 * r))) * glow
                add(i, g * col[0], g * col[1], g * col[2])
            }
            val m = aa(d - r)
            paint(i, m, 0.0, 0.0, 0.0)
            add(i, m * (col[0] * (0.75 + 0.25 * hot) + hot * (255 - col[0]) * 0.45),
                m * (col[1] * (0.75 + 0.25 * hot) + hot * (236 - col[1]) * 0.45),
                m * (col[2] * (0.75 + 0.25 * hot) + hot * (220 - col[2]) * 0.45))
            paint(i, aa(hypot(x - cx + 0.35 * r, y - cy + 0.4 * r) - 0.28 * r) * 0.7, 255.0, 250.0, 245.0)
        }
    }

    /** Perforated grille: staggered holes, each dark with its bottom-right inner wall lit; only whole holes. */
    private fun holes(b: IntArray, pitch: Double, hr: Double, rad: Double) {
        val (x0, y0, x1, y1) = b.map { it.toDouble() }
        val cx = (x0 + x1) / 2
        val cy = (y0 + y1) / 2
        val hx = (x1 - x0) / 2
        val hy = (y1 - y0) / 2
        each(b) { i, x, y ->
            val row = floor((y - y0) / pitch)
            val gx = frac((x - x0 + (row % 2) * pitch / 2) / pitch) * pitch - pitch / 2
            val gy = frac((y - y0) / pitch) * pitch - pitch / 2
            if (rr(x - gx, y - gy, cx, cy, hx, hy, rad) >= -hr - 0.5 * u) return@each
            val dd = hypot(gx, gy)
            val facing = (gx * LX + gy * LY) / (dd + 1e-6)
            val wall = (-facing).coerceIn(0.0, 1.0) * smooth(0.35 * hr, hr, dd)
            shade(i, 1.0, 1 - aa(dd - hr) * (1 - (0.22 + 0.75 * wall)))
            shade(i, aa(abs(dd - hr - 0.7 * u) - 0.4 * u) * facing.coerceIn(0.0, 1.0), 1.2)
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

    // ---------- OLED strength and thin sides ----------

    private fun inHole(x: Int, y: Int) = x >= hole.x && x < hole.x + hole.w && y >= hole.y && y < hole.y + hole.h

    /** A pixel only in thin side strips (under 3 % of its axis). */
    private fun plain(x: Int, y: Int): Boolean {
        val inX = x < hole.x || x >= hole.x + hole.w
        val inY = y < hole.y || y >= hole.y + hole.h
        val thinX = tx > 0 && tx < 0.03
        val thinY = ty > 0 && ty < 0.03
        return (inX || inY) && !((inX && !thinX) || (inY && !thinY))
    }

    /** Mean luma of the frame's drawn area (not the hole, not the thin sides), of [v] per channel value. */
    private inline fun lumArt(v: (Int) -> Double): Double {
        var sum = 0.0
        var n = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            if (inHole(x, y) || plain(x, y)) continue
            val i = (y * sw + x) * 3
            sum += 0.299 * v(i) + 0.587 * v(i + 1) + 0.114 * v(i + 2)
            n++
        }
        return if (n == 0) 0.0 else sum / n
    }

    /**
     * OLED, no halo: the drawing times k, broad areas stretched against a wide blur (30 u, so a slot does not
     * dent it), only the dark side of fine detail deepened; then mean luma 34, capped at 110.
     */
    private fun darker() {
        val m = lumArt { c[it].toDouble() }
        val k = min(1.0, DISCREET_MEAN / max(1.0, m))
        if (k >= 1.0) return
        val deep = min(1.5, 4 * k) - k
        val n = sw * sh
        val wideMean = DoubleArray(3)
        for (ch in 0..2) {
            val src = FloatArray(n) { floor(c[it * 3 + ch].coerceIn(0f, 255f)) }
            val wide = blur(src, 30 * u)
            val fine = blur(src, 1.5 * u)
            var sum = 0.0
            var cnt = 0
            for (p in 0 until n) {
                val i = p * 3 + ch
                val v = c[i].toDouble()
                if (!inHole(p % sw, p / sw) && !plain(p % sw, p / sw)) { sum += wide[p]; cnt++ }
                c[i] = (k * v + 0.8 * k * wide[p] + deep * min(v - fine[p], 0.0)).toFloat()
            }
            wideMean[ch] = if (cnt == 0) 0.0 else sum / cnt
        }
        val lift = (0.8 * k * (0.299 * wideMean[0] + 0.587 * wideMean[1] + 0.114 * wideMean[2])).toFloat()
        for (i in c.indices) c[i] -= lift
        val scale = DISCREET_MEAN / max(1.0, lumArt { c[it].coerceIn(0f, 255f).toDouble() })
        for (i in c.indices) c[i] = min(c[i] * scale.toFloat(), 110f)
    }

    /** Gaussian blur of one channel, as three box blurs (edges held). */
    private fun blur(src: FloatArray, sigma: Double): FloatArray {
        val passes = 3
        var wl = floor(sqrt(12 * sigma * sigma / passes + 1)).toInt()
        if (wl % 2 == 0) wl--
        val mIdeal = (12 * sigma * sigma - passes * wl * wl - 4 * passes * wl - 3 * passes) / (-4.0 * wl - 4)
        val m = mIdeal.roundToInt()
        var a = src.copyOf()
        var b = FloatArray(a.size)
        for (p in 0 until passes) {
            val r = ((if (p < m) wl else wl + 2) - 1) / 2
            boxPass(a, b, r, sw, sh, 1, sw)       // along rows
            boxPass(b, a, r, sh, sw, sw, 1)       // along columns
        }
        b = FloatArray(0)
        return a
    }

    /** Box blur of radius [r] along lines of [len] samples [step] apart, [lines] lines [lineStep] apart. */
    private fun boxPass(src: FloatArray, dst: FloatArray, r: Int, len: Int, lines: Int, step: Int, lineStep: Int) {
        val inv = 1f / (2 * r + 1)
        for (l in 0 until lines) {
            val o = l * lineStep
            fun at(k: Int) = src[o + k.coerceIn(0, len - 1) * step]
            var sum = 0f
            for (k in -r..r) sum += at(k)
            for (k in 0 until len) {
                dst[o + k * step] = sum * inv
                sum += at(k + r + 1) - at(k - r)
            }
        }
    }

    /**
     * A thin side is plain and continues the bars: each column (or row) runs from the colour just above the
     * window to the colour just below it, smoothed across the strip with a running median of 5, the first and
     * last 6 px fading in from the bars' own pixels.
     */
    private fun fillThin() {
        val fallback = if (black) doubleArrayOf(22.0, 22.0, 23.0) else doubleArrayOf(30.0, 20.0, 13.0)
        val x = hole.x
        val y = hole.y
        val w = hole.w
        val h = hole.h
        if (tx > 0 && tx < 0.03) for ((c0, c1) in listOf(0 to x, x + w to sw)) {
            if (c1 <= c0) continue
            if (y >= 1 && y + h + 1 <= sh) run(c1 - c0, h, { q -> (y - 1) * sw + c0 + q }, { q -> (y + h) * sw + c0 + q }) { q, j -> (y + j) * sw + c0 + q }
            else for (yy in y until y + h) for (xx in c0 until c1) fill(yy * sw + xx, fallback)
        }
        if (ty > 0 && ty < 0.03) for ((r0, r1) in listOf(0 to y, y + h to sh)) {
            if (r1 <= r0) continue
            if (x >= 1 && x + w + 1 <= sw) run(r1 - r0, w, { q -> (r0 + q) * sw + x - 1 }, { q -> (r0 + q) * sw + x + w }) { q, j -> (r0 + q) * sw + x + j }
            else for (yy in r0 until r1) for (xx in x until x + w) fill(yy * sw + xx, fallback)
        }
    }

    private fun fill(p: Int, col: DoubleArray) { for (k in 0..2) c[p * 3 + k] = col[k].toFloat() }

    /** [cols] lines, each [length] long, from the pixels [from] to the pixels [to]; [at] gives line q's pixel j. */
    private inline fun run(cols: Int, length: Int, from: (Int) -> Int, to: (Int) -> Int, at: (Int, Int) -> Int) {
        val ar = Array(cols) { q -> FloatArray(3) { c[from(q) * 3 + it] } }
        val br = Array(cols) { q -> FloatArray(3) { c[to(q) * 3 + it] } }
        val a = median5(ar)
        val b = median5(br)
        val edge = 6
        for (q in 0 until cols) for (j in 0 until length) {
            val t = (j + 0.5) / length
            for (k in 0..2) {
                var v = a[q][k] * (1 - t) + b[q][k] * t
                if (length > 2 * edge) {
                    if (j < edge) { val e = (j + 0.5) / edge; v = ar[q][k] * (1 - e) + v * e }
                    if (j >= length - edge) { val e = (j - (length - edge) + 0.5) / edge; v = br[q][k] * e + v * (1 - e) }
                }
                c[at(q, j) * 3 + k] = v.toFloat()
            }
        }
    }

    /** Running median of 5 along the line, edges held: grain goes, edges stay. */
    private fun median5(v: Array<FloatArray>): Array<FloatArray> {
        if (v.size < 2) return v
        val win = FloatArray(5)
        return Array(v.size) { q -> FloatArray(3) { k -> for (o in -2..2) win[o + 2] = v[(q + o).coerceIn(0, v.size - 1)][k]; win.sorted()[2] } }
    }

    // ---------- small maths ----------

    private fun streak(x: Double, y: Double, cellY: Double, cellX: Double, seed: Int, amp: Double) = amp * noise(x, y, cellX, cellY, seed)

    companion object {
        private const val LX = -0.45
        private const val LY = -0.89
        /** OLED: the same drawing, scaled so the frame's mean luma is 34. */
        const val DISCREET_MEAN = 34.0

        private fun aa(s: Double) = (0.5 - s).coerceIn(0.0, 1.0)
        private fun sq(v: Double) = v * v
        private fun frac(v: Double) = v - floor(v)
        private fun posMod(v: Double, m: Double) = v - floor(v / m) * m
        private fun sign(v: Double) = if (v > 0) 1.0 else if (v < 0) -1.0 else 0.0
    }
}
