package com.brumeh.pocketbolts.folders

import com.brumeh.pocketbolts.ui.textStop
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.AppButton
import androidx.compose.ui.focus.focusRequester
import com.brumeh.pocketbolts.ui.AppChip
import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.ui.ChoiceTile
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.SetupViewModel
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FoldersScreen(vm: SetupViewModel, organizer: OrganizerViewModel, duplicates: DuplicatesViewModel, renamer: RenamerViewModel, emulators: com.brumeh.pocketbolts.emulators.EmulatorsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val org by organizer.ui.collectAsStateWithLifecycle()
    val dup by duplicates.ui.collectAsStateWithLifecycle()
    val ren by renamer.ui.collectAsStateWithLifecycle()
    val mover = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.brumeh.pocketbolts.PocketBoltsApp).mover
    val move by mover.state.collectAsStateWithLifecycle()
    var moveOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Back from the move's page: focus goes to the Move panel's button, not to the apply button.
    var backToMove by remember { mutableStateOf(false) }
    val folders = ui.folders
    var editing by remember { mutableStateOf<((String) -> Folders)?>(null) }
    var pickError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val path = uri?.let(Folders::pathOf)
        val edit = editing
        pickError = uri != null && path == null
        if (path != null && edit != null) vm.changeFolder(edit(path))
        editing = null
    }

    // First focus is the apply button. On one-column pages (DMG) it sits below the fold, where the lazy
    // list has not composed it, so its PageEntry never ran: scroll until it is composed, then focus it
    // (back to the top when it is disabled and so cannot take focus).
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val apply = remember { androidx.compose.ui.focus.FocusRequester() }
    val applyComposed = remember { booleanArrayOf(false) }
    val applyArea = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val entry = com.brumeh.pocketbolts.ui.LocalPageEntry.current
    androidx.compose.runtime.LaunchedEffect(folders != null) {
        // Arriving on a kept Duplicates or Rename games page: the list is not shown, so its scroll would wait
        // for the list's first layout (after B) and then take focus from that panel. The page's way back
        // brings focus to its panel instead.
        if (folders == null || duplicates.ui.value.open || renamer.ui.value.open) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        var steps = 0
        while (!applyComposed[0] && steps < 6) {
            steps++
            if (listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.8f) == 0f) break
            androidx.compose.runtime.withFrameNanos { }
        }
        if (entry.value === apply) {
            runCatching { apply.requestFocus() }
            // The button and the lines under it (the done line), not only the button, which can leave
            // that line cut by the list's edge.
            androidx.compose.runtime.withFrameNanos { }
            applyArea.bringIntoView()
        } else if (steps > 0) listState.scrollToItem(0)
    }
    // Back from the Duplicates or Rename games page after Folders was left and opened again (the list starts
    // at the top): the rename panel is the list's last item and the duplicates panel the one before, so
    // scroll to it once the list is laid out; composed, it takes focus. Steps stopped short on 427 dp pages.
    val dupComposed = remember { booleanArrayOf(false) }
    val renComposed = remember { booleanArrayOf(false) }
    suspend fun backTo(composed: BooleanArray, index: (Int) -> Int) = repeat(30) {
        androidx.compose.runtime.withFrameNanos { }
        if (composed[0]) return
        val items = listState.layoutInfo.totalItemsCount
        if (items > 0) { listState.scrollToItem(index(items).coerceIn(0, items - 1)); return }
    }
    suspend fun backTo(composed: BooleanArray, fromEnd: Int) = backTo(composed) { it - fromEnd }
    // A run or an undo of Organize ROMs ended with its panel scrolled away: the panel is third from the end once
    // its list is gone (Duplicates and Rename games follow), and composed it takes focus.
    val orgComposed = remember { booleanArrayOf(false) }
    androidx.compose.runtime.LaunchedEffect(org.busy == null) { if (org.busy == null && organizer.focusResult) backTo(orgComposed, 3) }
    androidx.compose.runtime.LaunchedEffect(dup.open) { if (!dup.open && duplicates.backToPanel) backTo(dupComposed, 2) }
    androidx.compose.runtime.LaunchedEffect(ren.open) { if (!ren.open && renamer.backToPanel) backTo(renComposed, 1) }
    // Those pages replace Folders while open; the list keeps its place for the way back.
    com.brumeh.pocketbolts.ui.NewPage(Triple(dup.open, ren.open, moveOpen))
    if (dup.open && folders != null) {
        DuplicatesPage(duplicates, dup, folders.roms)
        return
    }
    if (ren.open && folders != null) {
        RenamerPage(renamer, ren, folders)
        return
    }
    // Back from the move's page: its panel can be out of view (after a finished delete the list came back at its top), where
    // the lazy list has not composed it and its button cannot take focus. Bring it in first; the panel then takes focus.
    // Counted from the top (intro, drives, folder rows, apply, Move): the organizer's results list after it varies in length.
    val moveComposed = remember { booleanArrayOf(false) }
    androidx.compose.runtime.LaunchedEffect(backToMove) { if (backToMove) backTo(moveComposed) { 4 } }
    val saved = mover.current()
    if (moveOpen && saved != null) {
        MovePage(mover, move, saved, ui.volumes, emulators, ui.romsKept) { moveOpen = false; backToMove = true }
        return
    }

    // A key pressed while Organize ROMs moves or undoes: the user went on, so its result takes no focus.
    val organizerKeys = Modifier.onPreviewKeyEvent { e ->
        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && organizer.ui.value.busy != null) organizer.focusResult = false
        false
    }
    ScreenFrame(stringResource(R.string.step_folders), stringResource(R.string.folders_intro), stringResource(R.string.hint_bar), listState = listState, modifier = organizerKeys, arrival = false) {
        item {
            val labels = ui.volumes.map { v -> if (v.removable) stringResource(R.string.folders_sd, v.label) else stringResource(R.string.folders_internal) }
            androidx.compose.foundation.layout.BoxWithConstraints {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), maxItemsInEachRow = com.brumeh.pocketbolts.ui.tilesPerRow(maxWidth, labels, MaterialTheme.typography.titleMedium, 2)) {
                    ui.volumes.forEachIndexed { i, v ->
                        ChoiceTile(folders?.roms == Folders.under(v.path).roms, { vm.chooseVolume(v) }, Modifier.weight(1f)) {
                            Text(labels[i], style = MaterialTheme.typography.titleMedium)
                            Text(v.path, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (folders != null) {
            item {
              // One column on narrow pages (DMG, VERT), so each path gets the row's width.
              androidx.compose.foundation.layout.BoxWithConstraints {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = if (maxWidth < 520.dp) 1 else 2) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val keptPlace = ui.romsKept?.let { questionPlace(it, ui.volumes) { rel -> ctx.getString(R.string.folders_sd, rel) } }
                    FolderRow("ROMs", folders.roms, Modifier.weight(1f), keptPlace?.let { stringResource(R.string.folders_roms_kept, it) }) { editing = { p -> folders.copy(roms = p) }; picker.launch(null) }
                    FolderRow("BIOS", folders.bios, Modifier.weight(1f)) { editing = { p -> folders.copy(bios = p) }; picker.launch(null) }
                    FolderRow(stringResource(R.string.label_saves), folders.saves, Modifier.weight(1f)) { editing = { p -> folders.copy(saves = p) }; picker.launch(null) }
                    FolderRow(stringResource(R.string.label_states), folders.states, Modifier.weight(1f)) { editing = { p -> folders.copy(states = p) }; picker.launch(null) }
                }
              }
            }
            item {
                // The focus was in here while the folders were made: it comes back to the button, with what was done in view.
                var held by remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(ui.busy == null) {
                    if (ui.busy != null || !held) return@LaunchedEffect
                    held = false
                    androidx.compose.runtime.withFrameNanos { }
                    runCatching { apply.requestFocus() }
                    androidx.compose.runtime.withFrameNanos { }
                    applyArea.bringIntoView()
                }
                Column(Modifier.bringIntoViewRequester(applyArea).onFocusChanged { if (ui.busy != null) held = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pickError) Text(stringResource(R.string.folders_pick_error), color = MaterialTheme.colorScheme.error)
                    // Another volume picked while the saved folders hold games: applying makes new, empty folders there.
                    val leftBehind = remember(saved?.roms, folders.roms) { saved != null && saved.roms != folders.roms && java.io.File(saved.roms).list()?.isNotEmpty() == true }
                    if (leftBehind) WarnLine(stringResource(R.string.move_tiles_stay, placeLabel(saved!!.roms.substringBeforeLast('/'), ui.volumes)), Modifier.textStop())
                    val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL, com.brumeh.pocketbolts.ui.Need.RETROARCH, com.brumeh.pocketbolts.ui.Need.MOVE)
                        ?: stringResource(R.string.move_busy_reason).takeIf { MoveRunner.rowsStale(move.phase, folders, saved) }
                    blocked?.let { WarnLine(it, Modifier.textStop()) }
                    // The page's primary action takes focus on arrival while it can run.
                    androidx.compose.runtime.DisposableEffect(Unit) { applyComposed[0] = true; onDispose { applyComposed[0] = false } }
                    com.brumeh.pocketbolts.ui.PageEntry(apply, ui.busy == null && blocked == null)
                    com.brumeh.pocketbolts.ui.ActionStatus(ui.busy, ui.progress, ui.error,
                        stringResource(if (ui.romsKept != null) R.string.folders_done_kept else R.string.folders_done).takeIf { ui.foldersApplied && ui.busy == null && ui.error == null })
                    // Folders RetroArch uses now would be replaced: asked in place before anything is written.
                    val keep = com.brumeh.pocketbolts.ui.rememberConfirm()
                    val ask = ui.keepAsk?.takeUnless { it.setup }
                    if (ask != null) {
                        // A drive or folder changed on the page, or the page left: the question goes, nothing written.
                        val at = androidx.compose.runtime.remember { folders }
                        androidx.compose.runtime.LaunchedEffect(folders) { if (folders != at) vm.clearKeepAsk() }
                        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (vm.ui.value.keepAsk?.setup == false) vm.clearKeepAsk() } }
                        KeepFoldersBlock(keep, ask, ui.volumes, vm)
                    } else Button(onClick = vm::applyFolders, enabled = ui.busy == null && blocked == null, modifier = Modifier.focusRequester(apply).focusRing().keepsFocus(ui.busy == null && blocked == null)) {
                        Text(stringResource(R.string.folders_apply))
                    }
                    // Back from the question without an answer: focus returns to Create folders.
                    if (ask == null) androidx.compose.runtime.LaunchedEffect(Unit) { if (keep.refocus) { keep.refocus = false; runCatching { apply.requestFocus() } } }
                    // Kept in RetroArch's own folder, or left there: where the files are and how to move them, nothing promised.
                    val inRetroArch = listOfNotNull(stringResource(R.string.label_saves).takeIf { folders.saves == Folders.DEFAULT_PLACES["savefile_directory"] },
                        stringResource(R.string.label_states).takeIf { folders.states == Folders.DEFAULT_PLACES["savestate_directory"] })
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    // Only for a kind whose folder there holds files: saves kept only beside the games are not "in RetroArch's folder".
                    val keptThere = listOfNotNull(stringResource(R.string.label_saves).takeIf { folders.saves == Folders.DEFAULT_PLACES["savefile_directory"] && "savefile_directory" in ui.ownHolds },
                        stringResource(R.string.label_states).takeIf { folders.states == Folders.DEFAULT_PLACES["savestate_directory"] && "savestate_directory" in ui.ownHolds })
                    if (ui.foldersApplied && keptThere.isNotEmpty() && ui.busy == null) Text(stringResource(R.string.folders_kept_note,
                        if (keptThere.size == 2) stringResource(R.string.folders_and, keptThere[0], keptThere[1]) else keptThere[0]), color = muted, modifier = Modifier.textStop())
                    androidx.compose.runtime.LaunchedEffect(Unit) { vm.checkLeft() }
                    if (ui.leftNote && inRetroArch.isEmpty() && ui.busy == null) Text(stringResource(R.string.folders_left_note), color = muted, modifier = Modifier.textStop())
                }
            }
            saved?.let { moveItems(mover, move, it, ui.volumes, backToMove, { backToMove = false }, moveComposed) { moveOpen = true } }
            organizerItems(organizer, org, folders, orgComposed)
            duplicatesItems(duplicates, dup, folders, ui.volumes, dupComposed)
            renamerItems(renamer, ren, folders, renComposed)
        }
    }
}

@Composable
private fun FolderRow(name: String, path: String, modifier: Modifier, note: String? = null, onChange: () -> Unit) {
    Row(
        modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Wraps: what RetroArch really uses must be read whole.
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        AppButton(stringResource(R.string.change), onChange)
    }
}

/** A place as the folders question says it: from its storage root ("RetroArch/saves"); on an SD card behind [sd]'s word ("SD card · Saves"). */
internal fun questionPlace(p: String, volumes: List<Volume>, sd: (String) -> String): String {
    val v = volumes.filter { p == it.path || p.startsWith(it.path + "/") }.maxByOrNull { it.path.length } ?: return p
    val rel = p.removePrefix(v.path).trim('/')
    return if (v.removable) sd(rel) else rel.ifEmpty { p }
}

/** The folders question's lines, one per folder, and its closing detail: shown alone, or with the settings question. */
@Composable
fun keepFolderLines(ask: com.brumeh.pocketbolts.ui.KeepAsk, volumes: List<Volume>): List<String> {
    val context = androidx.compose.ui.platform.LocalContext.current
    val names = mapOf(Folders.ROMS_KEY to "ROMs", "system_directory" to "BIOS",
        "savefile_directory" to stringResource(R.string.label_saves), "savestate_directory" to stringResource(R.string.label_states))
    fun place(p: String) = questionPlace(p, volumes) { context.getString(R.string.folders_sd, it) }
    val besideGames = stringResource(R.string.folders_beside_games)
    val lines = ask.rows.map { r ->
        val name = names[r.key] ?: r.key
        val now = when { !r.beside -> place(r.now); r.there -> stringResource(R.string.folders_and, place(r.now), besideGames); else -> besideGames }
        if (r.files == null) stringResource(R.string.folders_keep_line, name, now, place(r.new))
        else stringResource(R.string.folders_keep_line_files, name, now, androidx.compose.ui.res.pluralStringResource(R.plurals.folders_files, r.files, r.files), place(r.new))
    }
    val holds = { key: String -> ask.rows.any { it.key == key && (it.files ?: 1) > 0 } }
    val cost = when {
        holds("savefile_directory") && holds("savestate_directory") -> R.string.folders_cost_both
        holds("savefile_directory") -> R.string.folders_cost_saves
        holds("savestate_directory") -> R.string.folders_cost_states
        else -> null
    }
    return lines + (stringResource(if (ask.rows.size == 4) R.string.folders_files_stay else R.string.folders_keep_detail) + (cost?.let { " " + stringResource(it) } ?: ""))
}

/**
 * The folders question, the same in Folders and in Setup's card: one line per folder (now, its file count for saves and
 * states, where it would go), what stays and what it costs; Keep these first and focused, Use the new folders, B cancels.
 */
@Composable
fun KeepFoldersBlock(c: com.brumeh.pocketbolts.ui.Confirm, ask: com.brumeh.pocketbolts.ui.KeepAsk, volumes: List<Volume>, vm: com.brumeh.pocketbolts.ui.SetupViewModel) {
    com.brumeh.pocketbolts.ui.ConfirmBlock(
        c, stringResource(R.string.folders_keep_ask), keepFolderLines(ask, volumes).joinToString("\n"), stringResource(R.string.folders_use_new), { vm.answerKeep(false) },
        first = stringResource(R.string.folders_keep) to { vm.answerKeep(true) }, onCancel = vm::clearKeepAsk,
    )
}
