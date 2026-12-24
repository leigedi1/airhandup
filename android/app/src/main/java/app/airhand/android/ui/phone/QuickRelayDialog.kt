package app.airhand.android.ui.phone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.airhand.android.AirhandApp
import app.airhand.android.data.Relay
import app.airhand.android.data.isBuiltinServer
import app.airhand.android.data.selectRelay
import app.airhand.android.data.selectedRelay
import app.airhand.android.data.servers
import app.airhand.android.data.withRelay
import app.airhand.android.data.withoutRelay

@Composable
fun QuickRelayDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val app = AirhandApp.instance
    val settings by app.settings.flow.collectAsState()
    var input by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("中转服务器 (${settings.servers.size})") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (relay in settings.servers) {
                    val active = relay.server == settings.selectedRelay.server
                    val builtin = isBuiltinServer(relay.server)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().clickable {
                            app.updateSettings { it.selectRelay(relay.server) }
                            onDismiss()
                        },
                    ) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    when {
                                        builtin -> "内置默认服务器"
                                        relay.server == settings.server && relay.name.isBlank() -> "主服务器"
                                        else -> relay.label
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    if (builtin) "地址与证书已隐藏" else relay.server,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (active) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                            if (!builtin) {
                                IconButton(onClick = { app.clipboard.write(Relay.formatShare(relay.server, relay.fingerprint)) }) {
                                    Icon(Icons.Outlined.ContentCopy, "复制配置")
                                }
                            }
                            if ((builtin || relay.server != settings.server) && !app.serverInUse(relay.server)) {
                                IconButton(onClick = { app.updateSettings { it.withoutRelay(relay.server) } }) {
                                    Icon(Icons.Outlined.DeleteOutline, "删除")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("快捷添加", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        input,
                        { input = it; error = null },
                        placeholder = { Text("域名/IP（默认4433）或 地址#指纹") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = {
                        app.clipboard.read()?.trim()?.let { input = it; error = null }
                    }) { Icon(Icons.Outlined.ContentPaste, null) }
                }
                OutlinedTextField(name, { name = it }, label = { Text("备注名（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = {
                        val parsed = Relay.parseSmartInput(input)
                        if (parsed == null) {
                            error = "请输入有效的地址（如 1.2.3.4 或 relay.example.com:4433）"
                            return@Button
                        }
                        val (server, fp) = parsed
                        app.updateSettings {
                            if (it.servers.any { r -> r.server.equals(server, true) }) it.selectRelay(server)
                            else it.withRelay(null, server, fp, name)
                        }
                        onDismiss()
                    },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("添加并切换") }
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss(); onOpenSettings() }) { Text("更多设置") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
