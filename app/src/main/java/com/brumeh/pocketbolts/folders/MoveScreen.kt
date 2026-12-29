package com.brumeh.pocketbolts.folders

import android.content.Context
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.brumeh.pocketbolts.ui.CloseGame
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.folders.MoveRunner.Kind
import com.brumeh.pocketbolts.folders.MoveRunner.Phase
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.ChoiceTile
import com.brumeh.pocketbolts.ui.ConfirmBlock
import com.brumeh.pocketbolts.ui.ConfirmTrigger
import com.brumeh.pocketbolts.ui.ErrorNote
import com.brumeh.pocketbolts.ui.Need
import com.brumeh.pocketbolts.ui.PageEntry
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.missing
import com.brumeh.pocketbolts.ui.rememberConfirm
import com.brumeh.pocketbolts.ui.textStop
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.OkColor

@Composable
private fun size(bytes: Long) = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** [items] as one list: "A", "A and B", "A, B and C" (folders_and). */
internal fun joined(context: Context, items: List<String>): String = when (items.size) {
    0 -> ""
    1 -> items[0]
    else -> context.getString(R.string.folders_and, items.dropLast(1).joinToString(", "), items.last())
}

/**
 * The delete question's folders, from the old folders the delete takes files from [roots], [places] naming each parent:
 * "Folders: ROMs, BIOS, Saves and States" in one place, else each place with its folders ("Internal storage: ROMs and
 * BIOS; SD card · Old: Saves and States"). Past four names, the first three and "and N more".
 */
internal fun oldFolders(context: Context, roots: Collection<String>, places: Map<String, String>): String {
    val groups = MoveSteps.oldByPlace(roots)
    val total = groups.sumOf { it.second.size }
    var left = if (total > 4) 3 else total
    val shown = groups.mapNotNull { (place, names) -> names.take(left).also { left -= it.size }.takeIf { it.isNotEmpty() }?.let { place to it } }
    val more = total - shown.sumOf { it.second.size }
    val lists = shown.mapIndexed { i, (_, names) ->
        if (i == shown.lastIndex && more > 0) context.getString(R.string.move_names_more, names.joinToString(", "), more) else joined(context, names)
    }
    return if (groups.size == 1) context.getString(R.string.move_folders_one, lists.firstOrNull().orEmpty())
        else shown.zip(lists).joinToString("; ") { (g, list) -> "${places[g.first] ?: g.first}: $list" }
}

/** Not enough room: what is missing first (never 0, as needed is over free here), then needed and free. */
internal fun spaceShort(context: Context, needed: Long, free: Long): String {
    val size = { b: Long -> Formatter.formatShortFileSize(context, b) }
    return context.getString(R.string.move_space_short, size(needed - free), size(needed), size(free))
}

/** "SD card · EVO 256" or "Internal storage" for the volume [path] is on; the path itself when it is on none. */
@Composable
fun placeLabel(path: String?, volumes: List<Volume>): String {
    val v = path?.let { p -> volumes.filter { p == it.path || p.startsWith("${it.path}/") }.maxByOrNull { it.path.length } } ?: return path.orEmpty()
    val label = if (v.removable) stringResource(R.string.folders_sd, v.label) else stringResource(R.string.folders_internal)
    return if (path == v.path || path == "${v.path}/") label else "$label · ${path.removePrefix(v.path + "/")}"
}

/**
 * Move my library on Folders, under the folder rows: where the library is now and Choose where; a move
 * in progress, done or gone back shows its state and buttons here too, after a kill as well.
 */
fun LazyListScope.moveItems(runner: MoveRunner, state: MoveRunner.State, folders: Folders, volumes: List<Volume>, back: Boolean, onBack: () -> Unit, composed: BooleanArray, onOpen: () -> Unit) {
    item {
        // Folders scrolls until this panel is composed when its button must take focus on the way back.
        androidx.compose.runtime.DisposableEffect(Unit) { composed[0] = true; onDispose { composed[0] = false } }
        Panel {
            Text(stringResource(R.string.move_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.move_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.move_now, placeLabel(folders.roms.substringBeforeLast('/'), volumes)), style = MaterialTheme.typography.bodySmall)
            // A measure that failed changed nothing on disk: Choose where again.
            if (state.phase in setOf(Phase.IDLE, Phase.MEASURING, Phase.READY) || (state.phase == Phase.FAILED && state.roots.isEmpty())) {
                // The old copy deleted: what it freed; going back means moving again.
                state.deleted?.takeIf { state.phase == Phase.IDLE }?.let { (n, bytes) ->
                    Text(stringResource(R.string.move_deleted, n, size(bytes)), color = OkColor)
                    if (state.bothKept.isNotEmpty()) WarnLine(stringResource(R.string.move_both_kept, state.bothKept.take(3).joinToString(", ") { it.substringAfterLast('/') }), Modifier.textStop())
                    Text(stringResource(R.string.move_again), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // What a cancel or a delete left behind.
                if (state.phase == Phase.IDLE && state.notCopied.isNotEmpty()) WarnLine(stringResource(R.string.move_left_there, state.notCopied.take(3).joinToString(", ") { it.substringAfterLast('/') }), Modifier.textStop())
                val blocked = missing(Need.SHELL, Need.RETROARCH)
                blocked?.let { WarnLine(it, Modifier.textStop()) }
                val choose = com.brumeh.pocketbolts.ui.rememberHeldFocus()
                LaunchedEffect(back) { if (back) { choose.take(); onBack() } }
                AppButton(stringResource(R.string.move_choose), onOpen, choose.modifier, enabled = blocked == null)
            } else {
                // Each step from this panel runs on the page, where focus follows the phase.
                MoveState(runner, state, volumes, focus = back, onAct = onOpen, onFocused = onBack)
            }
        }
    }
}

/**
 * The move's state past Summary: the step running, Continue or Cancel, the result, Go back and the new copy's delete.
 * With [focus], each phase gives focus to its primary control, then [onFocused] runs. [onAct] runs with every step started here.
 */
@Composable
private fun MoveState(runner: MoveRunner, s: MoveRunner.State, volumes: List<Volume>, focus: Boolean, onAct: () -> Unit = {}, onFocused: () -> Unit = {}) {
    val context = LocalContext.current
    val newPlace = placeLabel(s.target, volumes)
    // Every place the old folders are in, joined: the delete touches all of them.
    val old = s.oldFolders.ifEmpty { s.roots.keys }
    val places = MoveSteps.oldByPlace(old).associate { it.first to placeLabel(it.first, volumes) }
    val oldPlace = joined(context, places.values.distinct())
    val names: (List<String>) -> String = { l -> l.take(3).joinToString(", ") { it.substringAfterLast('/') } + if (l.size > 3) "…" else "" }
    val go: (MoveRunner.Action) -> Unit = { runner.request(context, it); onAct() }
    val primary = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    LaunchedEffect(s.phase, focus) {
        if (!focus) return@LaunchedEffect
        // A new phase is a new page: its primary control (a delete, a go back) waits for a fresh press.
        com.brumeh.pocketbolts.ui.PageGuard.changed()
        if (!s.working) primary.take()
        onFocused()
    }
    if (s.working) {
        val title = when (s.phase) {
            Phase.COPYING -> R.string.move_copying
            Phase.CHECKING -> R.string.move_checking
            Phase.SWITCHING -> R.string.move_switching
            Phase.GOING_BACK -> R.string.move_going_back
            Phase.DELETING -> R.string.move_deleting_new
            Phase.PREPARING -> R.string.move_preparing
            Phase.DELETING_OLD -> R.string.move_full_check
            else -> R.string.move_cancelling
        }
        // Stop pressed: says so at once, until the file or step in hand ends.
        Text(stringResource(if (!s.stopping) title else if (s.phase == Phase.COPYING) R.string.move_stopping_file else R.string.move_stopping), style = MaterialTheme.typography.titleSmall)
        if (s.phase == Phase.COPYING && s.total > 0) {
            LinearProgressIndicator({ s.done.toFloat() / s.total }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.move_progress, size(s.done), size(s.total), s.file.substringAfterLast('/')), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (s.phase == Phase.DELETING_OLD && s.total > 0) {
            LinearProgressIndicator({ s.done.toFloat() / s.total }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.move_check_progress, s.done.toInt(), s.total.toInt()), style = MaterialTheme.typography.bodySmall)
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
        // Every step that can copy or compare large files can be stopped; Stop leaves the disk as it is.
        if (s.phase in setOf(Phase.COPYING, Phase.DELETING_OLD, Phase.PREPARING, Phase.SWITCHING)) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            when {
                s.stopping && s.phase == Phase.COPYING -> Text(stringResource(R.string.move_stopping_wait_file, s.file.substringAfterLast('/')), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                s.stopping -> Text(stringResource(R.string.move_stopping_wait_step), style = MaterialTheme.typography.bodySmall, color = muted)
                s.phase == Phase.COPYING || s.phase == Phase.DELETING_OLD -> Text(stringResource(if (s.phase == Phase.COPYING) R.string.move_safe else R.string.move_full_check_why), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            val stop = remember { FocusRequester() }
            LaunchedEffect(s.stopping) { runCatching { stop.requestFocus() } }
            // Disabled once pressed but still focusable: the focus stays on it and a second press does nothing.
            AppButton(stringResource(if (s.stopping) R.string.move_stopping_button else R.string.stop), runner::stop, Modifier.focusRequester(stop).focusable(s.stopping), enabled = !s.stopping)
        }
        return
    }
    if (s.cardOut) WarnLine(stringResource(R.string.move_card_out), Modifier.textStop())
    s.failure?.let { ErrorNote(it) }
    // Steps that write paths need system access; the deletes only the access to files.
    val noShell = missing(Need.SHELL)
    val noFiles = missing(Need.FILES)
    if (s.phase in setOf(Phase.STOPPED, Phase.NOT_COPIED, Phase.FAILED, Phase.MOVED, Phase.CONFIRM_DELETE, Phase.BACK)) (noShell ?: noFiles)?.let { WarnLine(it, Modifier.textStop()) }
    // Off while the close-the-game check or question runs: the pressed button gets focus back after Cancel.
    val shellOk = noShell == null && !com.brumeh.pocketbolts.ui.CloseGame.waiting
    val filesOk = noFiles == null
    when (s.phase) {
        Phase.STOPPED -> {
            if (!s.cardOut && s.failure == null) Text(if (s.total > 0) stringResource(R.string.move_stopped, size(s.done), size(s.total)) else stringResource(R.string.move_stopped_unknown))
            AppButton(stringResource(R.string.move_continue), { go(MoveRunner.Action.RUN) }, primary.modifier, primary = true, enabled = shellOk)
            AppButton(stringResource(R.string.move_cancel), { go(MoveRunner.Action.CANCEL) }, enabled = shellOk)
        }
        Phase.NOT_COPIED -> {
            WarnLine(pluralStringResource(R.plurals.move_not_copied, s.notCopied.size, s.notCopied.size) + " " + names(s.notCopied), Modifier.textStop())
            AppButton(stringResource(R.string.move_use_new), { go(MoveRunner.Action.USE_NEW) }, primary.modifier, primary = true, enabled = shellOk)
            AppButton(stringResource(R.string.move_cancel), { go(MoveRunner.Action.CANCEL) }, enabled = shellOk)
        }
        Phase.FAILED -> {
            if (s.bad.isNotEmpty()) Text(stringResource(R.string.move_bad, names(s.bad)), color = MaterialTheme.colorScheme.error, modifier = Modifier.textStop())
            if (s.roots.isNotEmpty()) {
                AppButton(stringResource(R.string.move_continue), { go(MoveRunner.Action.RUN) }, primary.modifier, primary = true, enabled = shellOk)
                AppButton(stringResource(R.string.move_cancel), { go(MoveRunner.Action.CANCEL) }, enabled = shellOk)
            }
        }
        Phase.MOVED -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.move_done, newPlace), color = OkColor)
            }
            Results(s, names)
            Text(stringResource(R.string.move_old_copy, oldPlace), style = MaterialTheme.typography.bodySmall)
            AppButton(stringResource(R.string.move_delete_old), { go(MoveRunner.Action.PREPARE_DELETE) }, primary.modifier, enabled = filesOk)
            AppButton(stringResource(R.string.move_go_back), { go(MoveRunner.Action.BACK) }, enabled = shellOk)
        }
        Phase.CONFIRM_DELETE -> {
            Text(stringResource(R.string.move_old_copy, oldPlace), style = MaterialTheme.typography.titleSmall)
            if ("RetroArch" in s.blockers) WarnLine(stringResource(R.string.move_ra_still_old), Modifier.textStop())
            (s.blockers - "RetroArch").takeIf { it.isNotEmpty() }?.let { WarnLine(stringResource(R.string.move_still_used, it.joinToString(", ")), Modifier.textStop()) }
            if (s.cantSee.isNotEmpty()) {
                val list = s.cantSee.joinToString(", ")
                WarnLine(stringResource(if (s.noShell) R.string.move_no_access_check else R.string.move_cant_check, list), Modifier.textStop())
            }
            if (s.bothKept.isNotEmpty()) WarnLine(stringResource(R.string.move_both_kept, names(s.bothKept)), Modifier.textStop())
            if (s.kept > 0) Text(pluralStringResource(R.plurals.move_confirm_kept, s.kept, s.kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val confirm = rememberConfirm()
            if (confirm.open) ConfirmBlock(
                confirm,
                stringResource(R.string.move_confirm_ask, oldPlace),
                stringResource(R.string.move_confirm_detail, oldFolders(context, old, places), size(s.oldBytes), counts(s.oldCounts)),
                stringResource(R.string.delete), { go(MoveRunner.Action.DELETE_OLD) },
            )
            else {
                // The delete when it can run, else Check again when it shows, else Go back.
                val canDelete = s.blockers.isEmpty() && filesOk
                val check = s.blockers.isNotEmpty() || s.cantSee.isNotEmpty()
                ConfirmTrigger(confirm, stringResource(R.string.move_delete_old), enabled = canDelete, modifier = if (canDelete) primary.modifier else Modifier, danger = true)
                if (check) AppButton(stringResource(R.string.move_check_again), runner::recheck, if (!canDelete) primary.modifier else Modifier)
                AppButton(stringResource(R.string.move_go_back), { go(MoveRunner.Action.BACK) }, if (!canDelete && !check) primary.modifier else Modifier, enabled = shellOk)
            }
        }
        Phase.BACK -> {
            Text(stringResource(R.string.move_back_done, oldPlace))
            Results(s, names)
            val confirm = rememberConfirm()
            if (confirm.open) ConfirmBlock(confirm, stringResource(R.string.move_confirm_new_ask, newPlace), stringResource(R.string.move_confirm_new_detail), stringResource(R.string.move_delete_new), { go(MoveRunner.Action.DELETE_NEW) })
            else ConfirmTrigger(confirm, stringResource(R.string.move_delete_new), enabled = filesOk, modifier = primary.modifier)
        }
        else -> Unit
    }
}

/** What a switch or a way back left: files that stay, files kept in both versions, playlists not changed. */
@Composable
private fun Results(s: MoveRunner.State, names: (List<String>) -> String) {
    if (s.notCopied.isNotEmpty()) WarnLine(stringResource(R.string.move_left_there, names(s.notCopied)), Modifier.textStop())
    if (s.bothKept.isNotEmpty()) WarnLine(stringResource(R.string.move_both_kept, names(s.bothKept)), Modifier.textStop())
    if (s.skipped.isNotEmpty()) WarnLine(stringResource(R.string.move_playlists_skipped, s.skipped.joinToString(", ")), Modifier.textStop())
}

/**
 * The Move my library page over Folders: Summary, Where to and What moves on the left, the chosen one's
 * detail on the right; from the copy on, the move's state. B goes back to Folders (the copy goes on).
 */
@Composable
fun MovePage(runner: MoveRunner, s: MoveRunner.State, folders: Folders, volumes: List<Volume>, emulators: com.brumeh.pocketbolts.emulators.EmulatorsViewModel, romsKept: String?, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler { runner.close(); onClose() }
    val context = LocalContext.current
    val title = stringResource(R.string.move_title)
    val hint = stringResource(R.string.hint_bar)
    // A step ran while this page was open (a delete, a cancel): its result is said on Folders' Move panel.
    var ran by remember { mutableStateOf(false) }
    if (s.phase !in setOf(Phase.IDLE, Phase.MEASURING, Phase.READY)) {
        androidx.compose.runtime.SideEffect { ran = true }
        // The confirm reads the apps again after a guided setup ends and when Bolts comes back from an app.
        val emu by emulators.ui.collectAsStateWithLifecycle()
        val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
        val resumed = lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        LaunchedEffect(resumed, emu.busy == null) { if (resumed && emu.busy == null) runner.recheck() }
        ScreenFrame(title, null, hint) {
            item { Panel { MoveState(runner, s, volumes, focus = true) } }
            // After the switch: the apps still to give the new folder, guided ones first.
            if (s.phase == Phase.MOVED || s.phase == Phase.CONFIRM_DELETE) {
                item { Text(stringResource(R.string.move_your_turn), style = MaterialTheme.typography.titleSmall) }
                appRows(runner, s, emulators, folders.roms, act = true)
            }
        }
        return
    }
    val current = volumes.filter { folders.roms.startsWith("${it.path}/") }.maxByOrNull { it.path.length }
    val others = volumes.filter { it != current }
    // The target chosen before (kept while the app runs) is measured again; with exactly one other volume it is
    // chosen for the user. Either way Summary is ready; without one Where to comes first.
    val choose = s.target == null && others.size != 1
    LaunchedEffect(Unit) {
        // What it freed and what it left are seen first, not replaced by a new Summary: back to Folders, where they show.
        if (MoveRunner.resultFirst(ran, s)) { onClose(); return@LaunchedEffect }
        (s.target ?: others.singleOrNull()?.path)?.let { if (s.phase == Phase.IDLE) runner.measure(it, s.kinds) }
    }
    var tile by remember { mutableStateOf(if (choose) 1 else 0) }
    val summary = remember { FocusRequester() }
    // The picked place's row leaves the page with the focus: Summary takes it.
    val toSummary = { tile = 0; runCatching { summary.requestFocus() }; Unit }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(Folders::pathOf)?.let { runner.measure(it, s.kinds); toSummary() }
    }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { runner.request(context, MoveRunner.Action.RUN) }
    val where = remember { FocusRequester() }
    ScreenFrame(
        title, null, hint,
        side = {
            Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) {
                val tiles = listOf(
                    stringResource(R.string.dup_summary) to (s.scan?.let { size(it.bytes) } ?: ""),
                    stringResource(R.string.move_where) to placeLabel(s.target, volumes),
                    stringResource(R.string.move_what) to s.kinds.size.toString() + " / 4",
                    stringResource(R.string.move_apps) to "",
                )
                tiles.forEachIndexed { i, (name, line) ->
                    ChoiceTile(tile == i, { tile = i }, (if (i == 0) Modifier.focusRequester(summary) else if (i == 1) Modifier.focusRequester(where) else Modifier).onFocusChanged { if (it.isFocused) tile = i }) {
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PageEntry(if (choose) where else summary)
            }
        },
        sideFrom = 420.dp,
    ) {
        when (tile) {
            0 -> item {
                Panel {
                    val scan = s.scan
                    if (s.target == null) {
                        Text(stringResource(R.string.move_choose_target), style = MaterialTheme.typography.titleSmall)
                        return@Panel
                    }
                    if (s.phase == Phase.MEASURING || scan == null) {
                        Text(stringResource(R.string.move_measuring), style = MaterialTheme.typography.titleSmall)
                        if (s.phase == Phase.MEASURING) LinearProgressIndicator(Modifier.fillMaxWidth())
                        return@Panel
                    }
                    val place = placeLabel(s.target, volumes)
                    // Folders that hold nothing are not a "0 B" move with a dead button. Files FAT32 refuses are said below.
                    if (scan.files == 0 && scan.big.isEmpty() && scan.failed.isEmpty()) {
                        WarnLine(stringResource(R.string.move_nothing, placeLabel(folders.roms.substringBeforeLast('/'), volumes)), Modifier.textStop())
                        return@Panel
                    }
                    Text(stringResource(R.string.move_summary_title, size(scan.bytes), place), style = MaterialTheme.typography.titleSmall)
                    val roomy = s.free >= scan.needed
                    if (roomy) Text(stringResource(R.string.move_space_ok, size(scan.needed), size(s.free)), color = OkColor, style = MaterialTheme.typography.bodySmall)
                    else WarnLine(spaceShort(LocalContext.current, scan.needed, s.free), Modifier.textStop(), style = MaterialTheme.typography.bodySmall)
                    // Read before copying: a stop above the button, clear of its focus ring.
                    if (s.targetHasFiles) WarnLine(stringResource(R.string.move_target_has_files), Modifier.padding(bottom = 6.dp).textStop(), style = MaterialTheme.typography.bodySmall)
                    if (scan.big.isNotEmpty()) WarnLine(pluralStringResource(R.plurals.move_fat32, scan.big.size, scan.big.size), Modifier.textStop())
                    battery()?.let { WarnLine(stringResource(R.string.move_battery_low, it), Modifier.textStop()) }
                    val blocked = missing(Need.SHELL, Need.RETROARCH)
                    blocked?.let { WarnLine(it, Modifier.textStop()) }
                    AppButton(
                        stringResource(R.string.move_copy, size(scan.bytes)),
                        {
                            if (android.os.Build.VERSION.SDK_INT >= 33) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else runner.request(context, MoveRunner.Action.RUN)
                        },
                        primary = true,
                        // Disabled while the close-the-game question waits, as Continue: Cancel gives the focus back here.
                        enabled = roomy && blocked == null && scan.files > 0 && !CloseGame.waiting,
                    )
                    // What moves and what happens to it: after the button, which it pushed off small screens. Each text is a stop, as no control follows.
                    Text(
                        s.kinds.sortedBy { it.ordinal }.filter { (s.sizes[it] ?: 0) > 0 }.map { k -> stringResource(R.string.move_kind_size, kindName(k), size(s.sizes[k] ?: 0)) }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (s.targetHasFiles) Text(stringResource(R.string.move_same_name), style = MaterialTheme.typography.bodySmall, modifier = Modifier.textStop())
                    Text(stringResource(R.string.move_copy_first), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop())
                    Text(stringResource(R.string.move_apps_line), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop())
                    // The games folder kept at the folders question is not Bolts' to move.
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    romsKept?.takeIf(folders::leaves)?.let { Text(stringResource(R.string.move_kept_games, questionPlace(it, volumes) { rel -> ctx.getString(R.string.folders_sd, rel) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop()) }
                    // Apps Bolts cannot repoint alone are named before the copy starts.
                    val guided = GUIDED.filter { runner.installed(it.pkg) }
                    val yours = listOfNotNull("ES-DE".takeIf { runner.installed(RenamerViewModel.ESDE_PKG) }) + IN_APP.filter { runner.installed(it.pkg) }.map { it.label }
                    // PPSSPP by where its memory stick really is: one that moves, or is not found, is said in its own row.
                    val own = (GUIDED + IN_APP).filter { ownFolder(it) != null && runner.installed(it.pkg) && (it != Standalone.PPSSPP || MoveSteps.ppssppMoves(s.ppsspp, s.pairs) == "") }
                    if (guided.isNotEmpty()) Text(stringResource(R.string.move_apps_guided, guided.joinToString(", ") { it.label }), style = MaterialTheme.typography.bodySmall, modifier = Modifier.textStop())
                    if (yours.isNotEmpty()) WarnLine(stringResource(R.string.move_apps_you, yours.joinToString(", ")), Modifier.textStop())
                    if (own.isNotEmpty()) Text(stringResource(R.string.move_own_saves, own.joinToString(", ") { it.label }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop())
                    Text(stringResource(R.string.move_closed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop())
                }
            }
            1 -> {
                others.forEach { v ->
                    item(key = v.path) {
                        ChoiceTile(s.target == v.path, { runner.measure(v.path, s.kinds); toSummary() }, Modifier.fillMaxWidth()) {
                            Text(placeLabel(v.path, volumes), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.move_free, size(freeAt(v.path))), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item(key = "other") {
                    ChoiceTile(s.target != null && others.none { it.path == s.target }, { picker.launch(null) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.move_other_folder), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            3 -> appRows(runner, s, emulators, null, act = false)
            else -> Kind.entries.forEach { k ->
                item(key = k.name) {
                    val on = k in s.kinds
                    ChoiceTile(on, { s.target?.let { t -> runner.measure(t, if (on) s.kinds - k else s.kinds + k) } }, Modifier.fillMaxWidth(), enabled = s.target != null && s.phase != Phase.MEASURING) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, contentDescription = null, modifier = Modifier.size(20.dp))
                            Column {
                                // Sizes are measured with a target: before one is chosen, the name alone.
                                Text(s.sizes[k]?.let { stringResource(R.string.move_kind_size, kindName(k), size(it)) } ?: kindName(k), style = MaterialTheme.typography.titleSmall)
                                Text(kindPath(k, folders), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "3 games, 1 BIOS file, 2 saves" for what the delete removes, folders with nothing left out. */
@Composable
private fun counts(c: Map<Kind, Int>): String {
    val plural = mapOf(Kind.ROMS to R.plurals.move_count_games, Kind.BIOS to R.plurals.move_count_bios, Kind.SAVES to R.plurals.move_count_saves, Kind.STATES to R.plurals.move_count_states)
    val parts = Kind.entries.filter { (c[it] ?: 0) > 0 }.map { pluralStringResource(plural.getValue(it), c.getValue(it), c.getValue(it)) }
    return parts.ifEmpty { listOf(pluralStringResource(R.plurals.move_count_games, 0, 0)) }.joinToString(", ")
}

@Composable
private fun kindName(k: Kind) = when (k) {
    Kind.ROMS -> "ROMs"
    Kind.BIOS -> "BIOS"
    Kind.SAVES -> stringResource(R.string.label_saves)
    Kind.STATES -> stringResource(R.string.label_states)
}

private fun kindPath(k: Kind, f: Folders) = when (k) {
    Kind.ROMS -> f.roms
    Kind.BIOS -> f.bios
    Kind.SAVES -> f.saves
    Kind.STATES -> f.states
}

private fun freeAt(path: String): Long = runCatching { android.os.StatFs(path).availableBytes }.getOrDefault(0)

/** The battery level when it is under 30 % and not charging, else null. */
@Composable
private fun battery(): Int? {
    val bm = LocalContext.current.getSystemService(android.os.BatteryManager::class.java) ?: return null
    val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    return level.takeIf { it in 0..29 && !bm.isCharging }
}

private val GUIDED = listOf(Standalone.DOLPHIN, Standalone.SEEDLESSDS, Standalone.ARMSX1, Standalone.ARMSX2, Standalone.CEMU)
private val IN_APP = listOf(Standalone.AZAHAR, Standalone.AZAHAR_RF, Standalone.PPSSPP, Standalone.WATERMELONDS, Standalone.JOEY64, Standalone.EDEN, Standalone.HAKUX, Standalone.XENDROID, Standalone.ARMSX3, Standalone.DUCKSTATION)
/** Apps with their own way to move their data folder. */
private val OWN_MOVE = setOf(Standalone.AZAHAR, Standalone.PPSSPP, Standalone.JOEY64, Standalone.ARMSX2)

/** The shared folder an emulator keeps its own saves in (as Bolts sets it up), null for a private one. */
private fun ownFolder(e: Standalone) = when (e) {
    Standalone.ARMSX1 -> "/ARMSX1"
    Standalone.ARMSX2 -> "/ARMSX2"
    Standalone.AZAHAR -> "/Azahar"
    Standalone.AZAHAR_RF -> "/AzaharRF"
    Standalone.PPSSPP -> "/PPSSPP"
    Standalone.JOEY64 -> "/Joey64"
    else -> null
}

/** Where [e]'s own saves are after the move, and its own move feature when it has one. [s]: PPSSPP's memory stick as measured. */
@Composable
private fun savesLine(e: com.brumeh.pocketbolts.emulators.Standalone, s: MoveRunner.State): String {
    val beside = e == com.brumeh.pocketbolts.emulators.Standalone.WATERMELONDS || e == com.brumeh.pocketbolts.emulators.Standalone.SEEDLESSDS
    val stickMoves = if (e == Standalone.PPSSPP) MoveSteps.ppssppMoves(s.ppsspp, s.pairs.ifEmpty { s.roots }) else ""
    val where = when {
        beside -> stringResource(R.string.move_saves_beside)
        stickMoves == null -> stringResource(R.string.move_saves_stick_unknown, e.label)
        stickMoves.isNotEmpty() -> stringResource(R.string.move_saves_stick_moves, s.ppsspp!!, stickMoves, e.label)
        e == Standalone.PPSSPP -> stringResource(R.string.move_saves_stay, s.ppsspp!!)
        ownFolder(e) != null -> stringResource(R.string.move_saves_stay, ownFolder(e)!!)
        else -> stringResource(R.string.move_saves_private)
    }
    return if (e in OWN_MOVE) where + " " + stringResource(R.string.move_own_move, e.label) else where
}

/**
 * The installed apps in their groups: RetroArch (Bolts changes it), Set it up for me, You pick it in the app.
 * With [act] (after the switch), Set it up for me gives the guided ones the new games folder ([newRoms]) and
 * Open starts the others.
 */
private fun LazyListScope.appRows(runner: MoveRunner, s: MoveRunner.State, emulators: com.brumeh.pocketbolts.emulators.EmulatorsViewModel, newRoms: String?, act: Boolean) {
    item(key = "g-bolts") { Text(stringResource(R.string.move_group_bolts), style = MaterialTheme.typography.titleSmall) }
    item(key = "retroarch") {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(20.dp))
                Text("RetroArch", style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(R.string.move_bolts_row), style = MaterialTheme.typography.bodySmall, modifier = Modifier.textStop(!act))
        }
    }
    val guided = GUIDED.filter { runner.installed(it.pkg) }
    if (guided.isNotEmpty()) item(key = "g-guided") { Text(stringResource(R.string.move_group_guided), style = MaterialTheme.typography.titleSmall) }
    guided.forEach { e ->
        item(key = e.name) {
            val emu by emulators.ui.collectAsStateWithLifecycle()
            Panel {
                Text(e.label, style = MaterialTheme.typography.titleSmall)
                Text(savesLine(e, s), style = MaterialTheme.typography.bodySmall, modifier = Modifier.textStop(!act))
                if (e == com.brumeh.pocketbolts.emulators.Standalone.SEEDLESSDS) WarnLine(stringResource(R.string.move_seedless_lost), style = MaterialTheme.typography.bodySmall)
                if (act) {
                    if (emu.doneFor == e) emu.done?.let { Text(it, color = OkColor) }
                    if (emu.errorFor == e) emu.error?.let { ErrorNote(it) }
                    com.brumeh.pocketbolts.emulators.GuidedA11yLines(emu.a11yLeft)
                    AppButton(stringResource(R.string.emu_guided), { emulators.guidedSetup(e, newRoms) }, enabled = emu.busy == null && newRoms != null)
                }
            }
        }
    }
    val esde = runner.installed(RenamerViewModel.ESDE_PKG)
    val yours = IN_APP.filter { runner.installed(it.pkg) }
    if (esde || yours.isNotEmpty()) item(key = "g-you") { Text(stringResource(R.string.move_group_you), style = MaterialTheme.typography.titleSmall) }
    if (esde) item(key = "esde") { AppRow("ES-DE", RenamerViewModel.ESDE_PKG, stringResource(R.string.move_esde), act) }
    yours.forEach { e -> item(key = e.name) { AppRow(e.label, e.pkg, stringResource(R.string.move_add_in_app, e.label) + " " + savesLine(e, s), act) } }
}

/** An app the user gives the new folder in the app itself: what to do, and Open after the switch. */
@Composable
private fun AppRow(label: String, pkg: String, text: String, act: Boolean) {
    val context = LocalContext.current
    Panel {
        Text(label, style = MaterialTheme.typography.titleSmall)
        WarnLine(text, Modifier.textStop(!act), style = MaterialTheme.typography.bodySmall)
        if (act) AppButton(stringResource(R.string.move_open, label), {
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
    }
}

