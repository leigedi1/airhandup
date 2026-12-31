package app.airhand.android.ui.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import app.airhand.android.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.airhand.android.controller.DeviceAction
import app.airhand.android.controller.RemoteSession.Mode
import app.airhand.android.core.Code
import app.airhand.android.core.OsKind
import app.airhand.android.data.SavedDevice
import app.airhand.android.ui.LocalNavigationHeight

@Composable
internal fun UuSectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$title $count",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun UuDeviceCard(
    device: SavedDevice,
    os: OsKind,
    online: Boolean?,
    wallpaper: String?,
    onClick: () -> Unit,
) {
    val bmp = rememberWallpaperBitmap(wallpaper)
    val title = device.title().ifBlank { Code.format(device.code) }
    val offline = online == false
    val bgBrush = remember {
        Brush.linearGradient(listOf(Color(0xFF0A1628), Color(0xFF1E3A8A), Color(0xFF0F2942)))
    }
    val scheme = MaterialTheme.colorScheme
    val muted = scheme.onSurface.copy(alpha = 0.64f)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .height(88.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(136.dp)
                    .fillMaxHeight()
                    .background(bgBrush),
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().then(if (offline) Modifier.blur(0.9.dp) else Modifier),
                    )
                }
                if (offline) {
                    // The veil also works on Android versions without RenderEffect.
                    val veil = if (scheme.surface.luminance() > 0.5f) Color(0x50F2F5F8) else Color(0x66454C57)
                    Box(Modifier.fillMaxSize().background(veil))
                }
                if (online == true) {
                    Row(
                        Modifier
                            .padding(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xAA000000))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF22C55E)),
                        )
                        Text("在线", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (offline) muted else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (online == true) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.46f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (os == OsKind.ANDROID || os == OsKind.IOS) Icons.Outlined.Smartphone else Icons.Outlined.DesktopWindows,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = if (offline) 0.46f else 0.65f),
                modifier = Modifier.padding(end = 12.dp),
            )
        }
    }
}

@Composable
internal fun UuDeviceDetailScreen(
    device: SavedDevice,
    os: OsKind,
    online: Boolean?,
    wallpaper: String?,
    connecting: Boolean,
    waiting: Boolean,
    error: String?,
    onBack: () -> Unit,
    actionPending: Boolean,
    onAction: (DeviceAction) -> Unit,
    onConnect: (Mode?) -> Unit,
    onCancel: () -> Unit,
    onPersistentPrivacy: (Boolean) -> Unit,
    onAutoPrivacy: (Boolean) -> Unit,
    onAutoHostMute: (Boolean) -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val bmp = rememberWallpaperBitmap(wallpaper)
    val title = device.title().ifBlank { Code.format(device.code) }
    val isLit = online == true
    val isComputer = os != OsKind.ANDROID && os != OsKind.IOS
    val cfg = LocalConfiguration.current
    val isTablet = cfg.screenWidthDp >= 600
    // 两个“更多”入口共用菜单，弹出位置跟随点击的按钮。
    @Composable
    fun MoreMenu(button: @Composable (open: () -> Unit) -> Unit) {
        var menuOpen by remember(device.id) { mutableStateOf(false) }
        Box {
            button { menuOpen = true }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("重命名") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                    onClick = { menuOpen = false; onRename() },
                )
                DropdownMenuItem(
                    text = { Text("复制控制码 (${Code.format(device.code)})") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                    onClick = { menuOpen = false; onCopy() },
                )
                if (os == OsKind.WINDOWS || os == OsKind.MAC) {
                    val canTogglePrivacy = online != false && !actionPending
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.device_persistent_privacy)) },
                        trailingIcon = {
                            Switch(
                                checked = device.persistentPrivacy,
                                onCheckedChange = null,
                                enabled = canTogglePrivacy,
                            )
                        },
                        enabled = canTogglePrivacy,
                        onClick = {
                            menuOpen = false
                            onPersistentPrivacy(!device.persistentPrivacy)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("自动防窥") },
                        trailingIcon = { Checkbox(device.autoPrivacy, null) },
                        onClick = { onAutoPrivacy(!device.autoPrivacy) },
                    )
                }
                if (isComputer) {
                    DropdownMenuItem(
                        text = { Text("自动被控静音") },
                        trailingIcon = { Checkbox(device.autoHostMute, null) },
                        onClick = { onAutoHostMute(!device.autoHostMute) },
                    )
                }
                val power = DeviceAction.powerForHost(os)
                if (power.isNotEmpty()) {
                    HorizontalDivider()
                    for (action in power) {
                        DropdownMenuItem(
                            text = { Text(stringResource(action.label)) },
                            leadingIcon = { Icon(action.icon, null) },
                            enabled = online != false && !connecting && !waiting && !actionPending,
                            onClick = {
                                menuOpen = false
                                onAction(action)
                            },
                        )
                    }
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("删除设备", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menuOpen = false; onDelete() },
                )
            }
        }
    }

    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
    Column(
        Modifier
            .widthIn(max = if (isTablet) 780.dp else 1000.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = LocalNavigationHeight.current + 16.dp),
    ) {
        // 顶栏：< ● 在线 设备名 ⋮
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "返回")
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isLit) Color(0xFF111827) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isLit) Color(0xFF22C55E) else Color(0xFF9CA3AF)),
                )
                Text(
                    if (isLit) "在线" else if (online == false) "离线" else "未知",
                    color = if (isLit) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            MoreMenu { open ->
                IconButton(onClick = open) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多")
                }
            }
        }

        // 桌面壁纸预览大卡片（整张可点击进入桌面） + 底部快捷栏
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 2.dp,
        ) {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (isTablet) Modifier.height(300.dp)
                            else Modifier.aspectRatio(16f / 9.5f),
                        )
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF020617), Color(0xFF0F172A), Color(0xFF1E3A8A)),
                            ),
                        )
                        .clickable { onConnect(os.deviceMode) },
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0x33000000), Color(0x99000000)),
                                ),
                            ),
                    )
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (connecting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("正在连接…", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text(
                                if (waiting) "等待上线…" else "进入桌面",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // 快捷功能栏
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    UuQuickAction(Icons.Outlined.Visibility, "观看模式") { onConnect(Mode.VIEW_ONLY) }
                    if (isComputer) {
                        UuQuickAction(Icons.Outlined.Terminal, "终端") { onConnect(null) }
                    }
                    if (os == OsKind.WINDOWS || os == OsKind.MAC) {
                        UuQuickAction(Icons.Outlined.Computer, "扩展屏") { onConnect(Mode.EXTENSION) }
                    }
                    MoreMenu { open ->
                        UuQuickAction(Icons.Outlined.Apps, "更多", pending = actionPending, onClick = open)
                    }
                }
            }
        }

        if (os == OsKind.WINDOWS) {
            key(device.id, device.hostKey) {
                QuickLaunch(device, connecting || waiting || actionPending) { onConnect(Mode.CONTROL) }
            }
        }

        if (connecting || waiting) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(onClick = onCancel) {
                    Text(if (waiting) "取消等待" else "取消连接")
                }
            }
        }

        if (error != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
    }
}

@Composable
private fun UuQuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    pending: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (pending) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
