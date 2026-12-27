package com.brumeh.pocketbolts.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.looks.GbPalette

/** A 160x144 frame from assets/preview, as ARGB pixels. */
@Composable
private fun rememberFrame(name: String): IntArray? {
    val context = LocalContext.current
    return remember(name) {
        runCatching {
            val b = context.assets.open("preview/$name.png").use(BitmapFactory::decodeStream)
            IntArray(W * H).also { b.getPixels(it, 0, W, 0, 0, W, H) }
        }.getOrNull()
    }
}

/**
 * One game frame, sharp pixels. [palette] recolours a pure Game Boy frame; [grid] draws the dark
 * lines between pixels that the LCD grid filters add (a hint of the look, not the shader itself).
 */
@Composable
fun GamePreview(name: String, palette: GbPalette? = null, grid: Boolean = false, screen: ScreenShape? = null, frame: androidx.compose.ui.graphics.ImageBitmap? = null) {
    val pixels = rememberFrame(name) ?: return
    val image = remember(pixels, palette) {
        Bitmap.createBitmap(palette?.recolor(pixels) ?: pixels, W, H, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    if (screen != null) return OnPanel(image, screen, frame, FilterQuality.None)
    // The picture's own shape at the column's width (240 dp at most): no empty band under it.
    Canvas(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(W.toFloat() / H)) {
        val scale = minOf(size.width / W, size.height / H)
        drawImage(image, dstOffset = IntOffset.Zero, dstSize = IntSize((W * scale).toInt(), (H * scale).toInt()), filterQuality = FilterQuality.None)
        if (grid && scale >= 2) {
            val line = Color.Black.copy(alpha = 0.35f)
            for (x in 1 until W) drawLine(line, Offset(x * scale, 0f), Offset(x * scale, H * scale), strokeWidth = 1f)
            for (y in 1 until H) drawLine(line, Offset(0f, y * scale), Offset(W * scale, y * scale), strokeWidth = 1f)
        }
    }
}

/**
 * A screenshot from assets/preview/screens on this panel's outline, in [frame] if any: [crop] keeps the
 * left part of a wide shot at that width ÷ height.
 */
@Composable
fun ShotPreview(name: String, screen: ScreenShape, frame: androidx.compose.ui.graphics.ImageBitmap?, crop: Float) {
    val context = LocalContext.current
    val image = remember(name) {
        runCatching {
            val b = context.assets.open("preview/screens/$name.jpg").use(BitmapFactory::decodeStream)
            Bitmap.createBitmap(b, 0, 0, minOf(b.width, (b.height * crop).toInt()), b.height).asImageBitmap()
        }.getOrNull()
    } ?: return
    OnPanel(image, screen, frame, FilterQuality.Low)
}

/** On this panel's outline, the game where the chosen screen shape draws it, and the frame over the whole panel. */
@Composable
private fun OnPanel(image: androidx.compose.ui.graphics.ImageBitmap, screen: ScreenShape, frame: androidx.compose.ui.graphics.ImageBitmap?, quality: FilterQuality) {
    Canvas(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(screen.panelAspect)) {
        drawRect(Color.Black)
        val w = (size.width * screen.place.width).toFloat()
        val h = (size.height * screen.place.height).toFloat()
        drawImage(image, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = quality)
        frame?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
    }
}

/** A panel's shape (width ÷ height) and where a game sits on it. */
data class ScreenShape(val panelAspect: Float, val place: com.brumeh.pocketbolts.looks.ScreenFit.Placement)

/**
 * A small drawing of a screen shape: the panel's outline, [width] wide, and a game at [place] on
 * it. A fixed size, not aspectRatio: in a row that measures intrinsic heights (CardRow) an
 * aspect ratio answers for the whole tile's width and makes the tile hundreds of dp tall.
 */
@Composable
fun ShapeSketch(shape: ScreenShape, width: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val outline = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    val game = androidx.compose.material3.MaterialTheme.colorScheme.primary
    Canvas(modifier.size(width, width / shape.panelAspect)) {
        val w = (size.width * shape.place.width).toFloat()
        val h = (size.height * shape.place.height).toFloat()
        drawRect(game, topLeft = Offset((size.width - w) / 2, (size.height - h) / 2), size = androidx.compose.ui.geometry.Size(w, h))
        drawRect(outline, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
    }
}

private const val W = 160
private const val H = 144
