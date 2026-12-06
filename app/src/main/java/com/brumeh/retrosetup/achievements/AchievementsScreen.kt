package com.brumeh.retrosetup.achievements

import androidx.compose.foundation.background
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
import com.brumeh.retrosetup.R
import com.brumeh.retrosetup.ui.Busy
import com.brumeh.retrosetup.ui.Panel
import com.brumeh.retrosetup.ui.ScreenFrame
import com.brumeh.retrosetup.ui.focusRing
import com.brumeh.retrosetup.ui.theme.OkColor
import com.brumeh.retrosetup.ui.theme.WarnColor

/** Sign in once; achievements go on in RetroArch and every standalone that takes the token. */
@Composable
fun AchievementsScreen(vm: AchievementsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    ScreenFrame(stringResource(R.string.nav_achievements), stringResource(R.string.ach_intro), stringResource(R.string.hint_bar)) {
        item {
            Panel {
                val login = ui.login
                if (login == null || ui.expired) {
                    if (ui.expired) Text(stringResource(R.string.ach_expired), color = WarnColor)
                    SignInForm(login?.user.orEmpty(), enabled = ui.busy == null, onSignIn = vm::signIn)
                } else {
                    Text(stringResource(R.string.ach_signed_in, login.user, login.score, login.softcore), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = vm::applyAgain, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.ach_apply_again)) }
                        OutlinedButton(onClick = vm::signOut, enabled = ui.busy == null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.ach_sign_out)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ach_hardcore))
                        Text(stringResource(R.string.ach_hardcore_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(ui.hardcore, vm::setHardcore, Modifier.focusRing(), enabled = ui.busy == null)
                }
                Busy(ui.busy, null, ui.error)
            }
        }
        items(ui.targets) { t -> TargetRow(t, onOpen = { t.emulator?.let(vm::open) }) }
    }
}

@Composable
private fun SignInForm(initialUser: String, enabled: Boolean, onSignIn: (String, String) -> Unit) {
    var user by rememberSaveable { mutableStateOf(initialUser) }
    // Not saveable: the password never outlives this screen.
    var password by androidx.compose.runtime.remember { mutableStateOf("") }
    Text(stringResource(R.string.ach_sign_in_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth().focusRing(), label = { Text(stringResource(R.string.ach_user)) }, singleLine = true)
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth().focusRing(),
        label = { Text(stringResource(R.string.ach_password)) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    Button(
        onClick = { onSignIn(user, password); password = "" },
        enabled = enabled && user.isNotBlank() && password.isNotEmpty(),
        modifier = Modifier.focusRing(),
    ) { Text(stringResource(R.string.ach_sign_in)) }
}

@Composable
private fun TargetRow(t: AchTarget, onOpen: () -> Unit) {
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
                    AchState.SIGN_IN_INSIDE -> stringResource(R.string.ach_inside, name)
                    AchState.FAILED -> stringResource(R.string.ach_failed, t.error.orEmpty())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (t.state == AchState.SIGN_IN_INSIDE) OutlinedButton(onClick = onOpen, modifier = Modifier.focusRing()) { Text(stringResource(R.string.open)) }
    }
}
