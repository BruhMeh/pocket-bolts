package com.brumeh.pocketbolts.looks

import com.brumeh.pocketbolts.looks.Frames.noise
import com.brumeh.pocketbolts.looks.Frames.smooth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A frame drawn whole into one float canvas (shapes with soft edges, relief lit from the top left, and the
 * OLED strength look at neighbours), then handed out row by row. The Designer's reference maths: all sizes in
 * u (panel height / 1080), the hole is the game's window. Subclasses draw, then call [finish].
 */
internal abstract class FrameCanvas(protected val sw: Int, protected val sh: Int, protected val hole: Frames.Hole, private val discreet: Boolean) {
    protected val u = sh / 1080.0
    protected val wx = hole.x.toDouble()
    protected val wy = hole.y.toDouble()
    protected val ww = hole.w.toDouble()
    protected val wh = hole.h.toDouble()
    /** Free border per side in px and as a share of its axis. */
    protected val fpx = (sw - ww) / 2
    protected val fpy = (sh - wh) / 2
    protected val tx = fpx / sw
    protected val ty = fpy / sh
    protected val c = FloatArray(sw * sh * 3)

    /** Row [y] as ARGB, 0 inside the hole. */
    fun row(y: Int, out: IntArray) {
        val inY = y >= hole.y && y < hole.y + hole.h
        for (x in 0 until sw) {
            if (inY && x >= hole.x && x < hole.x + hole.w) { out[x] = 0; continue }
            val i = (y * sw + x) * 3
            // OLED: dithered to 8 bits (0 stays 0); LCD: as drawn.
            val t = if (discreet) Frames.dither(x, y).toFloat() else 0f
            out[x] = (0xFF shl 24) or (ch(c[i] + t) shl 16) or (ch(c[i + 1] + t) shl 8) or ch(c[i + 2] + t)
        }
    }

    private fun ch(v: Float) = v.coerceIn(0f, 255f).toInt()

    /** After drawing: the OLED strength when [discreet] (with [keep] the purple keys keep more colour), then the thin sides. */
    protected fun finish(fallback: DoubleArray, keep: Boolean = false, light: DoubleArray? = null) {
        if (discreet) { darker(keep); oledBlacks() }
        // [light] (x, y, diameter) in a thin side survives its plain fill: its pixels are kept from before the fill.
        val spot = light?.let { (lx, ly, d) -> box(lx - 0.8 * d - 3 * u, ly - 0.8 * d - 3 * u, lx + 0.8 * d + 3 * u, ly + 0.8 * d + 3 * u) }
        val kept = spot?.let { b -> FloatArray((b[2] - b[0]) * (b[3] - b[1]) * 3).also { k -> var n = 0; each(b) { i, _, _ -> for (q in 0..2) k[n++] = c[i + q] } } }
        fillThin(fallback)
        if (light != null && spot != null && kept != null) {
            val (lx, ly, d) = light
            var n = 0
            each(spot) { i, x, y ->
                val m = (1 - smooth(0.8 * d, 0.8 * d + 3 * u, hypot(x - lx, y - ly))).toFloat()
                for (q in 0..2) c[i + q] = c[i + q] * (1 - m) + kept[n++] * m
            }
        }
    }

    // ---------- geometry ----------

    protected fun vx(x: Double) = x - x.coerceIn(wx, wx + ww)
    protected fun vy(y: Double) = y - y.coerceIn(wy, wy + wh)
    /** Distance to the picture. */
    protected fun dist(x: Double, y: Double) = hypot(vx(x), vy(y))
    protected fun radial(x: Double, y: Double) = sqrt(sq((x - sw / 2.0) / (sw / 2.0)) + sq((y - sh / 2.0) / (sh / 2.0)))
    /** 0.45 nx + 0.89 ny: how the outward normal faces the bottom right (away from the light). */
    protected fun face(x: Double, y: Double): Double {
        val vx = vx(x)
        val vy = vy(y)
        val d = max(hypot(vx, vy), 1e-6)
        return 0.45 * vx / d + 0.89 * vy / d
    }

    /** Grow the window by [want] but never past 60 % of the free space on that axis. */
    protected fun margin(want: Double) = (if (fpx > 0) min(want, 0.6 * fpx) else 0.0) to (if (fpy > 0) min(want, 0.6 * fpy) else 0.0)

    /** Margins and corner radius for an outline grown from the window that passes outside its corners; thin or no room: runs on. */
    protected fun cornerSafe(gx0: Double, gy0: Double, want: Double): Triple<Double, Double, Double> {
        var gx = gx0
        var gy = gy0
        if (tx < 0.03) gx = if (tx <= 0) 0.6 * want else 2 * want
        if (ty < 0.03) gy = if (ty <= 0) 0.6 * want else 2 * want
        var r = want
        while (r > min(gx, gy) && hypot(max(r - gx, 0.0), max(r - gy, 0.0)) > r - 3 * u) r *= 0.95
        return Triple(gx, gy, r)
    }

    /** Free strips beyond [ix]/[iy] round the picture, per side, only where the side is not thin. */
    protected fun zones(ix: Double, iy: Double): List<Pair<String, IntArray>> {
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

    protected inline fun lit(x: Double, y: Double, sdf: (Double, Double) -> Double): Double {
        val gx = (sdf(x + 1, y) - sdf(x - 1, y)) / 2
        val gy = (sdf(x, y + 1) - sdf(x, y - 1)) / 2
        return (gx * LX + gy * LY) / (hypot(gx, gy) + 1e-6)
    }

    protected fun rr(x: Double, y: Double, cx: Double, cy: Double, hx: Double, hy: Double, r0: Double): Double {
        val r = min(r0, min(hx, hy))
        val qx = abs(x - cx) - (hx - r)
        val qy = abs(y - cy) - (hy - r)
        return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r
    }

    // ---------- canvas ----------

    /** The pixel box of a region, as the reference rounds it: x0, y0, x1, y1. */
    protected fun box(x0: Double, y0: Double, x1: Double, y1: Double) =
        intArrayOf(max(0, x0.toInt()), max(0, y0.toInt()), min(sw, ceil(x1).toInt()), min(sh, ceil(y1).toInt()))

    protected val full get() = intArrayOf(0, 0, sw, sh)

    protected inline fun each(b: IntArray, f: (Int, Double, Double) -> Unit) {
        for (y in b[1] until b[3]) for (x in b[0] until b[2]) f((y * sw + x) * 3, x + 0.5, y + 0.5)
    }

    protected fun paint(i: Int, m: Double, r: Double, g: Double, b: Double) {
        if (m <= 0) return
        c[i] = (c[i] * (1 - m) + m * r).toFloat()
        c[i + 1] = (c[i + 1] * (1 - m) + m * g).toFloat()
        c[i + 2] = (c[i + 2] * (1 - m) + m * b).toFloat()
    }

    protected fun paint(i: Int, m: Double, col: DoubleArray, k: Double = 1.0) = paint(i, m, col[0] * k, col[1] * k, col[2] * k)

    protected fun shade(i: Int, m: Double, k: Double) {
        if (m == 0.0) return
        val f = (1 + (k - 1) * m).toFloat()
        c[i] *= f; c[i + 1] *= f; c[i + 2] *= f
    }

    protected fun add(i: Int, r: Double, g: Double, b: Double) {
        c[i] = (c[i] + r).toFloat(); c[i + 1] = (c[i + 1] + g).toFloat(); c[i + 2] = (c[i + 2] + b).toFloat()
    }

    protected fun add(i: Int, v: Double) = add(i, v, v, v)

    protected fun set(i: Int, col: DoubleArray, k: Double) {
        c[i] = (col[0] * k).toFloat(); c[i + 1] = (col[1] * k).toFloat(); c[i + 2] = (col[2] * k).toFloat()
    }

    /** Matte moulded plastic's brightness: a soft top light, darker toward the screen corners, fine grain. */
    protected fun plasticK(x: Double, y: Double, seed: Int, grain: Double = 0.012, falloff: Double = 0.12) =
        1.05 - falloff * smooth(0.5, 1.4, radial(x, y)) + 0.05 * (0.5 - y / sh) + noise(x, y, 1.3 * u, 1.3 * u, seed) * grain

    protected fun grain(x: Double, y: Double, cell: Double, seed: Int, amp: Double) = noise(x, y, cell, cell, seed) * amp

    protected fun streak(x: Double, y: Double, cellY: Double, cellX: Double, seed: Int, amp: Double) = amp * noise(x, y, cellX, cellY, seed)

    // ---------- relief ----------

    /** A recess: dark inside, its bottom-right inner wall catching the light, a fine lip on the far rim. */
    protected inline fun sunk(i: Int, x: Double, y: Double, depth: Double, wall: Double, sdf: (Double, Double) -> Double) {
        val s = sdf(x, y)
        if (s > 3 * u) return
        val m = aa(s)
        val l = lit(x, y, sdf)
        val k = depth + (0.85 - depth) * (-l).coerceIn(0.0, 1.0) * smooth(-wall * u, 0.0, s)
        shade(i, 1.0, 1 - m * (1 - k))
        shade(i, aa(abs(s - 0.9 * u) - 0.45 * u) * (-l).coerceIn(0.0, 1.0), 1.18)
    }

    /** A raised part: slightly domed top, bevel bright on the top-left edges, one thin shine line. */
    protected inline fun raised(
        i: Int, x: Double, y: Double, col: DoubleArray, top: Double, bottom: Double,
        bevel: Double = 2.0, k: Double = 0.6, convex: Double = 0.14, shine: Double = 26.0, sdf: (Double, Double) -> Double,
    ) {
        val s = sdf(x, y)
        val m = aa(s)
        if (m <= 0) return
        val l = lit(x, y, sdf)
        val t = ((y - top) / max(1.0, bottom - top)).coerceIn(0.0, 1.0)
        val kk = 1 + convex * (1 - 2 * t) + k * l * smooth(-bevel * u, 0.0, s)
        val sh = aa(abs(s + 1.1 * u) - 0.45 * u) * l.coerceIn(0.0, 1.0) * shine
        paint(i, m, 0.0, 0.0, 0.0)
        add(i, m * (col[0] * kk + sh), m * (col[1] * kk + sh), m * (col[2] * kk + sh))
    }

    /** Soft shadow of a raised part, cast down and right. */
    protected inline fun drop(i: Int, x: Double, y: Double, strength: Double, dx: Double, dy: Double, soft: Double, sdf: (Double, Double) -> Double) =
        shade(i, 1 - smooth(-u, soft * u, sdf(x - dx * u, y - dy * u)), strength)

    /** Dark well right at the picture: nothing bright touches the game. */
    protected fun well(i: Int, x: Double, y: Double, width: Double, k: Double) = shade(i, 1 - smooth(0.0, width, dist(x, y)), k)

    // ---------- parts ----------

    protected fun button(cx: Double, cy: Double, w: Double, h: Double, col: DoubleArray, r0: Double?, gap: Double = 1.6) {
        val hx = w / 2
        val hy = h / 2
        val r = if (r0 == null) min(hx, hy) * 0.35 else min(r0 * u, min(hx, hy))
        val g = gap * u
        each(box(cx - hx - 7 * u, cy - hy - 7 * u, cx + hx + 8 * u, cy + hy + 9 * u)) { i, x, y ->
            sunk(i, x, y, 0.3, 1.2) { a, b -> rr(a, b, cx, cy, hx + g, hy + g, r + g) }
            drop(i, x, y, 0.55, 0.6, 1.2, 1.6) { a, b -> rr(a, b, cx, cy, hx, hy, r) }
            raised(i, x, y, col, cy - hy, cy + hy) { a, b -> rr(a, b, cx, cy, hx, hy, r) }
        }
    }

    protected fun recess(cx: Double, cy: Double, w: Double, h: Double, r0: Double?, depth: Double = 0.25, more: ((Int, Double, Double) -> Unit)? = null) {
        val hx = w / 2
        val hy = h / 2
        val r = if (r0 == null) min(hx, hy) * 0.5 else min(r0 * u, min(hx, hy))
        each(box(cx - hx - 3 * u, cy - hy - 3 * u, cx + hx + 3 * u, cy + hy + 3 * u)) { i, x, y ->
            sunk(i, x, y, depth, 2.5) { a, b -> rr(a, b, cx, cy, hx, hy, r) }
            more?.invoke(i, x, y)
        }
    }

    /** A small light in a recessed housing: lit lens with a hot centre, one glint, a dim glow. */
    protected fun led(cx: Double, cy: Double, w: Double, h: Double, col: DoubleArray, glow: Double) {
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
    protected fun holes(b: IntArray, pitch: Double, hr: Double, rad: Double, depth: Double = 0.22) {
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
            shade(i, 1.0, 1 - aa(dd - hr) * (1 - (depth + 0.75 * wall)))
            shade(i, aa(abs(dd - hr - 0.7 * u) - 0.4 * u) * facing.coerceIn(0.0, 1.0), 1.2)
        }
    }

    // ---------- OLED strength and thin sides ----------

    protected fun inHole(x: Int, y: Int) = x >= hole.x && x < hole.x + hole.w && y >= hole.y && y < hole.y + hole.h

    /** A pixel only in thin side strips (under 3 % of its axis). */
    protected fun plain(x: Int, y: Int): Boolean {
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
     * dent it), only the dark side of fine detail deepened; then mean luma 34, capped at 110. With [keep],
     * purple pixels (blue over green by more than 18) keep 60 % of their colour instead (the SNES keys).
     */
    private fun darker(keep: Boolean) {
        val m = lumArt { c[it].toDouble() }
        val k = min(1.0, DISCREET_MEAN / max(1.0, m))
        if (k >= 1.0) return
        // The SNES keys before darkening: where they are and their colour.
        val kept = if (!keep) null else (0 until sw * sh).filter { p -> c[p * 3 + 2] - c[p * 3 + 1] > 18 }.let { idx ->
            idx.toIntArray() to FloatArray(idx.size * 3) { c[idx[it / 3] * 3 + it % 3] }
        }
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
        kept?.let { (idx, rgb) ->
            for ((j, p) in idx.withIndex()) {
                val w = ((rgb[j * 3 + 2] - rgb[j * 3 + 1] - 18) / 18f).coerceIn(0f, 1f)
                for (q in 0..2) c[p * 3 + q] = c[p * 3 + q] * (1 - w) + w * min(rgb[j * 3 + q] * 0.6f, 110f)
            }
        }
    }

    /**
     * OLED: [Frames.oledTone] over the whole canvas at the frame's line level, the 99th percentile of luma over the
     * art (not the hole, not thin sides), read from a histogram in 0.01 steps so no second picture is held.
     */
    private fun oledBlacks() {
        val bins = IntArray(25601)
        var n = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            if (inHole(x, y) || plain(x, y)) continue
            val i = (y * sw + x) * 3
            bins[((0.299 * c[i] + 0.587 * c[i + 1] + 0.114 * c[i + 2]) * 100).toInt().coerceIn(0, bins.size - 1)]++
            n++
        }
        if (n == 0) return
        val rank = 0.99 * (n - 1)
        var seen = 0
        var bin = 0
        while (seen + bins[bin] <= rank) seen += bins[bin++]
        val p = (bin + 0.5) / 100
        val v = DoubleArray(3)
        for (i in 0 until sw * sh) {
            for (k in 0..2) v[k] = c[i * 3 + k].toDouble()
            Frames.oledTone(v, p)
            for (k in 0..2) c[i * 3 + k] = v[k].toFloat()
        }
    }

    /** Gaussian blur of one channel, as three box blurs (edges held). */
    private fun blur(src: FloatArray, sigma: Double): FloatArray {
        val passes = 3
        var wl = floor(sqrt(12 * sigma * sigma / passes + 1)).toInt()
        if (wl % 2 == 0) wl--
        val m = ((12 * sigma * sigma - passes * wl * wl - 4 * passes * wl - 3 * passes) / (-4.0 * wl - 4)).roundToInt()
        val a = src.copyOf()
        val b = FloatArray(a.size)
        for (p in 0 until passes) {
            val r = ((if (p < m) wl else wl + 2) - 1) / 2
            boxPass(a, b, r, sw, sh, 1, sw)
            boxPass(b, a, r, sh, sw, sw, 1)
        }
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
    private fun fillThin(fallback: DoubleArray) {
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

    companion object {
        const val LX = -0.45
        const val LY = -0.89
        /** OLED: the same drawing, scaled so the frame's mean luma is 34. */
        const val DISCREET_MEAN = 34.0

        fun aa(s: Double) = (0.5 - s).coerceIn(0.0, 1.0)
        fun sq(v: Double) = v * v
        fun frac(v: Double) = v - floor(v)
        fun col(r: Int, g: Int, b: Int) = doubleArrayOf(r.toDouble(), g.toDouble(), b.toDouble())
        fun posMod(v: Double, m: Double) = v - floor(v / m) * m
        fun sign(v: Double) = if (v > 0) 1.0 else if (v < 0) -1.0 else 0.0
    }
}
