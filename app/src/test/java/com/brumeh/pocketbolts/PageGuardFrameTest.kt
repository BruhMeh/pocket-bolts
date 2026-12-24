package com.brumeh.pocketbolts

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.brumeh.pocketbolts.ui.NewPage
import com.brumeh.pocketbolts.ui.PageGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * With Android's own dispatcher (no Compose test clock): a page change guards clicks from the frame that composes the
 * new page, before the main thread takes anything queued after that frame, such as a second A waiting in the input queue.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PageGuardFrameTest {
    @Test fun aNewPageGuardsClicksFromTheFrameThatComposesIt() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val looper = shadowOf(Looper.getMainLooper())
        var page by mutableIntStateOf(0)
        var composed = -1
        activity.setContent {
            NewPage(page)
            SideEffect { composed = page }
        }
        looper.idleFor(Duration.ofSeconds(2))
        assertFalse("still guarded long after the first page", PageGuard.tooEarly(SystemClock.uptimeMillis()))

        page = 1
        Snapshot.sendApplyNotifications()
        // One main-thread task at a time, up to the one that composed the new page.
        repeat(1_000) { if (composed != 1) { if (looper.isIdle) looper.idleFor(Duration.ofMillis(1)) else looper.runOneTask() } }
        assertTrue("the new page never composed", composed == 1)
        assertTrue("a click right after the frame that composed the page is let through", PageGuard.tooEarly(SystemClock.uptimeMillis()))
    }
}
