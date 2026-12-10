package com.brumeh.pocketbolts.retroarch

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Choreographer
import android.view.Display
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Some panels run off the rate Android reports (the Micro Classic: 60.66 Hz reported as 60.0).
 * RetroArch then paces to the wrong rate and drops a frame every few seconds, so the profile gets
 * the measured rate as `video_refresh_rate` when it is clearly off.
 */
object RefreshRate {
    const val KEY = "video_refresh_rate"
    private const val FRAMES = 90

    /** The value to write, or null to leave RetroArch's own. */
    fun configValue(vsyncNanos: List<Long>, reported: Float): String? {
        val hz = measuredHz(vsyncNanos) ?: return null
        // 120 Hz and VRR modes are left alone; a measurement far from the reported rate is another mode.
        if (reported > 65f || abs(hz - reported) <= 0.2 || abs(hz - reported) > 3) return null
        return String.format(Locale.ROOT, "%.3f", hz)
    }

    /**
     * Frames over the whole span, so per-frame jitter cancels out; a gap of two periods (a missed
     * callback) counts as two frames. Null when most gaps are not near the median period.
     */
    fun measuredHz(vsyncNanos: List<Long>): Double? {
        val gaps = vsyncNanos.zipWithNext { a, b -> b - a }
        if (gaps.size < 30 || gaps.any { it <= 0 }) return null
        val median = gaps.sorted()[gaps.size / 2]
        if (gaps.count { abs(it - median) < median / 10 } < gaps.size / 2) return null
        val frames = gaps.sumOf { Math.round(it.toDouble() / median) }
        return frames * 1e9 / (vsyncNanos.last() - vsyncNanos.first())
    }

    /** About 1.5 s of vsync timestamps from this process's Choreographer, then the decision. */
    suspend fun measure(context: Context): Map<String, String> {
        val reported = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
            ?: return emptyMap()
        // shortcut: no frames for 3 s (screen off) means no change; the next profile apply measures again.
        val times = withTimeoutOrNull(3000) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<List<Long>> { cont ->
                    val out = ArrayList<Long>(FRAMES)
                    val choreographer = Choreographer.getInstance()
                    val cb = object : Choreographer.FrameCallback {
                        override fun doFrame(t: Long) {
                            out += t
                            if (out.size < FRAMES && cont.isActive) choreographer.postFrameCallback(this) else cont.resume(out)
                        }
                    }
                    choreographer.postFrameCallback(cb)
                }
            }
        } ?: return emptyMap()
        return configValue(times, reported)?.let { mapOf(KEY to it) } ?: emptyMap()
    }
}
