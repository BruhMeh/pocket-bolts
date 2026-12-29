package com.brumeh.pocketbolts.achievements

import com.brumeh.pocketbolts.ui.label
import com.brumeh.pocketbolts.ui.textStop
import com.brumeh.pocketbolts.ui.WarnLine
import com.brumeh.pocketbolts.ui.AppButton
import com.brumeh.pocketbolts.ui.AppChip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brumeh.pocketbolts.R
import androidx.compose.foundation.relocation.bringIntoViewRequester
import com.brumeh.pocketbolts.ui.ActionStatus
import com.brumeh.pocketbolts.ui.Busy
import com.brumeh.pocketbolts.ui.Panel
import com.brumeh.pocketbolts.ui.ScreenFrame
import com.brumeh.pocketbolts.ui.focusRing
import com.brumeh.pocketbolts.ui.keepsFocus
import com.brumeh.pocketbolts.ui.theme.OkColor
import com.brumeh.pocketbolts.ui.theme.WarnColor

/** Sign in once; achievements go on in RetroArch and every standalone that takes the token. */
@Composable
fun AchievementsScreen(vm: AchievementsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    // Leaving the section (L1/R1, the rail): coming back shows the main screen.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.closeList() } }
    // Back from My achievements: focus lands on its button again.
    var fromList by androidx.compose.runtime.remember { mutableStateOf(false) }
    val myButton = com.brumeh.pocketbolts.ui.rememberHeldFocus()
    com.brumeh.pocketbolts.ui.NewPage(ui.page != AchPage.MAIN && ui.login != null && !ui.expired)
    if (ui.page != AchPage.MAIN && ui.login != null && !ui.expired) {
        fromList = true
        MyAchievementsPage(vm, ui)
        return
    }
    LaunchedEffect(Unit) {
        if (fromList) {
            fromList = false
            myButton.take()
        }
    }
    ScreenFrame(stringResource(R.string.nav_achievements), stringResource(R.string.ach_intro), stringResource(R.string.hint_bar)) {
        item {
            Panel {
                val login = ui.login
                if (login == null || ui.expired) {
                    if (ui.expired) WarnLine(stringResource(R.string.ach_expired))
                    SignInForm(login?.user.orEmpty(), ui.busy.takeIf { !ui.inGames }, enabled = ui.busy == null, failed = ui.error.takeIf { !ui.inGames }, onSignIn = vm::signIn)
                } else {
                    Text(stringResource(R.string.ach_signed_in, login.user, login.score, login.softcore), style = MaterialTheme.typography.titleMedium)
                    // RetroArch's row needs only its cfg (shell or folder grant); a standalone's row shows its own reason.
                    val blocked = com.brumeh.pocketbolts.ui.gated(com.brumeh.pocketbolts.ui.Need.RA_CFG)
                    val signOut = com.brumeh.pocketbolts.ui.rememberConfirm()
                    if (signOut.open) com.brumeh.pocketbolts.ui.ConfirmBlock(signOut, stringResource(R.string.confirm_sign_out_ask), stringResource(R.string.confirm_sign_out_detail), stringResource(R.string.ach_sign_out), vm::signOut)
                    else Row(horizontalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                        // First focus, also when the page arrives busy (finding games) and enables it later.
                        val apply = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                        com.brumeh.pocketbolts.ui.PageEntry(apply, ui.busy == null && !blocked)
                        AppButton(stringResource(R.string.ach_apply_again), vm::applyAgain, Modifier.focusRequester(apply), enabled = ui.busy == null && !blocked)
                        com.brumeh.pocketbolts.ui.ConfirmTrigger(signOut, stringResource(R.string.ach_sign_out), enabled = ui.busy == null)
                    }
                    if (!ui.inGames) Busy(ui.busy, null, ui.error)
                }
                // What is kept and what goes to RetroAchievements.
                Text(stringResource(R.string.ach_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // What a signed-in user comes back for: above the settings made once.
        if (ui.login != null && !ui.expired) item { MyGamesCard(vm, ui, myButton) }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ach_hardcore))
                        Text(stringResource(R.string.ach_hardcore_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(ui.hardcore, vm::setHardcore, Modifier.focusRing().keepsFocus(ui.busy == null).label(stringResource(R.string.ach_hardcore)), enabled = ui.busy == null)
                }
            }
        }
        items(ui.targets) { t -> TargetRow(t, onOpen = { t.emulator?.let(vm::open) }, onApply = if (ui.login != null && !ui.expired && ui.busy == null) ({ vm.applyAgain() }) else null) }
        if (ui.login != null && !ui.expired) {
            item {
                Panel {
                    Text(stringResource(R.string.ach_proxy_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ach_proxy_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (ui.proxyInstalled) AppButton(stringResource(R.string.ach_proxy_open), vm::openProxy)
                    else {
                        val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.SHELL)
                        blocked?.let { WarnLine(it, Modifier.textStop()) }
                        AppButton(stringResource(R.string.ach_proxy_install), vm::installProxy, enabled = ui.busy == null && blocked == null)
                    }
                }
            }
        }
    }
}

/** "My games": the Web API key, then how many games have achievements, My achievements and Look for games. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MyGamesCard(vm: AchievementsViewModel, ui: AchievementsUi, myButton: com.brumeh.pocketbolts.ui.HeldFocus) {
    Panel {
        Text(stringResource(R.string.ach_my_games), style = MaterialTheme.typography.titleMedium)
        if (!ui.hasWebKey) {
            var key by rememberSaveable { mutableStateOf("") }
            Text(stringResource(R.string.ach_web_key_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The field and Save key 16 dp apart, as their focus rings need.
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
                PadTextField { m -> OutlinedTextField(key, { key = it }, m, label = { Text(stringResource(R.string.ach_web_key)) }, singleLine = true) }
                AppButton(stringResource(R.string.ach_save_key), { vm.setWebKey(key) }, enabled = key.isNotBlank() && ui.busy == null, primary = true)
            }
            return@Panel
        }
        val looking = ui.inGames && ui.busy != null
        val games = ui.myGames
        // The scan help until the first look is done; then the count line takes its place.
        if (games == null || looking) Text(stringResource(R.string.ach_scan_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val blocked = com.brumeh.pocketbolts.ui.missing(com.brumeh.pocketbolts.ui.Need.FILES) ?: stringResource(R.string.ach_no_roms).takeIf { !ui.hasRoms }
        blocked?.let { WarnLine(it, Modifier.textStop()) }
        if (ui.inGames) Busy(ui.busy, null, ui.error)
        ui.scan?.let { (i, n) -> Text(stringResource(R.string.ach_reading_games, i, n)) }
        when {
            games == null -> {}
            games.isEmpty() -> Text(stringResource(R.string.ach_no_games))
            else -> Text(androidx.compose.ui.res.pluralStringResource(R.plurals.ach_summary, games.size, games.size, games.count { it.awarded > 0 }))
        }
        val mine = stringResource(R.string.ach_my_achievements)
        val look = stringResource(R.string.ach_refresh_games)
        com.brumeh.pocketbolts.ui.ButtonGroup(listOf(mine, look)) {
            AppButton(mine, vm::openList, Modifier.weight(1f).then(myButton.modifier), primary = true, enabled = !looking && !games.isNullOrEmpty())
            AppButton(look, vm::findGames, Modifier.weight(1f), enabled = ui.busy == null && blocked == null)
        }
    }
}

/**
 * A text field the D-pad can land on without opening the keyboard: focus stops on a box around
 * it, and only A (or a touch) lets the field itself take focus, which opens the keyboard. When the
 * field loses focus it is locked again. Hiding the keyboard after the field got focus lost the
 * race on Android 13 with Gboard (Pocket Micro Classic).
 */
@Composable
private fun PadTextField(modifier: Modifier = Modifier, field: @Composable (Modifier) -> Unit) {
    var typing by androidx.compose.runtime.remember { mutableStateOf(false) }
    var had by androidx.compose.runtime.remember { mutableStateOf(false) }
    val input = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val box = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(typing) { if (typing) input.requestFocus() }
    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().focusRequester(box).focusRing()
            .pointerInput(Unit) {
                // Before the field sees the touch, so its own tap can focus it.
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) typing = true
                    }
                }
            }
            .clickable(interactionSource = null, indication = null) { typing = true },
    ) {
        field(
            Modifier.fillMaxWidth().focusRequester(input)
                .focusProperties { canFocus = typing }
                // A single-line field keeps Up/Down for its cursor: leave it for its box, then move on.
                .onPreviewKeyEvent { e ->
                    val dir = when (e.key) {
                        Key.DirectionDown -> androidx.compose.ui.focus.FocusDirection.Down
                        Key.DirectionUp -> androidx.compose.ui.focus.FocusDirection.Up
                        else -> return@onPreviewKeyEvent false
                    }
                    if (e.type == KeyEventType.KeyDown) {
                        box.requestFocus()
                        scope.launch { androidx.compose.runtime.withFrameNanos { }; focus.moveFocus(dir) }
                    }
                    true
                }
                .onFocusChanged {
                    if (it.isFocused) had = true
                    else if (had) { had = false; typing = false }
                },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SignInForm(initialUser: String, busy: String?, enabled: Boolean, failed: com.brumeh.pocketbolts.Failure?, onSignIn: (String, String) -> Unit) {
    // The password is cleared on Sign in, which disables the button: after a failure, focus goes
    // to the password field so the D-pad has somewhere to be and A types it again.
    val password = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val retry = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(failed) {
        if (failed == null) return@LaunchedEffect
        password.requestFocus()
        // After the focus move's own scroll: the field with the whole reason under it.
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        retry.bringIntoView()
    }
    var user by rememberSaveable { mutableStateOf(initialUser) }
    // Not saveable: the password never outlives this screen.
    var secret by androidx.compose.runtime.remember { mutableStateOf("") }
    Text(stringResource(R.string.ach_sign_in_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // The fields and Sign in 16 dp apart, as their focus rings need.
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
        PadTextField { m -> OutlinedTextField(user, { user = it }, m, label = { Text(stringResource(R.string.ach_user)) }, singleLine = true) }
        Column(Modifier.bringIntoViewRequester(retry), verticalArrangement = Arrangement.spacedBy(com.brumeh.pocketbolts.ui.theme.Dimens.focusGap)) {
            PadTextField(Modifier.focusRequester(password)) { m ->
                OutlinedTextField(
                    secret, { secret = it }, m,
                    label = { Text(stringResource(R.string.ach_password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            ActionStatus(busy, null, failed, null)
        }
        Button(
            onClick = { onSignIn(user, secret); secret = "" },
            enabled = enabled && user.isNotBlank() && secret.isNotEmpty(),
            modifier = Modifier.focusRing(),
        ) { Text(stringResource(R.string.ach_sign_in)) }
    }
}

@Composable
private fun TargetRow(t: AchTarget, onOpen: () -> Unit, onApply: (() -> Unit)?) {
    val name = t.emulator?.label ?: "RetroArch"
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (t.state) { AchState.ON -> Icons.Filled.CheckCircle; AchState.NOT_YET -> Icons.Outlined.Circle; else -> Icons.Outlined.ErrorOutline },
            contentDescription = null,
            tint = when (t.state) { AchState.ON -> OkColor; AchState.NOT_YET -> MaterialTheme.colorScheme.onSurfaceVariant; else -> WarnColor },
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(
                when (t.state) {
                    AchState.ON -> stringResource(R.string.ach_on)
                    AchState.NOT_YET -> stringResource(R.string.ach_not_yet)
                    AchState.MISSING -> stringResource(R.string.ach_missing, name)
                    AchState.STALE -> stringResource(R.string.ach_stale)
                    AchState.SIGN_IN_INSIDE -> stringResource(R.string.ach_inside, name)
                    AchState.FAILED -> stringResource(R.string.ach_failed, t.error?.let { stringResource(it.title, it.arg.orEmpty()) }.orEmpty())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // ARMSX2 with its Custom folder on shared storage keeps the token there, readable by apps with file access.
            if (t.emulator == com.brumeh.pocketbolts.emulators.Standalone.ARMSX2 && t.state == AchState.ON &&
                java.io.File(com.brumeh.pocketbolts.emulators.Armsx2.DATA, "achievements.ini").exists()
            ) WarnLine(stringResource(R.string.ach_armsx2_shared), style = MaterialTheme.typography.bodySmall)
        }
        if (t.state == AchState.SIGN_IN_INSIDE) AppButton(stringResource(R.string.open), onOpen)
        else if (t.state != AchState.ON && onApply != null) AppButton(stringResource(R.string.ach_apply_again), onApply)
    }
}
