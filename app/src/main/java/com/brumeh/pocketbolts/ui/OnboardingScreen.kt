@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.brumeh.pocketbolts.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.shell.ShizukuSetupState
import com.brumeh.pocketbolts.shell.ShizukuState
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor
import kotlinx.coroutines.delay

private enum class Step { WELCOME, ACCESS, READY }

/** First launch until Ready is reached (or Access skipped) once. */
fun onboardingDone(context: Context) = context.getSharedPreferences(PREFS, 0).getBoolean(KEY_DONE, false)

private const val PREFS = "ui"
private const val KEY_STEP = "onboarding_step"
private const val KEY_DONE = "onboarding_done"

/**
 * First run, kept simple for people new to all this, the same flow as Pocket Nuts: which device it
 * is, system access (Shizuku one step at a time, each one detected on its own), then the next step.
 * [accessOnly]: opened from Setup's first row, it shows only Access and returns there when done.
 */
@Composable
fun OnboardingScreen(vm: SetupViewModel, accessOnly: Boolean, onRecommended: () -> Unit, onDone: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // On disk: low-memory handhelds kill the app while the user is in Settings or Shizuku.
    val prefs = remember { context.getSharedPreferences(PREFS, 0) }
    var step by remember { mutableStateOf(if (accessOnly) Step.ACCESS else Step.entries.getOrElse(prefs.getInt(KEY_STEP, 0)) { Step.WELCOME }) }
    NewPage(step)
    LaunchedEffect(step) {
        if (accessOnly) return@LaunchedEffect
        prefs.edit {
            putInt(KEY_STEP, step.ordinal)
            if (step == Step.READY) putBoolean(KEY_DONE, true)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshAccess() }
    val finish = { prefs.edit { putBoolean(KEY_DONE, true) }; onDone() }
    // B goes back one step; on Welcome it leaves the app, as Setup does.
    BackHandler(accessOnly || step != Step.WELCOME) {
        when {
            accessOnly -> onDone()
            step == Step.ACCESS -> step = Step.WELCOME
            else -> step = Step.ACCESS
        }
    }
    Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 12.dp)) {
        // Measured outside the scroll, where the height is the page's: two columns from
        // width ≥ 0.85 × height (PAM, DMG, VERT, Pocket S), stacked below that.
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= maxHeight * 0.85f
            // The bottom 12 dp hold a last button's focus ring, which the page's edge would cut. On Welcome they come from the
            // empty margins, 4 dp over the page and 8 dp over the hint bar, so a tall page scrolls no further for them.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // With the content, above the title: only the hint bar stays fixed.
                if (!accessOnly) StepDots(step.ordinal)
                when (step) {
                    Step.WELCOME -> Welcome(wide) { step = Step.ACCESS }
                    Step.ACCESS -> Access(vm, ui.access, wide) { if (accessOnly) onDone() else step = Step.READY }
                    Step.READY -> Ready(ui.access, onRecommended = { onRecommended(); finish() }, onManual = { vm.chooseManually(); finish() }, onSetup = finish)
                }
            }
        }
        // The other steps go on below the button: their text keeps its distance from the hints.
        HintBar(stringResource(R.string.ob_hint), Modifier.padding(top = if (step == Step.WELCOME) 0.dp else 8.dp))
    }
}

@Composable
private fun StepDots(current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            Box(
                Modifier.height(8.dp).width(if (i == current) 24.dp else 8.dp)
                    .background(if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            )
        }
    }
}

/** [left] beside [right] when [wide]; stacked otherwise, or dropped when [keepLeft] is false. */
@Composable
private fun TwoPanes(wide: Boolean, start: androidx.compose.ui.unit.Dp, keepLeft: Boolean, left: @Composable () -> Unit, right: @Composable () -> Unit) {
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(start)) { left() }
            Box(Modifier.weight(1f)) { right() }
        }
    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (keepLeft) left()
        right()
    }
}

@Composable
private fun Welcome(wide: Boolean, onNext: () -> Unit) {
    val context = LocalContext.current
    val profile = remember { runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(context) }.getOrNull() }
    val go = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { go.requestFocus() } }
    TwoPanes(
        wide, 250.dp, keepLeft = true,
        left = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.brumeh.pocketbolts.controls.GamepadDrawing(
                    null, emptySet(), (profile?.sticks ?: 2) >= 1, (profile?.sticks ?: 2) >= 2, profile?.form, Offset.Zero, Offset.Zero,
                    Modifier.fillMaxWidth().height(150.dp),
                )
                Text(stringResource(if (profile != null) R.string.ob_found else R.string.ob_not_listed).uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(profile?.name ?: android.os.Build.MODEL, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.background((if (profile != null) OkColor else WarnColor).copy(alpha = 0.14f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (profile != null) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = if (profile != null) OkColor else WarnColor, modifier = Modifier.size(16.dp))
                    Text(stringResource(if (profile != null) R.string.ob_recognized else R.string.ob_generic), color = if (profile != null) OkColor else WarnColor, style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.ob_can_do), style = MaterialTheme.typography.titleMedium)
            listOf(
                R.string.ob_f_ra to R.string.ob_f_ra_sub,
                R.string.ob_f_emu to R.string.ob_f_emu_sub,
                R.string.ob_f_controls to R.string.ob_f_controls_sub,
            ).forEach { (t, sub) ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 4.dp).size(12.dp).background(OkColor, CircleShape))
                    Column {
                        Text(stringResource(t), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (profile == null) {
                Panel {
                    Text(stringResource(R.string.step_report), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.report_detail_unknown), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ReportShare()
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AppButton(stringResource(R.string.ob_continue), onNext, Modifier.focusRequester(go), primary = true)
            }
        }
    }
}

@Composable
private fun Access(vm: SetupViewModel, b: com.brumeh.pocketbolts.shell.BackendsStatus, wide: Boolean, onDone: () -> Unit) {
    // Root or a ready Shizuku: nothing to set up.
    LaunchedEffect(b.checked, b.hasShell) { if (b.checked && b.hasShell) onDone() }
    val context = LocalContext.current
    val setup by vm.shizukuSetup.collectAsStateWithLifecycle()
    // The Settings switches and Shizuku change outside the app: look again every second and a half.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            vm.refreshAccess()
            tick++
        }
    }
    val developer = remember(tick) { globalOn(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) }
    val wireless = remember(tick) { globalOn(context, "adb_wifi_enabled") }
    val installed = b.shizuku != ShizukuState.NOT_INSTALLED
    val running = b.shizuku == ShizukuState.NO_PERMISSION || b.shizuku == ShizukuState.READY
    // A later state proves the earlier ones (Shizuku running ⇒ debugging was on).
    val done = listOf(installed, developer || running, wireless || running, running, b.shizuku == ShizukuState.READY)
    val current = done.indexOfFirst { !it }.takeIf { it >= 0 } ?: done.lastIndex
    val busy = setup is ShizukuSetupState.Downloading || setup is ShizukuSetupState.Installing
    val action = remember { FocusRequester() }
    val skip = remember { FocusRequester() }
    // A step done by itself (Shizuku installed, debugging on) moves focus to the next step's action: a new page.
    NewPage(current)
    // Focus on the step's action; while it is disabled (installing), on Skip.
    LaunchedEffect(current, busy) { runCatching { if (busy && current == 0) skip.requestFocus() else action.requestFocus() } }

    Text(stringResource(R.string.ob_access_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 520) {
        Text(stringResource(R.string.ob_access_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!b.checked) {
        CircularProgressIndicator()
        return
    }
    val titles = listOf(R.string.ob_s1_title, R.string.ob_s2_title, R.string.ob_s3_title, R.string.ob_s4_title, R.string.ob_s5_title)
    val hows = listOf(R.string.ob_s1_how, R.string.ob_s2_how, R.string.ob_s3_how, R.string.ob_s4_how, R.string.ob_s5_how)
    val dos = listOf(R.string.ob_s1_do, R.string.ob_s2_do, R.string.ob_s3_do, R.string.ob_s4_do, R.string.ob_s5_do)
    // Narrow screens drop the list: "Step n of 5" carries the position.
    TwoPanes(
        wide, 200.dp, keepLeft = false,
        left = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { titles.forEachIndexed { i, t -> StepRow(i + 1, stringResource(t), done[i], i == current) } } },
    ) {
        Panel {
            Text(stringResource(R.string.ob_step_of, current + 1, titles.size).uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(titles[current]), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(hows[current]), style = MaterialTheme.typography.bodyMedium)
            // A failed install comes back to its button: whole, with as much of the reason above it as the page holds.
            val room = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 80).dp
            Column(Modifier.focusBand(room, partly = true), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.gap)) {
                if (current == 0) InstallProgress(setup)
                ButtonGroup(listOf(stringResource(dos[current]), stringResource(R.string.ob_skip))) {
                    AppButton(
                        stringResource(dos[current]),
                        {
                            when (current) {
                                0 -> vm.installShizuku()
                                1 -> open(context, Settings.ACTION_DEVICE_INFO_SETTINGS)
                                2 -> open(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                3 -> vm.openShizuku()
                                else -> vm.requestShizukuPermission()
                            }
                        },
                        Modifier.weight(1f).focusRequester(action),
                        primary = true,
                        enabled = !(current == 0 && busy),
                    )
                    AppButton(stringResource(R.string.ob_skip), onDone, Modifier.weight(1f).focusRequester(skip))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.ob_checking), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    // A D-pad stop: under the hints on small screens, Down scrolls it into view.
    Text(stringResource(R.string.ob_root_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.textStop())
    RootCard(vm, b)
}

/**
 * AYANEO/Konkr models where AYANEO's Root Script can start Shizuku as root (devices.json
 * `rootScript`): what root adds here is writing the settings emulators keep to themselves.
 * Hidden where it would not work (SELinux Enforcing) or where root is already there.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RootCard(vm: SetupViewModel, b: com.brumeh.pocketbolts.shell.BackendsStatus) {
    val context = LocalContext.current
    val profile = remember { runCatching { com.brumeh.pocketbolts.device.DeviceCatalog.thisDevice(context) }.getOrNull() }
    if (profile?.rootScript != true || b.hasRoot) return
    var saved by remember { mutableStateOf<String?>(null) }
    val card = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    // After saving, the card (steps and button) comes into view; the button stays, with focus.
    LaunchedEffect(saved) { if (saved != null) card.bringIntoView() }
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(card)
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.large).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.ob_rootsz_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ob_rootsz_sub), style = MaterialTheme.typography.bodySmall)
        // The state line before the action, so it is never under the hint bar.
        saved?.let { Text(stringResource(R.string.ob_rootsz_steps, it), style = MaterialTheme.typography.bodyMedium) }
        if (b.shizuku == ShizukuState.NOT_INSTALLED) WarnLine(stringResource(R.string.ob_rootsz_need), style = MaterialTheme.typography.bodySmall)
        AppButton(
            stringResource(if (saved == null) R.string.ob_rootsz_save else R.string.ob_rootsz_again),
            { saved = vm.saveRootStarter() ?: saved },
            enabled = b.shizuku != ShizukuState.NOT_INSTALLED,
        )
    }
}

@Composable
private fun InstallProgress(setup: ShizukuSetupState) {
    when (setup) {
        is ShizukuSetupState.Downloading -> {
            val p = setup.progress
            if (p != null) {
                Text(stringResource(R.string.ob_downloading, (p * 100).toInt()), style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ShizukuSetupState.Installing -> Text(stringResource(R.string.ob_installing), style = MaterialTheme.typography.bodySmall)
        ShizukuSetupState.WaitingForUser -> Text(stringResource(R.string.ob_waiting_user), style = MaterialTheme.typography.bodySmall)
        // No internet gets Nuts' longer hint (an APK at hand also works).
        is ShizukuSetupState.Failed -> ErrorNote(setup.failure.let { if (it.title == R.string.err_offline) it.copy(hint = R.string.ob_s1_offline_hint) else it })
        else -> Unit
    }
}

/** A step of the list: status only, not focusable (a ring means focus). */
@Composable
private fun StepRow(n: Int, title: String, done: Boolean, current: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(26.dp).background(
                when {
                    done -> OkColor.copy(alpha = 0.18f)
                    current -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Filled.Check, null, tint = OkColor, modifier = Modifier.size(16.dp))
            else Text("$n", style = MaterialTheme.typography.labelLarge, color = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
            color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Ready(b: com.brumeh.pocketbolts.shell.BackendsStatus, onRecommended: () -> Unit, onManual: () -> Unit, onSetup: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val ok = b.hasShell
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(
            if (ok) Icons.Filled.Check else Icons.Filled.Warning, null,
            tint = if (ok) OkColor else WarnColor,
            modifier = Modifier.size(48.dp).background((if (ok) OkColor else WarnColor).copy(alpha = 0.16f), CircleShape).padding(12.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(if (ok) R.string.ob_ready_title else R.string.ob_limited_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(
                    when {
                        b.hasRoot -> R.string.ob_ready_root
                        ok -> R.string.ob_ready_shizuku
                        else -> R.string.ob_limited_sub
                    },
                ),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (ok) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.large).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.ob_next_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ob_next_sub), style = MaterialTheme.typography.bodyMedium)
            ButtonGroup(listOf(stringResource(R.string.ob_everything), stringResource(R.string.ob_each_part))) {
                AppButton(stringResource(R.string.ob_everything), onRecommended, Modifier.weight(1f).focusRequester(first), primary = true)
                AppButton(stringResource(R.string.ob_each_part), onManual, Modifier.weight(1f))
            }
        }
        Text(stringResource(R.string.ob_later), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        AppButton(stringResource(R.string.ob_go_setup), onSetup, Modifier.focusRequester(first), primary = true)
    }
}

private fun globalOn(context: Context, name: String) =
    runCatching { Settings.Global.getInt(context.contentResolver, name, 0) == 1 }.getOrDefault(false)

private fun open(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
