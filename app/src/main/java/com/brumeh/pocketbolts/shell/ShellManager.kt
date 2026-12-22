package com.brumeh.pocketbolts.shell

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BackendsStatus(
    val xsu: Boolean = false,
    /** AYANEO's root daemon socket (Pocket MICRO 2). */
    val agentd: Boolean = false,
    /** The firmware has AYANEO's root daemon but it stopped; it only starts again after a reboot. */
    val agentdStopped: Boolean = false,
    val root: Boolean = false,
    val shizuku: ShizukuState = ShizukuState.NOT_INSTALLED,
    /** Shizuku was started as root, so it grants ROOT-level commands too. */
    val shizukuRoot: Boolean = false,
    val checked: Boolean = false,
) {
    val hasRoot: Boolean get() = xsu || agentd || root || shizukuRoot
    val hasShell: Boolean get() = hasRoot || shizuku == ShizukuState.READY

    fun supports(privilege: Privilege): Boolean = when (privilege) {
        Privilege.ROOT -> hasRoot
        Privilege.SHELL -> hasShell
    }
}

/**
 * Picks the backend for each command. Root backends (xsu first, then su) are preferred for
 * everything because they survive reboots; Shizuku covers SHELL-level commands when there is no root.
 */
class ShellManager(context: Context) {
    val xsu = XsuShell(context.cacheDir)
    val agentd = AgentdShell(context.applicationContext)
    val root = RootShell()
    val shizuku = ShizukuShell(context.applicationContext)

    private val _status = MutableStateFlow(BackendsStatus())
    val status: StateFlow<BackendsStatus> = _status.asStateFlow()

    /** For reads uid shell can do too: root when there is root, else Shizuku. */
    val readPrivilege: Privilege get() = if (_status.value.hasRoot) Privilege.ROOT else Privilege.SHELL

    suspend fun refresh(): BackendsStatus {
        val x = xsu.isReady()
        val a = !x && agentd.isReady()
        val s = BackendsStatus(
            xsu = x,
            agentd = a,
            agentdStopped = !x && !a && agentd.present(),
            // Only probe su without AYANEO's root, so Magisk does not pop a prompt for nothing.
            root = if (x || a) false else root.isReady(),
            shizuku = run {
                shizuku.refreshState()
                shizuku.state.value
            },
            shizukuRoot = shizuku.isReady() && shizuku.isRoot(),
            checked = true,
        )
        _status.value = s
        return s
    }

    suspend fun shellFor(privilege: Privilege): PrivilegedShell? {
        if (xsu.isReady()) return xsu
        if (agentd.isReady()) return agentd
        if (root.isReady()) return root
        // A root-started Shizuku (AYANEO's option) covers ROOT work too.
        if (shizuku.isReady() && (privilege == Privilege.SHELL || shizuku.isRoot())) return shizuku
        return null
    }

    /** Runs [command]; a timeout throws [com.brumeh.pocketbolts.ShellTimedOut] unless [timeoutOk] (the caller checks the outcome itself). */
    suspend fun exec(
        privilege: Privilege,
        command: String,
        timeoutMs: Long = PrivilegedShell.DEFAULT_TIMEOUT_MS,
        timeoutOk: Boolean = false,
    ): ShellResult {
        val shell = shellFor(privilege) ?: throw NoBackendException(privilege)
        val result = shell.exec(command, timeoutMs)
        if (!result.ok) {
            Log.w(
                TAG,
                "${shell.kind} rc=${result.exitCode} timedOut=${result.timedOut} " + failureText(command, result.output),
            )
        }
        if (result.timedOut && !timeoutOk) throw com.brumeh.pocketbolts.ShellTimedOut(com.brumeh.pocketbolts.Secrets.mask(command).take(60))
        return result
    }

    /**
     * Lets this app draw over other apps (the install cover, a start from the background) with one app
     * op through the shell. True when it may; without system access it returns at once.
     */
    suspend fun allowOverlay(context: Context): Boolean {
        if (android.provider.Settings.canDrawOverlays(context)) return true
        if (!status.value.hasShell) return false
        runCatching { exec(Privilege.SHELL, "appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow") }
        return android.provider.Settings.canDrawOverlays(context)
    }

    companion object {
        private const val TAG = "PocketBoltsShell"

        /**
         * A failed command and its output for the log: secrets masked in the whole text first, then
         * cut, so a secret across the cut cannot leave its first part unmasked.
         */
        fun failureText(command: String, output: String): String {
            val mask = com.brumeh.pocketbolts.Secrets::mask
            return "cmd=${mask(command).take(120).replace('\n', ' ')} out=${mask(output).take(500)}"
        }
    }
}
