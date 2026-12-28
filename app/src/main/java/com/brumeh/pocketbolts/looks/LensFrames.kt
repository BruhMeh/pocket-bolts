package com.brumeh.pocketbolts.looks

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Black lens, for the handhelds: pure black out to the panel's edges, two thin colour lines beside the picture (above it
 * when the sides are under 40 px at 1080 high), a red power light with a small dim glow. No name, logo, letters, inner
 * shadow or pixel grid (Looks' shader gives the grid). Drawn by us; the colours are our own. Nothing to soften on OLED:
 * black stays 0 and the colours stay as they are.
 */
internal class LensPainter(sw: Int, sh: Int, hole: Frames.Hole) : FrameCanvas(sw, sh, hole, discreet = false) {
    init {
        val x = hole.x
        val y = hole.y
        val w = hole.w
        val h = hole.h
        val side = x.toDouble()
        val top = y.toDouble()
        // One line's thickness and the gap between them: 4 and 6 px at 1080 high.
        val t = max(2, (4 * u).roundToInt())
        val gap = max(3, (6 * u).roundToInt())
        val lx: Double
        val ly: Double
        val d: Double
        if (side >= 40 * u) {
            // Beside the picture: two upright lines in the right margin, close to it; the light in the left one.
            val cx = x + w + min(side * 0.45, 60 * u).toInt()
            val (y0, y1) = if (top < 0.05 * sh) (y + (0.12 * h).toInt()) to (y + (0.88 * h).toInt()) else y to (y + h)
            bar(cx - t - gap / 2, y0, cx - gap / 2, y1, LINE_A)
            bar(cx + gap / 2 + gap % 2, y0, cx + gap / 2 + gap % 2 + t, y1, LINE_B)
            lx = x - side * 0.5
            ly = y + 0.30 * h
            d = (0.20 * side).coerceIn(9 * u, 18 * u)
        } else {
            // Above the picture: the light first, then the two lines across the top margin.
            val cy = y - (top * 0.45).toInt()
            d = (0.12 * top).coerceIn(9 * u, 18 * u)
            lx = x + 0.04 * w
            ly = cy.toDouble()
            val x0 = (lx + 2.5 * d).toInt()
            val x1 = x + (0.96 * w).toInt()
            bar(x0, cy - t - gap / 2, x1, cy - gap / 2, LINE_A)
            bar(x0, cy + gap / 2 + gap % 2, x1, cy + gap / 2 + gap % 2 + t, LINE_B)
        }
        light(lx, ly, d)
    }

    /** A solid bar from ([x0], [y0]) to ([x1], [y1]), never over the picture. */
    private fun bar(x0: Int, y0: Int, x1: Int, y1: Int, rgb: IntArray) {
        for (py in max(0, y0) until min(sh, y1)) for (px in max(0, x0) until min(sw, x1)) {
            if (inHole(px, py)) continue
            val i = (py * sw + px) * 3
            for (q in 0..2) c[i + q] = rgb[q].toFloat()
        }
    }

    /** The power light of diameter [d] at ([lx], [ly]): an antialiased dot with a lighter centre and a glow that ends at 4 × [d]. */
    private fun light(lx: Double, ly: Double, d: Double) {
        val reach = 4 * d
        for (py in max(0, (ly - reach).toInt()) until min(sh, (ly + reach).toInt() + 1)) {
            for (px in max(0, (lx - reach).toInt()) until min(sw, (lx + reach).toInt() + 1)) {
                if (inHole(px, py)) continue
                val r = hypot(px - lx, py - ly)
                val glow = if (r < reach) exp(-max(r - d / 2, 0.0) / (1.1 * d)) * 0.395 else 0.0
                val core = ((d / 2 + 0.75 - r) / 1.5).coerceIn(0.0, 1.0)
                val hot = (1 - r / (d / 2)).coerceIn(0.0, 1.0).let { it * it } * 0.65
                val i = (py * sw + px) * 3
                for (q in 0..2) {
                    val led = DOT[q] * core + (255 - DOT[q]) * hot * core
                    c[i + q] = max(c[i + q].toDouble(), max(led, GLOW[q] * glow * (1 - core))).toFloat()
                }
            }
        }
    }

    companion object {
        val LINE_A = intArrayOf(92, 70, 190)
        val LINE_B = intArrayOf(176, 52, 120)
        val GLOW = intArrayOf(235, 36, 28)
        /** Red is at its maximum, so green and blue carry the rest of the brightness. */
        val DOT = intArrayOf(255, 76, 60)
        /** The systems the lens is drawn for; the others get Black TV. */
        val SYSTEMS = setOf("gb", "gbc", "gba")
    }
}
