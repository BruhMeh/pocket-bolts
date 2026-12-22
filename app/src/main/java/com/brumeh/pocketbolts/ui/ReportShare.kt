package com.brumeh.pocketbolts.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.device.DeviceReport
import com.brumeh.pocketbolts.ui.theme.OkColor

/**
 * Report on GitHub: the issue form opened in the browser, filled in with the report (hidden when no
 * app can open the link). Then Share a report: the share sheet when it lets the user choose;
 * otherwise, in place, Copy and Save as a file, since a sheet with a single target opens it by itself
 * and one with none offers nothing. [primary]: the GitHub button is the page's main one.
 * Plain stacked texts and buttons only: About's panels sit in a row that measures intrinsic sizes,
 * which a subcomposing layout (BoxWithConstraints, ButtonGroup) cannot answer (it crashed).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ReportShare(modifier: Modifier = Modifier, primary: Boolean = false) {
    val context = LocalContext.current
    var offer by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    // B closes the offer: focus goes back to Share a report, or nothing would hold it.
    val share = remember { FocusRequester() }
    var back by remember { mutableStateOf(false) }
    LaunchedEffect(back) {
        if (!back) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { share.requestFocus() }
        back = false
    }
    val github = remember { DeviceReport.canOpenIssue(context) }
    var pasteNote by remember { mutableStateOf(false) }
    // The page's main button is where arriving on the page lands (About, from the rail).
    val main = remember { FocusRequester() }
    if (primary) PageEntry(if (github) main else share)
    if (github) {
        AppButton(stringResource(R.string.report_github), {
            done = null
            pasteNote = runCatching { !DeviceReport.openIssue(context) }.getOrDefault(false)
        }, modifier.focusRequester(main), primary = primary)
        Text(
            stringResource(if (pasteNote) R.string.report_github_clipboard else R.string.report_github_public),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AppButton(stringResource(R.string.report_share), {
        done = null
        if (DeviceReport.canChoose(context)) DeviceReport.share(context) else offer = true
    }, modifier.focusRequester(share), primary = primary && !github)
    if (!offer) return
    val copy = remember { FocusRequester() }
    androidx.activity.compose.BackHandler { offer = false; back = true }
    Text(stringResource(R.string.report_no_target), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val copyText = stringResource(R.string.report_copy)
    val saveText = stringResource(R.string.report_save)
    val copied = stringResource(R.string.report_copied)
    // The result line, then the buttons: once the line appears, the page scrolls so the line and the
    // focused button stay in view (they were pushed under the hint bar on small pages).
    val block = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        block.bringIntoView()
    }
    androidx.compose.foundation.layout.Column(
        Modifier.bringIntoViewRequester(block),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap),
    ) {
        done?.let { Text(it, color = OkColor) }
        // Stacked, no ButtonGroup: About's panels sit in a row that measures intrinsic sizes, which a
        // subcomposing layout cannot answer (it crashed).
        AppButton(copyText, { runCatching { DeviceReport.copy(context) }.onSuccess { done = copied } }, Modifier.fillMaxWidth().focusRequester(copy))
        AppButton(saveText, {
            runCatching { DeviceReport.saveToDownloads(context, DeviceReport.build(context)) }.onSuccess { done = context.getString(R.string.report_saved, it) }
        }, Modifier.fillMaxWidth())
    }
    LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; runCatching { copy.requestFocus() } }
}
