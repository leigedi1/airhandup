package app.airhand.android.ui.phone

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.airhand.android.R
import app.airhand.android.controller.ControllerClient
import app.airhand.android.controller.DevicePrivacy
import app.airhand.android.core.OsKind
import app.airhand.android.core.ServerState
import app.airhand.android.data.SavedDevice
import kotlinx.coroutines.delay

/** 卡片、列表和设备详情使用同一份实时状态。只有菜单可见时才继续核对。 */
@Composable
internal fun PrivacyMenuItem(
    client: ControllerClient,
    device: SavedDevice,
    online: Boolean?,
    busy: Boolean,
    onChange: (Boolean?) -> Unit,
) {
    val owner = LocalLifecycleOwner.current
    val reports by client.privacy.collectAsState()
    val server by client.server.collectAsState()
    val offline = online == false || server != ServerState.Connected
    val state = reports[device.id]
    var dialog by remember(device.id, device.hostKey, state, offline) { mutableStateOf(false) }
    LaunchedEffect(owner, client, device.id, device.hostKey, offline, busy) {
        if (offline || busy) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            client.refreshPrivacy(device)
        }
    }
    LaunchedEffect(device.id, state, offline, busy) {
        if (state == DevicePrivacy.UNKNOWN && !busy && !offline) {
            // 短暂断线后只补查一次，不重发开关。限流冷却期间不发请求。
            delay(2200)
            client.refreshPrivacy(device)
        }
        if (state == DevicePrivacy.PENDING && !busy && !offline) {
            for (wait in listOf(1800L, 3000L, 6000L)) {
                delay(wait)
                if (client.privacy.value[device.id] != DevicePrivacy.PENDING) break
                client.refreshPrivacy(device)
            }
        }
    }
    val hint = when {
        offline -> R.string.device_offline
        state == DevicePrivacy.PENDING -> R.string.privacy_waiting
        state == DevicePrivacy.FAILED -> R.string.privacy_not_active
        state == DevicePrivacy.TEMPORARY -> R.string.privacy_temporary
        state == DevicePrivacy.UNAVAILABLE -> R.string.privacy_unavailable_host
        state == DevicePrivacy.UNKNOWN -> R.string.privacy_unconfirmed
        state == DevicePrivacy.PAIR -> R.string.privacy_needs_pair
        else -> null
    }
    val enabled = !offline && !busy && state != null && state != DevicePrivacy.UNAVAILABLE
    val needsChoice = state == DevicePrivacy.UNKNOWN || state == DevicePrivacy.FAILED
    val title = stringResource(R.string.device_persistent_privacy)
    DropdownMenuItem(
        text = {
            Column {
                Text(title)
                if (hint != null) Text(
                    stringResource(hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingIcon = {
            when {
                offline || state == DevicePrivacy.UNAVAILABLE -> Unit
                busy || state == null -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                state == DevicePrivacy.PENDING -> Text(stringResource(R.string.cancel))
                state == DevicePrivacy.PAIR || needsChoice -> Text(stringResource(R.string.privacy_choose))
                else -> Switch(checked = state.isActive, onCheckedChange = null, enabled = enabled)
            }
        },
        enabled = enabled,
        onClick = {
            when {
                state == DevicePrivacy.PENDING || state?.isActive == true -> onChange(false)
                state == DevicePrivacy.PAIR -> onChange(null)
                needsChoice || OsKind.of(device.hostOs) == OsKind.WINDOWS -> dialog = true
                else -> onChange(true)
            }
        },
    )
    if (dialog && enabled) {
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(title) },
            text = {
                Text(stringResource(if (needsChoice) R.string.privacy_choose_hint else R.string.privacy_keep_hint))
            },
            confirmButton = {
                TextButton(onClick = { dialog = false; onChange(true) }) {
                    Text(stringResource(R.string.action_privacy_on))
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = false; if (needsChoice) onChange(false) }) {
                    Text(stringResource(if (needsChoice) R.string.action_privacy_off else R.string.cancel))
                }
            },
        )
    }
}
