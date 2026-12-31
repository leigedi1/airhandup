package app.airhand.android.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.airhand.android.AirhandApp
import app.airhand.android.controller.ControllerClient
import app.airhand.android.core.ServerState
import app.airhand.android.data.SavedDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun deviceStatus(client: ControllerClient, devices: List<SavedDevice>): Map<String, Boolean> {
    val account = AirhandApp.instance.account
    val user by account.flow.collectAsState()
    val relay by key(client) { client.devicePresence.collectAsState() }
    val server by key(client) { client.server.collectAsState() }
    val owner = LocalLifecycleOwner.current
    val needsAccount = user.token.isNotEmpty() && devices.any { it.code !in relay }
    var cloud by remember(client, user.token, needsAccount) { mutableStateOf(emptyMap<String, Boolean>()) }
    LaunchedEffect(owner, client, user.token, needsAccount, server == ServerState.Connected) {
        if (!needsAccount) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            try {
                while (isActive) {
                    try {
                        cloud = account.devicePresence(client.address)
                        last = SystemClock.elapsedRealtime()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (last == 0L || SystemClock.elapsedRealtime() - last > 18_000L) cloud = emptyMap()
                    }
                    delay(8_000L)
                }
            } finally {
                cloud = emptyMap()
            }
        }
    }
    return remember(relay, cloud) { cloud + relay }
}
