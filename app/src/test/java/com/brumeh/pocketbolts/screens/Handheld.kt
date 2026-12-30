package com.brumeh.pocketbolts.screens

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.brumeh.pocketbolts.Failure
import com.brumeh.pocketbolts.MainActivity
import com.brumeh.pocketbolts.retroarch.RaFolder
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.shell.ProcessShell
import com.brumeh.pocketbolts.shell.ShellResult
import com.brumeh.pocketbolts.shell.XsuShell
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.time.Duration

/** A window the app runs in, in dp, at that device's density. */
enum class Size(val w: Int, val h: Int, val dpi: Int) {
    MICRO(640, 427, 240), // MICRO 2, Micro Classic
    BLOCK(549, 411, 280),
    DMG(551, 480, 360),
    VERT(545, 490, 470),
    PAM(640, 480, 320),
    WIDE(853, 480, 360), // Pocket S, the DS's top screen
}

/** The root shell of the device, without a device: remembers every command and answers the reads the app makes. */
@Implements(ProcessShell::class)
class FakeShell {
    @RealObject lateinit var real: ProcessShell

    @Implementation suspend fun isReady(): Boolean = on && real is XsuShell

    @Implementation suspend fun exec(command: String, timeoutMs: Long): ShellResult {
        commands += command
        // retroarch.cfg written from the app's staging copy: the next read sees what was written.
        Regex("""cp '([^']+)' '[^']*/retroarch\.cfg'$""").find(command.trim())?.let { m -> java.io.File(m.groupValues[1]).takeIf { it.isFile }?.let { cfg = it.readText() } }
        // The copy an import makes of retroarch.cfg, and its undo.
        if (command.startsWith("cp '${RetroArch.CFG}' '${RetroArch.CFG}.before-import'")) beforeImport = cfg
        if (command.startsWith("[ -f '${RetroArch.CFG}.before-import' ] &&")) cfg = beforeImport
        // On the app's clock, as this runs on its main thread.
        if (slow.isNotEmpty() && slow in command) kotlinx.coroutines.delay(SLOW_MS)
        return ShellResult(0, when {
            command.trim() == "id -u" -> "0"
            "dumpsys activity -p" in command -> activities
            command.startsWith("cat ") && RetroArch.CFG in command -> cfg
            "echo cfg" in command -> listOfNotNull("cfg", "bak".takeIf { cfgBackup }).joinToString("\n")
            else -> ""
        })
    }

    companion object {
        var on = true
        var cfgBackup = false
        var cfg = ""
        private var beforeImport = ""
        /** Commands with this text take [SLOW_MS]; empty: none does. */
        var slow = ""
        const val SLOW_MS = 3000L
        /** What `dumpsys activity -p <pkg> activities` answers: empty, no app open. */
        var activities = ""
        val commands: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
    }
}

/** One control or D-pad stop on screen. [whole]: nothing cuts it, neither its card, the list's edge nor a squeezed layout. */
class Spot(val id: String, val label: String, val clickable: Boolean, val enabled: Boolean, val focused: Boolean, val rail: Boolean, val whole: Boolean, val shown: Rect, val full: Rect) {
    override fun toString() = "$id [shown $shown of $full]"
}

/**
 * The real app (MainActivity, its view models, its key handling) in a window of [size], driven by key events only.
 * The app's two clocks, Compose's and Android's, move together one frame at a time, so a press has an exact time.
 */
/** The D-pad's directions: Android leaves touch mode for them. */
private val DIRECTIONS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

class Handheld(
    private val rule: ComposeTestRule, val size: Size, lang: String = "en", scale: Float = 1f,
    root: Boolean = true, retroArch: Boolean = true, cfgBackup: Boolean = false, undoImport: Boolean = false,
    cfg: String = "", settingsDone: Boolean = false, slow: String = "",
    /** Bolts' own saved settings ("setup" prefs) before the app starts. */
    setupPrefs: Map<String, Any> = emptyMap(),
    /** The handheld's own pad: its name, vendor and product ids as Android reports them. */
    padName: String = "Pad", padIds: Pair<Int, Int> = 0 to 0,
    /** Build.DEVICE and Build.PRODUCT, for a model of devices.json; null: Robolectric's own, a model Bolts doesn't know. */
    model: Pair<String, String>? = null,
) : AutoCloseable {
    private val app get() = RuntimeEnvironment.getApplication()
    /** RetroArch's folder for this test, deleted at the end; its config folder inside (frames go beside it, in overlays). */
    private val raDir: File = kotlin.io.path.createTempDirectory("ra").toFile()
    val configDir: File = File(raDir, "config").apply { mkdirs() }
    // Before init, which already looks at the first page.
    private val large = scale > 1f
    private var ready = false
    private var running = false
    /** The run ended in the last frame: the page still shows it, its busy line over the disabled buttons, until the next one. */
    private var ending = false
    private var known: List<Any> = emptyList()
    private var knownResults = emptySet<String>()
    private var greenWhileRunning = emptySet<String>()
    private var ticks = 0
    /** When the last run ended, until its green line is looked for. */
    private var ended = 0L
    /** A was pressed on this page. */
    private var askedOn: String? = null
    private var on = ""
    /** Main buttons that are off, already judged on this page ([judgedOn]); [read]: texts in view there so far; [acted]: A was pressed since the last look. */
    private val judged = HashSet<String>()
    private val read = HashSet<String>()
    private var judgedOn = ""
    private var acted = false
    /** Results just shown and the time each came; judged [RESULT_MS] later, unless a key comes first. */
    private val results = LinkedHashMap<String, Long>()
    /** Colour and broken words by node, text and size: laying every text out again on each look would take most of a test's time. */
    private val laidOut = HashMap<List<Any>, Pair<Color, List<String>>>()

    /** What a person would see wrong on the pages this test went through, each with its picture; the test fails with them. */
    val faults = LinkedHashMap<String, File?>()

    private var controller: org.robolectric.android.controller.ActivityController<MainActivity>
    /** The first window, stopped under a second one ([secondActivity]). */
    private var older: org.robolectric.android.controller.ActivityController<MainActivity>? = null
    val activity: MainActivity get() = controller.get()

    init {
        // No test reaches the network: every connection goes to a closed local port, but for other tests' own local servers.
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI) = listOf(if (uri.host == "127.0.0.1") Proxy.NO_PROXY else Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)))
            override fun connectFailed(uri: URI, sa: SocketAddress, e: java.io.IOException) = Unit
        })
        FakeShell.on = root
        FakeShell.cfgBackup = cfgBackup
        // RetroArch's config folder, this test's own: what one test writes there never reaches another, nor the PC's own
        // folders (RetroArch's default, /storage/..., would land on C:\storage). An absolute path without the drive
        // letter, as retroarch.cfg holds it; an empty cfg stays empty (RetroArch never opened).
        FakeShell.cfg = if (cfg.isEmpty()) cfg else "rgui_config_directory = \"${configDir.absolutePath.substringAfter(':').replace('\\', '/')}\"\n$cfg"
        FakeShell.slow = slow
        FakeShell.activities = ""
        FakeShell.commands.clear()
        RuntimeEnvironment.setQualifiers("$lang-w${size.w}dp-h${size.h}dp-land-${size.dpi}dpi")
        RuntimeEnvironment.setFontScale(scale)
        app.getSharedPreferences("ui", 0).edit().putBoolean("onboarding_done", true).commit()
        app.getSharedPreferences("updates", 0).edit().putLong("checked", Long.MAX_VALUE / 2).commit()
        if (settingsDone) app.getSharedPreferences("setup", 0).edit().putBoolean("profile_applied", true).commit()
        app.getSharedPreferences("setup", 0).edit().apply {
            @Suppress("UNCHECKED_CAST")
            setupPrefs.forEach { (k, v) -> when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Set<*> -> putStringSet(k, v as Set<String>); else -> putString(k, v.toString()) } }
        }.commit()
        // Without a shell the app reads retroarch.cfg through a folder grant.
        if (!root && cfg.isNotEmpty()) {
            val tree = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", RaFolder.FOLDER)
            app.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            shadowOf(app.contentResolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, RaFolder.FOLDER + "/retroarch.cfg")) { cfg.byteInputStream() }
        }
        if (undoImport) File(app.filesDir, "last-import.json").writeText("{}")
        if (retroArch) shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = RetroArch.PKG
            versionName = "1.22.2"
            // A real install time: marks and records belong to one, and 0 would hide a record started without it.
            firstInstallTime = 1_700_000_000_000L
            applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = RetroArch.PKG }
            activities = arrayOf(ActivityInfo().also { it.packageName = RetroArch.PKG; it.name = RetroArch.SIDELOAD_ACTIVITY; it.exported = true })
        })
        val storage = shadowOf(app.getSystemService(android.os.storage.StorageManager::class.java))
        storage.resetStorageVolumeList()
        listOf("/storage/emulated/0" to "Internal", "/storage/1A2B-3C4D" to "SD").forEachIndexed { i, (path, name) ->
            org.robolectric.shadows.ShadowEnvironment.addExternalDir(path)
            storage.addStorageVolume(StorageVolumeBuilder("v$i", File(path), name, android.os.Process.myUserHandle(), "mounted").apply { if (i == 1) setIsRemovable(true) else setIsPrimary(true) }.build())
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // The handheld's own pad: with one, the app leaves touch mode by itself at start.
        val pad = org.robolectric.shadows.ShadowInputDevice.makeInputDeviceNamed(padName)
        org.robolectric.util.ReflectionHelpers.setField(pad, "mId", PAD)
        org.robolectric.util.ReflectionHelpers.setField(pad, "mVendorId", padIds.first)
        org.robolectric.util.ReflectionHelpers.setField(pad, "mProductId", padIds.second)
        model?.let { (device, product) -> org.robolectric.shadows.ShadowBuild.setDevice(device); org.robolectric.shadows.ShadowBuild.setProduct(product) }
        org.robolectric.util.ReflectionHelpers.setField(pad, "mSources", InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_DPAD)
        // No sticks, as a pad without them reports: an empty list, not none (reading the axes would throw).
        org.robolectric.util.ReflectionHelpers.setField(pad, "mMotionRanges", java.util.ArrayList<Any>())
        shadowOf(app.getSystemService(android.hardware.input.InputManager::class.java)).addInputDevice(pad)
        rule.mainClock.autoAdvance = false
        // androidx keeps the first application it saw in a static: the next test's view models would live in the last test's app.
        org.robolectric.util.ReflectionHelpers.setStaticField(androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java, "_instance", null)
        controller = Robolectric.buildActivity(MainActivity::class.java)
        // Left open, the app would keep the next test waiting for it without end.
        try {
            controller.setup().windowFocusChanged(true)
            // Else every frame a view asks for moves Android's clock on its own, away from Compose's.
            org.robolectric.shadows.ShadowChoreographer.setPaused(true)
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
            ready = true
            until("the first page has focus") { focused() != null }
            settle()
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    /** RetroArch's folder granted in the system picker, reading [cfg] as its retroarch.cfg; seen when the app comes back. */
    fun grantFolder(cfg: String) {
        val tree = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", RaFolder.FOLDER)
        app.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        shadowOf(app.contentResolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, RaFolder.FOLDER + "/retroarch.cfg")) { cfg.byteInputStream() }
    }

    /**
     * The person leaves the app (to Android's settings, a system picker) and comes back: pages re-read what may have
     * changed meanwhile. [whileAway]: what arrives before the app is back (a picker's result).
     */
    fun leaveAndComeBack(whileAway: () -> Unit = {}) {
        controller.windowFocusChanged(false).pause().stop()
        frames(200)
        whileAway()
        controller.start().resume().windowFocusChanged(true)
        settle()
    }

    /** A second MainActivity over this one, as the library move's notification opens it: the first is stopped, not destroyed. */
    fun secondActivity() {
        val first = controller
        older = first
        first.windowFocusChanged(false).pause()
        controller = Robolectric.buildActivity(MainActivity::class.java)
        org.robolectric.shadows.ShadowChoreographer.setPaused(false)
        controller.setup()
        shadowOf(Looper.getMainLooper()).idle()
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        frames(100)
        // Robolectric tells the first window's root only.
        runCatching { controller.windowFocusChanged(true) }.onFailure { activity.window.decorView.dispatchWindowFocusChanged(true) }
        first.stop()
        until("the second window has focus") { focused() != null }
        settle()
    }

    fun destroyOlder() { older!!.destroy(); older = null; settle() }

    /** The window takes another size, as when the screen turns: the same activity goes on in it. */
    fun window(to: Size) {
        RuntimeEnvironment.setQualifiers("+w${to.w}dp-h${to.h}dp")
        controller.configurationChange(app.resources.configuration)
        settle()
    }

    override fun close() {
        older?.destroy()
        controller.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()
        raDir.deleteRecursively()
        // State written while closing: left pending, the next test waits for it without end.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }

    fun text(name: String): String = activity.getString(activity.resources.getIdentifier(name, "string", activity.packageName).also { check(it != 0) { "no string $name" } })

    // --- time ---

    fun frame() {
        val ran = running
        rule.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))
        outcomes()
        ending = ran && !running
    }

    fun frames(ms: Long) {
        repeat(((ms + FRAME - 1) / FRAME).toInt()) { frame() }
        if (ms >= 1000) look()
    }

    /**
     * Until the screen has looked the same for [quiet] frames, give or take [STILL] px: a page whose two scroll rules
     * round differently can waver by a pixel without end. Work on other threads gets a little real time each frame.
     */
    fun settle(quiet: Int = 10) {
        var same = 0
        var last = emptyList<Spot>()
        repeat(300) {
            frame()
            Thread.sleep(1)
            val now = spots()
            if (still(last, now)) same++ else { same = 0; last = now }
            // A result just shown gets its time first (RESULT_MS): a test's next key would take the page away from it.
            if (same >= quiet && results.isEmpty() && ended == 0L) return look()
        }
        error("the screen never settles: $last")
    }

    private fun still(a: List<Spot>, b: List<Spot>) = a.size == b.size && a.indices.all { i ->
        a[i].id == b[i].id && a[i].focused == b[i].focused && a[i].enabled == b[i].enabled &&
            kotlin.math.abs(a[i].shown.top - b[i].shown.top) <= STILL && kotlin.math.abs(a[i].shown.left - b[i].shown.left) <= STILL &&
            kotlin.math.abs(a[i].shown.bottom - b[i].shown.bottom) <= STILL
    }

    fun until(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "never: $what. On screen: ${spots()}" }
            frame()
            Thread.sleep(2)
        }
    }

    // --- keys ---

    private val fallback = HashMap<Int, Long>()

    /** Controls of the page that took a whole click key press, in order. */
    val clicked = mutableListOf<String>()

    /**
     * What Android does with a pad key: the window gets it first; one it leaves unhandled comes back as its key map's
     * fallback (Generic.kcm), with the same down time. A press whose down was handled gets none on its release.
     */
    private fun send(action: Int, code: Int, downAt: Long) {
        val now = SystemClock.uptimeMillis()
        // The person moved on: a result not judged by now is no longer the page's to show.
        if (code == KeyEvent.KEYCODE_BUTTON_A) { acted = true; askedOn = screen }
        if (action == KeyEvent.ACTION_DOWN) { results.clear(); ended = 0 }
        fun event(code: Int, flags: Int) = KeyEvent(downAt, now, action, code, 0, 0, PAD, 0, flags, InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_DPAD)
        // As Android's view root does before the window sees it: a D-pad direction leaves touch mode.
        if (action == KeyEvent.ACTION_DOWN && code in DIRECTIONS && inTouchMode) touchMode(false)
        val handled = activity.window.decorView.dispatchKeyEvent(event(code, 0))
        val other = FALLBACK[code] ?: return
        path += "${name(code)} ${if (action == 0) "down" else "up"} at $now, taken by the app before any control: $handled"
        if (action == KeyEvent.ACTION_DOWN) {
            if (handled) return
            fallback[code] = downAt
        } else if (fallback.remove(code) == null) return
        val on = focused()
        val taken = activity.window.decorView.dispatchKeyEvent(event(other, KeyEvent.FLAG_FALLBACK or if (handled) KeyEvent.FLAG_CANCELED else 0))
        if (taken && !handled && action == KeyEvent.ACTION_UP && other == KeyEvent.KEYCODE_DPAD_CENTER && on?.rail == false) clicked += on.label
    }

    /** One press held [hold] ms, without waiting after it. */
    fun tap(code: Int, hold: Long = 60) {
        val at = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, code, at)
        frames(hold)
        send(KeyEvent.ACTION_UP, code, at)
    }

    /** One press, and the screen settled after it. */
    fun press(code: Int, times: Int = 1) = repeat(times) {
        tap(code)
        settle()
        path += name(code) + " -> " + (focused()?.let { if (it.whole) it.id else "$it, cut" } ?: "nothing focused")
    }

    /** Every settled press and where the focus was after it, for a failure's message. */
    val path = mutableListOf<String>()

    /** The window as a picture, for a failure. */
    fun picture(file: File) {
        val view = activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    // --- what is on screen ---

    /** Every window's tree as it is now. The rule's own finders wait for idle first, which moves the clock between two presses. */
    /** Every node on screen with its text and place: two equal dumps mean nothing was laid out, scrolled, added or dropped. */
    fun layoutDump(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            out += "${n.id} ${n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()} ${n.boundsInRoot}"
            n.children.forEach(::walk)
        }
        roots().forEach(::walk)
        return out
    }

    private fun roots(merged: Boolean = true): List<SemanticsNode> {
        fun under(v: android.view.View): List<SemanticsNode> = when (v) {
            is androidx.compose.ui.platform.ViewRootForTest -> listOf(if (merged) v.semanticsOwner.rootSemanticsNode else v.semanticsOwner.unmergedRootSemanticsNode)
            is android.view.ViewGroup -> (0 until v.childCount).flatMap { under(v.getChildAt(it)) }
            else -> emptyList()
        }
        return (if (older != null) listOf(activity.window.decorView) else android.view.inspector.WindowInspector.getGlobalWindowViews()).flatMap(::under)
    }

    /** Every control and D-pad stop in the tree now, in reading order. A control below the list's edge is there too, but not whole. */
    fun spots(): List<Spot> {
        val out = mutableListOf<Spot>()
        for (root in roots()) {
            val px = root.layoutInfo.density.density
            // The text of each list item, to name its controls: other items come and go, so theirs would not do.
            val texts = mutableListOf<Triple<LayoutInfo, Offset, String>>()
            val found = mutableListOf<Pair<LayoutInfo?, Spot>>()
            fun visit(n: SemanticsNode, list: LayoutInfo?) {
                val c = n.config
                val words = (c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")).orEmpty()
                val clickable = c.getOrNull(SemanticsActions.OnClick) != null
                val item = generateSequence(n.layoutInfo) { it.parentInfo }.firstOrNull { it.parentInfo === list && list != null }
                if (clickable || c.getOrNull(SemanticsProperties.Focused) != null) {
                    val shown = n.boundsInRoot
                    // From its centre: the focus ring's growth moves the corner, and with it the text nearest to the control.
                    val half = Offset(n.size.width / 2f, n.size.height / 2f)
                    val centre = n.layoutInfo.coordinates.localToRoot(half)
                    val full = Rect(centre - half, centre + half)
                    // A control lower than 32 dp (the shortest the app draws, a switch) is a layout that ran out of room.
                    val whole = shown.width >= full.width - 1 && shown.height >= full.height - 1 && (!clickable || full.height >= 32 * px - 1)
                    found += item to Spot(words, words, clickable, c.getOrNull(SemanticsProperties.Disabled) == null, c.getOrNull(SemanticsProperties.Focused) == true, n.positionInRoot.x < RAIL * px, whole, shown, full)
                }
                if (!clickable && words.isNotEmpty() && item != null) texts += Triple(item, n.positionInRoot, words)
                val inner = if (c.getOrNull(SemanticsActions.ScrollBy) != null) n.layoutInfo else list
                n.children.forEach { visit(it, inner) }
            }
            visit(root, null)
            // Two texts, as cards can share the same reason line. By place, not by order: the focused control moves to the end of its row's drawing order.
            found.mapTo(out) { (item, s) ->
                val near = texts.filter { (i, at) -> i === item && at.x <= s.full.left + 8 * px && at.y < s.full.bottom }.sortedBy { (_, at) -> (at - s.full.topLeft).getDistanceSquared() }.take(2)
                if (s.rail || near.isEmpty()) s else Spot("${near.sortedBy { it.second.y }.joinToString(" / ") { it.third }} > ${s.label}", s.label, s.clickable, s.enabled, s.focused, false, s.whole, s.shown, s.full)
            }
        }
        return out
    }

    fun page() = spots().filter { !it.rail }

    fun focused() = spots().firstOrNull { it.focused }

    fun shows(text: String): Boolean {
        fun has(n: SemanticsNode): Boolean = n.config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true || n.children.any(::has)
        return roots().any(::has)
    }

    private fun node(text: String): SemanticsNode {
        fun find(n: SemanticsNode): SemanticsNode? =
            if (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text || it.text.endsWith("\n$text") } == true) n else n.children.firstNotNullOfOrNull(::find)
        return roots().firstNotNullOfOrNull(::find) ?: error("not on the page: $text")
    }

    /** The place of the text or control with exactly [text]: what shows of it, and all of it. */
    fun place(text: String): Pair<Rect, Rect> = node(text).let {
        it.boundsInRoot to Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }

    /** What the outside ring of the focused control goes around: the control with any padding given to it, which the ring takes in. */
    fun ringed(): Rect {
        fun find(n: SemanticsNode): SemanticsNode? = if (n.config.getOrNull(SemanticsProperties.Focused) == true) n else n.children.firstNotNullOfOrNull(::find)
        val c = roots().firstNotNullOf(::find).layoutInfo.getModifierInfo().first().coordinates
        val half = Offset(c.size.width / 2f, c.size.height / 2f)
        val centre = c.localToRoot(half)
        return Rect(centre - half, centre + half)
    }

    /** Whether the label [text] lost its end (an ellipsis): its spot can be whole on screen and still be cut. */
    fun ellipsized(text: String): Boolean {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val n = node(text)
        fun ask(n: SemanticsNode) { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out); n.children.forEach(::ask) }
        ask(n)
        check(out.isNotEmpty()) { "no text layout for $text" }
        // By its lines, not hasVisualOverflow: a centred line keeps the width it was offered, wider than the box around it.
        return out.any { t -> t.didOverflowHeight || (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 1 } }
    }

    /** Whether [text] is on screen with nothing cut. */
    fun whole(text: String) = place(text).let { (shown, full) -> shown.height >= full.height - 1 && shown.width >= full.width - 1 }

    /** Whether [text] ends in dots or is cut by its own box. */
    fun shortened(text: String): Boolean {
        val laid = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node(text).config[SemanticsActions.GetTextLayoutResult].action!!(laid)
        return laid[0].hasVisualOverflow || laid[0].isLineEllipsized(laid[0].lineCount - 1)
    }

    /** The lines of the text [text], or of the one it ends; true: that line is on screen, not cut. */
    fun lines(text: String): List<Boolean> = lines(node(text))

    private fun lines(n: SemanticsNode): List<Boolean> {
        val laid = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!(laid)
        val shown = n.boundsInRoot
        return List(laid[0].lineCount) { shown.height > 0 && n.positionInRoot.y + laid[0].getLineTop(it) >= shown.top - 1 && n.positionInRoot.y + laid[0].getLineBottom(it) <= shown.bottom + 1 }
    }

    /** Texts on the page broken inside a word, as "SeedlessD|S". */
    fun brokenWords(): List<String> = said().flatMap { it.broken }

    /** Texts that end in dots or break inside a word, each line of a tile or a button by itself: a control as a whole answers only for its first text. [long]: long words too. */
    fun cutTexts(long: Boolean = false): List<String> {
        val out = mutableListOf<String>()
        fun look(n: SemanticsNode) {
            val t = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull()
            if (t != null) {
                if ((0 until t.lineCount).any(t::isLineEllipsized)) out += t.layoutInput.text.text + " ..."
                out += breaks(t, long)
            }
            n.children.forEach(::look)
        }
        roots(merged = false).forEach(::look)
        return out
    }

    /** Where [t]'s lines end inside a word. */
    private fun breaks(t: androidx.compose.ui.text.TextLayoutResult, long: Boolean = false): List<String> {
        val s = t.layoutInput.text.text
        return (1 until t.lineCount).map(t::getLineStart)
            .filter { it in 1 until s.length && s[it - 1].isLetterOrDigit() && s[it].isLetterOrDigit() && (long || !mayBreak(s, it)) }.map { s.take(it) + "|" + s.drop(it) }
    }

    // --- what every page is checked for as it settles ---

    private fun fault(what: String) {
        if (what in faults) return
        faults[what] = if (faults.size < 5) File("build/screens/fault-${System.nanoTime()}.png").also(::picture) else null
    }

    /** A text on the page: its colour, where a word of it breaks, and the node that shows it. */
    private class Said(val text: String, val color: Color, val broken: List<String>, val node: SemanticsNode) {
        val shown get() = node.boundsInRoot
        val height get() = node.size.height
        /**
         * Whole, but for the empty space over its first line (4 dp), or, for large text a small page has no room for, its
         * end next to the button: 40% of it, as the tests of the cards' actions ask.
         */
        fun inView(large: Boolean) = shown.width >= node.size.width - 1 && (shown.height >= height - 4 * node.layoutInfo.density.density ||
            large && shown.height >= height * 0.4f && shown.bottom >= node.positionInRoot.y + height - 1)
    }

    private fun said(): List<Said> {
        val out = mutableListOf<Said>()
        fun look(n: SemanticsNode) {
            val ask = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            if (ask != null && text != null) {
                val (color, broken) = laidOut.getOrPut(listOf(n.id, text, n.size)) {
                    val t = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also { ask(it) }.firstOrNull() ?: return@getOrPut Color.Unspecified to emptyList()
                    t.layoutInput.style.color to breaks(t)
                }
                out += Said(text, color, broken, n)
            }
            n.children.forEach(::look)
        }
        roots().forEach(::look)
        return out
    }

    /**
     * Whether the word of [s] around [at] may break: a file's path or name can have no spaces to break at and is as long as
     * the person made it; in large text a word of [LONG_WORD] letters ("armazenamento") can be wider than a small page's column.
     */
    private fun mayBreak(s: String, at: Int): Boolean {
        val word = s.take(at).takeLastWhile { !it.isWhitespace() } + s.drop(at).takeWhile { !it.isWhitespace() }
        return word.any { it == '/' || it == '\\' || it == '_' } || large && word.count(Char::isLetter) >= LONG_WORD
    }

    private val screen: String get() = org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(activity, "getScreen").toString()

    /**
     * The page at rest: no word broken, and each main button that is off shown with its reason. A button is judged the first
     * time it is whole at rest, and a reason read on the way to it counts: only an A or another page starts anew.
     */
    private fun look() {
        val said = said()
        said.flatMap { it.broken }.forEach { fault("$screen: a word broken: $it") }
        val off = mainButtonsOff()
        // Organize's count says why it is off, and the line that asks for each game's console is over the list.
        val noneToPlace = listOf(com.brumeh.pocketbolts.R.string.organizer_move_n, com.brumeh.pocketbolts.R.string.organizer_copy_n).map { activity.getString(it, 0) }
        // Another page, or another card after an A: its buttons are new.
        if (judgedOn != screen) judged.clear() else if (acted) judged.retainAll(off.map { (label, b) -> "$label#${b.id}" }.toSet())
        if (judgedOn != screen || acted) read.clear()
        judgedOn = screen
        acted = false
        read += said.filter { it.inView(large) }.map { it.text }
        if (running || ending) return
        for ((label, b) in off) {
            if (b.boundsInRoot.height < b.size.height - 1 || label in SELF_EXPLAINED.map(::text) || label in noneToPlace || !judged.add("$label#${b.id}")) continue
            // In amber or red; or the buttons above it that give the missing access, which say it themselves; on Setup's step
            // cards, a grey line above the button names the step to do first.
            val offers = listOf(text("setup_access_go"), text("ra_folder_allow"), text("files_access_allow"))
            val first = text("setup_first").substringBefore('%')
            val reasons = said.filter { it.color == WarnColor || it.color == ERROR || it.text in offers || it.text.startsWith(first) && kotlin.math.abs(it.node.positionInRoot.x - b.positionInRoot.x) <= STILL }
            if (reasons.none { it.text in read }) fault("$screen: \"$label\" is off and its reason is not in view: " +
                reasons.joinToString { "${it.text.take(60)} ${it.shown} of ${it.height}" }.ifEmpty { "none on the page" })
        }
    }

    /** The page's filled buttons that are off, by their label, on screen or not. */
    private fun mainButtonsOff(): List<Pair<String, SemanticsNode>> {
        val out = mutableListOf<Pair<String, SemanticsNode>>()
        fun visit(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Button && n.config.getOrNull(SemanticsProperties.Disabled) != null &&
                n.layoutInfo.getModifierInfo().any { filled(it.modifier) }
            ) out += n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty() to n
            n.children.forEach(::visit)
        }
        roots().forEach(::visit)
        return out
    }

    /** Material's filled button draws a background, the outlined one a clear one: nothing else in the tree tells them apart. */
    private fun filled(m: androidx.compose.ui.Modifier) = m.javaClass.simpleName == "BackgroundElement" &&
        Color(org.robolectric.util.ReflectionHelpers.getField<Long>(m, "color").toULong()).alpha > 0

    /** The app's states: each page's view model's, and the library move's. */
    @Suppress("RestrictedApi")
    private fun states(): List<Any> {
        val store = activity.viewModelStore
        val flows = store.keys().mapNotNull { store[it] }.plus((app as com.brumeh.pocketbolts.PocketBoltsApp).mover).flatMap { vm ->
            vm.javaClass.declaredFields.filter { kotlinx.coroutines.flow.MutableStateFlow::class.java.isAssignableFrom(it.type) }.map { it.isAccessible = true; it.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<*> }
        }
        return flows.mapNotNull { it.value }.filter { it.javaClass.name.startsWith("com.brumeh.pocketbolts.") }
    }

    private fun fields(state: Any) = state.javaClass.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.isAccessible = true; it.name to it.get(state) }

    /** What a state says an action did or why it failed, one entry per result. */
    private fun resultsIn(state: Any, nested: Boolean = false): List<String> = fields(state).flatMap { (name, v) ->
        when {
            v is Failure -> listOf(words(v))
            v is Map<*, *> -> v.values.filterIsInstance<Failure>().map(::words)
            v is String && RESULT.containsMatchIn(name) -> listOf(v)
            !nested && v != null && v.javaClass.name.startsWith("com.brumeh.pocketbolts.") && !v.javaClass.isEnum -> resultsIn(v, true)
            else -> emptyList()
        }
    }

    private fun words(f: Failure) = activity.getString(f.title, f.arg.orEmpty())

    /**
     * Whether [n], a text cut at the list's top, shows all there is room for over its button, the next control under it in that list: its
     * last line is in view, the button is focused and whole, and no more is cut (but 16 dp) than the list misses for the text, the button and its ring.
     */
    private fun noRoomFor(n: SemanticsNode): Boolean {
        val density = n.layoutInfo.density.density
        val list = generateSequence(n) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.ScrollBy) != null } ?: return false
        fun below(c: SemanticsNode): List<SemanticsNode> = c.children.flatMap { listOf(it) + below(it) }.filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.positionInRoot.y >= n.positionInRoot.y + n.size.height }
        val button = below(list).minByOrNull { it.positionInRoot.y } ?: return false
        val missing = button.positionInRoot.y + button.size.height + com.brumeh.pocketbolts.ui.FocusLook.REACH * density - n.positionInRoot.y - list.boundsInRoot.height
        return lines(n).last() && button.config.getOrNull(SemanticsProperties.Focused) == true && button.boundsInRoot.height >= button.size.height - 1 &&
            missing > 0 && n.size.height - n.boundsInRoot.height <= missing + 16 * density
    }
    fun noRoomFor(text: String) = noRoomFor(node(text))

    /** Scrolls the list [text] is in until the whole of it is over the list's top, the focus left where it is. */
    fun scrollPast(text: String) {
        val n = node(text)
        val list = generateSequence(n) { it.parent }.first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        list.config[SemanticsActions.ScrollBy].action!!(0f, n.positionInRoot.y + n.size.height - list.boundsInRoot.top + 1)
        settle()
    }

    /**
     * Notices what an action that ended says: a new result in a page's state (a list may not even hold a line far off
     * screen), or a new green line once nothing runs any more ("Done", which no state holds). It must be in view with no key pressed.
     */
    private fun outcomes() {
        if (!ready) return
        val now = states()
        val time = SystemClock.uptimeMillis()
        if (now.size != known.size || now.indices.any { now[it] !== known[it] }) {
            known = now
            val here = now.flatMap(::resultsIn).toSet()
            val ran = running
            running = now.any { s -> fields(s).any { (name, v) -> RUNNING.containsMatchIn(name) && (v == true || v is String) } || s is com.brumeh.pocketbolts.folders.MoveRunner.State && s.working }
            results.keys.retainAll(here)
            // What the person asked for here: a check of the app's own (updates, with no network) ends on any page.
            if (askedOn == screen) (here - knownResults).forEach { results[it] = time }
            if (screen == on && ran && !running) ended = time
            if (running) { ended = 0; if (!ran) greenWhileRunning = emptySet() }
            knownResults = here
            on = screen
        }
        if (running && ticks++ % 8 == 7) greenWhileRunning = greens()
        val due = results.filterValues { time - it >= RESULT_MS }.keys.toMutableSet()
        if (ended > 0 && time - ended >= RESULT_MS) { ended = 0; due += greens() - greenWhileRunning }
        results -= due
        if (screen == on) due.forEach { r ->
            val said = said()
            val lines = said.filter { r in it.text }
            // In large text its own warning, said under it, can be as tall as the page: then that one is what is in view.
            val warnings = known.flatMap(::fields).filter { it.first == "warn" }.flatMap { it.second as List<*> }
            if (large && said.any { it.text in warnings && it.inView(false) }) return@forEach
            // A result that names this test's own folder is longer than on a handheld: its end will do.
            if (lines.none { it.inView(large || raDir.name in r) || large && noRoomFor(it.node) }) fault("$screen: the result is not in view: \"$r\" " + (lines.joinToString { "${it.shown} of ${it.height}" }.ifEmpty { "not on the page" }))
        }
    }

    /** Green lines, but for the tag on an emulator's tile, which is no result. */
    private fun greens() = said().filter { it.color == OkColor && it.text != text("emu_in_use") }.map { it.text }.toSet()

    /** Top and bottom of the page's list on screen: the first one past x = [rail] (the first run has no rail). */
    fun list(rail: Int = RAIL): Rect {
        fun find(n: SemanticsNode): SemanticsNode? = if (n.config.getOrNull(SemanticsActions.ScrollBy) != null && n.positionInRoot.x > rail) n else n.children.firstNotNullOfOrNull(::find)
        return roots().firstNotNullOf(::find).boundsInRoot
    }

    // --- moves ---

    /** Opens a section with L1 from Setup, [back] sections before it (Controls keeps L1 and R1 for itself). */
    fun open(back: Int) {
        press(KeyEvent.KEYCODE_BUTTON_L1, back)
        until("the page has focus") { focused()?.rail == false }
        settle()
    }

    /**
     * A finger on the screen at [x], [y] (px, root): Android enters touch mode, as for a real tap, then the touch goes to
     * the window.
     */
    fun touch(x: Float, y: Float) {
        val root = activity.window.decorView
        // The view root enters touch mode on a real touch; a touch sent to the views alone does not.
        touchMode(true)
        askedOn = screen
        val t = android.os.SystemClock.uptimeMillis()
        root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
        frames(60)
        root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0))
        settle()
    }

    val inTouchMode get() = activity.window.decorView.isInTouchMode

    /** Touch mode on or off through the view root, as Android sets it for a touch or a D-pad key. */
    private fun touchMode(on: Boolean) {
        val root = activity.window.decorView
        val vri = root.javaClass.getMethod("getViewRootImpl").invoke(root)
        vri.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(vri, on)
    }

    /** Moves the focus onto the section [down] places under Setup in the rail, without opening it. */
    fun rail(down: Int) {
        repeat(4) { if (focused()?.rail != true) press(KeyEvent.KEYCODE_DPAD_LEFT) }
        check(focused()?.rail == true) { "Left never reaches the rail: ${focused()}" }
        press(KeyEvent.KEYCODE_DPAD_DOWN, down)
    }

    /**
     * Walks the whole page with the D-pad: every direction from every stop, going back over known moves to the stops
     * with one still to try. A press that only scrolls is tried again until it no longer does. Stops early on the control
     * with the text [to].
     */
    fun walk(to: String? = null): Walk {
        val w = Walk()
        val moves = HashMap<String, MutableMap<Int, String>>()
        var now = focused()?.id ?: error("nothing focused")
        page().forEach { w.note(it) }
        fun move(key: Int) {
            val from = now
            while (true) {
                val was = spots()
                press(key)
                val f = focused()
                // The same control after a press that scrolled the page: the person's own scroll may cut it (dpadScroll).
                page().forEach { w.note(it, scrolled = f?.id == from) }
                if (f == null) { w.lost += "${name(key)} from $from"; press(KeyEvent.KEYCODE_DPAD_DOWN); break }
                if (f.rail) { press(KeyEvent.KEYCODE_DPAD_RIGHT); break }
                if (f.id != from || still(was, spots())) break
            }
            now = focused()?.id ?: error("nothing focused")
            moves.getOrPut(from) { HashMap() }[key] = now
        }
        repeat(300) {
            if (to != null && focused()?.label == to) return w
            val untried = ARROWS.firstOrNull { it !in moves[now].orEmpty() }
            if (untried != null) return@repeat move(untried)
            // The first step of the shortest known way to a stop with a direction left.
            val seen = hashSetOf(now)
            var edge = moves[now].orEmpty().map { it.key to it.value }.filter { seen.add(it.second) }
            while (edge.isNotEmpty()) {
                edge.firstOrNull { (_, stop) -> ARROWS.any { it !in moves[stop].orEmpty() } }?.let { return@repeat move(it.first) }
                edge = edge.flatMap { (first, stop) -> moves[stop].orEmpty().values.filter(seen::add).map { first to it } }
            }
            return w
        }
        error("the walk never ends")
    }

    private fun name(key: Int) = NAMES[key] ?: KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_")

    companion object {
        const val FRAME = 16L
        const val PAD = 1
        const val RAIL = 60
        const val STILL = 2f
        /** Main buttons whose page says why they are off without a reason line: the empty name and password above; nothing changed yet. */
        private val SELF_EXPLAINED = listOf("ach_sign_in", "hk_save")
        const val LONG_WORD = 12
        /** Time a page gets to bring a new result into view: its scroll and the focus coming back take less. */
        const val RESULT_MS = 500L
        /** The theme's error colour, which only its private colour scheme holds. */
        private val ERROR = Color(0xFFFF6B6B)
        /** Names of the states' own fields: what an action did, and that one runs. */
        private val RESULT = Regex("(?i)done$|message$|summary$")
        private val RUNNING = Regex("(?i)busy$|running$|scanning$|loading$|working$|updating$|downloading$|comparing$|recognizing$|stopping$")
        // keyCodeToString gives numbers here.
        private val NAMES = mapOf(19 to "UP", 20 to "DOWN", 21 to "LEFT", 22 to "RIGHT", 96 to "A", 97 to "B", 102 to "L1", 103 to "R1")
        private val ARROWS = listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT)
        private val FALLBACK = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_B to KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_BUTTON_START to KeyEvent.KEYCODE_DPAD_CENTER,
        )
    }
}

/** What a walk over a page saw. */
class Walk {
    private val all = LinkedHashMap<String, Spot>()
    private val whole = HashSet<String>()
    val stops = LinkedHashSet<String>()
    private val cutStops = LinkedHashSet<String>()
    /** Moves that left nothing focused. */
    val lost = mutableListOf<String>()

    fun note(s: Spot, scrolled: Boolean = false) {
        all[s.id] = s
        if (s.whole) whole += s.id
        if (s.focused) { stops += s.id; if (!s.whole && !scrolled) cutStops += s.toString() }
    }

    /** What is wrong with the page: a control that is missing, never whole on screen, or never focused though enabled. */
    fun problems(expected: List<String>): List<String> =
        expected.filter { e -> all.values.none { it.clickable && it.label == e } }.map { "missing: $it" } +
            all.values.filter { it.clickable && it.enabled && it.id !in whole }.map { "never whole: $it" } +
            all.values.filter { it.clickable && it.enabled && it.id !in stops }.map { "not reached: $it" } +
            cutStops.map { "focused but cut: $it" } + lost.map { "focus lost: $it" }

    /** Disabled controls the D-pad passes without ever showing them whole. */
    fun disabledCut(): List<String> = all.values.filter { it.clickable && !it.enabled && it.id !in whole }.map { "disabled, never whole: $it" }
}
