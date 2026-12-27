package com.brumeh.pocketbolts.controls

import com.brumeh.pocketbolts.systems.picks
import com.brumeh.pocketbolts.R
import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.PocketBoltsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Pad(val id: Int, val name: String, val vendorId: Int, val productId: Int, val leftStick: Boolean, val rightStick: Boolean) {
    val sticks get() = (if (leftStick) 1 else 0) + (if (rightStick) 1 else 0)

    fun withSticks(n: Int) = copy(leftStick = n >= 1, rightStick = n >= 2)
}

/** Gamepads Android sees now, real ones only, those with sticks first. */
fun connectedPads(): List<Pad> = InputDevice.getDeviceIds().asSequence()
    .mapNotNull { InputDevice.getDevice(it) }
    .filter { !it.isVirtual && it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD }
    .sortedByDescending { it.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }
    .map { d ->
        fun has(axis: Int) = d.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null
        Pad(d.id, d.name, d.vendorId, d.productId, has(MotionEvent.AXIS_X) && has(MotionEvent.AXIS_Y), has(MotionEvent.AXIS_Z) && has(MotionEvent.AXIS_RZ))
    }
    .toList()

data class ControlsUi(
    val pad: Pad? = null,
    /** The button being asked for; null when not capturing. */
    val asking: Role? = null,
    val step: Int = 0,
    val steps: Int = 0,
    /** Asking for the hotkey button itself. */
    val askingHotkey: Boolean = false,
    val binds: Map<Role, Bind> = emptyMap(),
    /** Trigger axes captured with the trigger keys. */
    val analog: Map<Role, Bind> = emptyMap(),
    val hotkey: Bind? = null,
    val bottomConfirms: Boolean = true,
    /** Roles pressed right now, for the live test. */
    val pressed: Set<Role> = emptySet(),
    /** Stick positions right now (-1..1, x right, y down), for the live test. */
    val leftAxis: Offset = Offset.Zero,
    val rightAxis: Offset = Offset.Zero,
    val message: String? = null,
    val failure: com.brumeh.pocketbolts.Failure? = null,
    val busy: Boolean = false,
    val saved: Boolean = false,
    /** The profile was set by Set up everything's check for this model (short name); null otherwise. */
    val autoModel: String? = null,
    /** Which button each hotkey action uses (retroarch.cfg's, or Bolts' defaults). */
    val combos: Combos = Hotkeys.DEFAULTS,
    /** Combos the new hotkey button took from: "Save state had Select: it has no button now." */
    val hotkeyNote: String? = null,
    /** The hotkey button or the confirm switch was changed here and not saved yet. */
    val edited: Boolean = false,
) {
    /**
     * The saved profile [s] on the page: its combos, and its hotkey button and confirm button unless
     * the user changed them here. Nothing changes during a capture.
     */
    fun withSaved(s: SavedHotkeys): ControlsUi = when {
        asking != null || askingHotkey -> this
        edited -> copy(combos = s.combos)
        else -> copy(combos = s.combos, hotkey = s.hotkey, bottomConfirms = s.bottomConfirms)
    }
}

/**
 * The controls step: finds the built-in pad, asks for each button by position, shows presses
 * live and writes a RetroArch profile plus hotkeys.
 */
class ControlsViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val prefs = app.getSharedPreferences("setup", 0)

    private val device = runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(app) }.getOrNull()

    private val _ui = MutableStateFlow(ControlsUi(saved = prefs.getBoolean(KEY_SAVED, false), autoModel = autoModel()))
    val ui: StateFlow<ControlsUi> = _ui.asStateFlow()

    private var capture: Capture? = null
    private var hat = 0f to 0f

    val capturing get() = capture != null || _ui.value.askingHotkey

    /** Set by the check, and not saved by the user since. */
    private fun autoModel(): String? = device?.takeIf { !prefs.getBoolean(KEY_SAVED, false) && prefs.getString(PadLayouts.KEY_AUTO, null) != null }
        ?.let { PadLayouts.shortName(it.name) }

    /** Setup's check may have set the profile meanwhile. */
    fun reload() {
        _ui.update { it.copy(saved = prefs.getBoolean(KEY_SAVED, false), autoModel = autoModel()) }
        viewModelScope.launch { HotkeyStore.load(retroArch)?.let { s -> _ui.update { it.withSaved(s) } } }
    }

    /** A button's short name for messages ("Up", "R1"). */
    private fun keyName(role: Role): String = Hotkeys.keyLabel(role)?.let { getApplication<Application>().getString(it) } ?: Hotkeys.keyText(role)

    /**
     * The hotkey button becomes [bind] (null = Select): combos on that button lose it, except Menu,
     * which takes the old hotkey button; a line says which.
     */
    private fun moveHotkey(bind: Bind?) = _ui.update { u ->
        val old = Hotkeys.roleOf(u.hotkey, u.binds) ?: Role.SELECT.takeIf { u.hotkey == null }
        val new = if (bind == null) Role.SELECT else Hotkeys.roleOf(bind, u.binds)
        val (combos, lost) = Hotkeys.hotkeyMoved(u.combos, old, new)
        val app = getApplication<Application>()
        val note = new?.let { n -> lost.joinToString(" ") { app.getString(R.string.hk_hotkey_took, app.getString(it.label), keyName(n)) } }?.ifEmpty { null }
        u.copy(hotkey = bind, askingHotkey = false, combos = combos, hotkeyNote = note, edited = true)
    }

    /** Sticks the model is known to have; Android cannot tell (the Xbox 360 driver always declares them). */
    private val knownSticks = device?.sticks

    /** Body shape for the drawing (wide, square, vertical, dual); null for an unknown model. */
    val form = device?.form

    fun detect() {
        _ui.update { it.copy(pad = findPad()?.let { p -> knownSticks?.let { n -> p.withSticks(n) } ?: p }) }
    }

    /** The user says how many analog sticks the device has (0, 1 or 2); binds of a missing stick go. */
    fun setSticks(n: Int) = _ui.update { u ->
        val pad = u.pad?.withSticks(n) ?: return@update u
        u.copy(pad = pad, binds = u.binds.filterKeys { r -> r.side == null || (r.side == 'l' && pad.leftStick) || (r.side == 'r' && pad.rightStick) })
    }

    fun start() {
        val pad = _ui.value.pad ?: findPad() ?: return
        capture = Capture(Capture.rolesFor(pad.leftStick, pad.rightStick))
        publish(message = null)
    }

    fun skip() {
        capture?.skip()
        publish()
    }

    /** "My device has no left/right stick", said while the capture asks for that stick. */
    fun noStick() {
        val c = capture ?: return
        val side = c.current?.side ?: return
        c.dropSide(side)
        _ui.update { u -> u.copy(pad = u.pad?.let { if (side == 'l') it.copy(leftStick = false) else it.copy(rightStick = false) }) }
        publish()
    }

    fun back() {
        capture?.back()
        publish()
    }

    fun cancel() {
        capture = null
        _ui.update { it.copy(asking = null, askingHotkey = false, message = null) }
    }

    /** Hotkey is Select unless the user picks another button (AYANEO / Home key, for example). */
    fun askHotkey() = _ui.update { it.copy(askingHotkey = true, message = null) }

    fun useSelectAsHotkey() = moveHotkey(null)

    fun setBottomConfirms(on: Boolean) = _ui.update { it.copy(bottomConfirms = on, edited = true) }

    /** Key events from the activity. Returns true when consumed (while capturing). */
    fun onKey(e: KeyEvent): Boolean {
        if (!fromPad(e.deviceId)) return false
        val bind = Bind.key(e.keyCode)
        val role = _ui.value.binds.entries.firstOrNull { it.value == bind }?.key
        if (role != null) _ui.update { u -> u.copy(pressed = if (e.action == KeyEvent.ACTION_DOWN) u.pressed + role else u.pressed - role) }
        if (!capturing) return false
        if (e.repeatCount > 0) return true
        if (_ui.value.askingHotkey) {
            if (e.action == KeyEvent.ACTION_DOWN) moveHotkey(bind)
            return true
        }
        val c = capture ?: return true
        if (e.action == KeyEvent.ACTION_DOWN) feed(c.onKeyDown(e.keyCode)) else c.onKeyUp(e.keyCode)
        return true
    }

    fun onMotion(e: MotionEvent): Boolean {
        if (!fromPad(e.deviceId)) return false
        val x = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        livePresses(e, x, y)
        val c = capture ?: return capturing
        if ((x to y) != hat) {
            hat = x to y
            feed(c.onHat(x, y))
        }
        for (axis in AXIS_OF.values) feed(c.onAxis(axis, e.getAxisValue(axis)))
        return true
    }

    fun save() {
        val u = _ui.value
        val pad = u.pad ?: return
        val mapping = PadMapping(pad.name, pad.vendorId, pad.productId, u.binds, pad.leftStick, pad.rightStick, u.hotkey, u.bottomConfirms, u.analog, model = device?.id, combos = u.combos)
        _ui.update { it.copy(busy = true, message = null, failure = null) }
        viewModelScope.launch {
            if (!com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<com.brumeh.pocketbolts.PocketBoltsApp>().shell)) {
                _ui.update { it.copy(busy = false) }
                return@launch
            }
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Controls") {
                val remaps = retroArch.writeRemaps(Remaps.files(pad.leftStick, getApplication<Application>().picks().power))
                // A physical pad is mapped: no touch overlay over the game.
                retroArch.applyConfig(retroArch.installAutoconfig(mapping) + remaps + mapOf("input_overlay_enable" to "false"))
            }
            // Saved by the user: it is theirs now, and no check writes over it.
            if (failure == null) prefs.edit().putBoolean(KEY_SAVED, true).remove(PadLayouts.KEY_AUTO).apply()
            _ui.update { it.copy(busy = false, saved = failure == null || it.saved, edited = it.edited && failure != null, autoModel = if (failure == null) null else it.autoModel, failure = failure, message = if (failure == null) getApplication<Application>().getString(R.string.controls_saved_msg) else null) }
        }
    }

    private fun feed(result: CaptureResult) {
        when (result) {
            CaptureResult.RECORDED -> publish(message = null)
            CaptureResult.DUPLICATE -> publish(message = getApplication<Application>().getString(R.string.controls_duplicate))
            CaptureResult.IGNORED -> Unit
        }
    }

    private fun publish(message: String? = _ui.value.message) {
        val c = capture
        if (c != null && c.done) capture = null
        _ui.update {
            it.copy(
                asking = c?.current,
                step = (c?.index ?: 0) + 1,
                steps = c?.roles?.size ?: 0,
                binds = c?.binds?.toMap() ?: it.binds,
                analog = c?.analog?.toMap() ?: it.analog,
                message = message,
            )
        }
    }

    private fun livePresses(e: MotionEvent, x: Float, y: Float) {
        val binds = _ui.value.binds
        val on = buildSet {
            for ((role, bind) in binds) {
                val v = bind.value
                val active = when {
                    v == "h0up" -> y < -0.5f
                    v == "h0down" -> y > 0.5f
                    v == "h0left" -> x < -0.5f
                    v == "h0right" -> x > 0.5f
                    bind.isAxis -> AXIS_OF[v.drop(1).toInt()]?.let { e.getAxisValue(it) * (if (v[0] == '-') -1 else 1) > 0.5f } ?: false
                    else -> role in _ui.value.pressed
                }
                if (active) add(role)
            }
        }
        _ui.update {
            it.copy(
                pressed = on,
                leftAxis = Offset(e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y)),
                rightAxis = Offset(e.getAxisValue(MotionEvent.AXIS_Z), e.getAxisValue(MotionEvent.AXIS_RZ)),
            )
        }
    }

    private fun fromPad(deviceId: Int) = deviceId == _ui.value.pad?.id

    /** The built-in controller: the first gamepad that is not a virtual device. */
    private fun findPad(): Pad? = connectedPads().firstOrNull()

    private companion object {
        const val KEY_SAVED = "controls_saved"

        /** RetroArch axis index → Android axis, for the live test. */
        val AXIS_OF = mapOf(0 to 0, 1 to 1, 2 to 11, 3 to 14, 6 to 17, 7 to 18, 8 to 23, 9 to 22)
    }
}
