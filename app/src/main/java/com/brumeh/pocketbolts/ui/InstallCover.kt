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
import kotlinx.coroutines.launch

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
    private val frames = listOf("nightshift", "forty", "ramrush").mapNotNull { name ->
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
        // Not focusable: keys still reach the app below. Touchable on purpose: Android 12L+ caps an
        // untrusted FLAG_NOT_TOUCHABLE overlay at 0.8 alpha, so the page below would show through.
        // The guided setup clicks through accessibility nodes, which a cover does not block.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            // Fill the bar and cutout areas too while the bars are hidden.
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        runCatching { wm.addView(layout, params) }.onSuccess {
            root = layout; image = img; label = text
            QuietStatusBar.coverShown(context)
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
        val shown = root != null
        root?.let { runCatching { wm.removeView(it) } }
        root = null; image = null; label = null
        if (shown) QuietStatusBar.coverHidden(context)
    }
}

/**
 * While a cover is up, the status bar shows nothing (no clock, icons or pull-down): the cover cannot
 * hide the bar itself, which follows whatever app is in front underneath (an emulator, the folder
 * picker, RetroArch's core sideload), so it kept coming and going. Done with the status bar's own
 * disable flags through the shell; a mark in the prefs puts it back on the next start if this app
 * was killed with a cover up.
 */
object QuietStatusBar {
    private const val KEY = "statusbar_quiet"
    // Names from StatusBarShellCommand (Android 11-14); an unknown name is skipped without an error.
    // notification-alerts also stops heads-up and notification sounds until the bar comes back.
    private const val FLAGS = "system-icons clock notification-icons notification-alerts statusbar-expansion"
    /** Covers up in this process; the bar comes back when the last one goes. */
    private var up = 0
    // One at a time, in order: a quick show then hide must end with the bar back.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1))

    fun coverShown(context: Context) {
        if (up++ > 0) return
        val app = context.applicationContext
        scope.launch {
            prefs(app).edit().putBoolean(KEY, true).commit()
            set(app, FLAGS)
        }
    }

    fun coverHidden(context: Context) {
        if (--up > 0) return
        up = 0
        val app = context.applicationContext
        scope.launch { restore(app) }
    }

    /** At start: a bar left quiet by a run this app did not finish (killed, crashed) comes back. */
    fun restoreIfLeft(context: Context) {
        val app = context.applicationContext
        if (up == 0 && prefs(app).getBoolean(KEY, false)) scope.launch { restore(app) }
    }

    /** The mark goes only once the bar is back: with no shell yet (just started) the next resume tries again. */
    private suspend fun restore(app: Context) {
        if (set(app, "none")) prefs(app).edit().remove(KEY).apply()
    }

    private suspend fun set(app: Context, flags: String): Boolean {
        val shell = (app as? com.brumeh.pocketbolts.PocketBoltsApp)?.shell ?: return false
        return runCatching { shell.exec(com.brumeh.pocketbolts.shell.Privilege.SHELL, "cmd statusbar send-disable-flag $flags").ok }.getOrDefault(false)
    }

    private fun prefs(app: Context) = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
}
