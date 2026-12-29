package com.brumeh.pocketbolts.emulators

import androidx.compose.foundation.relocation.bringIntoViewRequester
import com.brumeh.pocketbolts.ui.textStop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.ActionStatus
import com.brumeh.pocketbolts.ui.Busy
import com.brumeh.pocketbolts.ui.ChoiceTile
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.height
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.style.TextOverflow
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.TileLine
import com.brumeh.pocketbolts.ui.TileName
import com.brumeh.pocketbolts.ui.focusBand
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor


@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun EmulatorsScreen(vm: EmulatorsViewModel, onSystems: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Back from an install, the store or the emulator itself: read the packages again.
    LaunchedEffect(Unit) { vm.refresh() }
    val idle = ui.busy == null
    // Systems served by the same emulators share one entry (GameCube and Wii: Dolphin).
    val groups = Standalone.groupsFor(vm.offerTier)
    // In the view model: Systems and cores replaces this page, which would drop a remembered value.
    var open by vm::openGroup
    val systems = groups.getOrNull(open) ?: groups.first()
    val system = systems.first()
    val emulators = Standalone.forSystem(system, vm.offerTier)
    val next = vm.next?.takeIf { open >= 0 && it in emulators }
    val title = { g: List<String> -> g.joinToString(" / ") { id -> Catalog.systems.firstOrNull { it.id == id }?.name ?: Standalone.SYSTEM_NAMES[id] ?: id } }
    val updatesTile = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val driversTile = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    // Updating installs through the shell, as each card's Update does.
    val updateGate = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL)

    // A on a system opens it and jumps to its main emulator's first button: pick, A, A installs.
    val firstAction = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val tiles = androidx.compose.runtime.remember(groups.size) { List(groups.size) { androidx.compose.ui.focus.FocusRequester() } }
    var jump by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val sideTile = { if (open == UPDATES) updatesTile else if (open == DRIVERS) driversTile else tiles.getOrNull(open) }
    // Another system opened: the last emulator's "is set up" line stays with it.
    val shown = androidx.compose.runtime.remember { intArrayOf(open) }
    // The pick just made, said under the chips until another system opens.
    var picked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // The Updates button pressed last: a row's id, or ALL_ROWS. What it does and how it ended show by it.
    var updating by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LaunchedEffect(idle) {
        // Everything updated, Update all is gone: the focus goes to the Updates tile.
        if (!idle || updating != ALL_ROWS || ui.updates.any { it.newer }) return@LaunchedEffect
        repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        runCatching { updatesTile.requestFocus() }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Whether the pane is longer than the screen: only then can text under a card's buttons be out of view.
    val scrolls by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { listState.canScrollForward || listState.canScrollBackward } }
    LaunchedEffect(open) {
        val another = open != shown[0]
        if (another) { shown[0] = open; vm.clearDone(); picked = null; vm.next = null; updating = null }
        // Any pane: the Updates tile and the cards' buttons read the same check, at most an hour old.
        vm.checkUpdates(EmulatorsViewModel.HOUR_MS)
        if (open == DRIVERS) vm.readDrivers()
        // The panes share one list, which would keep the last one's scroll. Last: a drag cancels this effect.
        if (another) listState.scrollToItem(0)
    }
    // Access lost while an action ran: its button stays disabled and cannot take focus back, so the page does.
    val refocusPage = com.brumeh.pocketbolts.ui.LocalRefocusPage.current
    LaunchedEffect(idle, ui.hasShell) {
        if (!idle || ui.hasShell) return@LaunchedEffect
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        refocusPage()
    }
    val driversTop = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(open, jump) {
        if (jump) {
            // The drivers pane's cards come with the GPU match, read in the background: wait a little for
            // its first Open, else land on its top card (no Open at all: nothing better for this chip).
            var tries = if (open == DRIVERS) 30 else 1
            var focused = false
            while (!focused && tries-- > 0) {
                androidx.compose.runtime.withFrameNanos { }
                focused = runCatching { firstAction.requestFocus() }.isSuccess
            }
            if (!focused && open == DRIVERS) runCatching { driversTop.requestFocus() }
            jump = false
        }
    }

    // Opened for one emulator: focus its card as a pick does. Under the fold the list has not composed
    // it yet; the cards are the list's last items.
    val openTile = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(ui.loaded) {
        if (next == null || !ui.loaded) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        // The system's tile too, which can be below the fold of the systems column; then its card takes focus.
        runCatching { openTile.bringIntoView() }
        if (runCatching { firstAction.requestFocus() }.isSuccess) return@LaunchedEffect
        listState.scrollToItem((listState.layoutInfo.totalItemsCount - emulators.size + emulators.indexOf(next)).coerceAtLeast(0))
        androidx.compose.runtime.withFrameNanos { }
        runCatching { firstAction.requestFocus() }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.next = null } }

    // Short pages (DMG, VERT): the intro goes under the systems, so the first card starts at the top.
    val shortPage = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 520
    // B in the pane goes back to the open row first; a second B leaves the page.
    var frameFocused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var sideFocused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    com.brumeh.pocketbolts.ui.BackToRow(frameFocused && !sideFocused) { sideTile() }
    ScreenFrame(
        stringResource(R.string.nav_emulators),
        stringResource(R.string.emu_intro).takeUnless { shortPage },
        stringResource(R.string.hint_bar),
        side = {
            // D-pad Left from the emulators lands back on the open system.
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Column(
                // Only D-pad moves: a direct focus request (back to Systems and cores) keeps its target.
                Modifier.focusProperties {
                    enter = { dir -> if (dir == androidx.compose.ui.focus.FocusDirection.Enter) androidx.compose.ui.focus.FocusRequester.Default else sideTile() ?: androidx.compose.ui.focus.FocusRequester.Default }
                }.focusGroup().onFocusChanged { sideFocused = it.hasFocus },
                verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap),
            ) {
                // It leaves the page: a button, not a tile.
                AppButton(stringResource(R.string.systems_title), onSystems, Modifier.fillMaxWidth())
                ChoiceTile(open == UPDATES, { open = UPDATES; jump = true }, Modifier.focusRequester(updatesTile)) {
                    TileName(stringResource(R.string.upd_tile))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (ui.newerCount > 0) {
                            NewerDot()
                            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                        }
                        TileLine(
                            when {
                                ui.newerCount > 0 -> androidx.compose.ui.res.pluralStringResource(R.plurals.upd_tile_count, ui.newerCount, ui.newerCount)
                                ui.checkedAt == 0L || ui.checkError != null -> stringResource(R.string.upd_not_checked)
                                else -> stringResource(R.string.upd_tile_none)
                            },
                        )
                    }
                }
                // The driver for this GPU, as each emulator's own download offers it.
                ChoiceTile(open == DRIVERS, { open = DRIVERS; jump = true }, Modifier.focusRequester(driversTile)) {
                    TileName(stringResource(R.string.drv_tile))
                    if (ui.loaded) TileLine(
                        ui.gpu?.let { g ->
                            if (g.hasPick(ui.versions.filterValues { it != null }.keys.map { it.name })) stringResource(R.string.drv_tile_line, g.family, g.name)
                            else stringResource(R.string.drv_tile_system, g.name)
                        } ?: stringResource(R.string.drv_tile_unknown),
                    )
                }
                groups.forEachIndexed { i, g ->
                    val chosen = ui.preferred[g.first()]
                    val pick = Standalone.entries.firstOrNull { it.name == chosen }
                    ChoiceTile(i == open, { open = i; jump = true }, Modifier.focusRequester(tiles[i]).then(if (i == open) Modifier.bringIntoViewRequester(openTile) else Modifier)) {
                        TileName(title(g))
                        // The version is on the card; here the state is an icon, as on the Setup steps and BIOS tiles.
                        // Beside its icon, or under it where a long name does not fit (large text).
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Until the first read nothing is claimed: no state, no pick.
                            if (pick != null && ui.loaded) {
                                val installed = ui.versions[pick] != null
                                androidx.compose.material3.Icon(
                                    if (installed) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                    contentDescription = stringResource(if (installed) R.string.emu_state_installed else R.string.emu_state_not_installed),
                                    tint = if (installed) OkColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp).align(Alignment.CenterVertically),
                                )
                            }
                            if (ui.loaded) TileLine(pick?.label ?: "RetroArch")
                        }
                    }
                }
                if (shortPage) Text(stringResource(R.string.emu_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Arrival lands on the open system (or Updates), not on "Systems and cores" above them.
                sideTile()?.let { com.brumeh.pocketbolts.ui.PageEntry(it) }
            }
        },
        // The systems beside the cards on near-square pages too (DMG, VERT): stacked, the cards
        // sat under all eleven system tiles.
        sideFrom = 420.dp,
        listState = listState,
        modifier = Modifier.onFocusChanged { frameFocused = it.hasFocus },
    ) {
        val topDone = ui.done?.takeIf { ui.doneFor == null }
        // The PS3 firmware download shows its progress on the ARMSX3 card instead.
        // An emulator card's own error shows on that card, beside its buttons.
        val here = open == UPDATES && updating != null
        val topError = ui.error?.takeIf { ui.errorFor == null && !here }
        val topBusy = ui.busy?.takeUnless { here || ui.ps3.downloading || (open != DRIVERS && open != UPDATES && ui.busyFor in emulators) }
        if (topBusy != null || topError != null || topDone != null) item {
            Column {
                Busy(topBusy, ui.progress, topError)
                topDone?.let { Text(it, color = OkColor) }
            }
        }
        // The installed apps and folders not read yet (a slow card): the page's busy bar, no card that could say "not installed".
        if (!ui.loaded) item { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (open == DRIVERS) driversPane(ui, vm.drivers, idle, vm, firstAction, driversTop)
        else if (open == UPDATES) updatesPane(ui, idle, updateGate, updating, { at, rows -> updating = at; vm.updateRows(rows) }, firstAction) else {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                // The words of Systems and cores: the row completes a sentence, so it reads as a choice, not as tabs.
                Text(stringResource(R.string.systems_plays_in, title(systems)), style = MaterialTheme.typography.titleSmall)
                // RetroArch only for systems it runs. One choice: equal widths, two or three a row.
                val retroArch = if (Catalog.systems.any { it.id == system }) listOf(RETROARCH to "RetroArch") else emptyList()
                val choices = emulators.map { it.name to it.label } + retroArch
                val gap = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap
                // As many a row as fit the widest label with the check and padding, at most three.
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                val style = MaterialTheme.typography.labelLarge
                val widest = with(androidx.compose.ui.platform.LocalDensity.current) {
                    choices.maxOf { measurer.measure(it.second, style, softWrap = false).size.width }.toDp()
                } + 58.dp
                androidx.compose.foundation.layout.BoxWithConstraints {
                    val perRow = ((maxWidth + gap) / (widest + gap)).toInt().coerceIn(1, 3)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                        maxItemsInEachRow = perRow,
                    ) {
                        choices.forEach { (id, label) ->
                            AppChip(ui.preferred[system] == id, {
                                systems.forEach { vm.setPreferred(it, id) }
                                picked = label
                            }, label, Modifier.weight(1f))
                        }
                    }
                }
                picked?.let { Text(stringResource(R.string.emu_picked, it, title(systems)), color = OkColor) }
            }
        }
        emulators.forEach { e ->
            val (inUse, ours) = PickTags.of(e.name, ui.preferred[system], ui.ours[system])
            item(key = e.name) {
                // Opened for one emulator, arrival lands on its card: entry only while the list holds the card.
                if (e == next) com.brumeh.pocketbolts.ui.PageEntry(firstAction)
                EmulatorCard(e, inUse, ours, ui = ui, idle = idle, vm = vm, first = if (e == (next ?: emulators.first())) firstAction else null, textStop = scrolls)
            }
        }
        }
    }
}

/** What focus lands on when an emulator's card opens: its first action that works now, else the reason none does. */
internal enum class CardLead {
    OPEN, STORE, INSTALL, REASON;

    companion object {
        fun of(installed: Boolean, current: Boolean, store: Boolean, hasShell: Boolean) = when {
            current -> OPEN
            store -> STORE
            hasShell -> INSTALL
            installed -> OPEN
            else -> REASON
        }
    }
}

/** Which of a card's buttons was pressed last: what it does and how it ended show right above it. */
private enum class CardPress { TOP, APPLY, RESTORE }

/** The Updates tile's index in place of a system's. */
private const val UPDATES = -1

/** Update all, where a row's id would be. */
private const val ALL_ROWS = ""

/** The GPU drivers tile's index in place of a system's. */
private const val DRIVERS = -2

/**
 * GPU drivers: this handheld's GPU, then one card per installed emulator with its own driver
 * download (the driver for this chip, where its menu is, Open), then one line for those that only
 * take the system driver. Bolts downloads nothing.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.driversPane(
    ui: EmulatorsUi, drivers: GpuDrivers, idle: Boolean, vm: EmulatorsViewModel, first: androidx.compose.ui.focus.FocusRequester,
    top: androidx.compose.ui.focus.FocusRequester,
) {
    val gpu = ui.gpu
    item {
        // Text only, but a focus stop: Up from the first Open brings the GPU's full name into view on short screens.
        com.brumeh.pocketbolts.ui.Panel(Modifier.fillMaxWidth().focusRequester(top).focusRing(16).focusable()) {
            Text(stringResource(R.string.drv_this, gpu?.name ?: ui.gpuRenderer ?: "?"), style = MaterialTheme.typography.titleMedium)
            gpu?.let { Text(it.chip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (gpu == null) Text(stringResource(R.string.drv_unknown_chip))
            else {
                Text(stringResource(R.string.drv_intro))
                Text(stringResource(R.string.drv_no_bolts_download), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (gpu == null) return
    fun installed(name: String) = Standalone.entries.firstOrNull { it.name == name && ui.versions[it] != null }
    val cards = drivers.emulators.keys.mapNotNull(::installed)
    val plain = drivers.noDownload.mapNotNull(::installed)
    // Right from the tile lands on the first Open.
    val firstOpen = cards.firstOrNull { gpu.picks[it.name] != null }
    // The D-pad scrolls no further than the focused control, so a text with no button is a focus stop of its own.
    val stop = Modifier.focusRing(16).focusable()
    if (cards.isEmpty() && plain.isEmpty()) item {
        Text(stringResource(R.string.drv_none_installed), stop, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    cards.forEach { e ->
        item(key = "drv_" + e.name) { DriverCard(e, drivers.emulators.getValue(e.name), gpu.picks[e.name], ui, idle, vm, first.takeIf { e == firstOpen }, stop) }
    }
    if (plain.isNotEmpty()) item {
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val names = android.icu.text.ListFormatter.getInstance(locale).format(plain.map { it.label })
        Row(stop, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(18.dp))
            Text(
                stringResource(if (plain.size == 1) R.string.drv_no_download_one else R.string.drv_no_download, names),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One emulator's driver: its pick for this GPU (or the system driver), where its menu is, what is in use, Open. */
@Composable
private fun DriverCard(e: Standalone, meta: DriverEmulator, pick: String?, ui: EmulatorsUi, idle: Boolean, vm: EmulatorsViewModel, first: androidx.compose.ui.focus.FocusRequester?, stop: Modifier) {
    val system = stringResource(R.string.drv_system)
    // Not with an Open inside: the D-pad moves between siblings, so a focusable card would hide its button.
    com.brumeh.pocketbolts.ui.Panel((if (pick == null) stop else Modifier).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
            Text(e.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            // Only where Bolts can read it (Eden's config over the shell); the pick in use is a done state, anything else a plain fact.
            val inUse = if (e == Standalone.EDEN) ui.edenDriver else null
            if (inUse != null) {
                if (inUse.equals(pick ?: "", ignoreCase = true)) com.brumeh.pocketbolts.ui.StateTag(stringResource(R.string.emu_in_use), com.brumeh.pocketbolts.ui.StateKind.IN_USE)
                else Text(stringResource(R.string.drv_in_use_name, inUse.ifEmpty { system }), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (pick == null) {
            Text(stringResource(R.string.drv_pick, system), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.drv_nothing_better), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Panel
        }
        Text(stringResource(R.string.drv_pick, if (meta.ownPick) stringResource(R.string.drv_own_pick, pick) else pick), style = MaterialTheme.typography.titleSmall)
        // The menu in the emulator's own words where Bolts reads its texts (ARMSX), else in English.
        val context = androidx.compose.ui.platform.LocalContext.current
        val texts by androidx.compose.runtime.produceState(com.brumeh.pocketbolts.automation.AppTexts.ENGLISH, e) {
            if (meta.armsxTexts) value = withContext(kotlinx.coroutines.Dispatchers.IO) { com.brumeh.pocketbolts.automation.AppTexts.armsx(context, e.pkg) }
        }
        val label = { s: PathStep -> s.key?.let { texts.t(it, s.en) } ?: s.en }
        val path = meta.path.joinToString(" › ", transform = label)
        Text(stringResource(R.string.drv_where, e.label, if (meta.thenPick) stringResource(R.string.drv_then_pick, path) else path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        meta.api?.let { Text(stringResource(R.string.drv_needs_vulkan, label(meta.section), label(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (meta.guided) Text(stringResource(R.string.drv_guided, stringResource(R.string.emu_guided)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton(stringResource(R.string.open), { vm.open(e) }, Modifier.fillMaxWidth().then(first?.let { Modifier.focusRequester(it) } ?: Modifier), enabled = idle)
    }
}

/**
 * "Restore my settings", last on the card and only while Bolts keeps [e]'s files from before its
 * first change. Disabled with the reason above it when the route a file needs is missing (root for
 * private data, else Shizuku); the confirm opens in place. Once used, the copy is gone, and so is
 * the button: focus goes to Apply recommended above it.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RestoreSettings(e: Standalone, ui: EmulatorsUi, idle: Boolean, accessSaid: Boolean, restore: () -> Unit, applyFocus: com.brumeh.pocketbolts.ui.HeldFocus, state: @Composable () -> Unit) {
    val kept = e in ui.restorable
    val had = androidx.compose.runtime.remember { booleanArrayOf(kept) }
    LaunchedEffect(kept) {
        if (had[0] && !kept) {
            // After the removed button hands focus to the page.
            applyFocus.take()
        }
        had[0] = kept
    }
    val needsRoot = ui.restorable[e] ?: return
    val reason = when {
        needsRoot && !ui.hasRoot -> stringResource(R.string.emu_restore_needs_root)
        // Said once a card: above its first buttons when one of those needs it too.
        !ui.hasShell && !accessSaid -> stringResource(R.string.emu_needs_access)
        else -> null
    }
    reason?.let { WarnLine(it, Modifier.textStop()) }
    val confirm = com.brumeh.pocketbolts.ui.rememberConfirm()
    // The confirm that started it is gone when it ends: with the files still kept (it failed), the focus comes back here.
    val button = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var ran by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(idle) {
        if (!idle || !ran) return@LaunchedEffect
        ran = false
        androidx.compose.runtime.withFrameNanos { }
        runCatching { confirm.origin.requestFocus() }
        // After the focus move's own scroll and the note's: the button whole, with as much of the note as fits above it.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        button.bringIntoView()
    }
    if (confirm.open) com.brumeh.pocketbolts.ui.ConfirmBlock(
        confirm, stringResource(R.string.confirm_emu_restore_ask, e.label), stringResource(R.string.confirm_emu_restore_detail, e.label),
        stringResource(R.string.confirm_restore), { ran = true; restore() },
    )
    else {
        val pane = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 116).dp
        Column(Modifier.focusBand(pane, partly = true), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
            state()
            com.brumeh.pocketbolts.ui.ConfirmTrigger(confirm, stringResource(R.string.emu_restore), enabled = idle && reason == null && ui.hasShell, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(button))
        }
    }
}

/** The small white "something is newer" mark, as on the rail icon: a state, so not the accent. */
@Composable
fun NewerDot(modifier: Modifier = Modifier) = androidx.compose.foundation.layout.Box(
    modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.onSurface),
)

/**
 * RetroArch and every installed emulator: installed vs newest version, Update per row and Update
 * all as a one-at-a-time queue. Not installed apps are on their system's card instead.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.updatesPane(
    ui: EmulatorsUi, idle: Boolean, gate: String?, updating: String?, update: (String, List<UpdateRow>) -> Unit,
    first: androidx.compose.ui.focus.FocusRequester,
) {
    // A run that stopped as a whole says so by the button that started it.
    val error = ui.error?.takeIf { ui.errorFor == null }

    item {
        Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
            Text(stringResource(R.string.upd_tile), style = MaterialTheme.typography.titleSmall)
            val context = androidx.compose.ui.platform.LocalContext.current
            Text(
                if (ui.checkedAt == 0L) stringResource(R.string.upd_not_checked)
                else stringResource(R.string.upd_checked, android.text.format.DateUtils.formatDateTime(context, ui.checkedAt, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ui.checkError?.let { com.brumeh.pocketbolts.ui.ErrorNote(it) }
            val newer = ui.updates.filter { it.newer }
            if (newer.isNotEmpty()) {
                // Above the button: a disabled button takes no D-pad focus, so its reason must be in view.
                gate?.let { WarnLine(it, Modifier.textStop()) }
            }
            val all = updating == ALL_ROWS
            // The summary counts the failures; the first one's reason is here too, with its app's name, as its row can be far down the list.
            val failed = ui.rowErrors.entries.firstOrNull()?.takeIf { idle }?.let { (id, why) -> why.copy(about = ui.updates.firstOrNull { it.id == id }?.label) }
            ActionStatus(ui.busy.takeIf { all }, ui.progress, (error ?: failed).takeIf { all }, ui.updateSummary)
            if (newer.isNotEmpty()) {
                AppButton(stringResource(R.string.upd_all, newer.size), { update(ALL_ROWS, newer) }, Modifier.fillMaxWidth().focusRequester(first), primary = true, enabled = idle && gate == null, around = com.brumeh.pocketbolts.ui.ERROR_ROOM)
            }
        }
    }
    ui.updates.forEach { r ->
        item(key = "upd_" + r.id) {
            val mine = r.id == updating
            // Updated, its button is gone: the focus goes to the row.
            val row = com.brumeh.pocketbolts.ui.rememberHeldFocus()
            // Only when seen running: a row that scrolls back into the list later takes nothing.
            val ran = androidx.compose.runtime.remember { booleanArrayOf(false) }
            LaunchedEffect(idle) {
                if (!idle) ran[0] = mine
                else if (ran[0]) { ran[0] = false; if (!r.newer) row.take() }
            }
            // No Update button to press (current, or disabled without system access): the row itself is a stop. Not while it
            // updates: its progress line holds the focus then, and the button gets it back.
            com.brumeh.pocketbolts.ui.Panel(Modifier.fillMaxWidth().then(row.modifier).textStop(!(r.newer && (idle || mine) && gate == null))) {
                val texts: @Composable () -> Unit = {
                    Text(r.label, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val current = r.current
                        if (current) {
                            androidx.compose.material3.Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = OkColor, modifier = Modifier.size(16.dp))
                            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                        }
                        Text(
                            when {
                                r.store -> stringResource(R.string.upd_row_store)
                                r.id in ui.updated -> stringResource(R.string.upd_row_done, r.installed)
                                r.newer -> stringResource(R.string.upd_row_newer, r.installed, r.latest!!)
                                current -> stringResource(R.string.upd_row_current, r.installed)
                                else -> stringResource(R.string.emu_installed, r.installed)
                            },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val button: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { m, around ->
                    if (r.newer) AppButton(stringResource(R.string.emu_update), { update(r.id, listOf(r)) }, m, enabled = idle && gate == null, around = around)
                }
                val status: @Composable () -> Unit = { ActionStatus(ui.busy.takeIf { mine }, ui.progress, ui.rowErrors[r.id] ?: error.takeIf { mine }, null) }
                // Too narrow for both (Block, DMG, VERT; more with large text): the button gets a row of its own, as on the
                // emulator cards. Beside it a name or a version broke inside a word.
                val both = with(androidx.compose.ui.platform.LocalDensity.current) { 260.sp.toDp() }
                androidx.compose.foundation.layout.BoxWithConstraints {
                    if (maxWidth < both) Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                        Column { texts() }
                        status()
                        button(Modifier.fillMaxWidth(), com.brumeh.pocketbolts.ui.ERROR_ROOM)
                    } else Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                            Column(Modifier.weight(1f)) { texts() }
                            button(Modifier, 112.dp)
                        }
                        status()
                    }
                }
            }
        }
    }
}

/**
 * The PS3 firmware on ARMSX3's card: "ready" once found; while missing, the opt-in switch (one focus
 * stop, A toggles) and, when on, Get with Sony's size, its progress in place and any failure above it.
 */
@Composable
private fun Ps3FirmwareRows(fw: Ps3Fw, ui: EmulatorsUi, idle: Boolean, vm: EmulatorsViewModel) {
    if (fw.found) {
        Text(stringResource(R.string.ps3fw_ready), color = OkColor)
        return
    }
    Row(
        Modifier.focusRing(12, inset = true).fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(fw.wanted, enabled = idle, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = vm::setPs3Download),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ps3fw_switch))
            Text(stringResource(R.string.ps3fw_switch_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(fw.wanted, null, enabled = idle)
    }
    if (!fw.wanted) return
    val context = androidx.compose.ui.platform.LocalContext.current
    // Writing to internal storage: all-files access, or a shell that moves the file.
    val gate = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.FILES)
    if (fw.noSpace) WarnLine(stringResource(R.string.ps3fw_space, android.text.format.Formatter.formatShortFileSize(context, Ps3Firmware.needs(fw.size))))
    else gate?.let { WarnLine(it, Modifier.textStop()) }
    fw.error?.let { com.brumeh.pocketbolts.ui.ErrorNote(it) }
    if (fw.downloading) Busy(ui.busy, ui.progress, null)
    else AppButton(
        stringResource(R.string.ps3fw_get, android.text.format.Formatter.formatShortFileSize(context, fw.size ?: Ps3Firmware.APPROX_SIZE)),
        vm::getPs3Firmware, Modifier.fillMaxWidth(), primary = true, enabled = idle && !fw.noSpace && gate == null,
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EmulatorCard(e: Standalone, inUse: Boolean, ours: Boolean, ui: EmulatorsUi, idle: Boolean, vm: EmulatorsViewModel, first: androidx.compose.ui.focus.FocusRequester? = null, textStop: Boolean = false) {
    val version = ui.versions[e]
    val bios = ui.biosDir ?: stringResource(R.string.emu_your_bios)
    val games = ui.romsDir?.let { "$it/${e.systems.first()}" } ?: stringResource(R.string.emu_your_games)
    com.brumeh.pocketbolts.ui.Panel(Modifier.fillMaxWidth()) {
        run {
            // The tags follow the title, on their own line when both do not fit: a title never breaks inside a word.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(e.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterVertically))
                // What is true for this system: the one in use, and our pick (the same card can be both).
                if (inUse || ours) Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inUse) com.brumeh.pocketbolts.ui.StateTag(stringResource(R.string.emu_in_use), com.brumeh.pocketbolts.ui.StateKind.IN_USE)
                    if (ours) com.brumeh.pocketbolts.ui.StateTag(stringResource(R.string.systems_our_pick), com.brumeh.pocketbolts.ui.StateKind.OUR_PICK)
                }
            }
            Text(
                if (version == null) stringResource(R.string.emu_not_installed)
                else stringResource(R.string.emu_installed, version),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // ARMSX3's first setup needs the PS3 firmware: an opt-in download from Sony while it is missing.
            val fw = ui.ps3.takeIf { e == Standalone.ARMSX3 && version != null }
            LaunchedEffect(fw != null, idle) { if (fw != null && idle) vm.checkPs3() }
            val fwBlocks = fw != null && !fw.found && (!fw.wanted || fw.noSpace)
            // When the firmware download ends its button goes away: focus goes to the next step, "Set it up for me".
            val guided = com.brumeh.pocketbolts.ui.rememberHeldFocus()
            var fetching by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            LaunchedEffect(fw?.downloading == true) {
                if (fw?.downloading == true) fetching = true
                else if (fetching) {
                    fetching = false
                    guided.take()
                }
            }
            if (fw != null) Ps3FirmwareRows(fw, ui, idle, vm)
            // Eden's setup needs prod.keys: without them its button waits, with the reason.
            val eden = e == Standalone.EDEN && version != null
            LaunchedEffect(eden, idle) { if (eden && idle) vm.checkEdenKeys() }
            val keysMissing = eden && ui.edenKeys == false
            // As new as its source (the Updates check): Open leads, no Update with nothing to fetch.
            val current = version != null && ui.updates.any { it.app == e && it.current }
            val store = e.source is Source.Store
            // Installing and the guided setup go through the shell.
            val needsAccess = !ui.hasShell && ((!store && !current) || (version != null && e in EmulatorsViewModel.GUIDED))
            val lead = CardLead.of(installed = version != null, current, store, ui.hasShell)
            val lands = { at: CardLead -> if (first != null && at == lead) Modifier.focusRequester(first) else Modifier }
            // Above the buttons: a disabled button takes no D-pad focus, so its reason must be in view.
            // With no button to land on, the reason itself is the focus stop.
            // Without access the buttons that need it are grey: focus lands past them, and brings the reason above them into
            // view too, as much of it as the pane has room for (the screen less the title, the hint bar and the ring's room).
            val pane = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 116).dp
            Column(
                if (needsAccess) Modifier.focusBand(pane, partly = true) else Modifier,
                verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap),
            ) {
                if (needsAccess) WarnLine(
                    stringResource(R.string.emu_needs_access),
                    if (lead == CardLead.REASON) Modifier.focusRing(12).keepsFocus(true).then(lands(CardLead.REASON)).focusable() else Modifier,
                )
                else if (fw != null && fwBlocks && !fw.wanted) WarnLine(stringResource(R.string.ps3fw_need_off))
                else if (keysMissing) WarnLine(stringResource(R.string.emu_guided_need_keys))
                // Without access the reason stays next to the grey buttons: what the setup would turn on is for when it can run.
                if (version != null && e in EmulatorsViewModel.GUIDED) GuidedA11yLines(ui.a11yLeft, about = !needsAccess)
                // What the last action does or did, right above the button that started it: in view while it runs and
                // when the focus comes back to that button ([back]: as much above it as leaves the button in view).
                val back = pane - 60.dp
                var pressed by androidx.compose.runtime.remember(e) { androidx.compose.runtime.mutableStateOf(CardPress.TOP) }
                // Restored, its button is gone: the result goes by the one above, which has the focus then.
                val at = if (pressed == CardPress.RESTORE && e !in ui.restorable) CardPress.APPLY else pressed
                val runs = ui.busyFor == e && fw?.downloading != true
                val state: @Composable () -> Unit = {
                    ActionStatus(
                        ui.busy?.takeIf { runs }, ui.progress, ui.error?.takeIf { ui.errorFor == e }, ui.done?.takeIf { ui.doneFor == e }, gated = needsAccess,
                    )
                }
                if (at == CardPress.TOP) state()
                // Equal widths, two a row; the primary action first, an odd last one takes the row.
                // One a row in a narrow pane (DMG, VERT): half-width cells cut "Set it up for me".
                // The actions 16 dp apart, as their focus rings need; the card's text keeps 8 dp.
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                    com.brumeh.pocketbolts.ui.ButtonRows {
                        if (current) AppButton(stringResource(R.string.open), { vm.open(e) }, lands(CardLead.OPEN), primary = true, enabled = idle)
                        when (val src = e.source) {
                            is Source.GitHub, is Source.Feed -> if (!current)
                                AppButton(stringResource(if (version == null) R.string.emu_install else R.string.emu_update), { pressed = CardPress.TOP; vm.install(e) }, lands(CardLead.INSTALL), primary = true, enabled = idle && ui.hasShell, around = back)
                            // The official beta is the newer build (DuckStation): it comes first, the store second.
                            is Source.Store -> {
                                if (src.betaPage != null) AppButton(stringResource(R.string.emu_beta), { vm.openBeta(e) }, lands(CardLead.STORE), primary = true, enabled = idle)
                                AppButton(stringResource(R.string.emu_play), { vm.openStore(e) }, (if (src.betaPage == null) lands(CardLead.STORE) else Modifier), primary = src.betaPage == null, enabled = idle)
                            }
                        }
                        if (version != null && e in EmulatorsViewModel.GUIDED) AppButton(stringResource(R.string.emu_guided), { pressed = CardPress.TOP; vm.guidedSetup(e) }, guided.modifier, enabled = idle && ui.hasShell && !fwBlocks && !keysMissing, around = back)
                        if (version != null && !current) AppButton(stringResource(R.string.open), { vm.open(e) }, lands(CardLead.OPEN), enabled = idle)
                    }
                    // A row of its own: its label is the longest and wrapped in a half-width cell. Little room at its sides,
                    // so it stands on one line in the narrowest panes too.
                    val applyFocus = com.brumeh.pocketbolts.ui.rememberHeldFocus()
                    if (at == CardPress.APPLY) state()
                    if (version != null && e in ui.configurable) AppButton(stringResource(R.string.emu_apply_recommended), { pressed = CardPress.APPLY; vm.applyRecommended(e) }, applyFocus.modifier.fillMaxWidth(), enabled = idle, around = back - 40.dp, side = 4.dp)
                    RestoreSettings(e, ui, idle, needsAccess, { pressed = CardPress.RESTORE; vm.restoreSettings(e) }, applyFocus) {
                        if (at == CardPress.RESTORE) state()
                    }
                }
            }
            // Below the last button: the D-pad scrolls no further than the focused control, so while the
            // pane scrolls this text is a focus stop of its own (small screens: the recommendation line).
            // As a stop it sits 16 dp under the buttons, as rings need, with room inside its ring; the card's
            // text keeps 8 dp. The same modifiers either way (a focus ring loses its drawing when the chain
            // changes shape). What takes focus is a strip along its bottom, ringed as the whole text: the
            // focus move's own scroll then shows its end (the recommendation line) even when the text is
            // taller than the pane, where it would keep the top of a focused text in view instead.
            val inner = if (textStop) 12.dp else 0.dp
            androidx.compose.foundation.layout.Box(
                Modifier.padding(top = if (textStop) com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - com.brumeh.pocketbolts.ui.theme.Dimens.gap else 0.dp)
                    .focusRing(16),
            ) {
            Column(
                Modifier.padding(horizontal = inner, vertical = inner * 2 / 3),
                verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap),
            ) {
                if (e.source is Source.Store) Text(stringResource(R.string.emu_store_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val steps = when (e) {
                    Standalone.ARMSX1 -> stringResource(R.string.emu_armsx1_steps, bios, games)
                    Standalone.DUCKSTATION -> stringResource(R.string.emu_duck_steps, bios, games)
                    Standalone.DOLPHIN -> stringResource(R.string.emu_dolphin_steps, ui.romsDir?.let { "$it/gc" } ?: games, ui.romsDir?.let { "$it/wii" } ?: games)
                    Standalone.WATERMELONDS -> stringResource(R.string.emu_watermelon_steps, games)
                    Standalone.SEEDLESSDS -> stringResource(R.string.emu_seedless_steps, games)
                    Standalone.AZAHAR -> stringResource(R.string.emu_azahar_steps, games)
                    Standalone.AZAHAR_RF -> stringResource(R.string.emu_azahar_rf_steps, AzaharRf.DATA, games)
                    Standalone.CEMU -> stringResource(R.string.emu_cemu_steps, games)
                    Standalone.EDEN -> stringResource(R.string.emu_eden_steps, games)
                    Standalone.PPSSPP -> stringResource(R.string.emu_ppsspp_steps, games)
                    Standalone.ARMSX3 -> stringResource(R.string.emu_armsx3_steps, games)
                    Standalone.HAKUX -> stringResource(R.string.emu_hakux_steps, games)
                    Standalone.XENDROID -> stringResource(R.string.emu_xendroid_steps, games)
                    Standalone.JOEY64 -> stringResource(R.string.emu_joey64_steps, games, Joey64.DATA)
                    Standalone.ARMSX2 -> stringResource(R.string.emu_armsx2_steps, ui.biosDir?.let { "$it/${com.brumeh.pocketbolts.bios.Bios.PS2_BIOS_DIR.trimEnd('/')}" } ?: bios, games)
                }
                Text(steps, style = MaterialTheme.typography.bodyMedium)
                val recRes = when (e) {
                    Standalone.ARMSX1 -> when (vm.tier) {
                        Tier.HIGH, Tier.MAX -> R.string.emu_armsx1_rec_high
                        Tier.MID -> R.string.emu_armsx1_rec_mid
                        Tier.LOW -> R.string.emu_armsx1_rec_low
                    }
                    Standalone.ARMSX2 -> if (vm.tier >= Tier.HIGH) R.string.emu_armsx2_rec_high else R.string.emu_armsx2_rec_default
                    Standalone.DOLPHIN -> if (vm.tier >= Tier.HIGH) R.string.emu_dolphin_rec_high else R.string.emu_dolphin_rec_default
                    Standalone.WATERMELONDS -> when (vm.tier) {
                        Tier.HIGH, Tier.MAX -> R.string.emu_watermelon_rec_high
                        Tier.MID -> R.string.emu_watermelon_rec_mid
                        Tier.LOW -> R.string.emu_watermelon_rec_low
                    }
                    Standalone.AZAHAR -> when (vm.tier) {
                        Tier.HIGH, Tier.MAX -> R.string.emu_azahar_rec_high
                        Tier.MID -> R.string.emu_azahar_rec_mid
                        Tier.LOW -> R.string.emu_azahar_rec_low
                    }
                    // Vulkan at native resolution on medium chips too.
                    Standalone.AZAHAR_RF -> if (vm.tier >= Tier.HIGH) R.string.emu_azahar_rec_high else R.string.emu_azahar_rec_low
                    Standalone.CEMU -> R.string.emu_cemu_rec
                    Standalone.ARMSX3 -> R.string.emu_armsx3_rec
                    Standalone.JOEY64 -> R.string.emu_joey64_rec
                    Standalone.PPSSPP -> when (vm.tier) {
                        Tier.HIGH, Tier.MAX -> R.string.emu_ppsspp_rec_high
                        Tier.MID -> R.string.emu_ppsspp_rec_mid
                        Tier.LOW -> R.string.emu_ppsspp_rec_low
                    }
                    Standalone.EDEN -> when (vm.tier) {
                        Tier.HIGH, Tier.MAX -> R.string.emu_eden_rec_high
                        Tier.MID -> R.string.emu_eden_rec_mid
                        Tier.LOW -> R.string.emu_eden_rec_low
                    }
                    // Its defaults already fit: touch controls hide while a controller is connected.
                    Standalone.DUCKSTATION, Standalone.SEEDLESSDS, Standalone.HAKUX, Standalone.XENDROID -> null
                }
                if (recRes != null) {
                    val rec = stringResource(recRes)
                    Text(
                        stringResource(if (e in ui.configurable) R.string.emu_rec_auto else R.string.emu_rec_manual, rec),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).focusable(textStop))
            }
        }
    }
}

/**
 * Above "Set it up for me": it turns Bolts' accessibility service on and off again, and, after a run that never
 * ended, whether that service was turned off on this opening or is still on.
 */
@Composable
fun GuidedA11yLines(left: com.brumeh.pocketbolts.automation.SetupAutomation.Cleanup?, about: Boolean = true) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (about) Text(stringResource(R.string.emu_guided_a11y), style = MaterialTheme.typography.bodySmall, color = muted)
    when (left) {
        com.brumeh.pocketbolts.automation.SetupAutomation.Cleanup.OFF -> Text(stringResource(R.string.emu_a11y_cleaned), style = MaterialTheme.typography.bodySmall, color = muted)
        com.brumeh.pocketbolts.automation.SetupAutomation.Cleanup.LEFT_ON -> com.brumeh.pocketbolts.ui.WarnLine(stringResource(R.string.emu_a11y_left_on), style = MaterialTheme.typography.bodySmall)
        null -> {}
    }
}
