package app.airhand.android.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.airhand.android.AirhandApp
import app.airhand.android.core.AccountValidator
import app.airhand.android.host.HostState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountDialog(onDismiss: () -> Unit) {
    val app = AirhandApp.instance
    val state by app.account.flow.collectAsState()
    val host by HostState.flow.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by remember { mutableIntStateOf(0) } // 0=登录 1=注册 2=找回密码
    var account by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(state.user?.email.orEmpty()) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // ok to text
    var cooldown by remember { mutableIntStateOf(0) }

    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            delay(1000)
            cooldown--
        }
    }

    fun syncNow() {
        scope.launch {
            runCatching {
                app.account.syncDevices(
                    app.devices,
                    app.settings.value.server,
                    host.code,
                    app.settings.deviceName(),
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.user != null) "我的账户" else "Airhand 账户") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (app.account.baseUrl.isEmpty()) {
                    Text("未配置账户服务器地址（AIRHAND_ACCOUNT_URL）", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                msg?.let { (ok, text) ->
                    Text(
                        text,
                        color = if (ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val user = state.user
                if (user == null) {
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0; msg = null }, text = { Text("登录") })
                        Tab(selected = tab == 1, onClick = { tab = 1; msg = null }, text = { Text("注册") })
                        Tab(selected = tab == 2, onClick = { tab = 2; msg = null }, text = { Text("找回密码") })
                    }

                    when (tab) {
                        0 -> {
                            OutlinedTextField(account, { account = it }, label = { Text("用户名或绑定邮箱") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(password, { password = it }, label = { Text("密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    busy = true; msg = null
                                    scope.launch {
                                        runCatching { app.account.login(account, password) }
                                            .onSuccess {
                                                password = ""
                                                msg = true to "登录成功，正在同步设备…"
                                                syncNow()
                                            }
                                            .onFailure { msg = false to (it.message ?: "登录失败") }
                                        busy = false
                                    }
                                },
                                enabled = !busy && account.isNotBlank() && password.isNotEmpty() && app.account.baseUrl.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (busy) "登录中…" else "登录") }
                        }
                        1 -> {
                            OutlinedTextField(username, { username = it }, label = { Text("用户名（3~32 位）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(email, { email = it }, label = { Text("绑定邮箱（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(password, { password = it }, label = { Text("设置密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            PasswordRuleBadges(password)
                            Button(
                                onClick = {
                                    if (!AccountValidator.validUsername(username)) { msg = false to "用户名需为 3~32 位字母/数字/_.-"; return@Button }
                                    if (!AccountValidator.validatePassword(password).ok) { msg = false to "密码需为 8~32 位且含大小写字母"; return@Button }
                                    if (email.isNotBlank() && !AccountValidator.validEmail(email)) { msg = false to "邮箱格式不正确"; return@Button }
                                    busy = true; msg = null
                                    scope.launch {
                                        runCatching { app.account.register(username, password, email) }
                                            .onSuccess {
                                                password = ""
                                                msg = true to "注册成功并已自动登录"
                                                syncNow()
                                            }
                                            .onFailure { msg = false to (it.message ?: "注册失败") }
                                        busy = false
                                    }
                                },
                                enabled = !busy && app.account.baseUrl.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (busy) "注册中…" else "注册并登录") }
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(email, { email = it }, label = { Text("已绑定邮箱") }, singleLine = true, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        if (!AccountValidator.validEmail(email)) { msg = false to "邮箱格式不正确"; return@OutlinedButton }
                                        busy = true; msg = null
                                        scope.launch {
                                            runCatching { app.account.sendEmailCode(email, "reset") }
                                                .onSuccess { cooldown = it; msg = true to "验证码已发送" }
                                                .onFailure { msg = false to (it.message ?: "发送失败") }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy && cooldown == 0,
                                ) { Text(if (cooldown > 0) "${cooldown}s" else "发验证码") }
                            }
                            if (!state.smtpConfigured) {
                                Text("提示：服务器尚未配置发信邮箱（SMTP）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedTextField(code, { code = it }, label = { Text("6 位验证码") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(newPassword, { newPassword = it }, label = { Text("新密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            PasswordRuleBadges(newPassword)
                            Button(
                                onClick = {
                                    if (!AccountValidator.validatePassword(newPassword).ok) { msg = false to "新密码需为 8~32 位且含大小写字母"; return@Button }
                                    busy = true; msg = null
                                    scope.launch {
                                        runCatching { app.account.resetPassword(email, code, newPassword) }
                                            .onSuccess { code = ""; newPassword = ""; tab = 0; msg = true to "密码已重置，请登录" }
                                            .onFailure { msg = false to (it.message ?: "重置失败") }
                                        busy = false
                                    }
                                },
                                enabled = !busy && app.account.baseUrl.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("重置密码") }
                        }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(user.username, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (user.email.isNotBlank()) "邮箱：${user.email}" else "尚未绑定邮箱",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(onClick = { syncNow() }, enabled = !state.syncing) {
                                Text(if (state.syncing) "同步中…" else "同步设备")
                            }
                        }
                    }

                    Text("绑定 / 更换邮箱", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(email, { email = it }, label = { Text("邮箱地址") }, singleLine = true, modifier = Modifier.weight(1f))
                        if (state.smtpConfigured) {
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    busy = true; msg = null
                                    scope.launch {
                                        runCatching { app.account.sendEmailCode(email, "bind") }
                                            .onSuccess { cooldown = it; msg = true to "验证码已发送" }
                                            .onFailure { msg = false to (it.message ?: "发送失败") }
                                        busy = false
                                    }
                                },
                                enabled = !busy && cooldown == 0,
                            ) { Text(if (cooldown > 0) "${cooldown}s" else "发码") }
                        }
                    }
                    if (state.smtpConfigured) {
                        OutlinedTextField(code, { code = it }, label = { Text("邮箱验证码") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(
                        onClick = {
                            if (!AccountValidator.validEmail(email)) { msg = false to "邮箱格式不正确"; return@OutlinedButton }
                            busy = true; msg = null
                            scope.launch {
                                runCatching { app.account.bindEmail(email, code) }
                                    .onSuccess { code = ""; msg = true to "邮箱已更新" }
                                    .onFailure { msg = false to (it.message ?: "保存失败") }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("保存邮箱") }

                    Text("修改密码", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(oldPassword, { oldPassword = it }, label = { Text("原密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(newPassword, { newPassword = it }, label = { Text("新密码") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    PasswordRuleBadges(newPassword)
                    OutlinedButton(
                        onClick = {
                            if (!AccountValidator.validatePassword(newPassword).ok) { msg = false to "新密码需为 8~32 位且含大小写字母"; return@OutlinedButton }
                            busy = true; msg = null
                            scope.launch {
                                runCatching { app.account.changePassword(oldPassword, newPassword) }
                                    .onSuccess { oldPassword = ""; newPassword = ""; msg = true to "密码已修改" }
                                    .onFailure { msg = false to (it.message ?: "修改失败") }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("更新密码") }

                    TextButton(
                        onClick = { scope.launch { app.account.logout(); onDismiss() } },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("退出登录", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasswordRuleBadges(pw: String) {
    val c = AccountValidator.validatePassword(pw)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RuleBadge("8~32 位", c.lengthOk)
        RuleBadge("含大写", c.hasUpper)
        RuleBadge("含小写", c.hasLower)
        RuleBadge("符号可选", false)
    }
}

@Composable
private fun RuleBadge(label: String, ok: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (ok) Color(0x2222C55E) else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
