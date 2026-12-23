package com.brumeh.pocketbolts.controls

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R

/** Where an action sits in the Hotkeys list. Only [MOST_USED] also reaches ARMSX. */
enum class HotkeyGroup(@StringRes val label: Int) {
    MOST_USED(R.string.hk_g_most), SPEED(R.string.hk_g_speed), STATES(R.string.hk_g_states), SCREEN(R.string.hk_g_screen), DISCS(R.string.hk_g_discs),
}

/**
 * A RetroArch hotkey Bolts lets the user place on a button held with the hotkey button. [cfg]: its
 * retroarch.cfg key (`<cfg>_btn` / `<cfg>_axis`, checked against RetroArch 1.22's own file);
 * [default]: Bolts' button; [armsx]: the ARMSX1/2/3 action that mirrors it.
 */
enum class HotkeyAction(val cfg: String, @StringRes val label: Int, val group: HotkeyGroup, val default: Role? = null, val armsx: String? = null) {
    MENU("input_menu_toggle", R.string.hk_a_menu, HotkeyGroup.MOST_USED, Role.NORTH, "menu"),
    QUIT("input_exit_emulator", R.string.hk_a_quit, HotkeyGroup.MOST_USED, Role.START, "quitapp"),
    SAVE_STATE("input_save_state", R.string.hk_a_save, HotkeyGroup.MOST_USED, Role.R1, "savestate"),
    LOAD_STATE("input_load_state", R.string.hk_a_load, HotkeyGroup.MOST_USED, Role.L1, "loadstate"),
    FAST_FORWARD("input_toggle_fast_forward", R.string.hk_a_ff, HotkeyGroup.MOST_USED, Role.R2, "fastforwardtoggle"),
    REWIND("input_rewind", R.string.hk_a_rewind, HotkeyGroup.MOST_USED, Role.L2, "rewind"),
    FPS("input_fps_toggle", R.string.hk_a_fps, HotkeyGroup.MOST_USED, Role.UP, "toggleosd"),
    FAST_FORWARD_HOLD("input_hold_fast_forward", R.string.hk_a_ff_hold, HotkeyGroup.SPEED),
    SLOW_MOTION("input_toggle_slowmotion", R.string.hk_a_slow, HotkeyGroup.SPEED),
    PAUSE("input_pause_toggle", R.string.hk_a_pause, HotkeyGroup.SPEED),
    SLOT_UP("input_state_slot_increase", R.string.hk_a_slot_up, HotkeyGroup.STATES),
    SLOT_DOWN("input_state_slot_decrease", R.string.hk_a_slot_down, HotkeyGroup.STATES),
    SCREENSHOT("input_screenshot", R.string.hk_a_screenshot, HotkeyGroup.SCREEN),
    MUTE("input_audio_mute", R.string.hk_a_mute, HotkeyGroup.SCREEN),
    SHADERS("input_shader_toggle", R.string.hk_a_shaders, HotkeyGroup.SCREEN),
    EJECT("input_disk_eject_toggle", R.string.hk_a_eject, HotkeyGroup.DISCS),
    NEXT_DISC("input_disk_next", R.string.hk_a_next_disc, HotkeyGroup.DISCS),
    RESET("input_reset", R.string.hk_a_reset, HotkeyGroup.DISCS);

    val fastForward get() = this == FAST_FORWARD || this == FAST_FORWARD_HOLD
}

/** Which button (by position) each hotkey action uses with the hotkey button; null = none. */
typealias Combos = Map<HotkeyAction, Role?>

object Hotkeys {
    val DEFAULTS: Combos = HotkeyAction.entries.associateWith { it.default }

    /** The actions PPSSPP and Azahar (and Azahar RF) get too, besides ARMSX. */
    val STANDALONE = setOf(HotkeyAction.SAVE_STATE, HotkeyAction.LOAD_STATE, HotkeyAction.QUIT)

    /** The buttons a combo can use, in the grid's groups: shoulders, D-pad, face buttons, the rest. */
    val GRID: List<Pair<Int, List<Role>>> = listOf(
        R.string.hk_k_shoulders to listOf(Role.L1, Role.R1, Role.L2, Role.R2),
        R.string.hk_k_dpad to listOf(Role.UP, Role.DOWN, Role.LEFT, Role.RIGHT),
        R.string.hk_k_buttons to listOf(Role.NORTH, Role.WEST, Role.EAST, Role.SOUTH),
        R.string.hk_k_other to listOf(Role.START, Role.SELECT, Role.L3, Role.R3),
    )

    /** What one press in the grid did: the new combos, and the action that gave up its button (with what it got). */
    data class Assigned(val combos: Combos, val other: HotkeyAction? = null, val otherGot: Role? = null)

    /**
     * Gives [role] (null = none) to [action]. The hotkey button ([hotkey]) can't be picked; a button
     * another action uses is swapped (that action gets [action]'s old button, or none); Menu is never
     * left without one. Null when the press does nothing.
     */
    fun assign(combos: Combos, action: HotkeyAction, role: Role?, hotkey: Role?): Assigned? {
        val old = combos[action]
        if (role == old || (role != null && role == hotkey)) return null
        if (role == null) return if (action == HotkeyAction.MENU) null else Assigned(combos + (action to null))
        val owner = combos.entries.firstOrNull { it.key != action && it.value == role }?.key
            ?: return Assigned(combos + (action to role))
        if (owner == HotkeyAction.MENU && old == null) return null
        return Assigned(combos + (action to role) + (owner to old), owner, old)
    }

    /** Whether [role]'s key in [action]'s grid can take a press (the hotkey button and a Menu swap that would leave it empty can't). */
    fun canPick(combos: Combos, action: HotkeyAction, role: Role?, hotkey: Role?): Boolean = assign(combos, action, role, hotkey) != null || combos[action] == role

    /**
     * After the hotkey button moved from [old] to [new] (positions; null = not a mapped button):
     * combos on [new] lose their button, except Menu, which takes [old], now free. Returns the
     * combos and the actions left with none.
     */
    fun hotkeyMoved(combos: Combos, old: Role?, new: Role?): Pair<Combos, List<HotkeyAction>> {
        if (new == null || new == old) return combos to emptyList()
        val hit = combos.filterValues { it == new }.keys
        val out = combos.toMutableMap()
        val lost = mutableListOf<HotkeyAction>()
        for (a in hit) {
            if (a == HotkeyAction.MENU && old != null && combos.values.none { it == old }) out[a] = old
            else if (a == HotkeyAction.MENU) out[a] = Role.entries.firstOrNull { r -> r != new && r !in combos.values && GRID.any { r in it.second } } ?: old
            else { out[a] = null; lost += a }
        }
        return out to lost
    }

    /** The changes between two sets of combos, for "Save hotkeys (N changes)". */
    fun changes(a: Combos, b: Combos) = HotkeyAction.entries.count { a[it] != b[it] }

    /** The pad's binds from its autoconfig profile (`input_<role>_btn` / `_axis`). */
    fun binds(autoconfig: String): Map<Role, Bind> {
        val v = com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(autoconfig)
        return Role.entries.mapNotNull { r ->
            (v["input_${r.key}_btn"]?.takeIf { it != "nul" } ?: v["input_${r.key}_axis"]?.takeIf { it != "nul" })?.let { r to Bind(it) }
        }.toMap()
    }

    /**
     * The combos retroarch.cfg holds, by matching each action's bind to a button of the pad ([binds]).
     * A cfg with none of these keys (written before Bolts wrote them) is Bolts' defaults.
     */
    fun fromCfg(cfg: Map<String, String>, binds: Map<Role, Bind>): Combos {
        if (HotkeyAction.entries.none { cfg.containsKey("${it.cfg}_btn") || cfg.containsKey("${it.cfg}_axis") }) return DEFAULTS
        return HotkeyAction.entries.associateWith { a ->
            val value = cfg["${a.cfg}_btn"]?.takeIf { it != "nul" } ?: cfg["${a.cfg}_axis"]?.takeIf { it != "nul" }
            value?.let { v -> binds.entries.firstOrNull { it.value.value == v }?.key }
        }
    }

    /**
     * The retroarch.cfg keys for [combos] held with [hotkey]: each action on its button's bind, `_axis`
     * for a trigger read as an axis, "nul" for an action with no button (or one the pad lacks).
     */
    fun cfg(binds: Map<Role, Bind>, hotkey: Bind?, combos: Combos): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun put(name: String, bind: Bind?) {
            out["${name}_btn"] = if (bind == null || bind.isAxis) "nul" else bind.value
            out["${name}_axis"] = if (bind != null && bind.isAxis) bind.value else "nul"
        }
        hotkey?.let { put("input_enable_hotkey", it) }
        for (a in HotkeyAction.entries) put(a.cfg, combos[a]?.let { binds[it] })
        return out
    }

    /** A button's short name in the grid and in combos ("Up", "Top"); null for those named as printed (L1, Start). */
    @StringRes
    fun keyLabel(role: Role): Int? = when (role) {
        Role.UP -> R.string.hk_key_up
        Role.DOWN -> R.string.hk_key_down
        Role.LEFT -> R.string.hk_key_left
        Role.RIGHT -> R.string.hk_key_right
        Role.NORTH -> R.string.hk_key_top
        Role.SOUTH -> R.string.hk_key_bottom
        Role.WEST -> R.string.hk_key_west
        Role.EAST -> R.string.hk_key_east
        else -> null
    }

    /** The printed name of the buttons [keyLabel] leaves out. */
    fun keyText(role: Role): String = when (role) {
        Role.START -> "Start"
        Role.SELECT -> "Select"
        else -> role.name
    }

    /** The hotkey button's position among [binds]; null when it is not one of them. */
    fun roleOf(bind: Bind?, binds: Map<Role, Bind>): Role? = bind?.let { b -> binds.entries.firstOrNull { it.value == b }?.key }

    /**
     * The hotkey button's position for its name: from the captured mapping [binds], else from its keycode where Android's
     * keycode says it for sure (Start, Select, the shoulders and the stick clicks). Never the face buttons: pads put A, B, X
     * and Y in different places. Null: no sure name.
     */
    fun hotkeyRole(bind: Bind, binds: Map<Role, Bind>): Role? = roleOf(bind, binds) ?: SURE_KEYCODES[bind.value]

    /** KeyEvent.KEYCODE_BUTTON_L1 (102) to KEYCODE_BUTTON_SELECT (109). */
    private val SURE_KEYCODES = mapOf(
        "102" to Role.L1, "103" to Role.R1, "104" to Role.L2, "105" to Role.R2,
        "106" to Role.L3, "107" to Role.R3, "108" to Role.START, "109" to Role.SELECT,
    )
}
