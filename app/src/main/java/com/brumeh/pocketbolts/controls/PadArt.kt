package com.brumeh.pocketbolts.controls

import android.content.Context
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Controller drawings per body form, from `assets/pads.json` (parts in draw order, in viewport
 * units). A part with no fill is a control and is coloured by its role's state.
 */
@Serializable
data class PadArt(val colors: Map<String, String>, val forms: Map<String, Form>) {
    @Serializable
    data class Form(val viewport: List<Float>, val parts: List<Part>)

    @Serializable
    data class Part(
        val id: String,
        val role: String? = null,
        val stick: String? = null,
        val fill: String? = null,
        val stroke: String? = null,
        val strokeWidth: Float = 0f,
        val rect: List<Float>? = null,
        val radius: Float = 0f,
        val radii: Radii? = null,
        val rects: List<List<Float>>? = null,
        val circle: List<Float>? = null,
        val path: String? = null,
        val rotate: Float = 0f,
        val pivot: List<Float>? = null,
        val box: List<Float>? = null,
        val alpha: Float = 1f,
        val travel: Float = 0f,
    )

    @Serializable
    data class Radii(val top: Float, val bottom: Float)

    fun form(name: String?): Form = forms[name] ?: forms.getValue("generic")

    companion object {
        private var cached: PadArt? = null

        fun load(context: Context): PadArt = cached ?: Json { ignoreUnknownKeys = true }
            .decodeFromString(serializer(), context.assets.open("pads.json").bufferedReader().use { it.readText() })
            .also { cached = it }
    }
}

/** What the drawing needs to know about the pad right now. */
class PadState(
    val asking: Role?,
    val pressed: Set<Role>,
    val leftStick: Boolean,
    val rightStick: Boolean,
    val leftAxis: Offset,
    val rightAxis: Offset,
    val accent: Color,
    val ok: Color,
)

/** Draws [form] scaled to fit and centred, [logo] in the part that asks for it. */
fun DrawScope.drawPad(art: PadArt, form: PadArt.Form, state: PadState, logo: Painter) {
    val (vw, vh) = form.viewport
    val k = minOf(size.width / vw, size.height / vh)
    val color = { key: String -> Color(android.graphics.Color.parseColor(art.colors.getValue(key))) }
    // A stick lights up for its click and for any of its directions, as asked or pressed.
    fun controlColor(p: PadArt.Part): Color {
        val role = p.role?.let { r -> Role.entries.firstOrNull { it.name.equals(r, ignoreCase = true) } }
        val side = p.stick?.firstOrNull()
        return when {
            role != null && role == state.asking -> state.accent
            side != null && state.asking?.side == side -> state.accent
            role != null && role in state.pressed -> state.ok
            side != null && state.pressed.any { it.side == side } -> state.ok
            else -> color("button")
        }
    }
    translate((size.width - vw * k) / 2, (size.height - vh * k) / 2) {
        for (p in form.parts) {
            if (p.stick == "l" && !state.leftStick || p.stick == "r" && !state.rightStick) continue
            // The screen is a radial glow; every other part is one colour.
            val fill = when (p.fill) { null -> controlColor(p); "screen" -> null; else -> color(p.fill) }
            val stroke = p.stroke?.let { color(it) }
            val strokeStyle = Stroke(p.strokeWidth * k)
            val pivot = p.pivot?.let { Offset(it[0] * k, it[1] * k) } ?: Offset.Zero
            rotate(p.rotate, pivot) {
                p.rect?.let { r ->
                    val path = Path().apply {
                        val top = CornerRadius((p.radii?.top ?: p.radius) * k)
                        val bottom = CornerRadius((p.radii?.bottom ?: p.radius) * k)
                        addRoundRect(RoundRect(r[0] * k, r[1] * k, (r[0] + r[2]) * k, (r[1] + r[3]) * k, top, top, bottom, bottom))
                    }
                    if (fill != null) drawPath(path, fill)
                    else drawPath(path, Brush.radialGradient(
                        listOf(color("screenCentre"), color("screenEdge")),
                        Offset((r[0] + r[2] * 0.5f) * k, (r[1] + r[3] * 0.42f) * k),
                        maxOf(r[2], r[3]) * 0.75f * k,
                    ))
                    if (stroke != null) drawPath(path, stroke, style = strokeStyle)
                }
                p.rects?.forEach { r -> drawRect(fill!!, Offset(r[0] * k, r[1] * k), Size(r[2] * k, r[3] * k)) }
                p.circle?.let { (cx, cy, r) ->
                    val axis = when (p.stick) { "l" -> state.leftAxis; "r" -> state.rightAxis; else -> Offset.Zero }
                    val c = if (p.travel > 0f) Offset(cx + axis.x.coerceIn(-1f, 1f) * p.travel, cy + axis.y.coerceIn(-1f, 1f) * p.travel) else Offset(cx, cy)
                    drawCircle(fill!!, r * k, c * k)
                    if (stroke != null) drawCircle(stroke, r * k, c * k, style = strokeStyle)
                }
                p.path?.let { d ->
                    val path = PathParser().parsePathString(d).toPath().apply { transform(androidx.compose.ui.graphics.Matrix().apply { scale(k, k) }) }
                    drawPath(path, fill!!)
                    if (stroke != null) drawPath(path, stroke, style = strokeStyle)
                }
                p.box?.let { b ->
                    translate(b[0] * k, b[1] * k) { with(logo) { draw(Size(b[2] * k, b[3] * k), p.alpha) } }
                }
            }
        }
    }
}
