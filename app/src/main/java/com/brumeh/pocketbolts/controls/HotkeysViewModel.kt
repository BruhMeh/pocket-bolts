package com.brumeh.pocketbolts.controls

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HotkeysUi(
    /** The Hotkeys page shows (over Controls). */
    val open: Boolean = false,
    val loading: Boolean = false,
    /** What retroarch.cfg holds now; null when there is no saved Controls profile. */
    val saved: SavedHotkeys? = null,
    /** The combos being edited. */
    val combos: Combos = Hotkeys.DEFAULTS,
    val selected: HotkeyAction = HotkeyAction.MENU,
    /** What the last press in the grid moved, shown under [lineFor]'s title; [swapped] green, else neutral. */
    val line: String? = null,
    val lineFor: HotkeyAction? = null,
    val swapped: Boolean = false,
    /** Counts picks that added a line under the title (swap, none, Gambatte note), so the page shows them. */
    val noted: Int = 0,
    val busy: Boolean = false,
    /** "Saved…", under Save hotkeys; [saves] counts saves so focus goes back to the first action. */
    val done: String? = null,
    val saves: Int = 0,
    val error: com.brumeh.pocketbolts.Failure? = null,
) {
    val changes: Int get() = saved?.let { Hotkeys.changes(it.combos, combos) } ?: 0
}

/** The Hotkeys page: every hotkey action on a button of the saved pad, written to retroarch.cfg. */
class HotkeysViewModel(app: Application) : AndroidViewModel(app) {
    private val retroArch = (app as PocketBoltsApp).retroArch
    private val _ui = MutableStateFlow(HotkeysUi())
    val ui: StateFlow<HotkeysUi> = _ui.asStateFlow()

    private fun keyName(role: Role): String = Hotkeys.keyLabel(role)?.let { getApplication<Application>().getString(it) } ?: Hotkeys.keyText(role)

    fun open() {
        _ui.value = HotkeysUi(open = true, loading = true)
        viewModelScope.launch {
            val s = HotkeyStore.load(retroArch)
            _ui.update { it.copy(loading = false, saved = s, combos = s?.combos ?: Hotkeys.DEFAULTS) }
        }
    }

    fun close() = _ui.update { it.copy(open = false) }

    fun select(a: HotkeyAction) = _ui.update { if (it.selected == a) it else it.copy(selected = a) }

    /** A in the grid: [role] (null = None) for the selected action, swapping with its owner. */
    fun pick(role: Role?) = _ui.update { u ->
        val r = Hotkeys.assign(u.combos, u.selected, role, u.saved?.hotkeyRole) ?: return@update u
        val app = getApplication<Application>()
        val line = r.other?.let { o ->
            if (r.otherGot != null) app.getString(R.string.hk_swapped, app.getString(o.label), keyName(r.otherGot))
            else app.getString(R.string.hk_left_none, app.getString(o.label))
        }
        val gambatte = role == Role.R2 && !u.selected.fastForward
        u.copy(combos = r.combos, line = line, lineFor = u.selected, swapped = r.otherGot != null, done = null, noted = if (line != null || gambatte) u.noted + 1 else u.noted)
    }

    /** Back to Bolts' buttons, marked as changed; a default on the hotkey button gives way as on Controls. */
    fun defaults() = _ui.update { u ->
        u.copy(combos = Hotkeys.hotkeyMoved(Hotkeys.DEFAULTS, Role.SELECT, u.saved?.hotkeyRole).first, line = null, done = null)
    }

    fun save() {
        val u = _ui.value
        val s = u.saved ?: return
        if (u.busy || u.changes == 0) return
        _ui.update { it.copy(busy = true, error = null, done = null) }
        viewModelScope.launch {
            if (!com.brumeh.pocketbolts.ui.CloseGame.pass(getApplication<com.brumeh.pocketbolts.PocketBoltsApp>().shell)) {
                _ui.update { it.copy(busy = false) }
                return@launch
            }
            val failure = com.brumeh.pocketbolts.attempt(getApplication(), "Hotkeys") {
                retroArch.applyConfig(Hotkeys.cfg(s.binds, s.hotkey ?: s.binds[Role.SELECT], u.combos))
            }
            _ui.update {
                if (failure != null) it.copy(busy = false, error = failure)
                else it.copy(busy = false, saved = s.copy(combos = u.combos), line = null, selected = HotkeyAction.MENU, done = getApplication<Application>().getString(R.string.hk_saved), saves = it.saves + 1)
            }
        }
    }
}
