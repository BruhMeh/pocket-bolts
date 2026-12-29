package com.brumeh.pocketbolts.ui

import com.brumeh.pocketbolts.bios.EmuFile
import com.brumeh.pocketbolts.bios.EmuFileState

import androidx.compose.ui.res.stringResource
import com.brumeh.pocketbolts.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.bios.BiosState
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.shaders.ShaderStyle
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor

/**
 * A screen's preview with its caption, then its button and what that says. Stacked (the side column is the page's full
 * width: DMG, VERT) the caption sits beside the preview, which leaves no empty space to its right; the button and its
 * messages keep the full width, as a failure in what is left beside the preview broke its words over nine lines.
 */
@Composable
private fun PreviewBlock(preview: @Composable () -> Unit, caption: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit, action: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints {
        val gap = com.brumeh.pocketbolts.ui.theme.Dimens.gap
        val beside = maxWidth >= 400.dp
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            if (beside) Row(Modifier.padding(bottom = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap - gap), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                preview()
                androidx.compose.foundation.layout.Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) { caption() }
            } else { preview(); caption() }
            action()
        }
    }
}

/**
 * A page's action at the end of its options, the same as beside the preview on top. [told]: the press was here, so what it
 * does ([error], [done]) is said here, above the button.
 */
@Composable
private fun EndAction(text: String, onClick: () -> Unit, ui: ExtrasUi, error: com.brumeh.pocketbolts.Failure?, told: Boolean, done: String?, note: String? = null) {
    val blocked = gated(Need.RA_CFG, Need.FILES, Need.RETROARCH)
    if (told) ActionStatus(ui.busy, ui.progress, error, done.takeIf { ui.busy == null && error == null }, gated = blocked)
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    AppButton(text, onClick, enabled = ui.busy == null && !blocked, primary = true, around = 180.dp)
}

/** Whether the last press was the button at the end of the page. A window of another size starts over: with two columns there is none. */
@Composable
private fun pressedAtEnd(): androidx.compose.runtime.MutableState<Boolean> {
    val window = androidx.compose.ui.platform.LocalConfiguration.current
    return androidx.compose.runtime.remember(window.screenWidthDp, window.screenHeightDp) { androidx.compose.runtime.mutableStateOf(false) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ShadersScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var atEnd by pressedAtEnd()
    val error = ui.error?.takeIf { ui.failedOn == ExtrasViewModel.FILTERS }
    val apply = stringResource(if (ui.packsInstalled) R.string.shaders_apply else R.string.shaders_download)
    val gbc = ui.choice["gbc"]
    ScreenFrame(
        stringResource(R.string.step_shaders),
        stringResource(R.string.shaders_intro),
        stringResource(R.string.ui_hint_cycle),
        side = { PreviewBlock({
            // Forty on the Game Boy Color line: grid filters draw lines between the pixels.
            GamePreview("forty", grid = gbc != null && gbc.preset != null)
        }, {
            Text(stringResource(R.string.shaders_gbc_preview, stringResource(gbc?.label ?: R.string.style_off)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Retro Crisis is for strong chips; where it is picked, GPU-rendered cores get crt-easymode (ShaderPlan.forCore).
            if (vm.tier < com.brumeh.pocketbolts.retroarch.Tier.HIGH) {
                Text(stringResource(R.string.shaders_rc_strong_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (listOf("psx", "n64", "dreamcast").any { ui.choice[it]?.preset?.contains("retro crisis") == true }) {
                Text(stringResource(R.string.shaders_hw_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, {
            // retroarch.cfg through the shell or RetroArch's folder grant; presets need file access.
            val blocked = gated(Need.RA_CFG, Need.FILES, Need.RETROARCH)
            if (!atEnd) ActionStatus(ui.busy, ui.progress, error, null, gated = blocked)
            Button(onClick = { atEnd = false; vm.applyShaders() }, enabled = ui.busy == null && !blocked, modifier = Modifier.focusRing().keepsFocus(ui.busy == null && !blocked)) {
                Text(apply)
            }
            if (!ui.packsInstalled) Text(stringResource(R.string.shaders_size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.shadersApplied && !atEnd) ResultLine(stringResource(R.string.shaders_done), ui.busy, error)
        }) },
        end = {
            EndAction(apply, { atEnd = true; vm.applyShaders() }, ui, error, atEnd, stringResource(R.string.shaders_done).takeIf { ui.shadersApplied },
                stringResource(R.string.shaders_size).takeIf { !ui.packsInstalled })
        },
    ) {
        item {
            val labels = ShaderStyle.entries.map { stringResource(it.label) }
            androidx.compose.foundation.layout.BoxWithConstraints {
                CardGrid(ShaderStyle.entries.withIndex().toList(), tilesPerRow(maxWidth, labels, MaterialTheme.typography.titleMedium, 2)) { (i, s), m ->
                    ChoiceTile(ui.style == s, { vm.setStyle(s) }, m) {
                        Text(labels[i], style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        item { Text(stringResource(ui.style.detail), style = MaterialTheme.typography.bodyMedium) }
        // A press moves to the next filter: no menus to open with a D-pad.
        items(Catalog.systems) { s -> CycleRow(s.name, stringResource(ui.choice[s.id]?.label ?: R.string.style_off), { vm.cycle(s.id) }) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BiosScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (ui.bios.isEmpty()) vm.scanBios() }
    // Entered while it looks (its buttons disabled): nothing could take focus, so the page takes it now.
    val refocus = LocalRefocusPage.current
    LaunchedEffect(ui.busy == null) {
        if (ui.busy != null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        refocus()
    }
    // The last press was "Copy to the emulators", far down the page: what it does or why it failed is said there.
    var placing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val found = ui.bios.count { it.state == BiosState.OK }
    ScreenFrame(
        stringResource(R.string.step_bios),
        stringResource(R.string.bios_intro, ui.biosDir),
        stringResource(R.string.hint_bar),
        top = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.bios.isNotEmpty()) ProgressRing(found, ui.bios.size, stringResource(R.string.ui_bios_found, found, ui.bios.size), color = OkColor)
                Text(stringResource(R.string.step_bios), style = MaterialTheme.typography.headlineSmall)
            }
        },
    ) {
        item {
            // Looking and copying in use this app's own file access; a shell is only needed to grant it.
            val blocked = missing(Need.FILES)
            blocked?.let { WarnLine(it, Modifier.textStop()) }
            val error = ui.error?.takeIf { ui.failedOn == ExtrasViewModel.BIOS }
            if (!placing) Busy(ui.busy, ui.progress, error, gated = blocked != null)
            // Actions first, then the tiles and rows (focus stops of their own). The first action is the
            // page's entry, so arrival and the refocus after a scan land on it, not on a tile.
            val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
            com.brumeh.pocketbolts.ui.PageEntry(first, ui.busy == null && blocked == null)
            // Under each other where both do not fit: beside a long label the second one's words broke.
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap),
                verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap),
            ) {
                val copyIn = ui.bios.any { it.state == BiosState.FOUND_ELSEWHERE }
                if (copyIn) AppButton(stringResource(R.string.bios_copy_in), { placing = false; vm.copyBiosIn() }, Modifier.focusRequester(first), enabled = ui.busy == null && blocked == null, primary = true)
                // The list is empty until the first look: not "again".
                AppButton(stringResource(if (ui.bios.isEmpty()) R.string.bios_look else R.string.look_again), { placing = false; vm.scanBios() }, if (copyIn) Modifier else Modifier.focusRequester(first), enabled = ui.busy == null && blocked == null)
            }
        }
        // Not focus stops while a scan runs: the first action is disabled then, and focus would fall to a
        // tile; with nothing focusable, PageEntry hands focus to it once the scan ends.
        cardRows(ui.bios, 2) { st, m -> BiosTile(st, m, ui.busy == null) }
        if (ui.emuFiles.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.emufile_title), style = MaterialTheme.typography.titleMedium)
                if (ui.emuFiles.any { it.state == EmuFileState.READY }) {
                    // The emulators' folders are only reachable through the shell.
                    val blocked = missing(Need.SHELL)
                    blocked?.let { WarnLine(it, Modifier.textStop()) }
                    if (placing) ActionStatus(ui.busy, ui.progress, ui.error?.takeIf { ui.failedOn == ExtrasViewModel.BIOS }, null, gated = blocked != null)
                    AppButton(stringResource(R.string.emufile_place), { placing = true; vm.placeEmulatorFiles() }, enabled = ui.busy == null && blocked == null, primary = true, around = 180.dp)
                }
            }
        }
        items(ui.emuFiles) { f -> EmuFileRow(f, ui.busy == null) }
    }
}

@Composable
private fun EmuFileRow(f: EmuFile, focusable: Boolean) {
    val ok = f.state == EmuFileState.PLACED
    val warn = f.state == EmuFileState.READY || f.state == EmuFileState.OPEN_FIRST || f.state == EmuFileState.NOT_INSTALLED || f.state == EmuFileState.STEPS
    Row(
        Modifier.fillMaxWidth().focusRing(12).clip(MaterialTheme.shapes.small).focusable(focusable).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else if (warn) Icons.Outlined.ErrorOutline else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (ok) OkColor else if (warn) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text("${stringResource(f.kind.label)} · ${f.emulator.label}", style = MaterialTheme.typography.titleSmall)
            Text(
                when (f.state) {
                    // The emulators find a PS1 BIOS under any name: show the folder, not our file name.
                    EmuFileState.PLACED -> stringResource(R.string.emufile_placed, f.target?.let { if (f.kind == com.brumeh.pocketbolts.bios.EmuFileKind.PS1_BIOS) it.substringBeforeLast('/') else it } ?: f.source.orEmpty())
                    EmuFileState.READY -> stringResource(R.string.emufile_ready, f.source.orEmpty())
                    EmuFileState.OPEN_FIRST -> stringResource(R.string.emufile_open_first, f.emulator.label)
                    EmuFileState.NOT_INSTALLED -> stringResource(R.string.emufile_not_installed, f.emulator.label)
                    EmuFileState.MISSING -> stringResource(if (f.kind == com.brumeh.pocketbolts.bios.EmuFileKind.PS3_FIRMWARE) R.string.emufile_ps3_get_here else R.string.emufile_missing)
                    EmuFileState.STEPS -> stringResource(R.string.emufile_fw_steps, f.emulator.label, f.source.orEmpty())
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (warn) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BiosTile(st: com.brumeh.pocketbolts.bios.BiosStatus, modifier: Modifier, focusable: Boolean) {
    // A missing file's expected names stay on one line; A (or a tap) shows them all.
    val missing = st.state == BiosState.MISSING
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Row(
        // Every tile is a focus stop, as are the emulator rows below: the D-pad reaches the end of the
        // page (the end-of-page scroll stops at the focused control), and the page scrolls to them.
        // The ring before the clip: it is drawn outside the bounds, which the clip would cut away.
        modifier.focusRing(12).clip(MaterialTheme.shapes.small)
            .then(if (missing) Modifier.clickable(enabled = focusable) { open = !open } else Modifier.focusable(focusable))
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (st.state) {
                BiosState.OK -> Icons.Filled.CheckCircle
                BiosState.FOUND_ELSEWHERE -> Icons.Outlined.ErrorOutline
                BiosState.MISSING -> Icons.Outlined.Circle
            },
            contentDescription = null,
            tint = when {
                st.state == BiosState.OK -> OkColor
                st.state == BiosState.FOUND_ELSEWHERE || !st.need.optional -> WarnColor
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(stringResource(st.need.label), style = MaterialTheme.typography.titleSmall)
            Text(
                when (st.state) {
                    BiosState.OK -> stringResource(R.string.bios_found, st.file ?: "")
                    BiosState.FOUND_ELSEWHERE -> stringResource(R.string.bios_found_elsewhere, st.source ?: "")
                    BiosState.MISSING -> {
                        val names = st.need.names.ifEmpty { listOf(st.need.folder ?: st.need.prefix.orEmpty()) }
                        if (names.size > 1 && !open) stringResource(if (st.need.optional) R.string.bios_optional_count else R.string.bios_needed_count, names.size)
                        else if (!open) stringResource(if (st.need.optional) R.string.bios_optional_one else R.string.bios_needed_one, names.first())
                        else stringResource(if (st.need.optional) R.string.bios_optional else R.string.bios_needed, names.joinToString(" " + stringResource(R.string.or) + " "))
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (st.state == BiosState.FOUND_ELSEWHERE) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (missing && !open) 1 else Int.MAX_VALUE,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun Busy(busy: String?, progress: Float?, error: com.brumeh.pocketbolts.Failure?, gated: Boolean = false) {
    busy?.let {
        Spacer(Modifier.size(4.dp))
        Text(it)
        if (progress != null) LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    // One state line at a time: while the amber gate shows, a note that only says access is
    // missing (or Shizuku stopped) would repeat it.
    error?.takeUnless { gated && it.title in ACCESS_TITLES }?.let { ErrorNote(it) }
}

/**
 * What an action does, why it failed or what it did: right above the button that started it, which is off while it runs.
 * This holds the focus meanwhile, which would else go to the page's first control and leave the progress off screen;
 * with no ring, as there is nothing to press.
 */
@Composable
fun ActionStatus(busy: String?, progress: Float?, error: com.brumeh.pocketbolts.Failure?, done: String?, gated: Boolean = false, warn: List<String> = emptyList()) {
    // The run over while this held the focus: the button that started it takes it back, but a page opened during another
    // page's run (Looks while BIOS looks for files) has none that will, so the page takes it. A no-op once anything has it.
    val refocusPage = LocalRefocusPage.current
    val runs by androidx.compose.runtime.rememberUpdatedState(busy != null)
    val held = androidx.compose.runtime.remember { booleanArrayOf(false) }
    LaunchedEffect(runs) {
        if (runs || !held[0]) return@LaunchedEffect
        held[0] = false
        androidx.compose.runtime.withFrameNanos { }
        refocusPage()
    }
    if (busy == null && error == null && done == null && warn.isEmpty()) return
    val running = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    PageEntry(running, on = busy != null)
    Column(Modifier.focusRequester(running).onFocusChanged { if (runs) held[0] = it.isFocused }.focusable(busy != null), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Busy(busy, progress, error, gated)
        done?.let { Text(it, color = OkColor) }
        warn.forEach { WarnLine(it) }
    }
}

private val ACCESS_TITLES = setOf(R.string.emu_needs_access, R.string.err_shizuku_stopped)

/**
 * What an action did ("Done…"), in green: only while nothing runs and the last attempt did not
 * fail, so a new attempt never shows an old success next to its own failure.
 */
@Composable
fun ResultLine(text: String, busy: String?, error: com.brumeh.pocketbolts.Failure?) {
    if (busy == null && error == null) Text(text, color = OkColor)
}

/** Set in a page's side column: a failure there shows over both columns, at the page's full width ([ScreenFrame]). */
val LocalPageError = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<com.brumeh.pocketbolts.Failure?>?> { null }

/**
 * A failed action, in its place above its button: what failed (error colour, with an icon so it
 * is not told by colour alone) and what to do. It takes no focus, so A on the button retries, and
 * scrolls itself into view. From a side column it goes to [LocalPageError].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ErrorNote(failure: com.brumeh.pocketbolts.Failure) {
    LocalPageError.current?.let { page ->
        androidx.compose.runtime.DisposableEffect(failure) { page.value = failure; onDispose { if (page.value === failure) page.value = null } }
        return
    }
    val requester = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(failure) { requester.bringIntoView() }
    Row(Modifier.bringIntoViewRequester(requester).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Rounded.ErrorOutline, contentDescription = null,
            modifier = Modifier.padding(top = 1.dp).size(18.dp), tint = MaterialTheme.colorScheme.error,
        )
        Column {
            Text(failure.about?.let { "$it: " }.orEmpty() + stringResource(failure.title, failure.arg.orEmpty()), color = MaterialTheme.colorScheme.error, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            failure.hint?.let { Text(stringResource(it)) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LooksScreen(vm: ExtrasViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.readMenu() }
    var atEnd by pressedAtEnd()
    val error = ui.error?.takeIf { ui.failedOn == ExtrasViewModel.LOOKS }
    // The SNES look has focus or was just changed: the preview shows an SNES game in it.
    var snesChosen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(ui.frame) { snesChosen = false }
    val snes = snesChosen && ui.frame == com.brumeh.pocketbolts.looks.Frames.Style.CONSOLE && snesInstalled(ui.cores)
    ScreenFrame(
        stringResource(R.string.step_looks),
        stringResource(R.string.looks_intro),
        stringResource(R.string.ui_hint_cycle),
        side = { PreviewBlock({ LooksPreview(ui, vm, snes) }, {
            Text(
                snesCaption(ui, snes) ?: (stringResource(R.string.looks_gb_detail) + if (ui.palette.perGame) " " + stringResource(R.string.looks_gb_per_game) else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }, {
            val blocked = gated(Need.RA_CFG, Need.FILES, Need.RETROARCH)
            if (!atEnd) ActionStatus(ui.busy, ui.progress, error, null, gated = blocked)
            AppButton(stringResource(R.string.looks_apply), { atEnd = false; vm.applyLooks() }, enabled = ui.busy == null && !blocked, primary = true)
            if (ui.looksApplied && !atEnd) ResultLine(stringResource(R.string.done_short), ui.busy, error)
        }) },
        end = { EndAction(stringResource(R.string.looks_apply), { atEnd = true; vm.applyLooks() }, ui, error, atEnd, stringResource(R.string.done_short).takeIf { ui.looksApplied }) },
    ) {
        item {
            Text(stringResource(R.string.looks_shape), style = MaterialTheme.typography.titleMedium)
            val aspects = com.brumeh.pocketbolts.looks.Aspect.entries
            val (pw, ph) = ui.panel
            val fit = com.brumeh.pocketbolts.looks.ScreenFit
            androidx.compose.foundation.layout.BoxWithConstraints {
                // Three side by side where each keeps 150 dp of text (the texts' measure; 16:9 panels), else one a row.
                val columns = if ((maxWidth - 16.dp) / 3 >= 182.dp) 3 else 1
                androidx.compose.foundation.layout.Box(Modifier.padding(top = 6.dp)) {
                    CardGrid(aspects, columns) { a, m ->
                        ChoiceTile(ui.aspect == a, { vm.setAspect(a) }, m) {
                            // A 4:3 game (SNES) on this panel's outline, as this choice draws it.
                            val sketch: @Composable (androidx.compose.ui.unit.Dp, Modifier) -> Unit = { w, sm ->
                                fit.placement("snes", a, pw, ph, ui.crop, vm.coreLib("snes"))?.let { ShapeSketch(ScreenShape(pw.toFloat() / ph, it), w, sm) }
                            }
                            val text: @Composable () -> Unit = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(a.label), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    if (a == com.brumeh.pocketbolts.looks.Aspect.FIT) StateTag(stringResource(R.string.systems_our_pick), StateKind.OUR_PICK)
                                }
                                Text(stringResource(a.detail), style = MaterialTheme.typography.bodySmall)
                            }
                            // Three a row: the sketch on top. One a row: on the left, so the tile is as tall as its text.
                            if (columns == 3) {
                                sketch(48.dp, Modifier.padding(bottom = 6.dp))
                                text()
                            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                sketch(40.dp, Modifier)
                                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) { text() }
                            }
                        }
                    }
                }
            }
            // One line, only when it says something about this screen.
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            val note = when {
                ui.aspect == com.brumeh.pocketbolts.looks.Aspect.SHARP && fit.sharpLeavesBorders(pw, ph, ui.crop) -> R.string.aspect_note_small to muted
                fit.nearTv(pw, ph) -> R.string.aspect_note_same to muted
                else -> R.string.aspect_note_bends to if (ui.aspect == com.brumeh.pocketbolts.looks.Aspect.STRETCHED) WarnColor else muted
            }
            if (note.second == WarnColor) WarnLine(stringResource(note.first), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            else Text(stringResource(note.first), style = MaterialTheme.typography.bodySmall, color = note.second, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.crop_overscan))
                    Text(stringResource(R.string.crop_overscan_detail), style = MaterialTheme.typography.bodySmall, color = muted)
                }
                androidx.compose.material3.Switch(ui.crop, vm::setCrop, Modifier.focusRing().label(stringResource(R.string.crop_overscan)))
            }
        }
        item { FrameSection(ui, vm) { snesChosen = it } }
        item {
            Text(stringResource(R.string.looks_gb), style = MaterialTheme.typography.titleMedium)
            val palettes = com.brumeh.pocketbolts.looks.GbPalette.entries
            val labels = palettes.map { stringResource(it.label) }
            androidx.compose.foundation.layout.BoxWithConstraints {
                val columns = tilesPerRow(maxWidth, labels, MaterialTheme.typography.bodySmall, 3)
                androidx.compose.foundation.layout.Box(Modifier.padding(top = 6.dp)) {
                    CardGrid(palettes.withIndex().toList(), columns) { (i, p), m ->
                        ChoiceTile(ui.palette == p, { vm.setPalette(p) }, m) {
                            Row(Modifier.padding(vertical = 2.dp)) {
                                p.preview.forEach { c -> Spacer(Modifier.size(12.dp, 22.dp).background(Color(c))) }
                            }
                            Text(labels[i], style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.looks_menu), style = MaterialTheme.typography.titleMedium)
            // 2x2 when four in a row would cut their names ("Materi…"); 146 dp holds the selected one's check too.
            val menus = com.brumeh.pocketbolts.looks.MenuDriver.entries
            androidx.compose.foundation.layout.BoxWithConstraints {
                val perRow = if ((maxWidth - com.brumeh.pocketbolts.ui.theme.Dimens.focusGap * (menus.size - 1)) / menus.size < 146.dp) 2 else menus.size
                FlowRow(Modifier.padding(top = 6.dp, bottom = com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), maxItemsInEachRow = perRow) {
                    menus.forEach { m -> AppChip(ui.menu == m, { vm.setMenu(m) }, m.label, Modifier.weight(1f)) }
                }
            }
            CycleRow(stringResource(R.string.looks_menu_colours).trimEnd(':', ' '), ui.menu.themes[ui.menuTheme.coerceIn(0, ui.menu.themes.lastIndex)], vm::nextMenuTheme)
        }
    }
}
