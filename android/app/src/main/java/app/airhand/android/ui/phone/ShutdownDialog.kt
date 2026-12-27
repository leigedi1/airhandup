package app.airhand.android.ui.phone

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.airhand.android.R
import app.airhand.android.controller.DeviceAction
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShutdownDialog(
    name: String,
    onDismiss: () -> Unit,
    onSet: (Int) -> Unit,
    onCancelTimer: () -> Unit,
) {
    var input by rememberSaveable(name) { mutableStateOf("30") }
    val minutes = input.toIntOrNull()?.takeIf { it in DeviceAction.shutdownRange }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - value % 60_000L)
            value = System.currentTimeMillis()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_schedule_shutdown)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (preset in listOf(15, 30, 60)) {
                        FilterChip(
                            selected = minutes == preset,
                            onClick = { input = preset.toString() },
                            label = { Text(stringResource(R.string.shutdown_minutes, preset)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.shutdown_delay)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = minutes == null,
                    supportingText = {
                        if (minutes == null) {
                            Text(stringResource(R.string.shutdown_delay_invalid))
                        } else {
                            val time = DateUtils.formatDateTime(
                                LocalContext.current, now + minutes * 60_000L,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_NO_YEAR,
                            )
                            Text(stringResource(R.string.shutdown_preview, time))
                        }
                    },
                )
                Text(stringResource(R.string.shutdown_schedule_hint), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onCancelTimer) { Text(stringResource(R.string.action_cancel_shutdown)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { minutes?.let(onSet) }, enabled = minutes != null) {
                Text(stringResource(R.string.shutdown_set))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
