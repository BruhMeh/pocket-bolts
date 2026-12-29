package com.brumeh.pocketbolts.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import com.brumeh.pocketbolts.shell.sq
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The accessibility service a guided setup uses to read another app's screens and press its
 * buttons by their text. It does nothing on its own; [Screen] drives it.
 */
class SetupAutomation : AccessibilityService() {
    override fun onServiceConnected() {
        val prefs = prefs(this)
        // Bound again with no run going (the app was killed mid-run): Bolts turned it on, so it switches itself off.
        if (!running && prefs.getString(MARK, null) != null) {
            prefs.edit().remove(MARK).putBoolean(CLEANED, true).commit()
            disableSelf()
            return
        }
        instance = this
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        // Turned off with no run going (the person in Settings, or Bolts): nothing of Bolts' is left on.
        if (!running) prefs(this).edit().remove(MARK).apply()
        return super.onUnbind(intent)
    }

    /** What [cleanUp] found from a run that never reached its end. */
    enum class Cleanup { OFF, LEFT_ON }

    companion object {
        @Volatile var instance: SetupAutomation? = null

        /** A guided setup needs the service now. */
        @Volatile var running = false

        private val CLS = SetupAutomation::class.java.name

        /** Bolts turned its service on and has not turned it off yet; the value is accessibility_enabled from before. */
        private const val MARK = "a11y_turned_on"

        /** The service switched itself off after a run that never ended: said once on the next opening. */
        private const val CLEANED = "a11y_cleaned"

        private fun prefs(context: Context) = context.getSharedPreferences("setup", 0)

        /** Over the mark and the list: a run's start and end and the opening's clean-up never overlap. */
        private val lock = kotlinx.coroutines.sync.Mutex()

        /**
         * Turns the service on through the shell (no Settings trip for the user), keeping every other enabled
         * service. Marked on disk first, so a run that never ends (app killed, shell lost) still knows it is Bolts'.
         * Already on with no mark is the person's own choice: left as it is, and [disable] leaves it on.
         */
        suspend fun enable(context: Context, shell: ShellManager) {
            running = true
            lock.withLock { turnOn(context, shell) }
            withTimeoutOrNull(5_000) { while (instance == null) delay(100) }
        }

        private suspend fun turnOn(context: Context, shell: ShellManager) {
            val read = shell.exec(Privilege.SHELL, "settings get secure enabled_accessibility_services")
            // A failed read is not an empty list: writing then would drop the other apps' services.
            check(read.ok) { read.output.takeLast(200) }
            val list = ServiceList.parse(read.output)
            val prefs = prefs(context)
            val mark = prefs.getString(MARK, null)
            if (!ServiceList.personsOwn(list, context.packageName, CLS, mark)) {
                if (mark == null) prefs.edit().putString(MARK, shell.exec(Privilege.SHELL, "settings get secure accessibility_enabled").output.trim()).commit()
                val value = ServiceList.add(list, context.packageName, CLS).joinToString(":")
                shell.exec(Privilege.SHELL, "settings put secure enabled_accessibility_services ${sq(value)}")
            }
            shell.exec(Privilege.SHELL, "settings put secure accessibility_enabled 1")
        }

        /**
         * Takes our service out again if Bolts turned it on (the mark). The list is read again, so a service turned on
         * during the run stays. Without a shell the service switches itself off (Android then sets accessibility_enabled
         * from what is left on). The mark goes only once it is off.
         */
        suspend fun disable(context: Context, shell: ShellManager) {
            lock.withLock { turnOff(context, shell) }
            running = false
        }

        private suspend fun turnOff(context: Context, shell: ShellManager) {
            val prefs = prefs(context)
            val mark = prefs.getString(MARK, null) ?: return
            val read = runCatching { shell.exec(Privilege.SHELL, "settings get secure enabled_accessibility_services") }.getOrNull()
            var off = false
            if (read?.ok == true) {
                val left = ServiceList.remove(ServiceList.parse(read.output), context.packageName, CLS)
                off = runCatching { shell.exec(Privilege.SHELL, "settings put secure enabled_accessibility_services ${sq(left.joinToString(":"))}") }.getOrNull()?.ok == true
                if (off && ServiceList.accessibilityOff(left, mark)) runCatching { shell.exec(Privilege.SHELL, "settings put secure accessibility_enabled 0") }
            }
            if (!off) instance?.let { it.disableSelf(); off = true }
            if (off) prefs.edit().remove(MARK).commit()
        }

        /** On opening: a run that never ended left the service on. Turned off now if it can be; null when there was none. */
        suspend fun cleanUp(context: Context, shell: ShellManager): Cleanup? = lock.withLock {
            if (running) return@withLock null
            val prefs = prefs(context)
            val mark = prefs.getString(MARK, null)
            if (mark != null) {
                // Readable without a shell: turned off meanwhile (by the person, as the warning says), the mark just goes.
                val list = ServiceList.parse(android.provider.Settings.Secure.getString(context.contentResolver, "enabled_accessibility_services").orEmpty())
                if (ServiceList.markStale(list, context.packageName, CLS, mark)) {
                    prefs.edit().remove(MARK).commit()
                    return@withLock null
                }
                turnOff(context, shell)
                return@withLock if (prefs.getString(MARK, null) == null) Cleanup.OFF else Cleanup.LEFT_ON
            }
            if (!prefs.getBoolean(CLEANED, false)) return@withLock null
            prefs.edit().remove(CLEANED).apply()
            Cleanup.OFF
        }
    }
}

/** The secure setting enabled_accessibility_services: components joined by ':'. */
internal object ServiceList {
    /** Unset reads as "null". */
    fun parse(raw: String): List<String> = raw.trim().takeUnless { it == "null" }.orEmpty().split(':').filter { it.isNotBlank() }

    /** [entry] names [pkg]/[cls], written in full or in the short form Android uses (pkg/.rest). */
    fun isOurs(entry: String, pkg: String, cls: String) =
        entry == "$pkg/$cls" || (cls.startsWith("$pkg.") && entry == "$pkg/${cls.removePrefix(pkg)}")

    fun add(list: List<String>, pkg: String, cls: String) = if (list.any { isOurs(it, pkg, cls) }) list else list + "$pkg/$cls"

    fun remove(list: List<String>, pkg: String, cls: String) = list.filterNot { isOurs(it, pkg, cls) }

    /** Ours is on by the person's own choice: in the list with no [mark] that Bolts turned it on. */
    fun personsOwn(list: List<String>, pkg: String, cls: String, mark: String?) = mark == null && list.any { isOurs(it, pkg, cls) }

    /** A [mark] whose service is no longer on (turned off in Settings): nothing is left to turn off. */
    fun markStale(list: List<String>, pkg: String, cls: String, mark: String?) = mark != null && list.none { isOurs(it, pkg, cls) }

    /** With ours out, accessibility goes off only when nothing else is [left] and it was off before Bolts turned ours on ([mark]). */
    fun accessibilityOff(left: List<String>, mark: String) = left.isEmpty() && mark != "1"
}

/** Counts the looks in a row (one every 250 ms) with an app off the screen. */
internal class AwayCount {
    private var looks = 0

    /** True once it was away for 20 looks in a row, about 5 s. */
    fun look(on: Boolean): Boolean {
        looks = if (on) 0 else looks + 1
        return looks >= 20
    }
}

/** What is on screen now, across every window (the setup app and the system's folder picker). */
class Screen(private val service: SetupAutomation) {
    private fun roots(): List<AccessibilityNodeInfo> =
        choose(runCatching { service.windows.mapNotNull { it.root } }.getOrDefault(emptyList()), { service.rootInActiveWindow }, service.packageName) { it.packageName }

    /** The apps whose windows are on screen, top first (for traces). */
    fun packages(): List<String> = roots().mapNotNull { it.packageName?.toString() }

    /** The id of [pkg]'s app window, null when none is on screen; a restarted app shows a new one. */
    fun window(pkg: String): Int? = runCatching {
        service.windows.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName == pkg }?.id
    }.getOrNull()

    private fun all(): Sequence<AccessibilityNodeInfo> = roots().asSequence().flatMap { walk(it) }

    private fun walk(n: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(n)
        for (i in 0 until n.childCount) n.getChild(i)?.let { yieldAll(walk(it)) }
    }

    private fun label(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription)?.toString()?.trim()

    /** A node whose text or description is [text] (case ignored), or starts with it when [prefix]. */
    fun find(text: String, prefix: Boolean = false): AccessibilityNodeInfo? = all().firstOrNull { matches(it, text, prefix) }

    private fun matches(n: AccessibilityNodeInfo, text: String, prefix: Boolean): Boolean {
        val l = label(n) ?: return false
        // A clickable card may merge its title and description into one label.
        val parts = l.split('\n', ',').map { it.trim() }
        return if (prefix) parts.any { it.startsWith(text, ignoreCase = true) } else parts.any { it.equals(text, ignoreCase = true) } || l.equals(text, ignoreCase = true)
    }

    fun has(text: String, prefix: Boolean = false) = find(text, prefix) != null

    /** The node labelled [text] closest to [anchor]'s row (an "Open" button beside a folder name). */
    fun findInRow(anchor: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val y = android.graphics.Rect().also(anchor::getBoundsInScreen).centerY()
        return all().filter { matches(it, text, false) }
            .minByOrNull { n -> kotlin.math.abs(android.graphics.Rect().also(n::getBoundsInScreen).centerY() - y) }
    }

    /** The first (or [last]) node of class [className]: an unlabelled icon button, say. */
    fun findClass(className: String, last: Boolean = false): AccessibilityNodeInfo? =
        all().filter { it.className?.toString() == className }.let { if (last) it.lastOrNull() else it.firstOrNull() }

    /**
     * A node by its resource name ("button_add_directory" matches "<pkg>:id/button_add_directory";
     * Azahar names its buttons after their strings, "<pkg>:string/games"): language-proof.
     */
    fun findId(id: String): AccessibilityNodeInfo? = all().firstOrNull { n ->
        // Only what is on screen: a wizard's pager keeps its neighbour pages (and their buttons) in the tree.
        n.isVisibleToUser && n.viewIdResourceName?.let { it.endsWith(":id/$id") || it.endsWith(":string/$id") } == true
    }

    /**
     * A node labelled exactly [text] (case kept) inside the view whose id ends with [container]:
     * a folder in the picker's list, not the same name in its path bar.
     */
    fun findIn(container: String, text: String): AccessibilityNodeInfo? =
        roots().asSequence().flatMap { walk(it) }.filter { it.viewIdResourceName?.endsWith(container) == true }
            .flatMap { walk(it) }.firstOrNull { label(it) == text }

    /** The first node inside the view whose id ends with [container] whose label passes [test]. */
    fun findWhereIn(container: String, test: (String) -> Boolean): AccessibilityNodeInfo? =
        roots().asSequence().flatMap { walk(it) }.filter { it.viewIdResourceName?.endsWith(container) == true }
            .flatMap { walk(it) }.firstOrNull { n -> label(n)?.let(test) ?: false }

    /**
     * Each row (outermost clickable) inside the view whose id ends with [container], as its labels
     * in screen order, title first: the picker drawer's roots with their summaries.
     */
    fun rowsIn(container: String): List<List<String>> {
        fun rows(n: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
            if (n.isClickable) sequenceOf(n) else (0 until n.childCount).asSequence().mapNotNull(n::getChild).flatMap(::rows)
        return roots().asSequence().flatMap { walk(it) }.filter { it.viewIdResourceName?.endsWith(container) == true }
            .flatMap { c -> (0 until c.childCount).asSequence().mapNotNull(c::getChild).flatMap(::rows) }
            .map { r -> walk(r).mapNotNull(::label).filter { it.isNotEmpty() }.toList() }.filter { it.isNotEmpty() }.toList()
    }

    /** Scrolls the view whose id ends with [container] until [text] shows in it. */
    suspend fun findInScrolling(container: String, text: String, tries: Int = 80): AccessibilityNodeInfo? {
        // Down to the end, then back up: the picker may reopen a folder where it was last scrolled.
        var action = AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        repeat(tries) {
            findIn(container, text)?.let { return it }
            // Gone for a moment while the picker changes folder (slow devices): wait for it.
            val list = all().firstOrNull { it.viewIdResourceName?.endsWith(container) == true } ?: run { delay(400); return@repeat }
            // The list itself, else whatever scrolls around it (the picker nests it).
            var scroller: AccessibilityNodeInfo? = list
            while (scroller != null && !scroller.isScrollable) scroller = scroller.parent
            val moved = (scroller ?: all().firstOrNull { it.isScrollable })?.performAction(action) ?: false
            if (!moved) {
                if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return findIn(container, text)
                action = AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            delay(400)
        }
        return findIn(container, text)
    }

    /** The first node whose whole label passes [test]. */
    fun findWhere(test: (String) -> Boolean): AccessibilityNodeInfo? = all().firstOrNull { n -> label(n)?.let(test) ?: false }

    /** Clicks [n] or the nearest clickable parent. */
    fun click(n: AccessibilityNodeInfo): Boolean = (clickable(n) ?: n).performAction(AccessibilityNodeInfo.ACTION_CLICK)

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var node: AccessibilityNodeInfo? = n
        while (node != null && !node.isClickable) node = node.parent
        return node
    }

    /** Clicks the first node labelled [text] that can be pressed (a page title may say the same). */
    fun click(text: String, prefix: Boolean = false): Boolean {
        val found = all().filter { matches(it, text, prefix) }.toList()
        // Else the node itself: some icon buttons take the click without being marked clickable.
        return (found.firstNotNullOfOrNull(::clickable) ?: found.firstOrNull())?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    /** Clicks the control labelled [text] in the window [beside] is in; the same word there as plain text (a button hint) is none. */
    fun clickInWindowOf(beside: AccessibilityNodeInfo, text: String): Boolean =
        walk(generateSequence(beside) { it.parent }.last()).filter { matches(it, text, false) }.mapNotNull(::clickable)
            .firstOrNull { c -> walk(c).none { it == beside } }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false

    /** Scrolls forward the nearest scrollable around the node labelled [text] (a tab row past the screen's edge); false when none moves. */
    fun scrollAround(text: String): Boolean {
        var n = find(text)
        while (n != null && !n.isScrollable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
    }

    /** Scrolls the biggest scrollable list on screen forward (the page, not a tab rail beside it), or [back]; false at its end. Never Bolts' page ([choose]). */
    fun scroll(back: Boolean = false): Boolean = all().filter { it.isScrollable }.maxByOrNull { n ->
        android.graphics.Rect().also(n::getBoundsInScreen).let { it.width().toLong() * it.height() }
    }?.performAction(if (back) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false

    /** Waits up to [ms] for [check]; null on timeout. */
    suspend fun <T : Any> wait(ms: Long = 15_000, check: () -> T?): T? = withTimeoutOrNull(ms) {
        var r: T? = check()
        while (r == null) { delay(250); r = check() }
        r
    }

    /**
     * [wait] for a long step of the app [pkg], called [name]. While the app is off the screen [check]
     * is not asked (what it looks for is gone with the app), and after about 5 s of that the run stops:
     * it crashed or was closed. Shorter is the file picker closing over it.
     */
    suspend fun <T : Any> waitIn(pkg: String, name: String, ms: Long, check: () -> T?): T? {
        val away = AwayCount()
        return wait(ms) {
            val on = isOn(pkg)
            if (away.look(on)) throw GuidedSetupStopped("$name closed or left the screen")
            if (on) check() else null
        }
    }

    /** True too when an app's window can't be read: one busy loading answers nothing, and may be [pkg]. */
    private fun isOn(pkg: String): Boolean {
        val apps = runCatching {
            service.windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }.map { it.root?.packageName?.toString() }
        }.getOrNull() ?: return true
        return stillOn(apps, pkg)
    }

    /** Finds [text], scrolling the list when it is not on screen yet; [each] runs before every look (closing what can cover the list). */
    suspend fun findScrolling(text: String, tries: Int = 8, each: () -> Unit = {}): AccessibilityNodeInfo? {
        repeat(tries) {
            each()
            find(text)?.let { return it }
            if (!scroll()) { delay(300); return find(text) }
            delay(350)
        }
        return find(text)
    }

    internal companion object {
        /**
         * The windows to read: every listed one but Bolts' own, else the active one when none is listed and it is not Bolts'.
         * Never Bolts' page: its labels are the guides' too (the rail says Setup, About, Controls), and the install cover's
         * caption names the emulator. Bolts alone on screen gives nothing.
         */
        fun <T> choose(listed: List<T>, active: () -> T?, own: String, pkg: (T) -> CharSequence?): List<T> =
            listed.filter { pkg(it)?.toString() != own }.ifEmpty { listOfNotNull(active()?.takeIf { pkg(it)?.toString() != own }) }

        /**
         * Whether the app [pkg] may still be on screen, from the app windows' packages (null: a window that can't be read yet,
         * which may be it). Nothing listed is not taken for gone (a window loading); Bolts' page or another app alone is.
         */
        fun stillOn(apps: List<String?>, pkg: String): Boolean = apps.isEmpty() || null in apps || pkg in apps
    }
}
