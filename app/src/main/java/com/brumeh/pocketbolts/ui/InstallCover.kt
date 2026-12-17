package com.brumeh.pocketbolts.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.launch

/**
 * A full-screen cover over RetroArch while cores install: the sideload opens RetroArch once per
 * core, which would flash on screen. Shows homebrew game frames, like the installers of old games,
 * one every [FRAME_MS] whatever the steps do. Needs "display over other apps" (granted through the
 * shell); without it nothing is shown.
 */
class InstallCover(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    /** Two images on top of each other: the new frame fades in over the old one. */
    private var images: List<ImageView> = emptyList()
    private var label: TextView? = null
    private var next = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            nextFrame()
            handler.postDelayed(this, FRAME_MS)
        }
    }

    fun show() {
        if (root != null || !Settings.canDrawOverlays(context)) return
        val imgs = List(2) { ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER } }
        val stack = FrameLayout(context).apply {
            imgs.forEach { addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)) }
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
            addView(stack)
            addView(text)
        }
        // Not focusable: keys still reach the app below. Touchable on purpose: Android 12L+ caps an
        // untrusted FLAG_NOT_TOUCHABLE overlay at 0.8 alpha, so the page below would show through.
        // The guided setup clicks through accessibility nodes, which a cover does not block.
        // The screen stays on: with it off the device sleeps and the steps under the cover stall.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE,
        ).apply {
            // Fill the bar and cutout areas too while the bars are hidden.
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        runCatching { wm.addView(layout, params) }.onSuccess {
            root = layout; images = imgs; label = text
            handler.post(tick)
            QuietStatusBar.coverShown(context)
        }
    }

    /**
     * While [on], touches go to the app below: a shell tap on an app with no accessibility nodes
     * (PPSSPP). The cover is at 0.8 alpha meanwhile: Android drops a touch that passes through an
     * untrusted overlay more opaque than that. Android 13 lowers the alpha itself; 12 does not.
     * Returns once the change is on screen: updateViewLayout returns before the input dispatcher
     * has the cover's new flags, and a tap sent before that still lands on the cover.
     */
    suspend fun passTouches(on: Boolean) {
        val r = root ?: return
        val p = r.layoutParams as? WindowManager.LayoutParams ?: return
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        p.flags = if (on) p.flags or flag else p.flags and flag.inv()
        p.alpha = if (on) MAX_PASS_ALPHA else 1f
        runCatching { wm.updateViewLayout(r, p) }.onFailure { return }
        if (!on) return
        // A frame drawn after the change committed: the window's input info goes out with that transaction.
        kotlinx.coroutines.withTimeoutOrNull(500) {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { c ->
                r.viewTreeObserver.registerFrameCommitCallback { if (c.isActive) c.resumeWith(Result.success(Unit)) }
                r.invalidate()
            }
        }
        // shortcut: no signal from the input dispatcher itself; a margin after the commit instead.
        kotlinx.coroutines.delay(100)
    }

    /** The caption under the frames ("Installing SameBoy (3/18)"). */
    fun update(caption: String) {
        label?.text = caption
    }

    /** The next frame fades in over the one shown (decoded now: one bitmap at a time in memory). */
    private fun nextFrame() {
        val (back, front) = images.takeIf { it.size == 2 } ?: return
        val f = FRAMES[next++ % FRAMES.size]
        val bitmap = runCatching { context.assets.open(f.asset).use(BitmapFactory::decodeStream) }.getOrNull() ?: return
        // Game Boy frames are pixel art: sharp pixels, no filtering when scaled up.
        back.setImageDrawable(front.drawable)
        back.alpha = 1f
        front.setImageDrawable(BitmapDrawable(context.resources, bitmap).apply { isFilterBitmap = !f.pixelArt })
        front.alpha = 0f
        front.animate().alpha(1f).setDuration(FADE_MS).withEndAction { back.setImageDrawable(null) }.start()
    }

    fun hide() {
        val shown = root != null
        handler.removeCallbacks(tick)
        images.forEach { it.animate().cancel() }
        root?.let { runCatching { wm.removeView(it) } }
        root = null; images = emptyList(); label = null
        if (shown) QuietStatusBar.coverHidden(context)
    }

    /** A frame: an asset, whether it is pixel art, and its credit line (null: Fourshade's, credited apart). */
    data class Frame(val asset: String, val pixelArt: Boolean, val credit: String? = null)

    companion object {
        const val FRAME_MS = 5_000L
        /** maximum_obscuring_opacity_for_touch's default: the most a touch may pass through. */
        private const val MAX_PASS_ALPHA = 0.8f
        private const val FADE_MS = 500L

        private fun gb(name: String) = Frame("preview/$name.png", pixelArt = true)
        private fun shot(name: String, credit: String) = Frame("preview/screens/$name.jpg", pixelArt = false, credit = credit)

        /**
         * In this order: Fourshade's Game Boy frames, then screenshots of free homebrew games (the
         * README's, re-encoded), each with its credit for About and NOTICE.
         */
        val FRAMES = listOf(
            gb("forty"),
            gb("ramrush"),
            gb("nightshift"),
            shot("sms-raposa-do-sol", "Raposa do Sol (Master System): tibonev. MIT, Copyright (c) 2024 tibonev. https://tibone.itch.io/raposa-do-sol"),
            shot("gba-the-hat-chooses-the-wizard", "The Hat Chooses the Wizard (Game Boy Advance): Gwilym and Corwin (LostImmortal, setsquare). Code MPL-2.0, art CC BY-SA 4.0. https://lostimmortal.itch.io/the-hat-chooses-the-wizard"),
            shot("ps1-tetrade", "Tetrade (PlayStation): Logan Campbell. MIT, Copyright (c) 2024 Logan Campbell. https://github.com/Logan-Campbell/Tetrade"),
            shot("nds-blimp-chicken-ds", "Blimp Chicken DS (Nintendo DS): TJ M. CC0 1.0. https://my-name-is-tj.itch.io/blimp-chicken-ds"),
            shot("dc-dreamcrawler", "DreamCrawler (Dreamcast): Jumble! Devs. GPL-3.0. https://jumbledevs.itch.io/dreamcrawler"),
            shot("pce-cd-space-ava-201", "Space Ava 201 (PC Engine CD): Nicole Express. CC BY-SA 4.0. https://nicole-express.itch.io/space-ava-201"),
            shot("snes-unarmed", "Unarmed (Super Nintendo): Ties Stuij (verzonken). GPL-3.0. https://verzonken.itch.io/unarmed"),
        )

        /** The screenshots' credits, one per line (About). */
        val credits get() = FRAMES.mapNotNull { it.credit }.joinToString("\n")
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
