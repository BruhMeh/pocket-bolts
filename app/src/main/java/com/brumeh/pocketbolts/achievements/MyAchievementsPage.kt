package com.brumeh.pocketbolts.achievements

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.brumeh.pocketbolts.ui.takeFocus
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.ErrorNote
import com.brumeh.pocketbolts.ui.HintBar
import com.brumeh.pocketbolts.ui.dpadScroll
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.pane
import com.brumeh.pocketbolts.ui.theme.Dimens
import com.brumeh.pocketbolts.ui.theme.OkColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One line of the games list: a heading (section or system), a game, or the fold button of Not started. */
private sealed class Line(val key: String) {
    class Heading(key: String, val text: String, val count: Int?, val done: Boolean = false, val small: Boolean = false) : Line(key)
    class Game(val game: MyGame) : Line("g" + game.game.ID)
    class Fold(val open: Boolean) : Line("fold")
}

/**
 * My achievements: the games in sections (In progress, Completed, Not started folded by system),
 * and one game's achievements beside them from a 700 dp content width, else on a page of its own.
 * L2/R2 jump between headings.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MyAchievementsPage(vm: AchievementsViewModel, ui: AchievementsUi) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= 700.dp
            val small = maxHeight < 520.dp
            val onPage = !wide && ui.page == AchPage.GAME
            Column(Modifier.fillMaxSize()) {
                Text(
                    if (onPage) ui.open?.game?.Title.orEmpty() else stringResource(R.string.ach_my_achievements),
                    style = if (small) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val tiles = remember { mutableMapOf<String, FocusRequester>() }
                val paneEnter = com.brumeh.pocketbolts.ui.rememberHeldFocus()
                // Wide, B in the game's pane goes back to its row first; a second B leaves the list.
                var paneFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
                androidx.activity.compose.BackHandler {
                    val row = ui.open?.let { tiles["g" + it.game.ID] }
                    when {
                        // A row that can't take the focus: B leaves the list, as before.
                        wide && paneFocused && row != null && row.takeFocus() -> Unit
                        !wide && ui.page == AchPage.GAME -> vm.closeGame()
                        else -> vm.closeList()
                    }
                }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                Row(Modifier.weight(1f).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!onPage) GameList(vm, ui, wide, tiles, if (wide) Modifier.width(260.dp).fillMaxHeight().pane() else Modifier.fillMaxSize()) { g ->
                        if (wide) {
                            vm.openGame(g)
                            scope.launch { paneEnter.take() }
                        } else vm.openGame(g, page = true)
                    }
                    if (wide || onPage) {
                        // Left goes back to the game's tile; Up and Down stay in the pane.
                        val paneModifier = Modifier.weight(1f).fillMaxHeight().focusProperties {
                            enter = { paneEnter.requester }
                            exit = { d ->
                                when (d) {
                                    FocusDirection.Up, FocusDirection.Down -> FocusRequester.Cancel
                                    FocusDirection.Left -> ui.open?.let { tiles["g" + it.game.ID] } ?: FocusRequester.Default
                                    else -> FocusRequester.Default
                                }
                            }
                        }.focusGroup().onFocusChanged { paneFocused = it.hasFocus }
                        GamePane(vm, ui, showTitle = wide, takeFocus = onPage, paneEnter, paneModifier)
                    }
                }
            }
        }
        HintBar(stringResource(if (ui.page == AchPage.GAME) R.string.ui_hint_back else R.string.ui_hint_open_jump), Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun GameList(vm: AchievementsViewModel, ui: AchievementsUi, wide: Boolean, tiles: MutableMap<String, FocusRequester>, modifier: Modifier, onOpen: (MyGame) -> Unit) {
    val sections = remember(ui.myGames) { RaMatch.sections(ui.myGames.orEmpty()) }
    val inProgress = stringResource(R.string.ach_in_progress)
    val completed = stringResource(R.string.ach_completed)
    val notStarted = stringResource(R.string.ach_not_started)
    val lines = remember(sections, ui.showNotStarted, inProgress) {
        buildList {
            if (sections.inProgress.isNotEmpty()) {
                add(Line.Heading("h_progress", inProgress, sections.inProgress.size))
                sections.inProgress.forEach { add(Line.Game(it)) }
            }
            if (sections.completed.isNotEmpty()) {
                add(Line.Heading("h_completed", completed, sections.completed.size, done = true))
                sections.completed.forEach { add(Line.Game(it)) }
            }
            if (sections.notStarted.isNotEmpty()) {
                add(Line.Heading("h_not_started", notStarted, sections.notStarted.values.sumOf { it.size }))
                add(Line.Fold(ui.showNotStarted))
                if (ui.showNotStarted) sections.notStarted.forEach { (console, games) ->
                    add(Line.Heading("s_$console", console, null, small = true))
                    games.forEach { add(Line.Game(it)) }
                }
            }
        }
    }
    val state = rememberLazyListState()
    // Lines before the first list line: the progress notes.
    val top = (if (ui.updating) 1 else 0) + (if (ui.progressError != null) 1 else 0)
    var focused by remember { mutableStateOf(-1) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun focusLine(i: Int) = scope.launch {
        // The heading right above comes into view with the line; the first one, with the notes over the list.
        val anchor = scrollAnchor(lines.map { it is Line.Heading }, i)
        state.scrollToItem(if (anchor == 0) 0 else top + anchor)
        withFrameNanos { }
        runCatching { tiles[lines[i].key]?.requestFocus() }
    }
    // First focus: the game opened last (a return visit, or back from its page), else the first game.
    LaunchedEffect(Unit) {
        val i = lines.indexOfFirst { it is Line.Game && it.game.game.ID == ui.open?.game?.ID }.takeIf { it >= 0 }
            ?: lines.indexOfFirst { it is Line.Game || it is Line.Fold }
        if (i >= 0) focusLine(i)
    }
    // L2/R2: to the next or previous heading's first line.
    fun jump(forward: Boolean) {
        val heads = lines.indices.filter { lines[it] is Line.Heading }
        val here = lines.indices.lastOrNull { it <= focused && lines[it] is Line.Heading } ?: -1
        val to = if (forward) heads.firstOrNull { it > focused } else heads.lastOrNull { it < here } ?: here.takeIf { it >= 0 }
        val target = to?.let { h -> (h + 1 until lines.size).firstOrNull { lines[it] !is Line.Heading } } ?: return
        focusLine(target)
    }
    LazyColumn(
        modifier.dpadScroll(state).onPreviewKeyEvent { e ->
            val forward = when (e.key) { Key.ButtonR2 -> true; Key.ButtonL2 -> false; else -> return@onPreviewKeyEvent false }
            if (e.type == KeyEventType.KeyDown) jump(forward)
            true
        },
        state = state, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(Dimens.focusGap),
    ) {
        if (ui.updating) item("updating") { Text(stringResource(R.string.ach_updating), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        ui.progressError?.let { f ->
            item("progress_error") {
                Column {
                    ErrorNote(f)
                    Text(stringResource(R.string.ach_progress_old), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        lines.forEachIndexed { i, line ->
            item(line.key) {
                val req = remember { FocusRequester() }
                androidx.compose.runtime.DisposableEffect(line.key) { tiles[line.key] = req; onDispose { tiles.remove(line.key) } }
                val m = Modifier.focusRequester(req).onFocusChanged { if (it.isFocused) focused = i }
                when (line) {
                    is Line.Heading -> Heading(line)
                    is Line.Fold -> AppButton(stringResource(if (line.open) R.string.ach_hide_them else R.string.ach_show_them), vm::toggleNotStarted, m)
                    is Line.Game -> GameTile(line.game, ui.open?.game?.ID == line.game.game.ID && wide, wide, m, { vm.openGame(line.game) }) { onOpen(line.game) }
                }
            }
        }
    }
}

/** The line to scroll to so line [i] shows with its heading: the heading right above it, else the line itself. */
internal fun scrollAnchor(isHeading: List<Boolean>, i: Int): Int = if (i > 0 && isHeading[i - 1]) i - 1 else i

@Composable
private fun Heading(h: Line.Heading) {
    Row(Modifier.padding(top = if (h.small) 2.dp else 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(h.text, style = if (h.small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall, color = if (h.small) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        h.count?.let { n ->
            val c = if (h.done) OkColor else MaterialTheme.colorScheme.onSurfaceVariant
            Text(n.toString(), Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = c)
        }
    }
}

/** A game: icon, title on one line, progress bar and "37 of 43". On wide screens the pane follows focus after a short rest. */
@Composable
private fun GameTile(g: MyGame, shown: Boolean, wide: Boolean, modifier: Modifier, onRest: () -> Unit, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Holding Down through fifty games asks for none of them: only where focus rests.
    LaunchedEffect(focused) { if (focused && wide) { delay(300); onRest() } }
    Row(
        modifier.onFocusChanged { focused = it.isFocused }.fillMaxWidth().heightIn(min = 64.dp).focusRing(12).clip(MaterialTheme.shapes.small)
            .background(if (shown) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onOpen).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(RaWebApi.icon(g.game.ImageIcon), Modifier.size(48.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(g.game.Title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { g.awarded / maxOf(1, g.total).toFloat() }, Modifier.weight(1f), color = if (g.completed) OkColor else MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ach_count, g.awarded, g.total), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** One game's header, then Locked (set order) and Unlocked (newest first); rows take focus, read-only. */
@Composable
private fun GamePane(vm: AchievementsViewModel, ui: AchievementsUi, showTitle: Boolean, takeFocus: Boolean, enter: com.brumeh.pocketbolts.ui.HeldFocus, modifier: Modifier) {
    val open = ui.open ?: return
    // The progress just read, if it came after the game was opened.
    val g = ui.myGames?.firstOrNull { it.game.ID == open.game.ID } ?: open
    val list = ui.achievements
    val (unlocked, locked) = RaMatch.unlockedFirst(list.orEmpty())
    val state: LazyListState = rememberLazyListState()
    LaunchedEffect(open.game.ID) { state.scrollToItem(0) }
    // Its own page: focus on the first locked achievement (or Try again) once there is one.
    LaunchedEffect(takeFocus, list, ui.gameError) {
        if (takeFocus && (list?.isNotEmpty() == true || ui.gameError != null)) { enter.take() }
    }
    LazyColumn(modifier.dpadScroll(state), state = state, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(Dimens.focusGap)) {
        item("header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RemoteImage(RaWebApi.icon(g.game.ImageIcon), Modifier.size(64.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (showTitle) Text(g.game.Title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(g.game.ConsoleName + " · " + stringResource(R.string.ach_progress, g.awarded, g.total, g.awardedHardcore), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { g.awarded / maxOf(1, g.total).toFloat() }, Modifier.fillMaxWidth(), color = if (g.completed) OkColor else MaterialTheme.colorScheme.primary)
                    if (!list.isNullOrEmpty()) Text(
                        stringResource(R.string.ach_points, unlocked.sumOf { it.Points }, list.sumOf { it.Points }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val error = ui.gameError
        when {
            error != null -> item("error") {
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                    ErrorNote(error)
                    AppButton(stringResource(R.string.ach_try_again), vm::retryGame, enter.modifier)
                }
            }
            list == null -> item("loading") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.ach_loading), style = MaterialTheme.typography.bodySmall)
                }
            }
            list.isEmpty() -> item("empty") { Text(stringResource(R.string.ach_set_empty)) }
            else -> {
                // Focus enters on the first row, at the top of the list.
                val first = (unlocked + locked).first().ID
                if (unlocked.isNotEmpty()) {
                    item("h_unlocked") { Text(stringResource(R.string.ach_unlocked), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
                    unlocked.forEach { a -> item("a" + a.ID) { AchievementRow(a, if (a.ID == first) enter.modifier else Modifier) } }
                }
                if (locked.isNotEmpty()) {
                    item("h_locked") { Text(stringResource(R.string.ach_locked), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
                    locked.forEach { a -> item("a" + a.ID) { AchievementRow(a, if (a.ID == first) enter.modifier else Modifier) } }
                }
            }
        }
    }
}

@Composable
private fun AchievementRow(a: RaAchievement, modifier: Modifier) {
    val earned = a.DateEarned != null
    Row(
        modifier.fillMaxWidth().focusRing(12).focusable().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(RaWebApi.badge(a.BadgeName, earned), Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${a.Title} · ${a.Points}", style = MaterialTheme.typography.titleSmall)
            Text(a.Description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (earned) Text(
                stringResource(if (a.DateEarnedHardcore != null) R.string.ach_earned_hardcore else R.string.ach_earned, (a.DateEarnedHardcore ?: a.DateEarned!!).take(10)),
                style = MaterialTheme.typography.bodySmall, color = OkColor,
            )
        }
    }
}
