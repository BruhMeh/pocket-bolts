package com.brumeh.pocketbolts.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.Screen
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
/** [onSystems] opens the Systems page, on a system or null; [backFromSystems]: B just closed it, its button takes focus. */
fun SetupScreen(vm: SetupViewModel, onOpen: (Screen, String) -> Unit, onEmulator: (com.brumeh.pocketbolts.emulators.Standalone, String) -> Unit, onRecommended: () -> Unit, onAccess: () -> Unit, onSystems: (String?) -> Unit, onApplyNew: () -> Unit, backFromSystems: Boolean = false, onBackHandled: () -> Unit = {}, backToTile: String? = null) {
    val systemsButton = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    // Each button that opens a section, by its own id ("step:BIOS" and "picked:BIOS" are two): B there brings focus back to it.
    val tiles = androidx.compose.runtime.remember { Tiles() }
    androidx.compose.runtime.LaunchedEffect(backFromSystems) {
        if (!backFromSystems) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        runCatching { systemsButton.requestFocus() }
        onBackHandled()
    }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ra = ui.retroArch
    val access = ui.access.hasShell
    val idle = ui.busy == null
    // Steps that know their own state, in checklist order (BIOS and Backup are tools: the ring skips them).
    val padSet = ui.controlsSaved || ui.padAuto
    val states = listOf(access, ra.version != null, ra.firstRunDone, ui.coresDone, ui.foldersApplied, padSet, ui.shadersApplied, ui.looksApplied, ui.profileApplied)
    val done = states.count { it }
    val total = states.size

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressRing(done, total, stringResource(R.string.ui_steps_done, done, total))
            Column {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    vm.systemPicks().let { p ->
                        p.chosen?.let { stringResource(R.string.setup_tier_override, stringResource(tierLabel(p.chip)), stringResource(tierLabel(it))) }
                            ?: stringResource(R.string.setup_tier, stringResource(tierLabel(p.chip)))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ui.busy?.let { label ->
            Spacer(Modifier.size(12.dp))
            Text(label)
            val p = ui.progress
            if (p != null) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        // The button that started the last run here: its failure is said above it, in its card, and a step's, whose card is
        // too narrow for it, here over the list. Null: none did, and an error from another page's run (Folders, Systems) is
        // said above the cards.
        var ran by androidx.compose.runtime.remember { mutableStateOf<Ran?>(null) }
        fun failed(vararg by: Ran) = ui.error.takeIf { ran in by }
        failed(Ran.RETROARCH, Ran.FIRST_RUN, Ran.CORES, Ran.PROFILE, Ran.RESTORE)?.let {
            Spacer(Modifier.size(12.dp))
            ErrorNote(it)
        }
        Spacer(Modifier.size(8.dp))
        // Cells of at least 200 dp: 3 columns on 16:9 and 3:2, 2 on 4:3 and near-square screens.
        // Every card of a row is as tall as the tallest, its buttons on the bottom line.
        val accessName = stringResource(R.string.step_access)
        val raName = stringResource(R.string.step_retroarch)
        val firstRunName = stringResource(R.string.step_first_run)
        // The first earlier step a step's button waits for (none while something runs).
        fun first(vararg needs: Pair<Boolean, String>): String? = if (!idle) null else needs.firstOrNull { !it.first }?.second
        // Each card with its state: true done, false to do, null a tool (no done state).
        val restore = rememberConfirm()
        val restoreButton = rememberHeldFocus()
        // Its confirm, which had the focus, is gone when a restore ends.
        androidx.compose.runtime.LaunchedEffect(idle) { if (idle && failed(Ran.RESTORE) != null) restoreButton.take() }
        val profileActions: @Composable () -> Unit = {
            // Setup cards hold two lines of detail.
            if (restore.open) ConfirmBlock(restore, stringResource(R.string.confirm_restore_ask), stringResource(R.string.confirm_restore_detail), stringResource(R.string.confirm_restore), { ran = Ran.RESTORE; vm.restoreConfig() })
            else {
                if (!ui.profileApplied) Action(R.string.profile_apply, idle && access && ra.firstRunDone, { ran = Ran.PROFILE; vm.applyProfile() })
                if (ra.hasBackup) ConfirmTrigger(restore, stringResource(R.string.profile_restore), enabled = idle, modifier = restoreButton.modifier)
            }
        }
        val steps: List<Pair<Boolean?, @Composable (Modifier) -> Unit>> = listOf(
            access to { m ->
                Step(
                    m,
                    stringResource(R.string.step_access),
                    when {
                        ui.access.hasRoot -> stringResource(R.string.access_root)
                        access -> stringResource(R.string.access_shizuku)
                        else -> stringResource(
                            when (ui.access.shizuku) {
                                com.brumeh.pocketbolts.shell.ShizukuState.NOT_INSTALLED -> R.string.setup_shizuku_not_installed
                                com.brumeh.pocketbolts.shell.ShizukuState.NOT_RUNNING -> R.string.setup_shizuku_not_running
                                com.brumeh.pocketbolts.shell.ShizukuState.NO_PERMISSION -> R.string.setup_shizuku_no_permission
                                com.brumeh.pocketbolts.shell.ShizukuState.READY -> R.string.access_shizuku
                            },
                        )
                    },
                    done = access,
                    // One place teaches the steps: the Access step, at the first one not done yet.
                    actions = if (access) null else ({ Action(R.string.setup_access_go, idle, onAccess) }),
                )
            },
            (ra.version != null) to { m ->
                Step(
                    m,
                    stringResource(R.string.step_retroarch),
                    when {
                        ra.version != null && !ra.canSideload -> stringResource(R.string.retroarch_no_sideload, ra.version)
                        ra.version != null -> stringResource(R.string.retroarch_installed, ra.version)
                        ra.playStoreBuild -> stringResource(R.string.retroarch_play_store)
                        else -> stringResource(R.string.retroarch_missing)
                    },
                    done = ra.version != null,
                    first = if (ra.version == null) first(access to accessName) else null,
                    warn = ra.version == null,
                    actions = if (ra.version != null) null else ({
                        Action(R.string.retroarch_install, idle && access, { ran = Ran.RETROARCH; vm.installRetroArch() })
                        // The nightly takes cores only through root.
                        if (ui.access.hasRoot) {
                            OutlinedButton(onClick = { ran = Ran.RETROARCH; vm.installRetroArch(nightly = true) }, enabled = idle, modifier = Modifier.focusRing().keepsFocus(idle)) {
                                Text(stringResource(R.string.retroarch_nightly))
                            }
                        }
                    }),
                )
            },
            ra.firstRunDone to { m ->
                Step(
                    m,
                    stringResource(R.string.step_first_run),
                    stringResource(if (ra.firstRunDone) R.string.first_run_done else R.string.first_run_todo),
                    done = ra.firstRunDone,
                    first = if (!ra.firstRunDone) first(access to accessName, (ra.version != null) to raName) else null,
                    actions = if (ra.firstRunDone) null else ({ Action(R.string.first_run_action, idle && access && ra.version != null, { ran = Ran.FIRST_RUN; vm.firstRun() }) }),
                )
            },
            ui.coresDone to { m ->
                Step(
                    m,
                    stringResource(R.string.step_cores),
                    stringResource(R.string.cores_detail, vm.cores.size),
                    done = ui.coresDone,
                    first = first(access to accessName, ra.firstRunDone to firstRunName),
                ) {
                    Action(
                        if (ui.coresDone) R.string.cores_reinstall else R.string.cores_install,
                        idle && access && ra.firstRunDone && (ra.canSideload || ui.access.hasRoot),
                        { ran = Ran.CORES; vm.installCores() },
                    )
                }
            },
            ui.foldersApplied to { m ->
                Step(
                    m,
                    stringResource(R.string.step_folders),
                    ui.folders?.let { stringResource(if (it.roms.startsWith("/storage/emulated/")) R.string.folders_on_internal else R.string.folders_on_sd) } ?: "",
                    done = ui.foldersApplied,
                    first = first(access to accessName),
                    // A done step loses its Open: the rail reaches the section.
                    actions = if (ui.foldersApplied) null else ({ Action(R.string.open, idle && access, { onOpen(Screen.FOLDERS, "step:FOLDERS") }, tiles, "step:FOLDERS") }),
                )
            },
            padSet to { m ->
                Step(
                    m,
                    stringResource(R.string.step_controls),
                    stringResource(when { ui.controlsSaved -> R.string.controls_done; ui.padAuto -> R.string.controls_done_auto; else -> R.string.controls_todo }),
                    done = padSet,
                    first = first(access to accessName, ra.firstRunDone to firstRunName),
                    actions = if (padSet) null else ({ Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.CONTROLS, "step:CONTROLS") }, tiles, "step:CONTROLS") }),
                )
            },
            ui.shadersApplied to { m ->
                Step(
                    m,
                    stringResource(R.string.step_shaders),
                    stringResource(R.string.shaders_detail),
                    done = ui.shadersApplied,
                    first = first(access to accessName, ra.firstRunDone to firstRunName),
                    actions = if (ui.shadersApplied) null else ({ Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.SHADERS, "step:SHADERS") }, tiles, "step:SHADERS") }),
                )
            },
            ui.looksApplied to { m ->
                Step(
                    m,
                    stringResource(R.string.step_looks),
                    stringResource(R.string.looks_detail),
                    done = ui.looksApplied,
                    first = first(access to accessName, ra.firstRunDone to firstRunName),
                    actions = if (ui.looksApplied) null else ({ Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.LOOKS, "step:LOOKS") }, tiles, "step:LOOKS") }),
                )
            },
            null to { m ->
                Step(
                    m,
                    stringResource(R.string.step_bios),
                    stringResource(R.string.bios_detail),
                    done = null,
                    first = first(access to accessName),
                ) {
                    Action(R.string.open, idle && access, { onOpen(Screen.BIOS, "step:BIOS") }, tiles, "step:BIOS")
                }
            },
            ui.profileApplied to { m ->
                Step(
                    m,
                    stringResource(R.string.step_profile),
                    stringResource(if (ui.profileApplied) R.string.profile_applied else R.string.profile_todo),
                    done = ui.profileApplied,
                    first = first(access to accessName, ra.firstRunDone to firstRunName),
                    // Done: only the way back stays.
                    actions = if (ui.profileApplied && !ra.hasBackup) null else ({ profileActions() }),
                )
            },
            null to { m ->
                Step(m, stringResource(R.string.step_backup), stringResource(R.string.backup_detail), done = null, first = first(access to accessName, ra.firstRunDone to firstRunName)) {
                    Action(R.string.open, idle && access && ra.firstRunDone, { onOpen(Screen.BACKUP, "step:BACKUP") }, tiles, "step:BACKUP")
                }
            },
        )
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
            val columns = com.brumeh.pocketbolts.ui.columnsFor(maxWidth - 16.dp, 200.dp)
            // The list's height, less a focused control's ring.
            val room = maxHeight - com.brumeh.pocketbolts.ui.FocusLook.REACH.dp
            // What is left first (open steps, then the tools), then the done steps under a heading.
            val (finished, rest) = steps.partition { it.first == true }
            val open = rest.sortedBy { it.first == null }
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            PageList(listState)
            // B from a section opened on a tile: Setup came back at its top, where a step row below the fold is not composed and its
            // button cannot take focus. Scroll until it is, then hold focus there. No such button (its step done since, or disabled):
            // back to the top, where arrival put focus on Setup's primary control.
            androidx.compose.runtime.LaunchedEffect(backToTile) {
                val id = backToTile ?: return@LaunchedEffect
                // Known to be gone (its step done, or the "We picked" card not shown): focus stays where arrival put it, no scrolling.
                val done = mapOf("step:FOLDERS" to ui.foldersApplied, "step:CONTROLS" to padSet, "step:SHADERS" to ui.shadersApplied, "step:LOOKS" to ui.looksApplied)
                if (done[id] == true || (id.startsWith("picked:") && !ui.autoDone)) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                val presses = com.brumeh.pocketbolts.ui.KeyPresses.count
                var steps = 0
                while (id !in tiles.shown && steps < 8) {
                    steps++
                    if (listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.8f) == 0f) break
                    androidx.compose.runtime.withFrameNanos { }
                }
                if (id in tiles.shown) tiles.of(id).take()
                // A press meanwhile: the user moved on from the tile, so the page stays where it is.
                if (!tiles.of(id).focused && steps > 0 && com.brumeh.pocketbolts.ui.KeyPresses.count == presses) listState.scrollToItem(0)
            }
            // The page opens on the state it had before its reads (access unknown: Set up everything disabled, the Access step
            // open lower down) and arrival puts focus there; the reads finish later, slower on a busy device. Until the first
            // key press, the first read, and the older-save card coming in, put the page back at its top with focus on its
            // entry, as arrival would have; a press since leaves the page where the person took it.
            val entry = com.brumeh.pocketbolts.ui.LocalPageEntry.current
            val refocus = com.brumeh.pocketbolts.ui.LocalRefocusPage.current
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            val opened = androidx.compose.runtime.remember { com.brumeh.pocketbolts.ui.KeyPresses.count }
            androidx.compose.runtime.LaunchedEffect(ui.loaded, ui.autoLoadOn, ui.coresChecked) {
                if (!ui.loaded || backToTile != null || com.brumeh.pocketbolts.ui.KeyPresses.count != opened) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                listState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos { }
                if (com.brumeh.pocketbolts.ui.KeyPresses.count != opened) return@LaunchedEffect
                // Let go first, once the last read is in: a control that has the focus already would not be brought back into view.
                // Never with the older-save card, which brings itself in from its first line.
                if (entry.value == null || ui.coresChecked && !ui.autoLoadOn) { focusManager.clearFocus(); androidx.compose.runtime.withFrameNanos { } }
                entry.value?.let { runCatching { it.requestFocus() } } ?: refocus()
            }
            // The check asks for presses: its card is first and in view, whatever was scrolled to.
            androidx.compose.runtime.LaunchedEffect(ui.padCheck != null) { if (ui.padCheck != null) listState.animateScrollToItem(0) }
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                // 12 dp: the ring's reach past a control's edge, which the list would clip (the last row on the DMG).
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().dpadScroll(listState),
            ) {
                item {
                    ui.padCheck?.let { com.brumeh.pocketbolts.controls.PadCheckCard(it, vm::skipCheck); Spacer(Modifier.size(8.dp)) }
                    // A newer Pocket Bolts on GitHub.
                    UpdateCard(Modifier.padding(bottom = 8.dp))
                    // An update moved our picks for systems the user left alone: never applied silently.
                    val news = androidx.compose.runtime.remember(ui) { vm.noticeChanges() }
                    if (news.isNotEmpty()) {
                        CurationNotice(news, vm.systemPicks().changedCount(), idle, failed(Ran.NEWS), { ran = Ran.NEWS; onApplyNew() }) { onSystems((news.firstOrNull { it.added } ?: news.firstOrNull { !it.settingsOnly } ?: news.first()).system) }
                        Spacer(Modifier.size(8.dp))
                    }
                    // An older setup left RetroArch loading the automatic state: an older save can come back after a forced close.
                    if (ui.autoLoadOn) {
                        AutoLoadNotice(idle, !ui.access.hasShell, failed(Ran.AUTO_LOAD), { ran = Ran.AUTO_LOAD; vm.autoLoadOff() }, { vm.keepAutoLoad(failed(Ran.AUTO_LOAD) != null) })
                        Spacer(Modifier.size(8.dp))
                    }
                    // Earlier saves or states left in RetroArch's own folder after "Use the new folders": said here once.
                    if (ui.leftNoteSetup) {
                        // At the page's top, above the card that takes first focus: seen whole on arrival, so no stop.
                        Text(stringResource(R.string.folders_left_note), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                        androidx.compose.runtime.LaunchedEffect(Unit) { vm.leftNoteSeen() }
                    }
                    val asking = ui.keepAsk?.setup == true || ui.settingsAsk?.setup == true
                    val recommended = ui.padCheck == null && (asking || (!ui.autoDone && !ui.manual))
                    // Here with no button of this page to blame, or when the card of the one pressed is not shown.
                    val gone = when (ran) {
                        null -> true
                        Ran.NEWS -> news.isEmpty()
                        Ran.AUTO_LOAD -> !ui.autoLoadOn
                        Ran.EVERYTHING -> !recommended && (ui.padCheck != null || !ui.autoDone)
                        else -> false
                    }
                    ui.error?.takeIf { gone }?.let { ErrorNote(it); Spacer(Modifier.size(8.dp)) }
                    val everything: @Composable () -> Unit = {
                        Recommended(room, access, idle, { ran = Ran.EVERYTHING; onRecommended() }, { onSystems(null) }, vm.systemPicks().changedCount(), systemsButton, ui, vm, failed(Ran.EVERYTHING))
                    }
                    when {
                        // The run's two-press check (above) takes the place of this card while the run lasts.
                        ui.padCheck != null -> Unit
                        // Set up everything's folders question, in its card whichever card showed before.
                        asking -> everything()
                        ui.autoDone -> Picked(ui, idle, news.isNotEmpty(), failed(Ran.EVERYTHING), onOpen, onEmulator, { onSystems(null) }, systemsButton, tiles)
                        !ui.manual -> everything()
                        done == total -> AllSet()
                    }
                }
                cardRows(open, columns) { step, m -> step.second(m) }
                // Done steps often have no button: the heading is the D-pad's stop for them and brings the whole
                // group into view. Not a stop around the group, which would hide a button inside it from the D-pad.
                if (finished.isNotEmpty()) item {
                    val group = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    Column(Modifier.bringIntoViewRequester(group), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DoneHeading(finished.size, Modifier.textStop().onFocusChanged { if (it.isFocused) scope.launch { group.bringIntoView() } })
                        finished.chunked(columns.coerceAtLeast(1)).forEach { CardRow(it, columns) { step, m -> step.second(m) } }
                    }
                }
            }
        }
        HintBar(stringResource(if (ui.padCheck?.let { it.outcome == null } == true) R.string.padcheck_hint else R.string.hint_bar), Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Recommended(room: androidx.compose.ui.unit.Dp, access: Boolean, idle: Boolean, onRecommended: () -> Unit, onChoose: () -> Unit, changed: Int, chooseFocus: androidx.compose.ui.focus.FocusRequester, ui: SetupUi, vm: SetupViewModel, error: com.brumeh.pocketbolts.Failure?) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        // The title with its buttons wherever both and the ring fit the page: past the usual band in large text.
        Column(Modifier.fillMaxWidth().focusBand(room).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recommended_title), style = MaterialTheme.typography.titleMedium)
            // Short screens (DMG, VERT, Air Mini) get one short line, so more step tiles show.
            val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 520
            Text(stringResource(if (short) R.string.recommended_detail_short else R.string.recommended_detail), style = MaterialTheme.typography.bodyMedium)
            // The user's own picks go into "Set up everything" too.
            if (changed > 0) StateTag(androidx.compose.ui.res.pluralStringResource(R.plurals.recommended_yours, changed, changed), StateKind.CHANGED, MaterialTheme.typography.bodyMedium)
            if (!access) WarnLine(stringResource(R.string.recommended_needs_access))
            val moving = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.MOVE)
            moving?.let { WarnLine(it) }
            val keep = rememberConfirm()
            val go = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
            val ask = ui.keepAsk?.takeIf { it.setup }
            val settingsAsk = ui.settingsAsk?.takeIf { it.setup }
            if (settingsAsk != null) {
                // Leaving Setup: the question goes and nothing runs.
                androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (vm.ui.value.settingsAsk?.setup == true) vm.clearSettingsAsk() } }
                KeepSettingsBlock(keep, settingsAsk, ui.volumes, vm)
            } else if (ask != null) {
                // Leaving Setup: the question goes and nothing runs.
                androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (vm.ui.value.keepAsk?.setup == true) vm.clearKeepAsk() } }
                com.brumeh.pocketbolts.folders.KeepFoldersBlock(keep, ask, ui.volumes, vm)
            } else {
                error?.let { ErrorNote(it) }
                val ready = idle && access && moving == null
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    AppButton(stringResource(R.string.recommended_go), onRecommended, Modifier.focusRequester(go), enabled = ready, primary = true, around = ERROR_ROOM)
                    // Setup's primary control: where arrival, and the page taking focus back, put it (the older-save card's, while it shows).
                    com.brumeh.pocketbolts.ui.PageEntry(go, on = ready && !ui.autoLoadOn)
                    AppButton(stringResource(R.string.recommended_choose), onChoose, Modifier.focusRequester(chooseFocus), enabled = idle)
                    // Before the first read (access unknown), and with Set up everything off, arrival stays at the top, here, with
                    // the reason in view, not on a step below.
                    com.brumeh.pocketbolts.ui.PageEntry(chooseFocus, on = !ui.loaded || (idle && !ready && !ui.autoLoadOn))
                    // B on the question: focus back on Set up everything.
                    androidx.compose.runtime.LaunchedEffect(Unit) { if (keep.refocus) { keep.refocus = false; runCatching { go.requestFocus() } } }
                }
            }
        }
    }
}

/** A display name for a pick: "the X app" for a standalone, else the core's name. */
@Composable
fun pickName(id: String): String = com.brumeh.pocketbolts.emulators.Standalone.entries.firstOrNull { it.name == id }?.let { stringResource(R.string.curation_app, it.label) }
    ?: com.brumeh.pocketbolts.retroarch.Catalog.systems.flatMap { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.firstOrNull { it.lib == id }?.name ?: id

fun systemName(id: String) = com.brumeh.pocketbolts.retroarch.Catalog.systems.firstOrNull { it.id == id }?.name ?: com.brumeh.pocketbolts.emulators.Standalone.SYSTEM_NAMES[id] ?: id

/** Our picks changed in an update: what moved (at most three by name), and the two ways on. */
@Composable
private fun CurationNotice(changes: List<com.brumeh.pocketbolts.systems.CurationChange>, yours: Int, idle: Boolean, error: com.brumeh.pocketbolts.Failure?, onApply: () -> Unit, onReview: () -> Unit) {
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Card(
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(2.dp, OkColor),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(com.brumeh.pocketbolts.ui.theme.Dimens.group), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.tight)) {
            Text(stringResource(R.string.curation_title), style = MaterialTheme.typography.titleMedium)
            val added = changes.filter { it.added }
            val moved = changes.filterNot { it.settingsOnly || it.added }
            val settings = changes.filter { it.settingsOnly }
            if (added.isNotEmpty()) Text(stringResource(R.string.curation_new_systems, added.joinToString(", ") { systemName(it.system) }))
            if (moved.isNotEmpty()) {
                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.curation_intro, moved.size, moved.size))
                moved.take(3).forEach { Text(stringResource(R.string.curation_item, systemName(it.system), pickName(it.now), pickName(it.was)), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (moved.size > 3) Text(stringResource(R.string.curation_more, moved.size - 3), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // "too" only after picks that moved.
            if (settings.isNotEmpty()) Text(stringResource(if (moved.isEmpty()) R.string.curation_settings_only else R.string.curation_settings, settings.joinToString(", ") { systemName(it.system) }))
            if (yours > 0) Text(androidx.compose.ui.res.pluralStringResource(R.plurals.curation_yours, yours, yours), color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { ErrorNote(it) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                AppButton(stringResource(R.string.curation_apply), onApply, Modifier.focusRequester(focus), enabled = idle, primary = true, around = ERROR_ROOM)
                AppButton(stringResource(R.string.curation_review), onReview, enabled = idle)
            }
        }
    }
}

/**
 * Same look as [CurationNotice]: why an older save can come back, and the choice. [noShell]: Bolts can't see whether a game is open.
 * Turn it off is the page's first focus while it shows, and nobody lands on it without the card's title: focused, the whole card comes
 * into view (from its first line when it is taller than the list). Down from the card's last text brings the buttons in instead, the
 * title read already. An A on either button while it is below the list's edge only brings it in. Turned off and failed: the reason
 * and the buttons under it come into view.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AutoLoadNotice(idle: Boolean, noShell: Boolean, error: com.brumeh.pocketbolts.Failure?, onOff: () -> Unit, onKeep: () -> Unit) {
    val off = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val whole = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val buttons = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    // When one of the card's texts last lost the focus (a text holds it now: MAX): focus reaching the buttons in the same move came from it.
    val textLeft = androidx.compose.runtime.remember { longArrayOf(Long.MIN_VALUE / 2) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Either button holds the focus: the card is then kept in view from its first line.
    val held = androidx.compose.runtime.remember { booleanArrayOf(false) }
    val list = com.brumeh.pocketbolts.ui.LocalPageList.current
    // Taller than the list (a large font on a small screen): its texts are D-pad stops, so Up and Down walk it a line at a time.
    var tall by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    com.brumeh.pocketbolts.ui.PageEntry(off, on = idle)
    Card(
        modifier = Modifier.bringIntoViewRequester(whole)
            // A later layout change (a read landing, the list resized) has the list show the focused button again with its
            // margin, which can push the title out: while a button holds the focus, a card that fits the list and is cut at its top
            // comes back whole. Taller than the list it is left where the person's A put it.
            .onGloballyPositioned { c ->
                val fits = c.size.height <= (list.value?.layoutInfo?.viewportSize?.height ?: 0)
                tall = !fits
                if (held[0] && fits && c.boundsInWindow().top > c.positionInWindow().y + 1) scope.launch { androidx.compose.runtime.withFrameNanos { }; whole.bringIntoView() }
            },
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(2.dp, OkColor),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        // Before textStop: onFocusChanged sees only the focus targets after it. A text also reports "not focused" when it first comes.
        val stop = Modifier.onFocusChanged {
            if (it.isFocused) textLeft[0] = Long.MAX_VALUE else if (textLeft[0] == Long.MAX_VALUE) textLeft[0] = android.os.SystemClock.uptimeMillis()
        }.textStop(tall)
        Column(Modifier.fillMaxWidth().padding(com.brumeh.pocketbolts.ui.theme.Dimens.group), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.tight)) {
            Text(stringResource(R.string.autoload_title), stop, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.autoload_why), stop)
            Text(stringResource(R.string.autoload_cost), stop, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (noShell) com.brumeh.pocketbolts.ui.WarnLine(stringResource(R.string.autoload_no_access), stop)
            val failed by androidx.compose.runtime.rememberUpdatedState(error != null)
            // After what the focus coming back to the button scrolls.
            androidx.compose.runtime.LaunchedEffect(error) { if (error != null) { repeat(4) { androidx.compose.runtime.withFrameNanos { } }; buttons.bringIntoView() } }
            Column(
                // Focus coming to either button: after the focus move's own scroll, the card from its top, whole where it fits
                // (arrival, Up from below); from the card's own texts, the buttons.
                Modifier.padding(top = 8.dp).bringIntoViewRequester(buttons).onFocusChanged { f ->
                    // The loss and this gain come in one pass of focus events: 200 ms is far more than one move takes, far less than two.
                    val down = f.hasFocus && !held[0] && tall && android.os.SystemClock.uptimeMillis() - textLeft[0] < 200
                    held[0] = f.hasFocus
                    if (f.hasFocus) scope.launch {
                        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                        val target = if (down || failed) buttons else whole
                        target.bringIntoView()
                        // Asked while the focus move's scroll has the card just at the list's top, it counts as there already and
                        // that scroll goes on past it: asked again until the list rests.
                        while (held[0] && list.value?.isScrollInProgress == true) { androidx.compose.runtime.withFrameNanos { }; target.bringIntoView() }
                    }
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let { ErrorNote(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    AppButton(stringResource(R.string.autoload_off), onOff, Modifier.focusRequester(off).cutGuard(), enabled = idle, primary = true)
                    AppButton(stringResource(R.string.autoload_keep), onKeep, Modifier.cutGuard(), enabled = idle)
                }
            }
        }
    }
}

/** While the list cuts this button, an A only brings it in; the next one presses it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.cutGuard(): Modifier {
    val me = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val placed = androidx.compose.runtime.remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return bringIntoViewRequester(me)
        .onGloballyPositioned { placed[0] = it }
        .onPreviewKeyEvent { e ->
            val c = placed[0]?.takeIf { it.isAttached }
            val hidden = c != null && c.boundsInWindow().height < c.size.height - 1
            if (!hidden || (e.key != androidx.compose.ui.input.key.Key.ButtonA && e.key != androidx.compose.ui.input.key.Key.DirectionCenter && e.key != androidx.compose.ui.input.key.Key.Enter)) return@onPreviewKeyEvent false
            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) scope.launch { me.bringIntoView() }
            true
        }
}

/** After the setup: what was picked, a way to change each part, and what still needs the user. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Picked(ui: SetupUi, idle: Boolean, notice: Boolean, error: com.brumeh.pocketbolts.Failure?, onOpen: (Screen, String) -> Unit, onEmulator: (com.brumeh.pocketbolts.emulators.Standalone, String) -> Unit, onSystems: () -> Unit, systemsFocus: androidx.compose.ui.focus.FocusRequester, tiles: Tiles) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        val room = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 170).dp
        Column(Modifier.fillMaxWidth().focusBand(room, partly = error != null).padding(com.brumeh.pocketbolts.ui.theme.Dimens.group), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
            Text(stringResource(R.string.picked_title), style = MaterialTheme.typography.titleMedium)
            Text(ui.picks.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            error?.let { ErrorNote(it) }
            // Equal widths, two a row (one when a word would not fit); the optional sign-in takes the last row.
            // Screen null: the Systems and cores page.
            val padSet = ui.controlsSaved || ui.padAuto
            val next = setOfNotNull(Screen.CONTROLS.takeIf { !padSet }, Screen.EMULATORS.takeIf { ui.standaloneTodo != null })
            val buttons = listOfNotNull(
                stringResource(R.string.systems_title) to null,
                (stringResource(R.string.picked_controls) to Screen.CONTROLS).takeIf { !padSet },
                // A standalone the setup installed: its first opening and settings are in Emulators.
                ui.standaloneTodo?.let { stringResource(R.string.picked_standalone, it.label) to Screen.EMULATORS },
                stringResource(R.string.step_folders) to Screen.FOLDERS,
                stringResource(R.string.step_shaders) to Screen.SHADERS,
                stringResource(R.string.step_looks) to Screen.LOOKS,
                stringResource(R.string.step_bios) to Screen.BIOS,
                // Optional: a sign-in cannot be part of the automatic setup.
                stringResource(R.string.picked_achievements) to Screen.ACHIEVEMENTS,
            )
            // Where a finished setup, and arrival, put the focus: what is left to do, else the first (a notice's above, while it shows).
            // After a failure the first, right under the reason.
            val main = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
            val lead = buttons.firstOrNull { it.second in next && error == null } ?: buttons.first()
            com.brumeh.pocketbolts.ui.PageEntry(main, on = idle && !ui.autoLoadOn && !notice)
            ButtonGroup(buttons.map { it.first }) {
                buttons.forEach { b ->
                    val (label, to) = b
                    AppButton(label, {
                        when (to) {
                            null -> onSystems()
                            Screen.EMULATORS -> ui.standaloneTodo?.let { onEmulator(it, "picked:${to.name}") }
                            else -> onOpen(to, "picked:${to.name}")
                        }
                    }, Modifier.weight(1f).then(if (to == null) Modifier.focusRequester(systemsFocus) else Modifier.tile(tiles, "picked:${to.name}")).then(if (b == lead) Modifier.focusRequester(main) else Modifier), enabled = idle, primary = to in next)
                }
            }
        }
    }
}

/** Setup's buttons that start a run. */
private enum class Ran { EVERYTHING, NEWS, AUTO_LOAD, RETROARCH, FIRST_RUN, CORES, PROFILE, RESTORE }

/** One step as a tile: state at the top, then what it is, then its buttons. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Step(modifier: Modifier, title: String, detail: String, done: Boolean?, warn: Boolean = false, first: String? = null, actions: (@Composable () -> Unit)?) {
    val tint = when {
        done == true -> OkColor
        warn -> WarnColor
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Panel(modifier, actions = actions) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A tool has no done state: no circle to fill.
            if (done != null) Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null, tint = tint)
            Spacer(Modifier.weight(1f))
            Text(stringResource(when (done) { true -> R.string.ui_ready; false -> R.string.ui_to_do; null -> R.string.ui_tool }), style = MaterialTheme.typography.labelMedium, color = tint)
        }
        Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.tight)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        // A step waiting for an earlier one says which, muted: in a checklist that is the normal order.
        first?.let { Text(stringResource(R.string.setup_first, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Everything done: one line above the tools a returning user comes back for. */
@Composable
private fun AllSet() {
    Text(
        stringResource(R.string.setup_all_set),
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.titleSmall,
    )
}

/** "Done" and how many, over the done steps: says why step 1 can sit at the bottom. */
@Composable
private fun DoneHeading(count: Int, modifier: Modifier = Modifier) {
    Row(Modifier.padding(top = 8.dp).then(modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.setup_done_heading), style = MaterialTheme.typography.titleSmall)
        Text(
            count.toString(),
            Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(OkColor.copy(alpha = 0.18f)).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = OkColor,
        )
    }
}

@Composable
private fun Action(label: Int, enabled: Boolean, onClick: () -> Unit, tiles: Tiles? = null, tile: String? = null) {
    AppButton(stringResource(label), onClick, if (tiles != null && tile != null) Modifier.tile(tiles, tile) else Modifier, enabled = enabled, primary = true)
}

/** Setup's buttons that open a section, by id: each one's held focus, and which are composed now (the step rows are lazy). */
private class Tiles {
    private val held = mutableMapOf<String, com.brumeh.pocketbolts.ui.HeldFocus>()
    val shown = mutableSetOf<String>()
    fun of(id: String) = held.getOrPut(id) { com.brumeh.pocketbolts.ui.HeldFocus() }
}

/** This button is Setup tile [id]: B in the section it opens brings focus back here. */
@Composable
private fun Modifier.tile(tiles: Tiles, id: String): Modifier {
    androidx.compose.runtime.DisposableEffect(id) { tiles.shown += id; onDispose { tiles.shown -= id } }
    return then(tiles.of(id).modifier)
}
