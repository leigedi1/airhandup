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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import app.airhand.android.core.OsKind
import app.airhand.android.data.deviceKey
import kotlin.math.roundToInt

private val UuBlue = Color(0xFF1677FF)
private val UuBarBg = Color(0xE60B0D12)
private val UuDrawerBg = Color(0xEC1B1F27)
private val UuCardBg = Color(0xFF2B303A)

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
                Surface(
                    modifier = Modifier
                        .width(if (isTablet) 316.dp else 296.dp)
                        .fillMaxHeight(),
                    color = UuDrawerBg,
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
                                Text("返回", color = Color.White, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = onDismiss) {
                                    Icon(Icons.Outlined.Close, "关闭", tint = Color(0xFFD1D5DB))
                                }
                            }
                            renderSubPage(subPage!!)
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
