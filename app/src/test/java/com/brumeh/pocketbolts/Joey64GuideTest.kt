package com.brumeh.pocketbolts

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.brumeh.pocketbolts.automation.Joey64Guide
import com.brumeh.pocketbolts.automation.Screen
import com.brumeh.pocketbolts.automation.SetupAutomation
import com.brumeh.pocketbolts.emulators.Joey64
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

/** The guide after Joey64's data folder, on the screens of 0.2.19 and 0.3.0 as their sources draw them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Joey64GuideTest {
    private val service = Robolectric.buildService(SetupAutomation::class.java).get()

    /** Joey64 past its folders: [cards] New controller windows one after the other, then its [question] about reports. */
    private inner class Joey(val new: Boolean, var cards: Int = 0, var question: Boolean = false) {
        /** What was pressed, in order. */
        val pressed = mutableListOf<String>()
        private var page = "library"
        private var scrolled = false
        private var dialog = false
        var reports = "On"

        private fun node(vararg children: AccessibilityNodeInfo, text: String? = null): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain().apply {
            packageName = Joey64.PKG
            this.text = text
            children.forEach { shadowOf(this).addChild(it) }
            // Nothing takes a press but what [on] gives one.
            shadowOf(this).setOnPerformActionListener { _, _ -> false }
        }

        private fun on(n: AccessibilityNodeInfo, action: Int, act: () -> Unit) = n.also {
            shadowOf(it).setOnPerformActionListener { a, _ -> (a == action).also { ok -> if (ok) { act(); draw() } } }
        }

        /** A row: pressable, its words are texts inside it. */
        private fun row(vararg words: String, act: () -> Unit) =
            on(node(*words.map { node(text = it) }.toTypedArray()).apply { isClickable = true }, AccessibilityNodeInfo.ACTION_CLICK) { pressed += words[0]; act() }

        /** The one already chosen: Compose gives a selected radio button or tab no click. */
        private fun selected(vararg words: String) = node(*texts(*words)).apply { isCheckable = true; isChecked = true }

        private fun window(vararg children: AccessibilityNodeInfo): AccessibilityWindowInfo = AccessibilityWindowInfo.obtain().also {
            shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            shadowOf(it).setRoot(node(*children))
        }

        private fun texts(vararg t: String) = t.map { node(text = it) }.toTypedArray()

        /** Over the reports question, which is in the same window under it. */
        private fun card() = window(
            *(if (question) question() else emptyArray()),
            node(
                node(text = if (new) "New controller" else "New controller: Pad"),
                // 0.3.0 opens with a player chosen, and a press only marks another row.
                if (new) selected("Player 1", "AYANEO Controller") else row("Player 1", "Free") { cards-- },
                *(2..4).map { row("Player $it", "Free") { if (!new) cards-- } }.toTypedArray(),
                *(if (new) arrayOf(row("Done") { cards-- }) else emptyArray()),
                row("Not now") { cards-- },
            ),
            node(*texts("A", "Pick", *(if (new) arrayOf("Start", "Done") else emptyArray()), "B", "Not now")),
        )

        private fun question() = arrayOf(row("Send reports") { question = false }, row("No thanks") { question = false; reports = "Off" })

        private fun settings(): Array<AccessibilityNodeInfo> {
            val tabs = (if (new) listOf("General", "Video", "Saves") else listOf("Appearance", "Saves", "About")).map { t -> if (t == page) selected(t) else row(t) { page = t } }
            val about = arrayOf(*texts("N64 for Android"), row("Send reports", "$reports ›") { dialog = true })
            val list = when (page) {
                // About is the last row of General's list, below the fold.
                "General" -> arrayOf(on(node(*texts("Language"), *(if (scrolled) arrayOf(row("About", "›") { page = "page:About" }) else emptyArray())).apply { isScrollable = true },
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { scrolled = true })
                "About", "page:About" -> about
                else -> emptyArray()
            }
            return arrayOf(node(*tabs.toTypedArray()), *list)
        }

        fun draw() {
            val top = when {
                cards > 0 -> card()
                question -> window(*question())
                dialog -> window(row("Off", "Joey64 sends nothing.") { reports = "Off"; dialog = false }, selected("On"))
                else -> null
            }
            // A Done of the page under the window is not the window's.
            val under = window(row("Settings") { page = if (new) "General" else "Appearance" }, row("Done") {}, *(if (page == "library") emptyArray() else settings()))
            shadowOf(service).setWindows(listOfNotNull(under, top))
        }

        init { draw() }
    }

    /** [block] to its end on the app's clock. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> go(block: suspend () -> T): T {
        val run = CoroutineScope(Dispatchers.Main).async { block() }
        repeat(1000) { if (!run.isCompleted) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)) }
        return run.getCompleted()
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val guide by lazy { Joey64Guide(app, Screen(service)) {} }
    private fun finish(new: Boolean) = go {
        // The window's title as that version's own strings give it.
        guide.finish({ if (it != "connecting_card_title_new") Joey64Guide.TEXTS.getValue(it) else if (new) "New controller" else "New controller: %1\$s" })
    }

    /** Set it up for me on a Joey64 whose first run is over: what it answers, past the 20 s it waits for that first run. */
    private fun again(): Boolean {
        val main = ComponentName(Joey64.PKG, Joey64.PKG + ".MainActivity")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        return go { guide.run("/g", "/d") { error("no games") } }
    }

    @Test fun player1ClosesTheOldCardThenReportsAreAnswered() {
        val joey = Joey(new = false, cards = 1, question = true)
        assertEquals(true, finish(joey.new))
        assertEquals(listOf("Player 1", "No thanks"), joey.pressed)
        assertEquals(null, guide.left)
    }

    @Test fun theNewCardNeedsItsOwnDone() {
        val joey = Joey(new = true, cards = 1, question = true)
        assertEquals(true, finish(joey.new))
        assertEquals(listOf("Done", "No thanks"), joey.pressed)
        assertEquals(0, joey.cards)
        assertEquals(null, guide.left)
    }

    /** The second card is for a controller the person connected: theirs to answer, and the first one is closed. */
    @Test fun aSecondCardIsLeftToThePerson() {
        for (new in listOf(false, true)) {
            val joey = Joey(new, cards = 2)
            finish(new)
            assertEquals("new=$new", listOf(if (new) "Done" else "Player 1"), joey.pressed)
            assertEquals("new=$new", 1, joey.cards)
            assertEquals("new=$new", "Joey64's setup did not finish", guide.left)
        }
    }

    @Test fun reportsGoOffInSettingsWithNoQuestion() {
        for (new in listOf(false, true)) {
            val joey = Joey(new)
            assertEquals("new=$new", true, finish(new))
            assertEquals("new=$new, ${joey.pressed}", "Off", joey.reports)
            assertEquals("new=$new", null, guide.left)
        }
    }

    @Test fun whatAnEarlierRunLeftOpenIsAnswered() {
        val card = Joey(new = true, cards = 1, question = true)
        assertEquals(true, again())
        assertEquals(listOf("Done", "No thanks"), card.pressed)
        val question = Joey(new = true, question = true)
        assertEquals(true, again())
        assertEquals(listOf("No thanks"), question.pressed)
        assertEquals(null, guide.left)
    }

    /** Set up before with nothing open: nothing pressed, its Send reports as the person has it. */
    @Test fun withNothingOpenAnEarlierSetupIsLeftAlone() {
        for (new in listOf(false, true)) {
            val joey = Joey(new)
            assertEquals("new=$new", false, again())
            assertEquals("new=$new", emptyList<String>(), joey.pressed)
            assertEquals("new=$new", "On", joey.reports)
            assertEquals("new=$new", null, guide.left)
        }
    }
}
