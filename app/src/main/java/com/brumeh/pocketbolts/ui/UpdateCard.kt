package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.update.UpdateState
import kotlinx.coroutines.launch

/** A newer Pocket Bolts on GitHub: what it is, Update and What's new; nothing when there is none. */
@Composable
fun UpdateCard(modifier: Modifier = Modifier, installModifier: Modifier = Modifier) {
    val context = LocalContext.current
    val updater = (context.applicationContext as PocketBoltsApp).updater
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val release = when (val s = state) {
        UpdateState.None -> return
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Installing -> s.release
        is UpdateState.Failed -> s.release
    }
    val busy = state is UpdateState.Downloading || state is UpdateState.Installing
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(Dimens.group), verticalArrangement = Arrangement.spacedBy(Dimens.tight)) {
            Text(stringResource(R.string.update_title, release.version), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.update_desc, BuildConfig.VERSION_NAME), color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (val s = state) {
                is UpdateState.Downloading -> {
                    Text(stringResource(R.string.update_downloading))
                    val p = s.progress
                    if (p != null) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is UpdateState.Installing -> Text(stringResource(if (s.reopens) R.string.update_installing else R.string.update_installing_open_again))
                is UpdateState.Failed -> WarnLine(
                    when {
                        s.rejected -> stringResource(R.string.update_rejected)
                        s.offline -> stringResource(R.string.update_offline)
                        else -> stringResource(R.string.update_failed, s.reason)
                    },
                )
                else -> {}
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                AppButton(stringResource(R.string.update_install), { scope.launch { updater.install() } }, installModifier, enabled = !busy, primary = true)
                AppButton(stringResource(R.string.update_notes), {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(release.page)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
        }
    }
}

/**
 * About's updates panel: the update card, or Check for updates with what that check found: up to
 * date, or why it could not ask (the shared failure note). The automatic check says nothing.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun UpdatePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val updater = (context.applicationContext as PocketBoltsApp).updater
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<com.brumeh.pocketbolts.Failure?>(null) }
    // A check found a newer version: Check for updates goes and focus would fall to the page's entry, so
    // Update takes it. Nothing newer: the button keeps focus (keepsFocus), and the answer comes into view.
    // Keyed on a count of answers, never cleared inside: changing its own key cancelled the effect at its
    // first frame. Remembered with the page, so About opened again starts at 0 and runs nothing.
    var answers by remember { mutableStateOf(0) }
    var lastFound by remember { mutableStateOf<com.brumeh.pocketbolts.update.CheckResult?>(null) }
    val install = remember { androidx.compose.ui.focus.FocusRequester() }
    var installFocused by remember { mutableStateOf(false) }
    val area = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(answers) {
        if (answers == 0) return@LaunchedEffect
        if (lastFound == com.brumeh.pocketbolts.update.CheckResult.NEWER) {
            // Update may not be placed yet, and the page's refocus (Check for updates went with focus on it)
            // can land after a first hold: ask whenever it does not hold, for the whole half second.
            repeat(30) {
                androidx.compose.runtime.withFrameNanos { }
                if (!installFocused) runCatching { install.requestFocus() }
            }
        }
        // After the focus move's own scroll (and keepsFocus's).
        repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        area.bringIntoView()
    }
    Panel(modifier.bringIntoViewRequester(area)) {
        Text(stringResource(R.string.update_heading), style = MaterialTheme.typography.titleMedium)
        if (state is UpdateState.None) {
            if (current) Text(stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME), color = com.brumeh.pocketbolts.ui.theme.OkColor)
            failure?.let { ErrorNote(it) }
            AppButton(stringResource(R.string.update_check), {
                checking = true; current = false; failure = null
                scope.launch {
                    var found = com.brumeh.pocketbolts.update.CheckResult.SKIPPED
                    failure = com.brumeh.pocketbolts.attempt(context, "About") { found = updater.check(force = true) }
                    current = failure == null && found == com.brumeh.pocketbolts.update.CheckResult.CURRENT
                    checking = false
                    lastFound = found
                    answers++
                }
            }, enabled = !checking)
        } else UpdateCard(installModifier = Modifier.focusRequester(install).onFocusChanged { installFocused = it.isFocused })
    }
}
