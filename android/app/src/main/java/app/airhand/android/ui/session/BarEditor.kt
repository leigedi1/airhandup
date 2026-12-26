package app.airhand.android.ui.session

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.airhand.android.R
import app.airhand.android.core.OsKind
import app.airhand.android.data.BarKeys
import kotlinx.coroutines.launch

internal fun keyLabel(code: String, os: OsKind) = when (code) {
    "ControlLeft" -> "Ctrl"
    "ShiftLeft" -> "⇧"
    "AltLeft" -> if (os == OsKind.MAC) "⌥" else "Alt"
    "MetaLeft" -> when (os) { OsKind.MAC -> "⌘"; OsKind.ANDROID -> "◯"; else -> "Win" }
    "Escape" -> "Esc"
    "ArrowLeft" -> "←"
    "ArrowUp" -> "↑"
    "ArrowDown" -> "↓"
    "ArrowRight" -> "→"
    "Delete" -> "Del"
    "PageUp" -> "PgUp"
    "PageDown" -> "PgDn"
    "PrintScreen" -> "PrtSc"
    "Backspace" -> "⌫"
    "Insert" -> "Ins"
    else -> code
}

@Composable
internal fun BarEditor(
    initial: List<String>, os: OsKind, cancel: () -> Unit, save: (List<String>) -> Unit,
) {
    var order by remember { mutableStateOf(initial + (BarKeys.available - initial.toSet())) }
    var visible by remember { mutableStateOf(initial.toSet()) }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun move(index: Int, delta: Int) {
        val target = index + delta
        order = BarKeys.move(order, index, target)
        val viewport = scroll.layoutInfo.visibleItemsInfo
        if (viewport.size > 1 && target !in (viewport.first().index + 1) until viewport.last().index) {
            scope.launch { scroll.animateScrollToItem((target - viewport.size / 2).coerceAtLeast(0)) }
        }
    }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.keys_toolbar)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), state = scroll) {
                itemsIndexed(order, key = { _, code -> code }) { index, code ->
                    val name = if (code == BarKeys.PANEL) stringResource(R.string.menu_shortcuts) else keyLabel(code, os)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(code in visible, onCheckedChange = {
                            visible = if (it) visible + code else visible - code
                        })
                        Text(name, Modifier.weight(1f), color = if (code in visible) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(enabled = index > 0, onClick = { move(index, -1) }) {
                            Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.toolbar_before, name))
                        }
                        IconButton(enabled = index < order.lastIndex, onClick = { move(index, 1) }) {
                            Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.toolbar_after, name))
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                order = BarKeys.available
                visible = BarKeys.defaults.toSet()
                scope.launch { scroll.scrollToItem(0) }
            }) { Text(stringResource(R.string.toolbar_defaults)) }
            TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            Button(onClick = { save(order.filter { it in visible }) }) { Text(stringResource(R.string.save)) }
        },
    )
}
