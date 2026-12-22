package com.brumeh.pocketbolts.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.focusable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brumeh.pocketbolts.BuildConfig
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.Screen
import com.brumeh.pocketbolts.device.DeviceCatalog
import com.brumeh.pocketbolts.device.DeviceReport

/** The dashboard's sections, in order (L1/R1 walk them). */
val SECTIONS = listOf(
    Screen.SETUP to R.string.nav_setup,
    Screen.EMULATORS to R.string.nav_emulators,
    Screen.CONTROLS to R.string.step_controls,
    Screen.SHADERS to R.string.nav_filters,
    Screen.LOOKS to R.string.step_looks,
    Screen.FOLDERS to R.string.step_folders,
    Screen.BIOS to R.string.step_bios,
    Screen.ACHIEVEMENTS to R.string.nav_achievements,
    Screen.BACKUP to R.string.nav_backup,
    Screen.ABOUT to R.string.nav_about,
)

/** Each section's rail icon, in [SECTIONS] order. */
private val ICONS = mapOf(
    Screen.SETUP to androidx.compose.material.icons.Icons.Rounded.Home,
    Screen.EMULATORS to androidx.compose.material.icons.Icons.Rounded.Apps,
    Screen.CONTROLS to androidx.compose.material.icons.Icons.Rounded.SportsEsports,
    Screen.SHADERS to androidx.compose.material.icons.Icons.Rounded.Tv,
    Screen.LOOKS to androidx.compose.material.icons.Icons.Rounded.Palette,
    Screen.FOLDERS to androidx.compose.material.icons.Icons.Rounded.Folder,
    Screen.BIOS to androidx.compose.material.icons.Icons.Rounded.Memory,
    Screen.ACHIEVEMENTS to androidx.compose.material.icons.Icons.Rounded.EmojiEvents,
    Screen.BACKUP to androidx.compose.material.icons.Icons.Rounded.Backup,
    Screen.ABOUT to androidx.compose.material.icons.Icons.Rounded.Info,
)

/**
 * Landscape screens: a 64 dp icon rail. While it has focus it widens over the page with the
 * section names (the page never reflows; the caller dims it). Focus entering the rail lands on the
 * open section; A opens a section and sends focus into its page, which closes the rail.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SectionRail(selected: Screen, expanded: Boolean, onSelect: (Screen) -> Unit, modifier: Modifier = Modifier, dots: Set<Screen> = emptySet()) {
    val requesters = androidx.compose.runtime.remember { SECTIONS.associate { it.first to androidx.compose.ui.focus.FocusRequester() } }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var chosen by androidx.compose.runtime.remember { mutableStateOf(false) }
    // Read at once, not at the next recomposition: the new page may take focus itself first.
    val railFocused = androidx.compose.runtime.remember { booleanArrayOf(false) }
    val open by androidx.compose.runtime.rememberUpdatedState(expanded)
    val width by androidx.compose.animation.core.animateDpAsState(
        if (expanded) 204.dp else 64.dp, androidx.compose.animation.core.tween(if (expanded) 160 else 120), label = "rail",
    )
    androidx.compose.runtime.LaunchedEffect(selected) {
        // Chosen here: once the new page is laid out, focus moves into it. L1/R1 while the rail
        // has focus: the ring follows the open section.
        if (chosen) {
            chosen = false
            // A page may have nothing to focus yet (BIOS while it looks for files, Achievements while
            // it loads): try for about a second, then let go of the rail so the next press enters the page.
            repeat(60) {
                androidx.compose.runtime.withFrameNanos { }
                // Gone from the rail already (the page focused its own control): a move Right would
                // go from that control to its neighbour.
                if (!open || !railFocused[0] || focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)) return@LaunchedEffect
            }
            if (railFocused[0]) focus.clearFocus()
        } else if (expanded) runCatching { requesters.getValue(selected).requestFocus() }
    }
    // The rail fits its height: 42 dp items, shrinking to 36 dp (padding 12 → 8 dp) on short screens
    // so the last section is never cut at rest; under that it scrolls.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxHeight()) {
    val gaps = 2.dp * (SECTIONS.size - 1)
    val pad = if ((maxHeight - 24.dp - gaps) / SECTIONS.size >= 42.dp) 12.dp else 8.dp
    val item = ((maxHeight - pad * 2 - gaps) / SECTIONS.size).coerceIn(36.dp, 42.dp)
    Column(
        Modifier.fillMaxHeight().width(width)
            .onFocusChanged { railFocused[0] = it.hasFocus }
            .background(if (expanded) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
            // Only a D-pad move enters the rail (onto the open section); the window's first focus
            // goes to the page instead, so the rail does not open by itself.
            .focusProperties { enter = { dir -> if (dir == androidx.compose.ui.focus.FocusDirection.Left) requesters.getValue(selected) else androidx.compose.ui.focus.FocusRequester.Cancel } }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = pad),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SECTIONS.forEach { (screen, label) ->
            val on = screen == selected
            val tint = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                Modifier
                    .focusRing(12, inset = true)
                    .focusRequester(requesters.getValue(screen))
                    .fillMaxWidth()
                    .height(item)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                    // The ring alone marks focus: a violet focus fill would hide violet text.
                    .clickable(androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
                        chosen = true
                        if (screen == selected) focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) else onSelect(screen)
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Box {
                    androidx.compose.material3.Icon(ICONS.getValue(screen), contentDescription = stringResource(label), tint = tint, modifier = Modifier.size(24.dp))
                    // Something newer to install there (Emulators' Updates).
                    if (screen in dots) com.brumeh.pocketbolts.emulators.NewerDot(Modifier.align(Alignment.TopEnd))
                }
                if (width > 120.dp) {
                    androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
                }
            }
        }
    }
    }
}

/** Portrait and vertical screens: the sections as a row of tabs on top. */
@Composable
fun SectionTabs(selected: Screen, onSelect: (Screen) -> Unit, dots: Set<Screen> = emptySet()) {
    // When the section changes (L1/R1, or a card's Open), focus follows it, so the ring never stays
    // on the section left behind. Not on the first frame: nothing has moved yet.
    val requesters = androidx.compose.runtime.remember { SECTIONS.associate { it.first to androidx.compose.ui.focus.FocusRequester() } }
    val moved = androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(selected) {
        if (moved.value) runCatching { requesters.getValue(selected).requestFocus() }
        moved.value = true
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SECTIONS.forEach { (screen, label) ->
            val on = screen == selected
            Text(
                stringResource(label) + if (screen in dots) " •" else "",
                style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    // The inset ring, as on the rail: the tabs sit 4 dp apart.
                    .focusRing(12, inset = true)
                    .focusRequester(requesters.getValue(screen))
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                    .clickable(androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { onSelect(screen) }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = 14.dp),
            )
        }
    }
}

/**
 * The other Pocket Hardware apps, each a button to its GitHub page. Without an app to open the links
 * the buttons go and the panel is a text focus stop, so the D-pad still reaches it. Plain texts and
 * buttons: About's row measures intrinsic sizes, which a subcomposing layout cannot answer.
 */
@Composable
private fun FamilyPanel(modifier: Modifier) {
    val context = LocalContext.current
    val browser = androidx.compose.runtime.remember { com.brumeh.pocketbolts.device.DeviceReport.canOpenIssue(context) }
    val content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        Text(stringResource(R.string.about_family), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.about_family_detail), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (browser) for ((name, repo) in SIBLINGS) AppButton(name, {
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/$repo"))) }
        }, Modifier.fillMaxWidth())
    }
    if (browser) Panel(modifier, content = content) else Panel(modifier.focusRing(16).focusable(), content = content)
}

private val SIBLINGS = listOf("Pocket Nuts" to "BruhMeh/pocket-nuts", "Pocket Hinge" to "BruhMeh/pocket-hinge")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val known = androidx.compose.runtime.remember { runCatching { DeviceCatalog.thisDevice(context) }.getOrNull() }
    // Arrival focuses Report on GitHub, and the theme's focus scroll keeps a margin under it: with longer
    // texts on a small screen that pulled the slogan under the title. Until the first key on the page, a
    // control already at least partly in view does not scroll the page, so it opens at its top.
    val arriving = androidx.compose.runtime.remember { booleanArrayOf(true) }
    val margins = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val spec = androidx.compose.runtime.remember(margins) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                if (arriving[0] && offset < containerSize) 0f else margins.calculateScrollDistance(offset, size, containerSize)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec) {
    ScreenFrame(
        stringResource(R.string.app_name) + " ${BuildConfig.VERSION_NAME}",
        // The slogan and the intro are the page's first items below: they scroll with it.
        null,
        stringResource(R.string.hint_bar),
        top = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppMark(40.dp)
                Text(stringResource(R.string.app_name) + " ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
        },
        modifier = Modifier.onPreviewKeyEvent { arriving[0] = false; false },
    ) {
        item { Text(stringResource(R.string.about_slogan), style = MaterialTheme.typography.titleMedium, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = MaterialTheme.colorScheme.primary) }
        item { Text(stringResource(R.string.about_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap), maxItemsInEachRow = 2) {
                // First: it holds the page entry, so one column opens unscrolled, with the slogan in view.
                Panel(Modifier.widthIn(min = 280.dp).weight(1f)) {
                    Text(stringResource(R.string.step_report), style = MaterialTheme.typography.titleMedium)
                    Text(
                        (known?.let { stringResource(R.string.about_this_device, it.name) + " " } ?: "") +
                            stringResource(if (known != null) R.string.report_detail_known else R.string.report_detail_unknown),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ReportShare(primary = true)
                }
                UpdatePanel(Modifier.widthIn(min = 280.dp).weight(1f))
                // Third of five, two a row: the licences, the longest, take the last row alone.
                FamilyPanel(Modifier.widthIn(min = 280.dp).weight(1f))
                // Text only, but a focus stop each: the D-pad reaches them, and the page scrolls to them.
                Panel(Modifier.widthIn(min = 280.dp).weight(1f).focusRing(16).focusable()) {
                    Text(stringResource(R.string.about_made_with), style = MaterialTheme.typography.titleMedium)
                    listOf(
                        stringResource(R.string.credit_libretro),
                        stringResource(R.string.credit_rc),
                        stringResource(R.string.credit_sameboy),
                        stringResource(R.string.credit_game_names),
                        stringResource(R.string.credit_shizuku),
                        stringResource(R.string.credit_previews),
                        stringResource(R.string.credit_homebrew, InstallCover.credits),
                        stringResource(R.string.credit_fonts),
                    ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                Panel(Modifier.widthIn(min = 280.dp).weight(1f).focusRing(16).focusable()) {
                    Text(stringResource(R.string.about_licences), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.about_unofficial), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.about_licence_app), style = MaterialTheme.typography.bodySmall)
                    Text(THIRD_PARTY.joinToString(" · ") { (name, licence) -> "$name: $licence" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.about_licence_downloaded), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    }
}
