package com.brumeh.pocketbolts.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.folders.Volume
import com.brumeh.pocketbolts.retroarch.KeepLines
import com.brumeh.pocketbolts.retroarch.SettingNames

/**
 * The settings question: what RetroArch has now that the press would replace, one line per setting (its cores together,
 * at most four lines), Keep these first and focused, Use Bolts' in the error colour, B cancels. With Set up everything's
 * folders question, one block for both.
 */
@Composable
fun KeepSettingsBlock(c: Confirm, ask: SettingsAsk, volumes: List<Volume>, vm: SetupViewModel) {
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val (shown, more) = KeepLines.shown(KeepLines.group(ask.changes))
    val total = ask.changes.size
    val both = ask.folders != null
    val lines = buildList {
        ask.folders?.let { addAll(com.brumeh.pocketbolts.folders.keepFolderLines(it, volumes)) }
        add(pluralStringResource(R.plurals.settings_would_change, total, total))
        shown.forEach { add(SettingNames.line(res, it)) }
        more?.let { add(stringResource(R.string.settings_more, it)) }
        add(stringResource(R.string.settings_rest))
    }
    ConfirmBlock(
        c, stringResource(if (both) R.string.settings_keep_ask_both else R.string.settings_keep_ask), lines.joinToString("\n"),
        stringResource(if (both) R.string.settings_use_bolts_both else R.string.settings_use_bolts), { vm.answerSettings(false) },
        first = stringResource(if (both) R.string.settings_keep_both else R.string.settings_keep) to { vm.answerSettings(true) },
        onCancel = vm::clearSettingsAsk,
    )
}
