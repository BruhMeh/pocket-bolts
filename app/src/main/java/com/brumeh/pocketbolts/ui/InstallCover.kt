package com.brumeh.pocketbolts.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A full-screen cover over RetroArch while cores install: the sideload opens RetroArch once per
 * core, which would flash on screen. Shows homebrew game frames, like the installers of old games.
 * Needs "display over other apps" (granted through the shell); without it nothing is shown.
 */
class InstallCover(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var image: ImageView? = null
    private var label: TextView? = null
    private val frames = listOf("ramrush", "forty").mapNotNull { name ->
        runCatching { context.assets.open("preview/$name.png").use(BitmapFactory::decodeStream) }.getOrNull()
    }

    fun show() {
        if (root != null || !Settings.canDrawOverlays(context)) return
        val img = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val text = TextView(context).apply {
            setTextColor(Color.rgb(0xE6, 0xE6, 0xE8))
            typeface = context.resources.getFont(com.brumeh.pocketbolts.R.font.chakra_petch_bold)
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 48)
        }
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(0x11, 0x12, 0x14))
            setPadding(0, 48, 0, 0)
            addView(img)
            addView(text)
        }
        // Not focusable or touchable: input still reaches whatever is below.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            // Fill the bar and cutout areas too while the bars are hidden.
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        runCatching { wm.addView(layout, params) }.onSuccess {
            root = layout; image = img; label = text
        }
    }

    /** Next frame and caption ("Installing SameBoy (3/18)"). */
    fun update(step: Int, caption: String) {
        val img = image ?: return
        frames.getOrNull(step % frames.size.coerceAtLeast(1))?.let { b ->
            // Sharp pixels: no filtering when the frame is scaled up.
            img.setImageDrawable(BitmapDrawable(context.resources, b).apply { isFilterBitmap = false })
        }
        label?.text = caption
    }

    fun hide() {
        root?.let { runCatching { wm.removeView(it) } }
        root = null; image = null; label = null
    }
}
