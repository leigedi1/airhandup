package app.airhand.android.ui.phone

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.airhand.android.AirhandApp
import app.airhand.android.controller.QuickApp
import app.airhand.android.controller.QuickProblem
import app.airhand.android.controller.quickRequest
import app.airhand.android.controller.refreshQuickIcons
import app.airhand.android.data.SavedDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

@Composable
private fun AppIcon(entry: QuickApp?, large: Boolean) {
    val image = rememberAppIcon(entry?.icon)
    Surface(
        shape = RoundedCornerShape(if (large) 16.dp else 12.dp),
        color = if (entry == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(if (large) 52.dp else 40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                entry == null -> Icon(Icons.Outlined.Add, null)
                image != null -> Image(
                    image, null, Modifier.size(if (large) 36.dp else 28.dp),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                )
                else -> Text(entry.name.take(1), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickLaunch(device: SavedDevice, busy: Boolean, enterDesktop: () -> Unit) {
    val app = AirhandApp.instance
    val prefs = remember { app.getSharedPreferences("quick-apps", Context.MODE_PRIVATE) }
    val key = device.id + "/" + device.hostKey
    var entries by remember(key) { mutableStateOf<List<QuickApp>?>(null) }
    LaunchedEffect(key) {
        entries = withContext(Dispatchers.IO) {
            runCatching { QuickApp.parse(JSONArray(prefs.getString(key, "[]"))) }.getOrDefault(emptyList())
        }
    }
    val saved = entries.orEmpty()
    fun persist(chosen: List<QuickApp>, hostKey: String? = device.hostKey) {
        if (hostKey == null || chosen == entries) return
        entries = chosen
        prefs.edit().putString(device.id + "/" + hostKey, JSONArray().apply { chosen.forEach { put(it.json()) } }.toString()).apply()
    }
    var editing by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<QuickApp?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun launchApp(entry: QuickApp) {
        if (pending != null || busy) return
        pending = entry
        status = null
        scope.launch {
            try {
                quickRequest(device, entry.id)
                if (app.settings.value.quickEnter) enterDesktop() else status = "已启动 ${entry.name}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = (e as? QuickProblem)?.message ?: "未收到电脑的启动确认"
            } finally {
                pending = null
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("快速启动", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (saved.isNotEmpty()) TextButton(onClick = { editing = true }, enabled = pending == null && !busy) { Text("管理应用") }
        }
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = (maxWidth / 82.dp).toInt().coerceIn(3, 8)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (saved + listOf<QuickApp?>(null)).chunked(count).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { entry ->
                            Column(
                                Modifier.weight(1f).clickable(enabled = entries != null && pending == null && !busy) {
                                    if (entry == null) editing = true else launchApp(entry)
                                }.padding(horizontal = 3.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AppIcon(entry, true)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    if (entry == null) "添加应用" else if (entry == pending) "启动中…" else entry.name,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (row.size < count) Spacer(Modifier.weight((count - row.size).toFloat()))
                    }
                }
            }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp)) }
    }
    if (editing) {
        ModalBottomSheet(onDismissRequest = { editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            AppPicker(device, saved, close = { editing = false }, refreshSaved = { persist(it) }) { chosen, hostKey ->
                status = if (hostKey != null && app.devices.rememberQuickHost(device.id, hostKey)) {
                    persist(chosen, hostKey)
                    null
                } else "设备信息已变化，请重新选择"
                editing = false
            }
        }
    }
}

@Composable
private fun AppPicker(
    device: SavedDevice,
    saved: List<QuickApp>,
    close: () -> Unit,
    refreshSaved: (List<QuickApp>) -> Unit,
    save: (List<QuickApp>, String?) -> Unit,
) {
    var verifiedKey by remember { mutableStateOf(device.hostKey) }
    var loaded by remember { mutableStateOf(emptyList<QuickApp>()) }
    var selected by remember { mutableStateOf(saved.map { it.id }.toSet()) }
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(device.id, device.hostKey, refresh) {
        loading = true
        problem = null
        try {
            var key: String? = null
            loaded = quickRequest(device, null) { key = it }
            verifiedKey = key
            refreshSaved(refreshQuickIcons(saved, loaded))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = (e as? QuickProblem)?.message ?: "无法读取应用列表"
        } finally {
            loading = false
        }
    }
    val all = remember(saved, loaded) {
        val apps = saved.associateByTo(linkedMapOf()) { it.id }
        loaded.forEach { app ->
            apps[app.id] = if (app.icon.isEmpty()) apps[app.id] ?: app else app
        }
        apps
    }
    val search = query.trim()
    val shown = remember(all, search) {
        if (search.isEmpty()) all.values.toList() else all.values.filter { it.name.contains(search, ignoreCase = true) }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.85f).padding(horizontal = 20.dp).imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("管理应用", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { refresh++ }, enabled = !loading) { Icon(Icons.Outlined.Refresh, "重新读取") }
            IconButton(onClick = close) { Icon(Icons.Outlined.Close, "关闭") }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true,
            shape = RoundedCornerShape(18.dp), placeholder = { Text("搜索电脑上的应用") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 12.dp)) }
        if (!loading && problem == null && shown.isEmpty()) Text(if (query.isBlank()) "没有可添加的应用" else "没找到应用")
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { entry ->
                val checked = entry.id in selected
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (checked) selected - entry.id else selected + entry.id
                    }.padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(entry, false)
                    Text(entry.name, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
        Button(onClick = { save(selected.mapNotNull { all[it] }, verifiedKey) }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(if (selected.isEmpty()) "完成" else "完成（${selected.size}）")
        }
    }
}
