package com.brumeh.pocketbolts.automation

import android.view.KeyEvent
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import com.brumeh.pocketbolts.shell.sq

/**
 * A button press that comes from the real game pad: written to its evdev node with sendevent (uid
 * shell is in group input), so the app sees the pad itself. Azahar's Auto-Map reads the D-pad type
 * from the device; an `input keyevent` comes from a virtual one. The first SYN is dropped by the
 * driver, hence the leading one.
 */
object PadPress {
    data class Pad(val path: String, val keyLayout: String)

    /** Gamepads in `dumpsys input`'s Event Hub section: their node and key layout file. */
    fun pads(dumpsys: String): List<Pad> {
        val hub = dumpsys.substringAfter("Event Hub State", "").substringBefore("Input Reader State")
        return hub.split(Regex("""\n\s{4}\d+: """)).drop(1).mapNotNull { block ->
            fun field(name: String) = Regex("""\n\s+$name: ?(.*)""").find(block)?.groupValues?.get(1)?.trim()
            val classes = field("Classes").orEmpty()
            val path = field("Path")
            val kl = field("KeyLayoutFile")
            if ("GAMEPAD" in classes && !path.isNullOrEmpty() && !kl.isNullOrEmpty()) Pad(path, kl) else null
        }
    }

    /** The scan code a key layout file gives the key [name] ("key 305   BUTTON_B" for BUTTON_B). */
    fun scanCode(keyLayout: String, name: String): Int? =
        Regex("""^key\s+(\d+)\s+${Regex.escape(name)}(\s|$)""", RegexOption.MULTILINE).find(keyLayout)?.groupValues?.get(1)?.toInt()

    suspend fun press(shell: ShellManager, keyCode: Int) {
        for (pad in pads(shell.exec(Privilege.SHELL, "dumpsys input").output)) {
            val code = scanCode(shell.exec(Privilege.SHELL, "cat ${sq(pad.keyLayout)}").output, KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")) ?: continue
            val p = sq(pad.path)
            val r = shell.exec(Privilege.SHELL, "sendevent $p 0 0 0; sendevent $p 1 $code 1; sendevent $p 0 0 0; sendevent $p 1 $code 0; sendevent $p 0 0 0")
            if (r.ok) return
        }
        shell.exec(Privilege.SHELL, "input gamepad keyevent $keyCode")
    }
}
