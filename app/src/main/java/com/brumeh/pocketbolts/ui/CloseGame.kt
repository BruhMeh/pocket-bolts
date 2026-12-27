package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.retroarch.RaOpen
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.shell.Privilege
import com.brumeh.pocketbolts.shell.ShellManager
import kotlinx.coroutines.CompletableDeferred

/**
 * Asks to close the game before a job that closes RetroArch to change it: what a game has not saved yet would be lost.
 * One gate for the whole app: a job calls [pass] right before its first write, after its own questions, and
 * MainActivity draws the question over the page ([CloseGameBlock]).
 */
object CloseGame {
    /** The question waiting for its answer, or null. */
    var asking by mutableStateOf<CompletableDeferred<Boolean>?>(null)
        private set

    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)

    /** True while a start is checked or asked: a button that started it outside a busy job (Move's) is disabled meanwhile, so focus comes back to it after Cancel ([keepsFocus]). */
    var waiting by mutableStateOf(false)
        private set

    /**
     * True when the job may go on: no shell (Bolts can't see RetroArch), RetroArch not open, a check that failed or took
     * longer than [CHECK_MS], or Close and continue. False for Cancel or B, and for a second start while one is checked or asked.
     */
    suspend fun pass(shell: ShellManager): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        waiting = true
        try {
            if (!shell.status.value.hasShell) return true
            val open = try {
                kotlinx.coroutines.withTimeoutOrNull(CHECK_MS) {
                    // Package-limited: smaller, faster, and no other app's data.
                    shell.exec(Privilege.SHELL, "dumpsys activity -p ${RetroArch.PKG} activities", CHECK_MS, timeoutOk = true).takeIf { it.ok }?.output?.let { RaOpen.live(it, RetroArch.PKG) }
                } == true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!open) return true
            val answer = CompletableDeferred<Boolean>()
            asking = answer
            return try { answer.await() } finally { asking = null }
        } finally {
            waiting = false
            busy.set(false)
        }
    }

    fun answer(go: Boolean) { asking?.complete(go) }

    const val CHECK_MS = 3_000L
}

/**
 * [CloseGame]'s question over the page, which stays composed underneath: nothing drawn while there is none. Focus stays
 * in it (Cancel first), touches don't reach the page, B cancels.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun CloseGameBlock() {
    val asking = CloseGame.asking ?: return
    val c = remember(asking) { Confirm().apply { ask() } }
    // Cancel or B: the job ends with nothing written. Close and continue answers first, so this one is ignored then.
    LaunchedEffect(c.open) { if (!c.open) CloseGame.answer(false) }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .focusProperties { exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }
            .focusGroup()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                if (c.open) ConfirmBlock(c, stringResource(R.string.close_game_ask), stringResource(R.string.close_game_detail), stringResource(R.string.close_game_go), { CloseGame.answer(true) })
            }
            HintBar(stringResource(R.string.hint_bar), Modifier.padding(top = 8.dp))
        }
    }
}
