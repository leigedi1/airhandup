package app.airhand.android.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.airhand.android.AirhandApp
import app.airhand.android.controller.RemoteSession
import app.airhand.android.core.Codec
import app.airhand.android.core.OsKind
import app.airhand.android.core.Preset
import app.airhand.android.core.Quality
import app.airhand.android.data.deviceKey
import kotlin.math.roundToInt

private val UuBlue = Color(0xFF1677FF)
private val UuBarBg = Color(0xE60B0D12)
private val UuDrawerBg = Color(0xEC1B1F27)
private val UuCardBg = Color(0xFF2B303A)
private val UuTextSub = Color(0xFFB4BDCB)

private val UuDarkColorScheme = darkColorScheme(
    primary = UuBlue,
    onPrimary = Color.White,
    secondary = UuBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E3A5F),
    onSecondaryContainer = Color.White,
    surface = UuDrawerBg,
    onSurface = Color.White,
    background = UuDrawerBg,
    onBackground = Color.White,
    surfaceVariant = UuCardBg,
    onSurfaceVariant = UuTextSub,
    surfaceContainer = UuCardBg,
    surfaceContainerLow = Color(0xFF232832),
    surfaceContainerHigh = Color(0xFF343B47),
    surfaceContainerHighest = Color(0xFF3E4654),
    outline = Color(0xFF4B5563),
    outlineVariant = Color(0xFF374151),
)

/** 手机端右侧常驻工具栏（对标图一：操作 / 键盘 / 显示桌面 / 展示所有窗口） */
@Composable
internal fun UuPhoneSideBar(
    onOpenMenu: () -> Unit,
    onKeyboard: () -> Unit,
    onShowDesktop: () -> Unit,
    onShowWindows: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .width(62.dp)
            .fillMaxHeight()
            .background(UuBarBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UuBarAction(Icons.Outlined.Tune, "操作", onOpenMenu)
        UuBarAction(Icons.Outlined.Keyboard, "键盘", onKeyboard)
        UuBarAction(Icons.Outlined.DesktopWindows, "显示桌面", onShowDesktop)
        UuBarAction(Icons.Outlined.GridView, "展示所有\n窗口", onShowWindows)
    }
}

@Composable
private fun UuBarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = Color(0xFFE5E7EB), modifier = Modifier.size(22.dp))
        Text(
            label,
            color = Color(0xFFD1D5DB),
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** 平板端可拖动、自动吸附左右边缘的悬浮菜单按钮（对标图五） */
@Composable
internal fun UuTabletFloatingButton(onClick: () -> Unit) {
    var snapRight by rememberSaveable { mutableStateOf(true) }
    var yFraction by rememberSaveable { mutableFloatStateOf(0.06f) }
    var dragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val density = LocalDensity.current
        val btnSize = 44.dp
        val maxW = with(density) { (maxWidth - btnSize - 16.dp).toPx().coerceAtLeast(0f) }
        val maxH = with(density) { (maxHeight - btnSize - 16.dp).toPx().coerceAtLeast(0f) }
        val baseX = if (snapRight) maxW else 0f
        val curX = (if (dragging) dragX else baseX).coerceIn(0f, maxW)
        val curY = (maxH * yFraction).coerceIn(0f, maxH)

        Box(
            Modifier
                .offset { IntOffset(curX.roundToInt() + 8, curY.roundToInt() + 8) }
                .size(btnSize)
                .clip(CircleShape)
                .background(Color(0xC81C212B))
                .border(1.dp, Color(0x44FFFFFF), CircleShape)
                .pointerInput(maxW, maxH) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = true
                            dragX = if (snapRight) maxW else 0f
                        },
                        onDragEnd = {
                            dragging = false
                            snapRight = dragX >= maxW / 2f
                        },
                        onDragCancel = { dragging = false },
                    ) { change, delta ->
                        change.consume()
                        dragX = (dragX + delta.x).coerceIn(0f, maxW)
                        if (maxH > 0f) yFraction = (yFraction + delta.y / maxH).coerceIn(0f, 1f)
                    }
                }
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Tune, "操作", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

/** UU 风格远程菜单抽屉（对标图二、图三、图六） */
@Composable
internal fun UuSessionMenu(
    session: RemoteSession,
    isTablet: Boolean,
    mode: UiMode,
    gameOn: Boolean,
    onGameToggle: (Boolean) -> Unit,
    onMode: (UiMode) -> Unit,
    onRotate: () -> Unit,
    onKeyboard: () -> Unit,
    onShowDesktop: () -> Unit,
    onShowWindows: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
    renderSubPage: @Composable (SessionPage) -> Unit,
) {
    val app = AirhandApp.instance
    val settings by app.settings.flow.collectAsState()
    val audioOn by session.audioOn.collectAsState()
    val access by session.access.collectAsState()
    val privacy by session.privacyState.collectAsState()
    var subPage by remember { mutableStateOf<SessionPage?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss),
        ) {
            Row(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .clickable(enabled = false) {},
            ) {
                MaterialTheme(colorScheme = UuDarkColorScheme) {
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        Surface(
                            modifier = Modifier
                                .width(if (isTablet) 316.dp else 304.dp)
                                .fillMaxHeight(),
                            color = UuDrawerBg,
                            contentColor = Color.White,
                        ) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.safeDrawing)
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (subPage != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { subPage = null }) {
                                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = Color.White)
                                        }
                                        Text(
                                            when (subPage) {
                                                SessionPage.VIDEO -> "显示"
                                                SessionPage.AUDIO -> "安全与声音"
                                                SessionPage.MOUSE_TOUCH -> "外设与指针"
                                                SessionPage.KEYBOARD -> "系统快捷操作"
                                                SessionPage.CLIPBOARD -> "更多"
                                                else -> "返回"
                                            },
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.weight(1f))
                                        IconButton(onClick = onDismiss) {
                                            Icon(Icons.Outlined.Close, "关闭", tint = Color(0xFFD1D5DB))
                                        }
                                    }
                                    if (subPage == SessionPage.VIDEO) {
                                        UuDisplaySubPage(session = session)
                                    } else {
                                        renderSubPage(subPage!!)
                                    }
                                } else {
                            // 顶部方块快捷按钮行（图二）
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                UuTopTile(Icons.Outlined.ExitToApp, "退出远控", false, Modifier.weight(1f), onDisconnect)
                                UuTopTile(Icons.Outlined.ScreenRotation, "旋转屏幕", false, Modifier.weight(1f), onRotate)
                                UuTopTile(
                                    if (audioOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                                    "声音",
                                    audioOn,
                                    Modifier.weight(1f),
                                ) { session.setAudio(!audioOn) }
                                UuTopTile(
                                    Icons.Outlined.Visibility,
                                    "仅观看",
                                    access.viewOnly,
                                    Modifier.weight(1f),
                                ) {
                                    if (access.locked == false) session.setViewOnly(!access.viewOnly)
                                }
                            }

                            Text("操作", color = Color(0xFF9CA3AF), fontSize = 12.sp)

                            // 按键映射
                            Surface(color = UuCardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.SportsEsports, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text("启用按键映射", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Switch(checked = gameOn, onCheckedChange = onGameToggle)
                                }
                            }

                            // 屏幕触控 | 鼠标指针 双段切换 + 隐藏系统鼠标
                            Surface(color = UuCardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(Color(0xFF1E222A))
                                            .padding(3.dp),
                                    ) {
                                        UuSegBtn("屏幕触控", mode == UiMode.TOUCH, Modifier.weight(1f)) { onMode(UiMode.TOUCH) }
                                        UuSegBtn("鼠标指针", mode == UiMode.TRACKPAD, Modifier.weight(1f)) { onMode(UiMode.TRACKPAD) }
                                    }
                                    Row(
                                        Modifier.padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.VisibilityOff, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("隐藏系统鼠标", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                        Switch(
                                            checked = !settings.localCursor,
                                            onCheckedChange = { off -> app.updateSettings { it.copy(localCursor = !off) } },
                                        )
                                    }
                                    Row(
                                        Modifier.padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.Speed, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("性能浮窗", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                        Switch(
                                            checked = settings.showStats,
                                            onCheckedChange = { on -> app.updateSettings { it.copy(showStats = on) } },
                                        )
                                    }
                                }
                            }

                            // 分组列表（图三）
                            Surface(color = UuCardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    UuMenuRow(Icons.Outlined.Monitor, "显示") { subPage = SessionPage.VIDEO }
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))
                                    UuMenuRow(Icons.Outlined.Security, "安全") {
                                        subPage = if (privacy != null) SessionPage.AUDIO else SessionPage.QUICK
                                    }
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))
                                    UuMenuRow(Icons.Outlined.Usb, "外设") { subPage = SessionPage.MOUSE_TOUCH }
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))
                                    UuMenuRow(Icons.Outlined.MoreHoriz, "更多") { subPage = SessionPage.CLIPBOARD }
                                }
                            }

                            Surface(color = UuCardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                UuMenuRow(Icons.Outlined.Apps, "系统快捷操作") { subPage = SessionPage.KEYBOARD }
                            }

                            if (privacy != null && privacy!!.usable) {
                                Surface(color = UuCardBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.Security, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text("防窥黑屏", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                        Switch(
                                            checked = privacy!!.active,
                                            onCheckedChange = { on ->
                                                session.setPrivacy(on)
                                                app.devices.setAutoPrivacy(deviceKey(session.server, session.code), on)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }

                // 右侧快捷条（手机常驻、平板展开菜单时显示，对标图二/图六）
                UuPhoneSideBar(
                    onOpenMenu = onDismiss,
                    onKeyboard = { onDismiss(); onKeyboard() },
                    onShowDesktop = onShowDesktop,
                    onShowWindows = onShowWindows,
                )
            }
        }
    }
}
}

@Composable
private fun UuTopTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) UuBlue else UuCardBg)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun UuSegBtn(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) UuBlue else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) Color.White else Color(0xFFD1D5DB),
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun UuMenuRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color(0xFFE5E7EB), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Color(0xFF9CA3AF))
    }
}

@Composable
private fun UuDisplaySubPage(session: RemoteSession) {
    val app = AirhandApp.instance
    val settings by app.settings.flow.collectAsState()
    val quality by session.quality.collectAsState()
    val displays by session.displays.collectAsState()
    val currentDisplay by session.currentDisplay.collectAsState()
    val encoder by session.encoder.collectAsState()
    val hello by session.hello.collectAsState()
    val hostCodecs = hello?.codecs ?: emptyList()
    var customBitrateTab by remember { mutableStateOf(false) }

    val updateQuality: (Quality) -> Unit = { q ->
        session.setQuality(q)
    }

    val mbPerMin = (quality.kbps * 60.0 / 8.0 / 1024.0).coerceAtLeast(0.5)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("帧率与画面", color = UuTextSub, fontSize = 12.sp)

        // 帧率分段选择器
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(UuCardBg)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf(30, 60, 90, 120).forEach { fps ->
                val active = quality.fps == fps
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) UuBlue else Color.Transparent)
                        .clickable { updateQuality(quality.copy(fps = fps)) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "${fps}帧",
                        color = if (active) Color.White else Color(0xFFD1D5DB),
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (active) {
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier
                                .width(14.dp)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }
                }
            }
        }

        // 预设画质 / 自定义码率
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(UuCardBg)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                UuSegBtn("预设画质", !customBitrateTab, Modifier.weight(1f)) { customBitrateTab = false }
                UuSegBtn("自定义码率", customBitrateTab, Modifier.weight(1f)) { customBitrateTab = true }
            }
            if (!customBitrateTab) {
                val activePreset = Preset.match(quality)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Preset.entries.forEach { p ->
                        val active = activePreset == p
                        val label = when (p) {
                            Preset.SAVER -> "省流"
                            Preset.BALANCED -> "均衡"
                            Preset.SMOOTH -> "流畅"
                            Preset.HD -> "高清"
                            Preset.NATIVE -> "原画"
                        }
                        val pq = p.quality(quality.codec)
                        val sub = "${Quality.mbps(pq.kbps)}M"
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) UuBlue else Color.Transparent)
                                .clickable { updateQuality(pq) }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                label,
                                color = if (active) Color.White else Color(0xFFD1D5DB),
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            Text(
                                sub,
                                color = if (active) Color(0xE6FFFFFF) else UuTextSub,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf(2000 to "2M", 4000 to "4M", 8000 to "8M", 16000 to "16M", 30000 to "30M", 50000 to "50M").forEach { (kbps, text) ->
                        val active = quality.kbps == kbps
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) UuBlue else Color.Transparent)
                                .clickable { updateQuality(quality.copy(kbps = kbps)) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text,
                                color = if (active) Color.White else Color(0xFFD1D5DB),
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        Text(
            "使用流量时，预估消耗：${String.format("%.0f", mbPerMin)} MB/分钟",
            color = UuTextSub,
            fontSize = 11.5.sp,
        )

        // 多显示屏与分辨率 / 编码
        Text("多显示屏管理", color = UuTextSub, fontSize = 12.sp)
        Surface(color = UuCardBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                displays.forEachIndexed { idx, d ->
                    val active = d.index == currentDisplay
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { if (!active) session.selectDisplay(d.index) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (active) UuBlue else Color(0xFF6B7280), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (active) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(UuBlue))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (d.name.isBlank()) "显示屏 ${idx + 1}" else d.name,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${d.width}×${d.height}", color = UuTextSub, fontSize = 11.5.sp)
                    }
                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))
                }

                // 分辨率
                val resChoices = listOf(540, 720, 1080, 1440, 2160, 0)
                val resLabel = if (quality.maxShort == 0) "原画" else "${quality.maxShort}p"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            val nextIdx = (resChoices.indexOf(quality.maxShort) + 1) % resChoices.size
                            updateQuality(quality.copy(maxShort = resChoices[nextIdx]))
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("分辨率", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Text(resLabel, color = Color(0xFF69B1FF), fontSize = 13.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Color(0xFF9CA3AF), modifier = Modifier.size(18.dp))
                }
                HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))

                // 编码格式
                val codecChoices = listOf<Codec?>(null) + hostCodecs.ifEmpty { listOf(Codec.H264, Codec.H265, Codec.AV1) }
                val curCodec = Codec.fromWire(settings.codec)
                val codecLabel = when (curCodec) {
                    null -> "自动"
                    Codec.H264 -> "H.264"
                    Codec.H265 -> "H.265"
                    Codec.AV1 -> "AV1"
                    else -> curCodec.name
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            val curIdx = codecChoices.indexOf(curCodec).coerceAtLeast(0)
                            val next = codecChoices[(curIdx + 1) % codecChoices.size]
                            session.setCodec(next)
                            app.updateSettings { it.copy(codec = next?.wire ?: "") }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("编码格式", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Text(codecLabel, color = Color(0xFF69B1FF), fontSize = 13.sp)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Color(0xFF9CA3AF), modifier = Modifier.size(18.dp))
                }
            }
        }

        if (encoder != null) {
            Text(
                "正在使用 ${encoder!!.codec.name} ${encoder!!.width}×${encoder!!.height} (${if (encoder!!.hardware) "硬件" else "软件"})",
                color = UuTextSub,
                fontSize = 11.5.sp,
            )
        }

        // 显示开关
        Surface(color = UuCardBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("顶部显示状态信息", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.showStats,
                        onCheckedChange = { on -> app.updateSettings { it.copy(showStats = on) } },
                    )
                }
                HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 14.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("重力感应自动旋转", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.autoRotate,
                        onCheckedChange = { on -> app.updateSettings { it.copy(autoRotate = on) } },
                    )
                }
            }
        }
    }
}
