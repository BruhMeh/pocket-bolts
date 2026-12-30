package com.brumeh.pocketbolts

import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.brumeh.pocketbolts.automation.AppTexts
import com.brumeh.pocketbolts.automation.ArmsxPrefsRoute
import com.brumeh.pocketbolts.automation.GuidedSetupStopped
import com.brumeh.pocketbolts.automation.Screen
import com.brumeh.pocketbolts.automation.SetupAutomation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The end of an ARMSX restore, on the windows Android lists around the file picker and the app's restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ArmsxRestoreSeenTest {
    private val pkg = "com.nanodata.armsx"
    private val service = Robolectric.buildService(SetupAutomation::class.java).get()

    /** An app window [id]; with no [texts] it is listed, but its content can't be read. A press on one of them gives its text to [press]. */
    private fun window(id: Int, vararg texts: String, press: (String?) -> Unit = {}): AccessibilityWindowInfo = AccessibilityWindowInfo.obtain().also { w ->
        shadowOf(w).setId(id)
        shadowOf(w).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
        if (texts.isNotEmpty()) shadowOf(w).setRoot(node(w).also { root -> texts.forEach { t -> shadowOf(root).addChild(node(w, t, press)) } })
    }

    private fun node(w: AccessibilityWindowInfo, text: String? = null, press: (String?) -> Unit = {}) = AccessibilityNodeInfo.obtain().apply {
        packageName = pkg
        this.text = text
        shadowOf(this).setAccessibilityWindowInfo(w)
        shadowOf(this).setOnPerformActionListener { _, _ -> press(text); true }
    }

    /** The stop reason, null when the restore counts as done. [before]: the windows listed as Restore is pressed; [after]: once the zip is picked. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun end(before: List<AccessibilityWindowInfo>, active: AccessibilityWindowInfo, after: List<AccessibilityWindowInfo>): String? {
        val screen = Screen(service)
        shadowOf(service).setRootInActiveWindow(active.root)
        shadowOf(service).setWindows(before)
        val route = ArmsxPrefsRoute(RuntimeEnvironment.getApplication(), screen)
        val run = CoroutineScope(Dispatchers.Main).async {
            runCatching {
                route.restore(pkg, AppTexts.ENGLISH) {
                    shadowOf(service).setRootInActiveWindow(after.last().root)
                    shadowOf(service).setWindows(after)
                }
            }.exceptionOrNull()
        }
        repeat(1000) { if (!run.isCompleted) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)) }
        return run.getCompleted()?.let { if (it is GuidedSetupStopped) it.message else throw it }
    }

    @Test fun theRestartIsSeenByItsNewWindow() {
        val app = window(10, "Restore app data")
        assertEquals(null, end(listOf(app), app, listOf(window(12, "Library"))))
    }

    @Test fun theRestartIsSeenWhenOnlyTheClosingPickerWasListed() {
        // The picker closing over the app is still the only window listed, and it can't be read: the row comes from the active window.
        assertEquals(null, end(listOf(window(11)), window(10, "Restore app data"), listOf(window(12, "Library"))))
    }

    /** ARMSX2's question in the app's own window: what was pressed on it; the restart comes only with a press. */
    private fun pressedOnQuestion(before: List<AccessibilityWindowInfo>, active: AccessibilityWindowInfo): List<String?> {
        val pressed = mutableListOf<String?>()
        val restarted = listOf(window(12, "Library"))
        val asks = window(10, "The archive contains 2 validated files.", "Import") { pressed += it; shadowOf(service).setWindows(restarted) }
        assertEquals(null, end(before, active, listOf(asks)))
        return pressed
    }

    @Test fun aQuestionInTheSameWindowIsConfirmedFirst() {
        val app = window(10, "Restore app data")
        assertEquals(listOf("Import"), pressedOnQuestion(listOf(app), app))
    }

    @Test fun theQuestionIsConfirmedWhenOnlyTheClosingPickerWasListed() {
        assertEquals(listOf("Import"), pressedOnQuestion(listOf(window(11)), window(10, "Restore app data")))
    }

    @Test fun anAppThatQuitAndStayedClosedIsDone() {
        val app = window(10, "Restore app data")
        assertEquals(null, end(listOf(app), app, listOf(window(13))))
    }

    @Test fun theSameWindowStillThereHasNotFinished() {
        val app = window(10, "Restore app data")
        assertEquals("the restore did not finish", end(listOf(app), app, listOf(app)))
        assertEquals("the restore did not finish", end(listOf(window(11)), app, listOf(app)))
    }
}
