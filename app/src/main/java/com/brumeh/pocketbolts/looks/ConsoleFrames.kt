package com.brumeh.pocketbolts.looks

import com.brumeh.pocketbolts.looks.Frames.smooth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/**
 * Console: each system's own machine round the game, one model seen from one angle, only parts the real
 * machine has (no logo, name or decal), each left out whole where it does not fit. Home consoles from above
 * (NES from the front), handhelds from the front with their lens bezel. SNES has two shells: [key] "snes-us"
 * or "snes-sfc" (Super Famicom and PAL). The Designer's reference maths, one light from the top left.
 */
internal class ConsolePainter(private val key: String, discreet: Boolean, sw: Int, sh: Int, hole: Frames.Hole) : FrameCanvas(sw, sh, hole, discreet) {
    init {
        var light: DoubleArray? = null
        when (key) {
            "snes-us" -> snesUs()
            "snes-sfc" -> snesSfc()
            "psx" -> ps1()
            "nes" -> nes()
            "megadrive" -> megaDrive()
            "gb" -> handheld(col(134, 132, 123), 91, col(66, 68, 82), 104.0, 16.0, 70.0, 0.10, col(235, 40, 30), 0.36, true, ::speakerGb)
            "gbc" -> handheld(col(112, 76, 142), 101, col(26, 26, 30), 92.0, 24.0, null, 0.25, col(235, 60, 30), 0.24, true, ::speakerGbc)
            "gba" -> light = gba()
            else -> error(key)
        }
        // OLED: the SNES's purple keys are its only mark, so they keep more colour.
        finish(col(24, 24, 26), keep = key.startsWith("snes"), light = light)
    }

    // ---------- placing parts ----------

    private class Part(
        val kind: Kind, val at: Double, val w: Double, val h: Double, val col: DoubleArray = GREY, val square: Boolean = false,
        val cap: Double? = null, val aspect: Double? = null, val hmax: Double = 0.8, val fx: Double = 0.0, val r: Double? = null,
        val gap: Double = 1.6, val knob: Double = 0.3,
    )

    private enum class Kind { ROUND, BUTTON, LED, KEY, SLIDER }

    /**
     * Puts each part where it says, or leaves it out whole when it does not fit its strip. Sizes up to 1 are shares
     * of the strip (width; height of the strip, or of the screen for side strips), above 1 they are u.
     */
    private fun place(zone: IntArray, side: String, parts: List<Part>, pad: Double = 6.0, clear: ((Double, Double, Double, Double) -> Boolean)? = null) {
        val (x0, y0, x1, y1) = zone.map { it.toDouble() }
        val w = x1 - x0
        val h = y1 - y0
        val vert = side == "left" || side == "right"
        for (p in parts) {
            var pw = if (p.w <= 1) p.w * w else p.w * u
            var ph = if (p.h <= 1) p.h * (if (vert) sh.toDouble() else h) else p.h * u
            p.cap?.let { pw = min(pw, it * u) }
            if (p.square) { pw = min(pw, ph); ph = pw }
            p.aspect?.let { a ->
                ph = pw / a
                if (!vert && ph > p.hmax * h) { ph = p.hmax * h; pw = ph * a }   // in a low strip the height decides
            }
            val cx = (if (vert) (x0 + x1) / 2 else x0 + p.at * w) + p.fx * w
            var cy = if (vert) p.at * sh else (y0 + y1) / 2
            val room = if (p.kind == Kind.LED) min(pw, ph) * 1.2 else 0.0
            val below = if (p.kind == Kind.KEY) 0.9 * ph + 3 * u else 0.0       // the key's track runs on in front of it
            if (below > 0 && !vert) cy -= below / 2
            if (cx - pw / 2 - room < x0 + pad * u || cx + pw / 2 + room > x1 - pad * u ||
                cy - ph / 2 - room < y0 + pad * u || cy + ph / 2 + room + below > y1 - pad * u) continue
            if (clear != null && !clear(cx, cy, pw / 2 + room, ph / 2 + room)) continue
            when (p.kind) {
                Kind.ROUND -> min(pw, ph).let { s -> button(cx, cy, s, s, p.col, 1e6, p.gap) }
                Kind.BUTTON -> button(cx, cy, pw, ph, p.col, p.r, p.gap)
                Kind.LED -> led(cx, cy, pw, ph, p.col, 0.32)
                Kind.KEY -> snesKey(cx, cy, pw, ph)
                Kind.SLIDER -> slider(cx, cy, pw, ph, p.col, p.knob)
            }
        }
    }

    private fun marks(spec: Map<String, List<Part>>, clear: ((Double, Double, Double, Double) -> Boolean)? = null) {
        for ((side, b) in zones(14 * u, 14 * u)) spec[side]?.let { place(b, side, it, clear = clear) }
    }

    private fun zone(side: String) = zones(14 * u, 14 * u).firstOrNull { it.first == side }?.second

    /** True if a part's box keeps at least [m] from the circle of radius [r] round ([cx], [cy]). */
    private fun clearOfRing(px: Double, py: Double, hx: Double, hy: Double, cx: Double, cy: Double, r: Double, m: Double): Boolean {
        val near = hypot(cx.coerceIn(px - hx, px + hx) - cx, cy.coerceIn(py - hy, py + hy) - cy)
        val far = listOf(-1, 1).flatMap { sx -> listOf(-1, 1).map { sy -> hypot(px + sx * hx - cx, py + sy * hy - cy) } }.max()
        return r < near - m || r > far + m
    }

    // ---------- shared pieces ----------

    /** A step from a higher level (above [at]) to a lower one: a light edge, the step's face in shade, its soft shadow. */
    private fun stepDown(i: Int, y: Double, at: Double, shadow: Double) {
        add(i, aa(abs(y - (at - 1.2 * u)) - 0.7 * u) * 22)
        if (y >= at && y < at + 3 * u) shade(i, 1.0, 0.62)
        if (y >= at + 3 * u) shade(i, 1 - smooth(0.0, shadow * u, y - at - 3 * u), 0.82)
    }

    /** A moulded line: dark line with a light line just below (or right of) it. */
    private fun groove(i: Int, c: Double, pos: Double, depth: Double) {
        shade(i, aa(abs(c - pos) - 0.8 * u), depth)
        shade(i, aa(abs(c - pos - 2.0 * u) - 0.7 * u), 1 + (1 - depth) * 0.5)
    }

    /** The picture sits in a shallow recess with a dark well right at it. */
    private fun recessPicture(k: Double = 0.2) = each(full) { i, x, y ->
        val d = dist(x, y)
        val rim = aa(d - 13 * u) * (1 - aa(d - 9 * u))
        shade(i, 1.0, 1 + rim * 0.2 * face(x, y))
        well(i, x, y, 9 * u, k)
    }

    private fun plastic(col: DoubleArray, seed: Int, grain: Double = 0.012, falloff: Double = 0.12) =
        each(full) { i, x, y -> set(i, col, plasticK(x, y, seed, grain, falloff)) }

    /** Slide switch: a groove and a ridged knob in it, horizontal if [w] > [h]. */
    private fun slider(cx: Double, cy: Double, w: Double, h: Double, col: DoubleArray, at: Double) {
        val hor = w >= h
        val len = if (hor) w else h
        val thick = if (hor) h else w
        val kl = 0.34 * len
        val kt = 0.78 * thick
        val kx = if (hor) cx - len / 2 + at * len + kl / 2 else cx
        val ky = if (hor) cy else cy - len / 2 + at * len + kl / 2
        val hx = if (hor) kl / 2 else kt / 2
        val hy = if (hor) kt / 2 else kl / 2
        recess(cx, cy, w, h, null, 0.22) { i, x, y ->
            drop(i, x, y, 0.5, 0.6, 1.2, 1.5) { a, b -> rr(a, b, kx, ky, hx, hy, 1.5 * u) }
            raised(i, x, y, col, ky - hy, ky + hy, bevel = 1.5) { a, b -> rr(a, b, kx, ky, hx, hy, 1.5 * u) }
            val inside = aa(rr(x, y, kx, ky, hx - 1.5 * u, hy - 1.5 * u, u))
            if (inside > 0) for (k in -1..1) {                             // grip ridges across the knob
                val c = if (hor) x - kx - k * 0.22 * 2 * hx else y - ky - k * 0.22 * 2 * hy
                shade(i, inside * aa(abs(c) - 0.5 * u), 0.6)
                shade(i, inside * aa(abs(c - 1.1 * u) - 0.4 * u), 1.3)
            }
        }
    }

    // ---------- SNES ----------

    /** US key: a purple plate sliding in a recessed track that runs on toward the front; its front lip bent down. */
    private fun snesKey(cx: Double, cy: Double, w: Double, h: Double) {
        val hx = w / 2
        val hy = h / 2
        val tl = 0.9 * h
        val fold = cy + hy - 0.30 * h
        each(box(cx - hx - 8 * u, cy - hy - 8 * u, cx + hx + 8 * u, cy + hy + tl + 8 * u)) { i, x, y ->
            sunk(i, x, y, 0.5, 2.0) { a, b -> rr(a, b, cx, cy + tl / 2, hx + 2.5 * u, hy + tl / 2 + 2.5 * u, 3 * u) }
            drop(i, x, y, 0.45, 1.0, 3.5, 4.0) { a, b -> rr(a, b, cx, cy, hx, hy, 3 * u) }
            raised(i, x, y, PURPLE, cy - hy, cy + hy, bevel = 2.0, k = 0.5, convex = 0.06, shine = 30.0) { a, b -> rr(a, b, cx, cy, hx, hy, 3 * u) }
            val s = rr(x, y, cx, cy, hx, hy, 3 * u)
            val lip = aa(max(s, fold - y))
            val t = ((y - fold) / (0.30 * h)).coerceIn(0.0, 1.0)
            shade(i, 1.0, 1 - lip * (0.30 + 0.25 * t))
            shade(i, aa(abs(y - fold) - 0.6 * u) * aa(s + 2 * u), 1.25)    // fold line catches the light
        }
    }

    /**
     * A console body from above with its own slope on each side (left, right, rear, front: width and a round or
     * flat profile), each shaded by its facing against the light, blending where they meet; with [ground], a dark
     * ground round it (the surround's tone) and the body's shadow on it.
     */
    private fun shell(cx: Double, cy: Double, hx: Double, hy: Double, radius: Double, slopes: List<Triple<Int, Double, Boolean>>, col: DoubleArray, ground: Boolean) =
        each(full) { i, x, y ->
            val s = rr(x, y, cx, cy, hx, hy, radius)
            if (ground) {
                paint(i, 1 - aa(s), GROUND, 1 + grain(x, y, 1.3 * u, 5, 0.02))
                if (s > 0) shade(i, 1 - smooth(-2 * u, 18 * u, rr(x - 4 * u, y - 8 * u, cx, cy, hx, hy, radius)), 0.6)
            }
            var k = 1.0
            for ((side, w, round) in slopes) {
                val d = when (side) { 0 -> x - (cx - hx); 1 -> (cx + hx) - x; 2 -> y - (cy - hy); else -> (cy + hy) - y }
                var t = (1 - d / w).coerceIn(0.0, 1.0)
                t = if (round) 1 - cos(t * PI / 2) else t * t * (3 - 2 * t)
                val facing = when (side) { 0 -> -LX; 1 -> LX; 2 -> -LY; else -> LY }
                k += 0.40 * facing * t - 0.06 * t
            }
            paint(i, aa(s), col, k)
        }

    /** The part of a side strip on the shell's top surface (inside its edge and slope). */
    private fun bodyZone(side: String, inset: Double, slope: Double) =
        if (side == "left") intArrayOf((inset + slope + 4 * u).toInt(), 0, (wx - 14 * u).toInt(), sh)
        else intArrayOf((wx + ww + 14 * u).toInt(), 0, (sw - inset - slope - 4 * u).toInt(), sh)

    /** US SNES from above: boxy body, the rear cartridge housing raised above the sloping front deck, its two ridges; the purple keys. */
    private fun snesUs() {
        val ground = tx >= 0.03                                            // thin sides (DMG): shell only
        val inset = if (ground) 0.30 * fpx else -40 * u
        val cx = sw / 2.0
        val cy = sh / 2.0
        val hx = sw / 2.0 - inset
        val hy = sh / 2.0 - if (ground) 10 * u else -40 * u
        val body = col(120, 120, 127)
        plastic(body, 51)
        shell(cx, cy, hx, hy, if (ground) 0.16 * fpx else 14 * u,
            listOf(Triple(0, 0.14 * fpx, true), Triple(1, 0.14 * fpx, true), Triple(2, 12 * u, false), Triple(3, 0.07 * sh, true)), body, ground)
        // The rear cartridge housing: almost the body's width, from the back to half way.
        val bx = hx - (if (ground) 0.10 * fpx else 0.12 * fpx) - 0.14 * fpx
        val top = cy - hy + 6 * u
        val bot = 0.50 * sh
        val blk = { a: Double, b: Double -> rr(a, b, cx, (top + bot) / 2, bx, (bot - top) / 2, 8 * u) }
        val ridged = FloatArray(3)
        each(full) { i, x, y ->
            val s = blk(x, y)
            val inside = aa(s)
            shade(i, 1.0, 1 - 0.20 * (1 - inside) * smooth(bot, cy + hy, y))   // the front deck slopes down, away from the light
            shade(i, 1.0, 1 + 0.16 * inside)                                    // raised housing: clear tone step
            val l = lit(x, y, blk)
            shade(i, 1.0, 1 + aa(s - 16 * u) * (1 - inside) * (0.34 * l - 0.14))   // its side and front faces
            add(i, aa(abs(s + 1.2 * u) - 0.8 * u) * l.coerceIn(0.0, 1.0) * 26)
            if (s > 16 * u) shade(i, (1 - smooth(16 * u, 56 * u, s)) * (-l).coerceIn(0.0, 1.0), 0.62)   // wide shadow on the deck
            // Two ridges on the housing, as real steps.
            val m = aa(s + 2 * u)
            if (m > 0) {
                for (q in 0..2) ridged[q] = c[i + q]
                stepDown(i, y, 0.15 * sh, 10.0)
                stepDown(i, y, 0.23 * sh, 10.0)
                for (q in 0..2) c[i + q] = (ridged[q] * (1 - m) + c[i + q] * m).toFloat()
            }
        }
        recessPicture()
        if (tx >= 0.03) {
            val slope = 0.14 * fpx
            for (side in listOf("left", "right")) {
                val z = bodyZone(side, 0.30 * fpx, slope)
                if (z[2] - z[0] > 40 * u) place(z, side, listOf(Part(Kind.KEY, 0.56, 0.84, 0.9, aspect = 2.4, cap = 180.0)))   // on the deck, in front of the housing
            }
        }
        zone("bottom")?.let {                                               // bars below the picture (DMG): the keys at the front
            place(it, "bottom", listOf(Part(Kind.KEY, 0.12, 0.2, 0.55, aspect = 2.4, hmax = 0.3), Part(Kind.KEY, 0.88, 0.2, 0.55, aspect = 2.4, hmax = 0.3)))
        }
    }

    /** Super Famicom and PAL SNES (one shell): rounded body, a recessed darker top panel, the power switch (left) and the reset key (right). */
    private fun snesSfc() {
        val ground = tx >= 0.03
        val inset = if (ground) 0.26 * fpx else -40 * u
        val slope = 0.22 * fpx
        val cx = sw / 2.0
        val cy = sh / 2.0
        val hx = sw / 2.0 - inset
        val hy = sh / 2.0 - if (ground) 10 * u else -40 * u
        plastic(SFC_LIGHT, 52)
        shell(cx, cy, hx, hy, if (ground) 0.40 * fpx else 10 * u,
            listOf(Triple(0, slope, true), Triple(1, slope, true), Triple(2, 16 * u, true), Triple(3, 0.07 * sh, true)), SFC_LIGHT, ground)
        val pw = hx - slope - 0.10 * fpx
        val panel = { a: Double, b: Double -> rr(a, b, cx, cy - 0.02 * sh, pw, hy - slope - 0.06 * sh, 0.18 * fpx) }
        each(full) { i, x, y ->
            val s = panel(x, y)
            val m = aa(s)
            if (m > 0) paint(i, m, SFC_PANEL, plasticK(x, y, 53))
            val l = lit(x, y, panel)
            val wall = smooth(-4 * u, 0.0, s) * m
            shade(i, 1.0, 1 + 0.5 * (-l).coerceIn(0.0, 1.0) * wall - 0.35 * l.coerceIn(0.0, 1.0) * wall)   // far wall lit, near wall in shade
        }
        if (tx >= 0.03) {
            val lz = bodyZone("left", inset, slope + 0.10 * fpx)
            val rz = bodyZone("right", inset, slope + 0.10 * fpx)
            if (lz[2] - lz[0] > 40 * u) place(lz, "left", listOf(Part(Kind.SLIDER, 0.56, 0.62, 0.15, col(150, 149, 146), knob = 0.10)))
            if (rz[2] - rz[0] > 40 * u) place(rz, "right", listOf(Part(Kind.BUTTON, 0.58, 0.66, 0.9, col(74, 74, 78), square = true, cap = 110.0, r = 7.0, gap = 3.5)))
        }
        zone("bottom")?.let {                                               // bars below (DMG): switch and reset at the front
            place(it, "bottom", listOf(
                Part(Kind.SLIDER, 0.12, 0.034, 0.80, col(150, 149, 146), knob = 0.10),
                Part(Kind.BUTTON, 0.88, 0.5, 0.62, col(74, 74, 78), square = true, r = 5.0, gap = 3.0),
            ))
        }
        recessPicture()
    }

    // ---------- PlayStation, NES, Mega Drive ----------

    /** PlayStation from above: the lid circle round the picture, the round buttons at the front corners, the front edge rounding down. */
    private fun ps1() {
        val cx = wx + ww / 2
        val cy = wy + wh / 2
        val r = 1.085 * max(ww, wh) / 2                                    // lid just wider than the picture
        plastic(col(116, 118, 124), 71, falloff = 0.10)
        each(full) { i, x, y ->
            val d = hypot(x - cx, y - cy)
            shade(i, aa(d - r), 1.08)
            shade(i, aa(abs(d - r) - 1.6 * u), 0.5)
            shade(i, aa(abs(d - r - 2.4 * u) - 0.8 * u), 1.18)
            stepDown(i, y, 0.95 * sh, 6.0)
        }
        val lg = col(126, 128, 134)
        marks(mapOf(
            "left" to listOf(Part(Kind.ROUND, 0.63, 0.36, 0.9, lg, square = true, cap = 84.0, fx = -0.15), Part(Kind.ROUND, 0.82, 0.60, 0.9, lg, square = true, cap = 150.0, fx = -0.15)),
            "right" to listOf(Part(Kind.ROUND, 0.82, 0.60, 0.9, lg, square = true, cap = 150.0, fx = 0.15)),
            "bottom" to listOf(Part(Kind.ROUND, 0.07, 0.5, 0.80, lg, square = true), Part(Kind.ROUND, 0.17, 0.3, 0.50, lg, square = true), Part(Kind.ROUND, 0.93, 0.5, 0.80, lg, square = true)),
        )) { px, py, hx, hy -> clearOfRing(px, py, hx, hy, cx, cy, r, 5 * u) }
        recessPicture()
    }

    /** NES from the front: light upper part with the cartridge door's outline, dark lower part, the two buttons and red light, the black column. */
    private fun nes() {
        val split = 0.62 * sh
        val front = 1 / 0.87                                                // the 16:9 screen shows 0-87 % of the front
        each(full) { i, x, y ->
            set(i, col(124, 122, 118), plasticK(x, y, 41))
            if (y >= split) paint(i, 1.0, col(78, 78, 82))
            shade(i, 1.0, 1 + grain(x, y, 1.3 * u, 42, 0.012))
            groove(i, y, split, 0.55)
        }
        zone("left")?.let { (x0, y0, _, y1) ->                               // the door's left and lower edges, on to the picture's recess
            val dl = front * 0.05 * sw
            val dt = 0.10 * sh
            val db = 0.56 * sh
            val door = { a: Double, b: Double -> rr(a, b, (dl + sw) / 2, (dt + db) / 2, (sw - dl) / 2, (db - dt) / 2, 4 * u) }
            each(intArrayOf(x0, y0, (wx - 9 * u).toInt(), y1)) { i, x, y ->
                val s = door(x, y)
                shade(i, aa(abs(s) - 0.8 * u), 0.45)
                shade(i, aa(abs(s - 1.8 * u) - 0.6 * u) * (-lit(x, y, door)).coerceIn(0.0, 1.0), 1.3)
                shade(i, aa(s), 1.03)
            }
        }
        zone("right")?.let { (_, _, x1, _) ->                                // the black column, from behind the picture to ~92 % of the screen
            val cl = front * 0.62 * sw
            val cr = front * 0.80 * sw
            val column = { a: Double, b: Double -> rr(a, b, (cl + cr) / 2, sh / 2.0, (cr - cl) / 2, sh.toDouble(), 2 * u) }
            each(intArrayOf(max(0, cl.toInt() - 4), 0, x1, sh)) { i, x, y ->
                raised(i, x, y, col(32, 32, 34), 0.0, sh.toDouble(), bevel = 2.5, k = 0.5, convex = 0.04, shine = 14.0, sdf = column)
                val m = aa(column(x, y) + 3 * u)
                shade(i, m * aa(abs(y - 0.12 * sh) - 0.8 * u), 0.55)
                add(i, m * aa(abs(y - 0.12 * sh - 2 * u) - 0.6 * u) * 10)
            }
        }
        val red = col(230, 36, 28)
        marks(mapOf(
            "left" to listOf(
                Part(Kind.LED, 0.76, 8.0, 8.0, red, fx = -0.38),
                Part(Kind.BUTTON, 0.76, 0.32, 0.9, GREY, fx = -0.10, aspect = 2.0, cap = 96.0, r = 3.0),
                Part(Kind.BUTTON, 0.76, 0.32, 0.9, GREY, fx = 0.26, aspect = 2.0, cap = 96.0, r = 3.0),
            ),
            "bottom" to listOf(
                Part(Kind.LED, 0.06, 7.0, 7.0, red),
                Part(Kind.BUTTON, 0.13, 0.08, 0.6, GREY, aspect = 2.0, r = 3.0),
                Part(Kind.BUTTON, 0.23, 0.08, 0.6, GREY, aspect = 2.0, r = 3.0),
            ),
        ))
        recessPicture()
    }

    /** Mega Drive from above: black plastic, the big raised ring round the cartridge slot, the rear vents and the power switch's panel. */
    private fun megaDrive() {
        val cx = wx + ww / 2
        val cy = wy + wh / 2
        val r = 0.86 * hypot(ww / 2, wh / 2)
        val band = 0.07 * r
        plastic(col(44, 44, 48), 61, grain = 0.02, falloff = 0.1)
        each(full) { i, x, y ->
            add(i, exp(-sq(((x / sw) * 0.6 + y / sh - 0.42) / 0.13)) * 26)
            val d = hypot(x - cx, y - cy)
            val l = ((-(x - cx) * 0.45 - (y - cy) * 0.89) / (d + 1e-6)).coerceIn(-1.0, 1.0)   // ring's top-left lit
            add(i, aa(abs(d - (r - band / 2)) - band / 2) * 12)                               // the ring stands up a little lighter
            val outer = aa(abs(d - r + 1.5 * u) - 1.5 * u)
            val inner = aa(abs(d - (r - band) - 1.5 * u) - 1.5 * u)
            add(i, (outer * l.coerceIn(0.0, 1.0) + inner * (-l).coerceIn(0.0, 1.0)) * 46)
            shade(i, 1.0, 1 - (outer * (-l).coerceIn(0.0, 1.0) + inner * l.coerceIn(0.0, 1.0)) * 0.5)
            shade(i, aa(abs(d - r - 2.5 * u) - 1.5 * u), 0.6)                                  // the ring's shadow on the body
        }
        zone("left")?.let { (x0, _, x1, _) ->
            val w = (x1 - x0).toDouble()
            if (w >= 60 * u) {
                val mid = (x0 + x1) / 2.0
                for (k in 0 until 7) recess(mid, (0.08 + k * 0.03) * sh, 0.66 * w, 0.012 * sh, 2.0, 0.2)   // rear vent slots
                recess(mid, 0.52 * sh, 0.74 * w, 0.26 * sh, 6.0, 0.55)                                    // control panel
                slider(x0 + 0.36 * w, 0.52 * sh, 0.16 * w, 0.18 * sh, col(70, 70, 74), 0.12)
            }
        }
        recessPicture(0.4)
    }

    // ---------- handhelds, front ----------

    /** A raised lens bezel (lit outer bevel, shadow on the shell), an inner lip stepping down to the glass, a dark edge at the picture. */
    private fun lensBezel(col: DoubleArray, marginU: Double, rad: Double, radBr: Double?, gloss: Double, pastEdge: Boolean = false): Pair<Double, Double> {
        val (m0x, m0y) = margin(marginU * u)
        val want = max(rad, radBr ?: 0.0) * u
        val (safeX, my, rmax) = cornerSafe(m0x, m0y, want)
        // [pastEdge]: the side outline beyond the screen by twice the radius, so no shell is left at the side corners.
        val mx = if (pastEdge) fpx + 2 * want else safeX
        val cx = wx + ww / 2
        val cy = wy + wh / 2
        val hx = ww / 2 + mx
        val hy = wh / 2 + my
        val r0 = min(rad * u, rmax)
        val rbr = radBr?.let { min(it * u, rmax) }
        val bezel = { a: Double, b: Double ->
            val r = min(if (rbr != null && a > cx && b > cy) rbr else r0, min(hx, hy))
            val qx = abs(a - cx) - (hx - r)
            val qy = abs(b - cy) - (hy - r)
            hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r
        }
        each(full) { i, x, y ->
            val s = bezel(x, y)
            if (s > -1) shade(i, 1 - smooth(-2 * u, 12 * u, s - 4 * u), 0.55)
            val k = 1 + gloss * (1 - 2 * (y - (cy - hy)) / (2 * hy)) + 0.7 * lit(x, y, bezel) * smooth(-3.5 * u, 0.0, s)
            paint(i, aa(s), col, k)
            val d = dist(x, y)
            val face = face(x, y)
            shade(i, 1.0, 1 - aa(d - 7 * u) * (1 - aa(d - 3 * u)) * 0.25)
            add(i, aa(abs(d - 7.5 * u) - 0.6 * u) * face.coerceIn(0.0, 1.0) * 22)   // the lip's lit lower edge
            well(i, x, y, 5 * u, 0.45)
        }
        return mx to my
    }

    /** A handheld from the front: even moulded plastic, the lens bezel, the power light sized to it, the speaker low on the right. */
    private fun handheld(
        shell: DoubleArray, seed: Int, bezel: DoubleArray, marginU: Double, rad: Double, radBr: Double?, gloss: Double,
        ledCol: DoubleArray, ledY: Double, ledLeft: Boolean, speaker: (IntArray, Boolean) -> Unit,
    ): Pair<Double, Double> {
        each(full) { i, x, y -> set(i, shell, plasticK(x, y, seed) * (1 + grain(x, y, 0.7 * u, seed + 7, 0.008))) }
        val (mx, my) = lensBezel(bezel, marginU, rad, radBr, gloss)
        if (mx >= 18 * u) {
            val ly = if (wh > 0.9 * sh) ledY * sh else wy + ledY * wh
            val lx = if (ledLeft) wx - 0.5 * mx else wx + ww + 0.5 * mx
            val size = max(0.25 * mx, 6.5 * u)                               // about a quarter of the side bezel, as on the Game Boy
            if (lx >= 0 && lx < sw) led(lx, ly, size, size, ledCol, 0.16)
        }
        for ((side, b) in zones(mx + 6 * u, my + 6 * u)) when (side) {
            "right" -> speaker(b, true)
            "bottom" -> speaker(b, false)
        }
        return mx to my
    }

    /** Where a speaker goes: low in a side strip, or near the right end of the bar below. */
    private fun speakerAt(b: IntArray, vert: Boolean) =
        if (vert) (b[0] + b[2]) / 2.0 to 0.80 * sh else b[2] - 0.12 * (b[2] - b[0]) to (b[1] + b[3]) / 2.0

    private fun fits(b: IntArray, cx: Double, cy: Double, s: Double) =
        cx - s / 2 >= b[0] + 6 * u && cx + s / 2 <= b[2] - 6 * u && cy - s / 2 >= b[1] + 6 * u && cy + s / 2 <= b[3] - 6 * u

    /** Game Boy: six steep slanted slots, as wide as the strip allows up to their true third of the lens. */
    private fun speakerGb(b: IntArray, vert: Boolean) {
        val s = min(if (vert) 0.72 * (b[2] - b[0]) else 0.8 * (b[3] - b[1]), 0.3 * (ww + 120 * u))
        val (cx, cy) = speakerAt(b, vert)
        if (s >= 40 * u && fits(b, cx, cy, s)) slots(cx, cy, s, 6, -1.22)
    }

    /** Game Boy Color: a round grille of holes in rings (1 + 6 + 12 + 18), up to its true 0.37 of the lens. */
    private fun speakerGbc(b: IntArray, vert: Boolean) {
        val s = min(if (vert) 0.66 * (b[2] - b[0]) else 0.8 * (b[3] - b[1]), 0.37 * (ww + 104 * u))
        val (cx, cy) = speakerAt(b, vert)
        if (s < 36 * u || !fits(b, cx, cy, s)) return
        val step = s / 2 / 3.6
        val hr = 0.28 * step
        val pts = listOf(0.0 to 0.0) + (1..3).flatMap { k -> (0 until 6 * k).map { j -> val a = 2 * PI * j / (6 * k) + k * 0.3; k * step * cos(a) to k * step * sin(a) } }
        each(box(cx - s / 2 - 2 * u, cy - s / 2 - 2 * u, cx + s / 2 + 2 * u, cy + s / 2 + 2 * u)) { i, x, y ->
            for ((px, py) in pts) sunk(i, x, y, 0.22, 0.8 * hr / u) { a, bb -> hypot(a - cx - px, bb - cy - py) - hr }
        }
    }

    /** Slanted speaker slots: each one dark, its far inner wall lit. */
    private fun slots(cx: Double, cy: Double, size: Double, n: Int, angle: Double) {
        val ca = cos(angle)
        val sa = sin(angle)
        val pitch = size / n
        val half = 0.42 * size
        val lim = (n - 1) / 2.0
        val slot = { x: Double, y: Double ->
            val a = (x - cx) * ca + (y - cy) * sa
            val p = -(x - cx) * sa + (y - cy) * ca
            val k = (if (n % 2 == 0) floor(p / pitch) + 0.5 else round(p / pitch)).coerceIn(-lim, lim)
            hypot(max(abs(a) - half, 0.0), p - k * pitch) - 0.22 * pitch
        }
        each(box(cx - size, cy - size, cx + size, cy + size)) { i, x, y -> sunk(i, x, y, 0.22, 0.18 * pitch / u, slot) }
    }

    /**
     * GBA: indigo shell, light grey shoulders at the two top corners, the light right of the lens, a slot speaker.
     * Sides under the lens bezel + 40 u: the lens runs past the side edges, the light sits in its strip right of the
     * picture (returned, so the thin side's fill keeps it), and only a whole speaker below fits.
     */
    private fun gba(): DoubleArray? {
        val speaker = { b: IntArray, vert: Boolean ->
            val s = 74 * u
            val (cx, cy) = speakerAt(b, vert)
            if (fits(b, cx, cy, s)) slots(cx, cy, s, 6, 0.0)
        }
        if (fpx < (56 + 40) * u) {
            each(full) { i, x, y -> set(i, col(86, 76, 150), plasticK(x, y, 111) * (1 + grain(x, y, 0.7 * u, 118, 0.008))) }
            val (mx, my) = lensBezel(col(42, 42, 48), 56.0, 30.0, null, 0.15, pastEdge = true)
            val strip = sw - (wx + ww)
            val d = (0.5 * strip).coerceIn(6.5 * u, 24 * u)
            val light = doubleArrayOf(wx + ww + strip / 2, if (wh > 0.9 * sh) 0.30 * sh else wy + 0.30 * wh, d)
            led(light[0], light[1], d, d, col(70, 230, 90), 0.16)
            for ((side, b) in zones(mx + 6 * u, my + 6 * u)) if (side == "bottom") speaker(b, false)
            return light
        }
        val (mx, my) = handheld(col(86, 76, 150), 111, col(42, 42, 48), 56.0, 30.0, null, 0.15, col(70, 230, 90), 0.30, false, speaker)
        for ((side, b) in zones(mx + 6 * u, my + 6 * u)) {
            val w = (b[2] - b[0]).toDouble()
            if ((side == "left" || side == "right") && w >= 50 * u) {
                val ex = (if (side == "left") b[0] else b[2]).toDouble()     // the shoulder hugs the outer top corner
                val shoulder = { a: Double, bb: Double -> rr(a, bb, ex, 0.0, 0.9 * w, 0.12 * sh, 0.10 * sh) }
                each(intArrayOf(b[0], 0, b[2], (0.2 * sh).toInt())) { i, x, y ->
                    drop(i, x, y, 0.6, 1.0, 2.0, 3.0, shoulder)
                    raised(i, x, y, col(150, 150, 156), 0.0, 0.12 * sh, bevel = 3.0, k = 0.5, convex = 0.08, sdf = shoulder)
                }
            }
        }
        return null
    }

    companion object {
        private val GREY = col(150, 148, 144)
        private val PURPLE = col(104, 88, 160)
        /** The tone of the dark surround at the picture, so the ground round a shell is not a second frame. */
        private val GROUND = col(26, 26, 29)
        private val SFC_LIGHT = col(128, 127, 124)
        private val SFC_PANEL = col(96, 96, 100)

        /** Systems with a drawing; any other draws Pattern. */
        val systems = setOf("snes", "psx", "nes", "megadrive", "gb", "gbc", "gba")

        /** The SNES shells: US (the default) and Super Famicom / PAL. */
        val snesLooks = listOf("us", "sfc")
    }
}
