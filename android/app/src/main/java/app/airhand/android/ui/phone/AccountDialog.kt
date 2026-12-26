package app.airhand.android.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.airhand.android.AirhandApp
import app.airhand.android.R
import app.airhand.android.core.AccountValidator
import app.airhand.android.host.HostState
import app.airhand.android.ui.Logo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AccountPage(val title: Int) {
    Devices(R.string.tab_connect),
    Recovery(R.string.account_bio),
    BioReset(R.string.account_reset),
    Login(R.string.account_sign_in),
    Register(R.string.account_register),
    Reset(R.string.account_reset),
    Profile(R.string.account_title),
    Email(R.string.account_email),
    Password(R.string.account_change_password),
}

@Composable
internal fun AccountEntry(username: String?, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.widthIn(max = 164.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(Icons.Outlined.AccountCircle, null)
        Text(username ?: stringResource(R.string.account_login), Modifier.padding(start = 6.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun AccountDialog(fromHome: Boolean = false, onDismiss: () -> Unit) {
    val app = AirhandApp.instance
    val state by app.account.flow.collectAsState()
    val user = state.user
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val activity = remember(ctx) {
        generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<androidx.fragment.app.FragmentActivity>().firstOrNull()
    }
    var enabledFor by remember { mutableStateOf(app.account.recovery.username) }
    val enrolled = enabledFor != null && (user == null || enabledFor == user.username)
    val home = when {
        user == null -> AccountPage.Login
        fromHome -> AccountPage.Devices
        else -> AccountPage.Profile
    }
    var page by remember(home) { mutableStateOf(home) }
    var account by remember { mutableStateOf("") }
    var email by remember(user?.id) { mutableStateOf(user?.email.orEmpty()) }
    var code by remember(page) { mutableStateOf("") }
    var password by remember(page) { mutableStateOf("") }
    var oldPassword by remember(page) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var cooldown by remember { mutableIntStateOf(0) }
    val configured = app.account.baseUrl.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            delay(1000)
            cooldown--
        }
    }

    fun navigate(next: AccountPage) {
        message = ""
        page = next
    }

    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        message = ""
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                error = true
                message = e.message ?: ctx.getString(R.string.account_error)
            } finally {
                busy = false
            }
        }
    }

    fun signIn() = perform {
        app.account.login(account, password)
        onDismiss()
    }

    Dialog(
        onDismissRequest = { if (page == home) onDismiss() else if (!busy) navigate(home) },
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(
            Modifier.padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(26.dp), color = colors.surfaceContainer,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (page == home) Logo(40.dp) else IconButton(enabled = !busy, onClick = { navigate(home) }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(if (page == AccountPage.Profile || page == AccountPage.Devices) user?.username.orEmpty() else stringResource(page.title),
                            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (page == AccountPage.Profile) Text(
                            user?.email?.ifBlank { null } ?: stringResource(R.string.account_email_empty),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.close)) }
                }
                if (!configured) Text(stringResource(R.string.account_unavailable), color = colors.error)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotEmpty()) Text(message, color = if (error) colors.error else colors.primary,
                    style = MaterialTheme.typography.bodyMedium)

                key(page) {
                    if (page == AccountPage.BioReset && user == null && enrolled) {
                        AccountField(R.string.account_username, account, { account = it })
                    }
                    if (page == AccountPage.Login || page == AccountPage.Register) {
                        val login = page == AccountPage.Login
                        AccountField(if (login) R.string.account_identifier else R.string.account_username, account, { account = it })
                        if (!login && !AccountValidator.validUsername(account)) Hint(R.string.account_username_rule)
                    }
                    if (page == AccountPage.Register || page == AccountPage.Reset || page == AccountPage.Email) {
                        AccountField(if (page == AccountPage.Register) R.string.account_optional_email else R.string.account_email,
                            email, { email = it }, KeyboardType.Email)
                        if (page != AccountPage.Register) {
                            if (state.smtpConfigured) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AccountField(R.string.account_code, code, { code = it.filter(Char::isDigit).take(6) },
                                        KeyboardType.NumberPassword, Modifier.weight(1f))
                                    TextButton(enabled = !busy && cooldown == 0 && AccountValidator.validEmail(email), onClick = {
                                        val reset = page == AccountPage.Reset
                                        perform {
                                            cooldown = app.account.sendEmailCode(email, if (reset) "reset" else "bind")
                                            message = ctx.getString(if (reset) R.string.account_sent else R.string.account_code_sent)
                                        }
                                    }) { Text(if (cooldown > 0) "${cooldown}s" else stringResource(R.string.account_send)) }
                                }
                            } else Hint(R.string.account_no_mail)
                        }
                    }
                    if (page == AccountPage.Password || page == AccountPage.Email || (page == AccountPage.Recovery && !enrolled)) {
                        AccountField(R.string.account_old_password, oldPassword, { oldPassword = it }, KeyboardType.Password)
                    }
                    val validPassword = AccountValidator.validatePassword(password).ok
                    val canLogin = !busy && configured && account.isNotBlank() && password.isNotEmpty()
                    if (page in listOf(AccountPage.Login, AccountPage.Register, AccountPage.Password, AccountPage.Reset) ||
                        (page == AccountPage.BioReset && enrolled)) {
                        val login = page == AccountPage.Login
                        AccountField(if (login) R.string.account_password else R.string.account_new_password,
                            password, { password = it }, KeyboardType.Password,
                            submit = if (login) ({ if (canLogin) signIn() }) else null)
                        if (!login && !validPassword) Hint(R.string.account_password_rule)
                    }
                    when (page) {
                        AccountPage.Login -> {
                            Primary(R.string.account_login, canLogin, ::signIn)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(enabled = !busy, onClick = { navigate(AccountPage.Register) }) { Text(stringResource(R.string.account_register)) }
                                TextButton(enabled = !busy, onClick = { navigate(if (state.smtpConfigured && !enrolled) AccountPage.Reset else AccountPage.BioReset) }) { Text(stringResource(R.string.account_forgot)) }
                            }
                        }
                        AccountPage.Register -> Primary(page.title, configured && !busy && validPassword &&
                            AccountValidator.validUsername(account) && (email.isBlank() || AccountValidator.validEmail(email))) {
                            perform {
                                app.account.register(account, password, email)
                                onDismiss()
                            }
                        }
                        AccountPage.Reset -> Primary(page.title, !busy && validPassword && code.length == 6 && AccountValidator.validEmail(email)) {
                            perform {
                                app.account.resetPassword(email, code, password)
                                if (user != null) app.account.logout()
                                account = email
                                navigate(home)
                                message = ctx.getString(R.string.account_done)
                            }
                        }
                        AccountPage.Devices -> {
                            Text(when {
                                state.syncing -> stringResource(R.string.home_syncing)
                                state.lastSyncedAt != null -> stringResource(R.string.home_synced_count, state.cloudCodes.size)
                                else -> stringResource(R.string.account_sync)
                            }, style = MaterialTheme.typography.titleMedium)
                            state.lastSyncedAt?.let { timestamp ->
                                Text(stringResource(R.string.home_last_sync, android.text.format.DateUtils.getRelativeTimeSpanString(timestamp)),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            Primary(R.string.account_sync, !busy && !state.syncing) {
                                perform {
                                    app.account.syncDevices(app.devices, app.settings.value.server, HostState.flow.value.code, app.settings.deviceName())
                                    message = ctx.getString(R.string.account_sync_ok)
                                }
                            }
                            TextButton(onClick = { navigate(AccountPage.Profile) }, enabled = !busy) { Text(stringResource(R.string.account_title)) }
                        }
                        AccountPage.Profile -> {
                            listOf(AccountPage.Email, AccountPage.Password, AccountPage.Recovery).forEach { target ->
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !busy,
                                    onClick = { navigate(target) }) { Text(stringResource(target.title)) }
                            }
                            TextButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                                perform { app.account.logout(); onDismiss() }
                            }) { Text(stringResource(R.string.account_logout), color = colors.error) }
                        }
                        AccountPage.Recovery -> {
                            Text(if (enrolled) stringResource(R.string.bio_enabled) else stringResource(R.string.bio_setup))
                            Primary(if (enrolled) R.string.bio_off else R.string.bio_on,
                                !busy && activity != null && (enrolled || oldPassword.isNotEmpty())) {
                                perform {
                                    app.account.setRecovery(requireNotNull(activity), oldPassword, !enrolled)
                                    enabledFor = app.account.recovery.username
                                    navigate(AccountPage.Profile)
                                    message = ctx.getString(R.string.account_saved)
                                }
                            }
                        }
                        AccountPage.BioReset -> {
                            if (!enrolled) {
                                Text(stringResource(R.string.bio_unavailable))
                            } else {
                                Text(stringResource(R.string.bio_warning))
                                Primary(R.string.bio_reset, !busy && validPassword && activity != null && (user != null || account.isNotBlank())) {
                                    perform {
                                        app.account.resetWithBiometric(requireNotNull(activity), user?.username ?: account.trim(), password)
                                        enabledFor = null
                                        account = user?.username ?: account
                                        navigate(AccountPage.Login)
                                        message = ctx.getString(R.string.account_done)
                                    }
                                }
                            }
                            if (state.smtpConfigured) TextButton(onClick = { navigate(AccountPage.Reset) }) { Text(stringResource(R.string.bio_email)) }
                        }
                        AccountPage.Email -> Primary(page.title, !busy && oldPassword.isNotEmpty() &&
                            AccountValidator.validEmail(email) && (!state.smtpConfigured || code.length == 6)) {
                            perform {
                                app.account.bindEmail(email, code, oldPassword)
                                navigate(home)
                                message = ctx.getString(R.string.account_saved)
                            }
                        }
                        AccountPage.Password -> {
                            Primary(page.title, !busy && validPassword && oldPassword.isNotEmpty()) {
                                perform {
                                    app.account.changePassword(oldPassword, password)
                                    enabledFor = app.account.recovery.username
                                    navigate(home)
                                    message = ctx.getString(R.string.account_saved)
                                }
                            }
                            if (enrolled) TextButton(enabled = !busy, onClick = { navigate(AccountPage.BioReset) }) {
                                Text(stringResource(R.string.bio_use))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Primary(label: Int, enabled: Boolean, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp)) { Text(stringResource(label)) }
}

@Composable
private fun Hint(label: Int) {
    Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AccountField(
    label: Int,
    text: String,
    onChange: (String) -> Unit,
    type: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier,
    submit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    val password = type == KeyboardType.Password
    OutlinedTextField(
        value = text, onValueChange = onChange, singleLine = true,
        modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        label = { Text(stringResource(label)) },
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = if (submit == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit?.invoke() }),
        trailingIcon = if (!password) null else {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        stringResource(if (visible) R.string.account_hide else R.string.account_show))
                }
            }
        },
    )
}
