package app.airhand.android.ui.session

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import app.airhand.android.R
import app.airhand.android.AirhandApp
import app.airhand.android.controller.Input
import app.airhand.android.controller.RemoteSession
import app.airhand.android.core.Codec
import app.airhand.android.core.OsKind
import app.airhand.android.core.Preset
import app.airhand.android.core.Quality
import app.airhand.android.data.MouseControl
import app.airhand.android.data.deviceKey
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val UuBlue = Color(0xFF1677FF)
private val UuBarBg = Color(0x990B0D12)
private val SideBarWidth = 52.dp
private val SideBarEdge = 4.dp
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

/** 竖排四按钮。各自保留触控区域，空白处不遮挡桌面。 */
@Composable
internal fun UuPhoneSideBar(
    onOpenMenu: () -> Unit,
    onKeyboard: () -> Unit,
    onShowDesktop: () -> Unit,
    onShowWindows: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    // 反向横屏时宽高不变，读取当前贴边一侧的 inset 才能及时更新摄像头位置。
    val endCutout = if (direction == LayoutDirection.Ltr) {
        cutout.getRight(density, direction)
    } else {
        cutout.getLeft(density, direction)
    }
    var frame by remember { mutableStateOf(Rect.Zero) }
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)
        .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
        .union(WindowInsets(bottom = bottomInset))
    Box(
        modifier.windowInsetsPadding(insets).padding(end = SideBarEdge),
        contentAlignment = Alignment.CenterEnd,
    ) {
        BoxWithConstraints(
            // 固定检测范围，避免图标模式缩窄后反复进入、离开挖孔区域。
            Modifier.width(SideBarWidth).fillMaxHeight().onGloballyPositioned { frame = it.boundsInWindow() },
            contentAlignment = Alignment.TopEnd,
        ) {
            val blocked = if (endCutout > 0) {
                ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects?.firstOrNull {
                    it.right > frame.left && it.left < frame.right && it.bottom > frame.top && it.top < frame.bottom
                }?.let { (it.top - frame.top).roundToInt() until (it.bottom - frame.top).roundToInt() }
            } else null
            val placement = remember(constraints.maxHeight, density, blocked) {
                with(density) {
                    placeSideButtons(constraints.maxHeight, 50.dp.roundToPx(), 40.dp.roundToPx(), 4.dp.roundToPx(), blocked)
                }
            }
            val compact = placement.buttonHeight == with(density) { 40.dp.roundToPx() }
            Column(
                Modifier.width(if (compact) 44.dp else SideBarWidth)
                    .padding(
                        top = with(density) { placement.top.toDp() },
                        bottom = with(density) { placement.bottom.toDp() },
                    )
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                @Composable fun action(index: Int, icon: ImageVector, label: String, click: () -> Unit) {
                    if (index > 0) {
                        val extra = if (index == placement.splitAfter) placement.extraGap else 0
                        Spacer(Modifier.height(4.dp + with(density) { extra.toDp() }))
                    }
                    Column(
                        Modifier.fillMaxWidth().height(if (compact) 40.dp else 50.dp)
                            .clip(RoundedCornerShape(14.dp)).background(UuBarBg).clickable(onClick = click),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icon, if (compact) label else null, tint = Color.White, modifier = Modifier.size(21.dp))
                        if (!compact) Text(label, color = Color.White, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
                    }
                }
                action(0, Icons.Outlined.Tune, "操作", onOpenMenu)
                action(1, Icons.Outlined.Keyboard, "键盘", onKeyboard)
                action(2, Icons.Outlined.DesktopWindows, "显示桌面", onShowDesktop)
                action(3, Icons.Outlined.GridView, "任务视图", onShowWindows)
            }
        }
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
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // 菜单是独立窗口，和远程画面使用相同的短边布局，展开时侧栏不跳位。
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window) {
            window.configureSessionEdges()
            onDispose { }
        }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss),
        ) {
            Row(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width((if (isTablet) 316.dp else 304.dp) + SideBarWidth + SideBarEdge)
                    .fillMaxHeight()
                    .clickable(enabled = false) {},
            ) {
                MaterialTheme(colorScheme = UuDarkColorScheme) {
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            color = UuDrawerBg,
                            contentColor = Color.White,
                        ) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                                    )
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

                            // 屏幕触控 | 鼠标指针 双段切换（按模式显示对应开关）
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
                                    if (mode == UiMode.TRACKPAD) {
                                        Row(
                                            Modifier.padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("显示鼠标按键", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                            Switch(
                                                checked = settings.showMouseButtons,
                                                onCheckedChange = { on -> app.updateSettings { it.copy(showMouseButtons = on) } },
                                            )
                                        }
                                        HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 4.dp))
                                        Row(
                                            Modifier.padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Outlined.VisibilityOff, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.hide_system_pointer), color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                            Switch(
                                                checked = settings.hideSystemPointer,
                                                onCheckedChange = { off -> app.updateSettings { it.copy(hideSystemPointer = off) } },
                                            )
                                        }
                                    } else {
                                        Row(
                                            Modifier.padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text("平板触控模式", color = Color.White, fontSize = 13.5.sp)
                                                Text(
                                                    "支持多点触控，建议玩原神、杀戮尖塔等游戏触屏版时开启。",
                                                    color = UuTextSub,
                                                    fontSize = 11.sp,
                                                    lineHeight = 14.sp,
                                                )
                                            }
                                            Switch(
                                                checked = settings.tabletTouchMode,
                                                onCheckedChange = { on -> app.updateSettings { it.copy(tabletTouchMode = on) } },
                                            )
                                        }
                                        HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 4.dp))
                                        Row(
                                            Modifier.padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("虚拟鼠标", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                            Switch(
                                                checked = settings.showVirtualMouse,
                                                onCheckedChange = { on -> app.updateSettings { it.copy(showVirtualMouse = on) } },
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 4.dp))
                                    MouseControlOptions(settings.mouseControls) { control, visible ->
                                        app.updateSettings {
                                            it.copy(mouseControls = if (visible) it.mouseControls + control else it.mouseControls - control)
                                        }
                                    }
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 4.dp))
                                    UuButtonSizeRow(
                                        scale = settings.mouseButtonScale,
                                        onScale = { v ->
                                            val clamped = (v * 10f).roundToInt() / 10f
                                            app.updateSettings { it.copy(mouseButtonScale = clamped.coerceIn(0.6f, 1.6f)) }
                                        },
                                    )
                                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(horizontal = 4.dp))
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
                    Text(stringResource(R.string.auto_rotate), color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.autoRotate,
                        onCheckedChange = { on -> app.updateSettings { it.copy(autoRotate = on) } },
                    )
                }
            }
        }
    }
}

private enum class AutoScrollDir(val dx: Int, val dy: Int, val arrow: String) {
    UP(0, 60, "↑"),
    DOWN(0, -60, "↓"),
    LEFT(60, 0, "←"),
    RIGHT(-60, 0, "→"),
}

@Composable
private fun MouseControlOptions(controls: Set<MouseControl>, onChange: (MouseControl, Boolean) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Mouse, null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.custom_mouse_controls), color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        Text("${controls.size}/${MouseControl.entries.size}", color = UuTextSub, fontSize = 12.sp)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
            modifier = Modifier.rotate(if (expanded) 90f else 0f), tint = UuTextSub)
    }
    if (!expanded) return
    Surface(color = Color(0xFF1E222A), shape = RoundedCornerShape(10.dp)) {
        Column {
            MouseControl.entries.forEach { control ->
                val visible = control in controls
                val label = when (control) {
                    MouseControl.LEFT -> R.string.game_mouse_left
                    MouseControl.RIGHT -> R.string.game_mouse_right
                    MouseControl.WHEEL -> R.string.mouse_wheel_slider
                    MouseControl.AUTO_SCROLL -> R.string.mouse_continuous_direction
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(visible, role = Role.Switch) { onChange(control, it) }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (control) {
                        MouseControl.LEFT -> UuMouseGlyph(0, Modifier.size(23.dp))
                        MouseControl.RIGHT -> UuMouseGlyph(1, Modifier.size(23.dp))
                        MouseControl.AUTO_SCROLL -> UuMouseGlyph(2, Modifier.size(23.dp))
                        MouseControl.WHEEL -> Box(Modifier.size(23.dp), contentAlignment = Alignment.Center) {
                            Text("↕", color = UuBlue, fontSize = 17.sp, lineHeight = 20.sp)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(label), color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Switch(checked = visible, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
private fun UuButtonSizeRow(scale: Float, onScale: (Float) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("按键大小", color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF374151))
                    .clickable(enabled = scale > 0.61f) { onScale(scale - 0.1f) },
                contentAlignment = Alignment.Center,
            ) {
                Text("−", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "${(scale * 100).roundToInt()}%",
                color = Color(0xFFE5E7EB),
                fontSize = 12.5.sp,
                modifier = Modifier.width(42.dp),
                textAlign = TextAlign.Center,
            )
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF374151))
                    .clickable(enabled = scale < 1.59f) { onScale(scale + 0.1f) },
                contentAlignment = Alignment.Center,
            ) {
                Text("+", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** 固定位置鼠标快捷按键：底部居中左/右键（支持按住拖拽选中）+ 右侧中段持续滚轮/上下滚轮条（适配手机与平板） */
@Composable
internal fun UuMouseControlsOverlay(
    session: RemoteSession,
    view: RemoteView,
    isTablet: Boolean,
    controls: Set<MouseControl>,
    scale: Float = 1.0f,
) {
    val s = scale.coerceIn(0.6f, 1.6f)
    val btnSize = (if (isTablet) 60.dp else 54.dp) * s
    val glyphSize = (if (isTablet) 28.dp else 25.dp) * s
    val sideEndPad = if (isTablet) 24.dp else 88.dp
    val bottomPad = if (isTablet) 36.dp else 26.dp
    val trackW = (if (isTablet) 40.dp else 36.dp) * s
    val trackH = (if (isTablet) 174.dp else 156.dp) * s
    val thumbW = (if (isTablet) 32.dp else 28.dp) * s
    val thumbH = (if (isTablet) 50.dp else 44.dp) * s

    var autoDir by remember(session, MouseControl.AUTO_SCROLL in controls) { mutableStateOf<AutoScrollDir?>(null) }
    var leftPressed by remember { mutableStateOf(false) }
    var rightPressed by remember { mutableStateOf(false) }
    var sliderOffsetPx by remember(session, MouseControl.WHEEL in controls) { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val maxSliderPx = with(density) { ((if (isTablet) 56.dp else 48.dp) * s).toPx() }

    // 持续滚轮：激活后按固定间隔持续发送滚轮事件
    LaunchedEffect(session, autoDir) {
        val dir = autoDir ?: return@LaunchedEffect
        while (true) {
            session.input(listOf(Input.wheel(dir.dx, dir.dy)))
            delay(45L)
        }
    }

    // 滚轮滑块：偏离中心时按拖动幅度持续滚动
    LaunchedEffect(session, sliderOffsetPx, maxSliderPx) {
        val norm = if (maxSliderPx > 0f) sliderOffsetPx / maxSliderPx else 0f
        if (abs(norm) < 0.08f) return@LaunchedEffect
        val step = (-norm * 120f).roundToInt().coerceIn(-180, 180)
        if (step == 0) return@LaunchedEffect
        while (true) {
            session.input(listOf(Input.wheel(0, step)))
            delay(45L)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 按住左/右键时，允许用另一根手指在画面任意位置拖动鼠标指针（实现框选/拖选文本）
        if (leftPressed || rightPressed) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(view) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            while (true) {
                                val event = awaitPointerEvent()
                                var moved = false
                                for (c in event.changes) {
                                    if (c.pressed) {
                                        val d = c.positionChange()
                                        if (d != Offset.Zero) {
                                            view.dragCursorBy(d.x, d.y)
                                            c.consume()
                                            moved = true
                                        }
                                    }
                                }
                                if (event.changes.none { it.pressed }) break
                                if (!moved) continue
                            }
                        }
                    },
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        ) {
            // 底部居中：左键 + 右键（支持单手按住拖动或双手配合拖动选中）
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPad),
                horizontalArrangement = Arrangement.spacedBy((if (isTablet) 28.dp else 22.dp) * s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (MouseControl.LEFT in controls) Box(
                    Modifier
                        .size(btnSize)
                        .clip(CircleShape)
                        .background(if (leftPressed) UuBlue.copy(alpha = 0.72f) else Color(0x66111827))
                        .pointerInput(session, view) {
                            val dragSlop = 6.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                leftPressed = true
                                session.input(listOf(Input.button(Input.LEFT, true)))
                                var dist = 0f
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val self = event.changes.firstOrNull { it.id == down.id }
                                        if (self == null || !self.pressed) break
                                        val d = self.positionChange()
                                        dist += abs(d.x) + abs(d.y)
                                        if (dist > dragSlop && d != Offset.Zero) {
                                            view.dragCursorBy(d.x, d.y)
                                        }
                                        self.consume()
                                        for (other in event.changes) {
                                            if (other.id != down.id && other.pressed) {
                                                val od = other.positionChange()
                                                if (od != Offset.Zero) {
                                                    view.dragCursorBy(od.x, od.y)
                                                    other.consume()
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    leftPressed = false
                                    session.input(listOf(Input.button(Input.LEFT, false)))
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    UuMouseGlyph(highlight = 0, Modifier.size(glyphSize))
                }

                if (MouseControl.RIGHT in controls) Box(
                    Modifier
                        .size(btnSize)
                        .clip(CircleShape)
                        .background(if (rightPressed) UuBlue.copy(alpha = 0.72f) else Color(0x66111827))
                        .pointerInput(session, view) {
                            val dragSlop = 6.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                rightPressed = true
                                session.input(listOf(Input.button(Input.RIGHT, true)))
                                var dist = 0f
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val self = event.changes.firstOrNull { it.id == down.id }
                                        if (self == null || !self.pressed) break
                                        val d = self.positionChange()
                                        dist += abs(d.x) + abs(d.y)
                                        if (dist > dragSlop && d != Offset.Zero) {
                                            view.dragCursorBy(d.x, d.y)
                                        }
                                        self.consume()
                                        for (other in event.changes) {
                                            if (other.id != down.id && other.pressed) {
                                                val od = other.positionChange()
                                                if (od != Offset.Zero) {
                                                    view.dragCursorBy(od.x, od.y)
                                                    other.consume()
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    rightPressed = false
                                    session.input(listOf(Input.button(Input.RIGHT, false)))
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    UuMouseGlyph(highlight = 1, Modifier.size(glyphSize))
                }
            }

            // 右侧中段：持续滚轮 + 普通上下滚轮滑条
            Row(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = sideEndPad),
                horizontalArrangement = Arrangement.spacedBy((if (isTablet) 14.dp else 12.dp) * s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 持续滚轮按键
                if (MouseControl.AUTO_SCROLL in controls) Box(
                    Modifier
                        .size(btnSize)
                        .clip(CircleShape)
                        .background(if (autoDir != null) UuBlue.copy(alpha = 0.85f) else Color(0x66111827))
                        .pointerInput(session) {
                            val threshold = 14.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var dx = 0f
                                var dy = 0f
                                var triggered = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val d = change.positionChange()
                                    dx += d.x
                                    dy += d.y
                                    change.consume()
                                    if (!triggered && (abs(dx) >= threshold || abs(dy) >= threshold)) {
                                        triggered = true
                                        autoDir = if (abs(dy) >= abs(dx)) {
                                            if (dy < 0f) AutoScrollDir.UP else AutoScrollDir.DOWN
                                        } else {
                                            if (dx < 0f) AutoScrollDir.LEFT else AutoScrollDir.RIGHT
                                        }
                                    }
                                }
                                if (!triggered) {
                                    if (autoDir != null) {
                                        autoDir = null
                                    } else {
                                        session.input(listOf(Input.button(Input.MIDDLE, true)))
                                        session.input(listOf(Input.button(Input.MIDDLE, false)))
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val activeDir = autoDir
                    if (activeDir != null) {
                        Text(activeDir.arrow, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    } else {
                        UuMouseGlyph(highlight = 2, Modifier.size(glyphSize))
                    }
                }

                // 普通上下滚轮滑条（拖多久滚多久）
                if (MouseControl.WHEEL in controls) Box(
                    Modifier
                        .width(trackW)
                        .height(trackH)
                        .clip(RoundedCornerShape(12.dp * s))
                        .background(Color(0x66111827))
                        .pointerInput(maxSliderPx) {
                            detectVerticalDragGestures(
                                onDragEnd = { sliderOffsetPx = 0f },
                                onDragCancel = { sliderOffsetPx = 0f },
                            ) { change, dragAmount ->
                                change.consume()
                                sliderOffsetPx = (sliderOffsetPx + dragAmount).coerceIn(-maxSliderPx, maxSliderPx)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .offset { IntOffset(0, sliderOffsetPx.roundToInt()) }
                            .width(thumbW)
                            .height(thumbH)
                            .clip(RoundedCornerShape(9.dp * s))
                            .background(Color(0xE6DCE5EE))
                            .border(1.dp, Color(0xFF6B7280), RoundedCornerShape(9.dp * s)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("▲", color = UuBlue, fontSize = 8.sp, lineHeight = 8.sp)
                            Box(Modifier.size(5.dp).clip(CircleShape).background(UuBlue))
                            Text("▼", color = UuBlue, fontSize = 8.sp, lineHeight = 8.sp)
                        }
                    }
                }
            }
        }
    }
}

/** highlight: 0=左键, 1=右键, 2=滚轮中键 */
@Composable
private fun UuMouseGlyph(highlight: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bodyColor = Color(0xE6DDE5DD)
        val strokeColor = Color(0xFF1F2937)
        val accent = Color(0xFF3B82F6)
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.14f, h * 0.06f),
            size = Size(w * 0.72f, h * 0.88f),
            cornerRadius = CornerRadius(w * 0.36f, w * 0.36f),
        )
        if (highlight == 0) {
            val leftPath = Path().apply {
                moveTo(w * 0.5f, h * 0.06f)
                lineTo(w * 0.5f, h * 0.44f)
                lineTo(w * 0.14f, h * 0.44f)
                lineTo(w * 0.14f, h * 0.32f)
                quadraticTo(w * 0.14f, h * 0.06f, w * 0.5f, h * 0.06f)
                close()
            }
            drawPath(leftPath, color = accent)
        } else if (highlight == 1) {
            val rightPath = Path().apply {
                moveTo(w * 0.5f, h * 0.06f)
                lineTo(w * 0.5f, h * 0.44f)
                lineTo(w * 0.86f, h * 0.44f)
                lineTo(w * 0.86f, h * 0.32f)
                quadraticTo(w * 0.86f, h * 0.06f, w * 0.5f, h * 0.06f)
                close()
            }
            drawPath(rightPath, color = accent)
        } else if (highlight == 2) {
            drawRoundRect(
                color = accent,
                topLeft = Offset(w * 0.42f, h * 0.18f),
                size = Size(w * 0.16f, h * 0.24f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            )
        }
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(w * 0.14f, h * 0.06f),
            size = Size(w * 0.72f, h * 0.88f),
            cornerRadius = CornerRadius(w * 0.36f, w * 0.36f),
            style = Stroke(width = w * 0.06f),
        )
        drawLine(strokeColor, Offset(w * 0.5f, h * 0.06f), Offset(w * 0.5f, h * 0.44f), strokeWidth = w * 0.04f)
    }
}
