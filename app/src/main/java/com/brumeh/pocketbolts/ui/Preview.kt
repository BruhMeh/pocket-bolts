package com.brumeh.pocketbolts.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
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
fun GamePreview(name: String, palette: GbPalette? = null, grid: Boolean = false) {
    val pixels = rememberFrame(name) ?: return
    val image = remember(pixels, palette) {
        Bitmap.createBitmap(palette?.recolor(pixels) ?: pixels, W, H, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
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

private const val W = 160
private const val H = 144
