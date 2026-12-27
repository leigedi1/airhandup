package app.airhand.android.ui.phone

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import app.airhand.android.ui.GlassTabRow
import app.airhand.android.ui.LocalGlassBackdrop
import app.airhand.android.ui.LocalGlassStyle
import app.airhand.android.ui.LocalNavigationHeight
import app.airhand.android.ui.glassPill
import app.airhand.android.ui.glassSource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.Mic
import android.speech.RecognizerIntent
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.StayCurrentLandscape
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.airhand.android.AirhandApp
import app.airhand.android.R
import app.airhand.android.controller.VideoDecoder
import app.airhand.android.core.Code
import app.airhand.android.core.Codec
import app.airhand.android.core.CrashLog
import app.airhand.android.core.Native
import app.airhand.android.core.UpdateChannel
import app.airhand.android.core.UpdateProblem
import app.airhand.android.core.UpdateState
import app.airhand.android.core.Updater
import app.airhand.android.data.AppLanguage
import app.airhand.android.core.RoutePolicy
import app.airhand.android.data.Relay
import app.airhand.android.data.SessionUiStyle
import app.airhand.android.data.GlassStyle
import app.airhand.android.data.Settings
import app.airhand.android.data.TouchMode
import app.airhand.android.data.WheelMode
import app.airhand.android.data.isBuiltinServer
import app.airhand.android.data.relay
import app.airhand.android.data.selectedRelay
import app.airhand.android.data.servers
import app.airhand.android.data.withRelay
import app.airhand.android.data.withoutRelay
import app.airhand.android.host.HostService
import app.airhand.android.host.HostState
import app.airhand.android.ui.ChoiceDialog
import app.airhand.android.ui.ConfirmDialog
import app.airhand.android.ui.EditTextDialog
import app.airhand.android.ui.Messages
import app.airhand.android.ui.FORK_URL
import app.airhand.android.ui.PROJECT_URL
import app.airhand.android.ui.QualityControls
import app.airhand.android.ui.SectionTitle
import app.airhand.android.ui.UpdateProxyDialog
import app.airhand.android.ui.languageName
import app.airhand.android.ui.openProjectPage
import app.airhand.android.ui.openUrl
import app.airhand.android.ui.rememberAppLanguage
import app.airhand.android.ui.session.Gestures
import app.airhand.android.ui.snapPercent
import app.airhand.android.ui.theme.Brand
import app.airhand.android.ui.theme.Mono
import app.airhand.android.ui.updateProxyName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SettingsCategory(val label: Int) {
    GENERAL(R.string.settings_general),
    VIDEO(R.string.settings_media),
    INPUT(R.string.settings_input),
    NETWORK_DEVICE(R.string.settings_network),
    ABOUT(R.string.settings_about),
}

private class SettingsGroup(
    val page: SettingsCategory,
    val title: Int,
    vararg val labels: Int,
    val keywords: String = "",
    val content: @Composable () -> Unit,
)

private fun SettingsGroup.searchText(ctx: android.content.Context) = buildString {
    append(ctx.getString(page.label)).append(' ').append(ctx.getString(title)).append(' ').append(keywords)
    labels.forEach { append(' ').append(ctx.getString(it)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsTab(
    modifier: Modifier,
    snackbar: SnackbarHostState,
    category: SettingsCategory,
    onCategory: (SettingsCategory) -> Unit,
    onOpenShare: () -> Unit,
) {
    val app = AirhandApp.instance
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState()
    val server by key(app.controller) { app.controller.server.collectAsState() }
    val devices by app.devices.flow.collectAsState()
    val host by HostState.flow.collectAsState()
    val paired = app.pairing.flow.collectAsState().value?.paired?.size ?: 0
    val crashes by CrashLog.summary.collectAsState()
    val update by app.updater.state.collectAsState()
    var language by rememberAppLanguage()
    var dialog by remember { mutableStateOf<String?>(null) }
    var editingServer by rememberSaveable { mutableStateOf<String?>(null) }
    val account by app.account.flow.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    val query = search.trim()
    val focus = LocalFocusManager.current
    val groups = listOfNotNull(
        SettingsGroup(
            SettingsCategory.GENERAL, R.string.account_title,
            R.string.account_login, R.string.account_password, R.string.account_email, R.string.account_bio,
            keywords = "注册 忘记密码 登录 找回密码 指纹 面部识别 重置密码 sign in password biometrics",
        ) {
            Item(Icons.Outlined.AccountCircle, stringResource(R.string.account_title),
                account.user?.username ?: stringResource(R.string.account_login)) {
                dialog = "account"
            }
        },
        SettingsGroup(
            SettingsCategory.GENERAL, R.string.quick_apps, R.string.quick_enter,
            keywords = "应用 启动 自动 进入桌面 快捷方式 quick launch",
        ) {
            Toggle(Icons.Outlined.Apps, stringResource(R.string.quick_enter), "", s.quickEnter) { enabled ->
                app.updateSettings { it.copy(quickEnter = enabled) }
            }
        },
        SettingsGroup(
            SettingsCategory.GENERAL, R.string.settings_appearance,
            R.string.settings_language, R.string.settings_home, R.string.settings_menu, R.string.settings_self, R.string.settings_menu_desc,
            R.string.glass_transparency, R.string.glass_refraction,
            keywords = "壁纸 封面 风格 预览 自连 首页 列表 毛玻璃 胶囊 透明度 畸变 折射 导航栏 搜索框 wallpaper cover glass blur distortion",
        ) {
            Item(Icons.Outlined.Language, stringResource(R.string.settings_language), languageName(language)) { dialog = "language" }
            GlassControls { style -> app.updateSettings { it.copy(glass = style) } }
            Toggle(
                Icons.Outlined.StayCurrentLandscape,
                stringResource(R.string.settings_home),
                "",
                s.homeUiStyle == SessionUiStyle.UU,
            ) { v ->
                app.updateSettings { it.copy(homeUiStyle = if (v) SessionUiStyle.UU else SessionUiStyle.CLASSIC) }
            }
            Toggle(
                Icons.Outlined.StayCurrentLandscape,
                stringResource(R.string.settings_menu),
                stringResource(R.string.settings_menu_desc),
                s.sessionUiStyle == SessionUiStyle.UU,
            ) { v ->
                app.updateSettings { it.copy(sessionUiStyle = if (v) SessionUiStyle.UU else SessionUiStyle.CLASSIC) }
            }
            Toggle(
                Icons.Outlined.DesktopWindows,
                stringResource(R.string.settings_self),
                "",
                s.showSelfDevice,
            ) { v ->
                app.updateSettings { it.copy(showSelfDevice = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.GENERAL, R.string.share_title,
            R.string.permissions, R.string.view_only, R.string.control, R.string.share_exclusive, R.string.perm_control,
            R.string.perm_audio, R.string.perm_notifications, R.string.perm_battery, R.string.share_pairing,
            keywords = "共享屏幕 无障碍 录屏 远程操作 通知 独占 省电 pairing accessibility",
        ) {
            Item(Icons.Outlined.VerifiedUser, stringResource(R.string.share_access),
                listOf(R.string.view_only, R.string.control, R.string.permissions)
                    .joinToString(" · ") { ctx.getString(it) }, onClick = onOpenShare)
        },
        SettingsGroup(
            SettingsCategory.GENERAL, R.string.settings_data,
            R.string.clear_devices,
            keywords = "历史 记录 history",
        ) {
            Item(
                Icons.Outlined.DeleteSweep,
                stringResource(R.string.clear_devices),
                stringResource(R.string.clear_devices_desc, devices.size),
                enabled = devices.isNotEmpty(),
            ) { dialog = "clear" }
            Text(
                stringResource(R.string.data_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 72.dp, end = 20.dp, top = 4.dp),
            )
        },
        SettingsGroup(
            SettingsCategory.VIDEO, R.string.cat_video,
            R.string.default_quality, R.string.hud_resolution, R.string.hud_fps, R.string.hud_bitrate,
            R.string.codec, R.string.quality_adaptive, R.string.preset_saver, R.string.preset_balanced,
            R.string.preset_smooth, R.string.preset_hd, R.string.preset_native,
            keywords = "FPS HEVC H264 H265 AV1 编码 解码 帧数 码率 画质 清晰度 bitrate",
        ) {
            QualityControls(
                q = s.quality(),
                preferred = Codec.fromWire(s.codec),
                available = VideoDecoder.decodable,
                onQuality = { q -> app.updateSettings { it.withQuality(q) } },
                onCodec = { c -> app.updateSettings { it.copy(codec = c?.wire.orEmpty()) } },
            )
        },
        SettingsGroup(
            SettingsCategory.VIDEO, R.string.settings_display,
            R.string.show_stats, R.string.auto_rotate,
            keywords = "横屏 旋转 统计",
        ) {
            Toggle(Icons.Outlined.Speed, stringResource(R.string.show_stats), stringResource(R.string.show_stats_desc), s.showStats) { v ->
                app.updateSettings { it.copy(showStats = v) }
            }
            Toggle(Icons.Outlined.StayCurrentLandscape, stringResource(R.string.auto_rotate), stringResource(R.string.auto_rotate_desc), s.autoRotate) { v ->
                app.updateSettings { it.copy(autoRotate = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.VIDEO, R.string.cat_audio,
            R.string.play_audio, R.string.av_sync,
            keywords = "声音 延迟 sound",
        ) {
            Toggle(Icons.AutoMirrored.Outlined.VolumeUp, stringResource(R.string.play_audio), stringResource(R.string.play_audio_desc), s.audio) { v ->
                app.updateSettings { it.copy(audio = v) }
            }
            Toggle(Icons.Outlined.Sync, stringResource(R.string.av_sync), stringResource(R.string.av_sync_desc), s.avSync) { v ->
                app.updateSettings { it.copy(avSync = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.INPUT, R.string.cat_mouse_touch,
            R.string.touch_mode, R.string.local_cursor,
            keywords = "指针 触控板 触屏 手势 trackpad",
        ) {
            Item(Icons.Outlined.Gesture, stringResource(R.string.touch_mode), touchModeName(s.touchMode)) { dialog = "mode" }
            Toggle(Icons.Outlined.Mouse, stringResource(R.string.local_cursor), stringResource(R.string.local_cursor_desc), s.localCursor) { v ->
                app.updateSettings { it.copy(localCursor = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.INPUT, R.string.scroll_section_mouse,
            R.string.wheel_speed, R.string.wheel_mode, R.string.smooth_wheel, R.string.reverse_wheel,
            keywords = "滚动 反向 scroll",
        ) {
            Item(Icons.Outlined.Speed, stringResource(R.string.wheel_speed), stringResource(R.string.percent, s.wheelSpeed)) { dialog = "wheelSpeed" }
            Item(Icons.Outlined.Mouse, stringResource(R.string.wheel_mode), wheelModeName(s.wheelMode)) { dialog = "wheelMode" }
            Toggle(Icons.Outlined.Gesture, stringResource(R.string.smooth_wheel), stringResource(R.string.smooth_wheel_desc), s.smoothWheel) { v ->
                app.updateSettings { it.copy(smoothWheel = v) }
            }
            Toggle(Icons.Outlined.SwapVert, stringResource(R.string.reverse_wheel), stringResource(R.string.reverse_wheel_desc), s.reverseWheel) { v ->
                app.updateSettings { it.copy(reverseWheel = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.INPUT, R.string.scroll_section_touch,
            R.string.touch_scroll_speed, R.string.touch_scroll_fling,
            keywords = "手势 滑动 惯性 scroll",
        ) {
            Item(Icons.Outlined.TouchApp, stringResource(R.string.touch_scroll_speed), stringResource(R.string.percent, s.touchScrollSpeed)) { dialog = "touchScrollSpeed" }
            Toggle(Icons.Outlined.Gesture, stringResource(R.string.touch_scroll_fling), stringResource(R.string.touch_scroll_fling_desc), s.touchScrollFling) { v ->
                app.updateSettings { it.copy(touchScrollFling = v) }
            }
        },
        SettingsGroup(
            SettingsCategory.INPUT, R.string.cat_keyboard,
            R.string.double_tap_keyboard, R.string.nav_keys,
            keywords = "虚拟键盘 导航键 游戏",
        ) {
            Toggle(Icons.Outlined.Keyboard, stringResource(R.string.double_tap_keyboard), stringResource(R.string.double_tap_keyboard_desc), s.doubleTapKeyboard) { v ->
                app.updateSettings { it.copy(doubleTapKeyboard = v) }
            }
            Toggle(Icons.Outlined.Navigation, stringResource(R.string.nav_keys), stringResource(R.string.nav_keys_desc), s.navKeys) { v ->
                app.updateSettings { it.copy(navKeys = v) }
            }
            Text(
                stringResource(R.string.on_screen_keys_game_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 72.dp, end = 20.dp, top = 4.dp),
            )
        },
        SettingsGroup(
            SettingsCategory.INPUT, R.string.terminal,
            R.string.terminal_font_size, R.string.terminal_auto_keyboard, R.string.terminal_haptics,
            keywords = "字体 振动 font",
        ) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.terminal_font_size, s.terminalFont), modifier = Modifier.weight(1f))
                fun resize(size: Int) {
                    app.updateSettings { it.copy(terminalFont = size) }
                    app.terminals.value.forEach { it.setFont(size) }
                }
                IconButton(enabled = s.terminalFont > Settings.TERMINAL_FONT_MIN, onClick = { resize(s.terminalFont - 1) }) {
                    Icon(Icons.Outlined.Remove, stringResource(R.string.terminal_font_smaller))
                }
                IconButton(enabled = s.terminalFont < Settings.TERMINAL_FONT_MAX, onClick = { resize(s.terminalFont + 1) }) {
                    Icon(Icons.Outlined.Add, stringResource(R.string.terminal_font_larger))
                }
            }
            Surface(color = Color(0xFF0B0D14), shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Text("~ $ echo Airhandup\nAirhandup\n~ $ ▎", Modifier.padding(16.dp), fontFamily = Mono, fontSize = s.terminalFont.sp,
                    lineHeight = (s.terminalFont * 1.25f).sp, color = Color(0xFFE3E6EF))
            }
            Toggle(Icons.Outlined.Keyboard, stringResource(R.string.terminal_auto_keyboard), stringResource(R.string.terminal_auto_keyboard_desc), s.terminalAutoKeyboard) { v ->
                app.updateSettings { it.copy(terminalAutoKeyboard = v) }
            }
            Toggle(Icons.Outlined.Vibration, stringResource(R.string.terminal_haptics), stringResource(R.string.terminal_haptics_desc), s.terminalHaptics) { v ->
                app.updateSettings { it.copy(terminalHaptics = v) }
            }
        },
        SettingsGroup(SettingsCategory.INPUT, R.string.menu_help, R.string.terminal_help) {
            Text(stringResource(R.string.terminal_help), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium)
        },
        SettingsGroup(
            SettingsCategory.NETWORK_DEVICE, R.string.settings_server,
            R.string.server_add, R.string.server_primary, R.string.server_fingerprint,
            R.string.route_preference,
            keywords = "中转 节点 证书 直连 路由 relay p2p",
        ) {
            for (relay in s.servers) {
                val selected = relay == s.selectedRelay
                val builtin = isBuiltinServer(relay.server)
                val label = when {
                    builtin -> "内置服务器"
                    relay.server == s.server -> stringResource(R.string.server_primary)
                    else -> relay.label
                }
                val detail = if (builtin) {
                    listOfNotNull(
                        "地址和证书不可编辑",
                        if (selected) Messages.server(ctx, server) else null,
                    ).joinToString("\n")
                } else {
                    listOfNotNull(
                        relay.server.takeUnless { it == label },
                        if (selected) Messages.server(ctx, server) else null,
                        when {
                            relay.fingerprint.isNotBlank() -> "${stringResource(R.string.server_fingerprint)} · ${relay.fingerprint.take(16)}…"
                            relay.remembered != null -> stringResource(R.string.fingerprint_learned, "${relay.remembered.take(16)}…")
                            else -> stringResource(R.string.fingerprint_none)
                        },
                    ).joinToString("\n")
                }
                Item(Icons.Outlined.Dns, label, detail) { editingServer = relay.server }
            }
            if (s.relays.size < Relay.MAX_EXTRA) {
                TextButton(onClick = { editingServer = "" }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Icon(Icons.Outlined.Add, null)
                    Text(stringResource(R.string.server_add))
                }
            }
            Text(
                stringResource(R.string.server_multi_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            Item(Icons.Outlined.Speed, stringResource(R.string.route_preference), stringResource(Messages.routeName(s.route))) { dialog = "route" }
        },
        SettingsGroup(
            SettingsCategory.NETWORK_DEVICE, R.string.settings_this_device,
            R.string.device_name, R.string.share_new_code, R.string.settings_paired,
            keywords = "配对码 控制码 改名",
        ) {
            Item(Icons.Outlined.Smartphone, stringResource(R.string.device_name), app.settings.deviceName()) { dialog = "name" }
            val saved = host.code ?: app.hostCodes.displayCode()
            Item(
                Icons.Outlined.Refresh,
                stringResource(R.string.share_new_code),
                if (saved != null) stringResource(R.string.settings_current_code, Code.format(saved)) else stringResource(R.string.settings_no_code),
                enabled = saved != null,
            ) { dialog = "newCode" }
            Item(
                Icons.Outlined.VerifiedUser,
                stringResource(R.string.settings_paired),
                if (paired > 0) pluralStringResource(R.plurals.settings_paired_count, paired, paired) else stringResource(R.string.settings_paired_none),
                enabled = paired > 0,
            ) { dialog = "forgetPaired" }
        },
        SettingsGroup(
            SettingsCategory.ABOUT, R.string.settings_about,
            R.string.version,
            keywords = "GitHub Airhandup",
        ) {
            Item(Icons.Outlined.Info, stringResource(R.string.version), stringResource(R.string.version_value, Updater.currentLabel, Native.protocolVersion()))
            Item(Icons.Outlined.Link, "GitHub", PROJECT_URL) { openProjectPage(ctx) }
            Item(Icons.Outlined.Link, "GitHub (Airhandup)", FORK_URL) { openUrl(ctx, FORK_URL) }
        },
        if (app.updater.enabled) SettingsGroup(SettingsCategory.ABOUT, R.string.update_title,
            R.string.update_channel, R.string.update_auto, R.string.update_check, R.string.update_proxy, R.string.update_notes, R.string.update_source,
            keywords = "下载 升级 安装 update",
        ) {
            UpdateItems(update, s, onChannel = { dialog = "updateChannel" }, onProxy = { dialog = "updateProxy" }) { v ->
                app.updateSettings { it.copy(checkUpdates = v) }
            }
        } else null,
        SettingsGroup(
            SettingsCategory.ABOUT, R.string.settings_diagnostics,
            R.string.crash_log,
            keywords = "闪退 日志 crash",
        ) {
            Item(
                Icons.Outlined.BugReport,
                stringResource(R.string.crash_log),
                if (crashes.count == 0) {
                    stringResource(R.string.crash_log_none)
                } else {
                    pluralStringResource(R.plurals.crash_log_count, crashes.count, crashes.count, Messages.ago(ctx, crashes.latest))
                },
                enabled = crashes.count > 0,
            ) { dialog = "crashLog" }
        },
    )
    val pages = SettingsCategory.entries
    val pager = rememberPagerState(initialPage = category.ordinal) { pages.size }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { onCategory(pages[it]) }
    }
    LaunchedEffect(category) {
        if (!pager.isScrollInProgress && category.ordinal != pager.currentPage) pager.scrollToPage(category.ordinal)
    }
    fun clearSearch() {
        search = ""
        focus.clearFocus()
    }
    BackHandler(search.isNotEmpty()) { clearSearch() }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                search = it
                focus.clearFocus()
            }
        }
    }
    val density = LocalDensity.current
    val navigationHeight = LocalNavigationHeight.current
    val showTabs = query.isBlank() && !WindowInsets.isImeVisible
    var searchHeight by remember { mutableStateOf(72.dp) }
    var tabsHeight by remember { mutableStateOf(56.dp) }
    val listPadding = PaddingValues(
        top = searchHeight,
        bottom = navigationHeight + (if (showTabs) tabsHeight else 0.dp) + 14.dp,
    )
    Box(modifier) {
        Box(Modifier.fillMaxSize().glassSource()) {
            if (query.isNotBlank()) {
                // 只缓存检索文本，开关和对话框仍使用当前状态。
                val index = remember(LocalConfiguration.current, app.updater.enabled) { groups.map { it.searchText(ctx) } }
                val terms = query.split(' ')
                val matches = groups.filterIndexed { i, _ -> terms.all { index[i].contains(it, ignoreCase = true) } }
                SettingsList(matches, listPadding, query)
            } else {
                HorizontalPager(
                    state = pager, modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.Top,
                ) { index ->
                    SettingsList(groups.filter { it.page == pages[index] }, listPadding)
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopCenter)
                .onSizeChanged { searchHeight = with(density) { it.height.toDp() } }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            TextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(stringResource(R.string.settings_search)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = if (search.isEmpty()) {
                    {
                        IconButton(onClick = {
                            val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            try {
                                voice.launch(intent)
                            } catch (_: android.content.ActivityNotFoundException) {
                                scope.launch { snackbar.showSnackbar(ctx.getString(R.string.voice_missing)) }
                            } catch (_: SecurityException) {
                                scope.launch { snackbar.showSnackbar(ctx.getString(R.string.voice_denied)) }
                            }
                        }) { Icon(Icons.Outlined.Mic, stringResource(R.string.voice_search)) }
                    }
                } else {
                    { IconButton(onClick = ::clearSearch) { Icon(Icons.Outlined.Close, stringResource(R.string.clear)) } }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().glassPill(),
                shape = RoundedCornerShape(50),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        if (showTabs) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = navigationHeight)
                    .onSizeChanged { tabsHeight = with(density) { it.height.toDp() } },
            ) {
                SettingsTabs(pages[pager.currentPage]) { target ->
                    focus.clearFocus()
                    scope.launch { pager.animateScrollToPage(target.ordinal) }
                }
            }
        }
    }

    editingServer?.let { address ->
        ServerDialog(s, address.takeIf { it.isNotEmpty() }, onDismiss = { editingServer = null })
    }
    when (dialog) {
        "account" -> AccountDialog(onDismiss = { dialog = null })
        "route" -> ChoiceDialog(
            title = stringResource(R.string.route_preference),
            options = RoutePolicy.entries,
            selected = s.route,
            label = { policy ->
                Column {
                    Text(stringResource(Messages.routeName(policy)))
                    Text(stringResource(Messages.routeHint(policy)), style = MaterialTheme.typography.bodySmall)
                }
            },
            onDismiss = { dialog = null },
            onSelect = { policy ->
                dialog = null
                app.updateSettings { it.copy(route = policy) }
            },
        )
        "language" -> ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries,
            selected = language,
            label = { Text(languageName(it)) },
            onDismiss = { dialog = null },
            onSelect = {
                dialog = null
                if (it != language) {
                    app.language = it
                    language = it
                }
            },
        )
        "name" -> EditTextDialog(
            title = stringResource(R.string.device_name),
            initial = s.deviceName,
            placeholder = app.settings.deviceName(),
            supporting = stringResource(R.string.device_name_hint),
            onDismiss = { dialog = null },
            onSave = { v ->
                dialog = null
                app.updateSettings { it.copy(deviceName = v.trim()) }
            },
        )
        "newCode" -> ConfirmDialog(
            title = stringResource(R.string.share_new_code_title),
            text = stringResource(R.string.share_new_code_text),
            confirm = stringResource(R.string.share_new_code),
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                if (host.running) {
                    HostService.newCode()
                } else {
                    // 没在共享：忘掉保存的控制码，下次共享时服务器分配新的（旧的绑定 180 天不用会被清理）；
                    // 配对也全部重来（和共享时更换控制码一样）：新的配对码，配对过的都忘掉
                    app.hostCodes.save(null)
                    app.pairing.save(null)
                    HostState.update { it.copy(code = null) }
                    scope.launch { snackbar.showSnackbar(ctx.getString(R.string.settings_code_reset)) }
                }
            },
        )
        "forgetPaired" -> ConfirmDialog(
            title = stringResource(R.string.share_forget_paired_title),
            text = stringResource(R.string.share_forget_paired_text),
            confirm = stringResource(R.string.forget),
            destructive = true,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                app.forgetPaired()
            },
        )
        "mode" -> ChoiceDialog(
            title = stringResource(R.string.touch_mode),
            options = TouchMode.entries,
            selected = s.touchMode,
            label = { m ->
                Column {
                    Text(touchModeName(m))
                    Text(touchModeDesc(m), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            onDismiss = { dialog = null },
            onSelect = { m ->
                dialog = null
                app.updateSettings { it.copy(touchMode = m) }
            },
        )
        "wheelSpeed" -> PercentSliderDialog(
            title = stringResource(R.string.wheel_speed),
            initial = s.wheelSpeed,
            min = Settings.WHEEL_SPEED_MIN,
            max = Settings.WHEEL_SPEED_MAX,
            step = Settings.WHEEL_SPEED_STEP,
            onDismiss = { dialog = null },
            onSave = { p ->
                dialog = null
                app.updateSettings { it.copy(wheelSpeed = p) }
            },
        )
        "wheelMode" -> ChoiceDialog(
            title = stringResource(R.string.wheel_mode),
            options = WheelMode.entries,
            selected = s.wheelMode,
            label = { m ->
                Column {
                    Text(wheelModeName(m))
                    Text(wheelModeDesc(m), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            onDismiss = { dialog = null },
            onSelect = { m ->
                dialog = null
                app.updateSettings { it.copy(wheelMode = m) }
            },
        )
        "touchScrollSpeed" -> PercentSliderDialog(
            title = stringResource(R.string.touch_scroll_speed),
            initial = s.touchScrollSpeed,
            min = Settings.TOUCH_SCROLL_MIN,
            max = Gestures.maxScrollPercent(LocalDensity.current.density, Settings.TOUCH_SCROLL_STEP),
            step = Settings.TOUCH_SCROLL_STEP,
            onDismiss = { dialog = null },
            onSave = { p ->
                dialog = null
                app.updateSettings { it.copy(touchScrollSpeed = p) }
            },
        )
        "updateProxy" -> UpdateProxyDialog(s.updateProxy) { dialog = null }
        "updateChannel" -> ChoiceDialog(
            title = stringResource(R.string.update_channel),
            options = UpdateChannel.entries,
            selected = s.updateChannel,
            label = { c ->
                Column {
                    Text(updateChannelName(c))
                    Text(
                        stringResource(if (c == UpdateChannel.STABLE) R.string.update_channel_stable_desc else R.string.update_channel_prerelease_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            onDismiss = { dialog = null },
            onSelect = { c ->
                dialog = null
                app.updateSettings { it.copy(updateChannel = c) }
            },
        )
        "crashLog" -> CrashLogDialog(
            onDismiss = { dialog = null },
            onCopy = { text ->
                dialog = null
                app.clipboard.write(text, "Airhandup crash log")
                scope.launch { snackbar.showSnackbar(ctx.getString(R.string.copied)) }
            },
            onShare = { text ->
                dialog = null
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Airhandup crash log")
                    .putExtra(Intent.EXTRA_TEXT, text)
                runCatching { ctx.startActivity(Intent.createChooser(send, null)) }
            },
            onClear = {
                dialog = null
                scope.launch {
                    withContext(Dispatchers.IO) { CrashLog.clear() }
                    snackbar.showSnackbar(ctx.getString(R.string.crash_log_cleared))
                }
            },
        )
        "clear" -> ConfirmDialog(
            title = stringResource(R.string.clear_devices),
            text = stringResource(R.string.clear_devices_confirm),
            confirm = stringResource(R.string.clear),
            destructive = true,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                app.devices.clear()
            },
        )
    }
}

@Composable
private fun SettingsList(
    groups: List<SettingsGroup>,
    contentPadding: PaddingValues,
    query: String = "",
) {
    val searching = query.isNotEmpty()
    val scroll = rememberLazyListState()
    if (searching) LaunchedEffect(query) { scroll.scrollToItem(0) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = scroll,
        contentPadding = contentPadding,
    ) {
        if (groups.isEmpty()) item {
            Text(
                stringResource(R.string.settings_no_results), Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(groups, key = { it.title }) { group ->
            val title = stringResource(group.title)
            val page = stringResource(group.page.label)
            if ((title != page && group.title != R.string.account_title) || searching) {
                SectionTitle(if (!searching || page == title) title else "$page  ›  $title")
            } else Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(vertical = 8.dp)) { group.content() }
            }
        }
    }
}

@Composable
private fun SettingsTabs(category: SettingsCategory, onCategory: (SettingsCategory) -> Unit) {
    val pages = SettingsCategory.entries
    Box(Modifier.padding(horizontal = 16.dp)) {
        GlassTabRow(
            labels = pages.map { it.label },
            selectedIndex = category.ordinal,
            onSelect = { onCategory(pages[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 崩溃日志：说明记了什么、内容预览（复制之前看得到里面有什么），复制 / 分享 / 清除。
 * 复制、分享的是全部（[CrashLog.export]，不超过 GitHub 一条评论的长度）
 */
@Composable
private fun CrashLogDialog(onDismiss: () -> Unit, onCopy: (String) -> Unit, onShare: (String) -> Unit, onClear: () -> Unit) {
    val text by produceState<String?>(null) { value = withContext(Dispatchers.IO) { CrashLog.export() } }
    val ready = !text.isNullOrEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.crash_log)) },
        text = {
            Column {
                Text(stringResource(R.string.crash_log_text), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Text(
                        text?.take(CRASH_PREVIEW_CHARS) ?: "…",
                        fontFamily = Mono,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp),
                    )
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { text?.let(onShare) }, enabled = ready) { Text(stringResource(R.string.share)) }
                TextButton(onClick = { text?.let(onCopy) }, enabled = ready) { Text(stringResource(R.string.copy)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onClear) { Text(stringResource(R.string.clear), color = MaterialTheme.colorScheme.error) }
        },
    )
}

/**
 * 自动更新（关于页里，见 core/Update.kt）：现在怎么样（点一下检查 / 更新 / 重试 / 继续安装）、更新说明、更新通道、自动检查
 */
@Composable
private fun UpdateItems(
    state: UpdateState,
    settings: Settings,
    onChannel: () -> Unit,
    onProxy: () -> Unit,
    onAuto: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val updater = AirhandApp.instance.updater
    val release = state.release
    val manual = !updater.canInstall || (state is UpdateState.Failed && state.problem == UpdateProblem.Conflict)
    val title = when {
        state is UpdateState.Installing -> stringResource(R.string.update_continue)
        state is UpdateState.Downloading -> stringResource(R.string.update_title)
        release != null && manual -> stringResource(R.string.update_download, release.displayVersion)
        release != null -> stringResource(R.string.update_install, release.displayVersion)
        else -> stringResource(R.string.update_check)
    }
    val retry = stringResource(R.string.update_retry)
    val status = Messages.update(ctx, state) + if (state is UpdateState.Failed) " · $retry" else ""
    Item(
        Icons.Outlined.SystemUpdate,
        title,
        status,
        enabled = state !is UpdateState.Checking && state !is UpdateState.Downloading,
        warn = state is UpdateState.Failed,
    ) {
        if (release != null || state is UpdateState.Installing) updater.install(ctx) else updater.check()
    }
    Item(
        Icons.Outlined.Description,
        stringResource(if (release == null) R.string.update_source else R.string.update_notes),
        "GitHub · ${Updater.REPO}",
    ) { updater.openPage(ctx) }
    val editable = state !is UpdateState.Downloading && state !is UpdateState.Installing
    Item(Icons.Outlined.NewReleases, stringResource(R.string.update_channel), updateChannelName(settings.updateChannel), enabled = editable, onClick = onChannel)
    if (updater.supportsProxy) {
        Item(Icons.Outlined.Speed, stringResource(R.string.update_proxy), updateProxyName(settings.updateProxy), enabled = editable, onClick = onProxy)
    }
    Toggle(Icons.Outlined.Update, stringResource(R.string.update_auto), stringResource(R.string.update_auto_desc), settings.checkUpdates, onAuto)
    val note = when {
        !updater.canInstall -> R.string.update_debug_note
        release != null -> R.string.update_restart_note
        else -> null
    }
    if (note != null) {
        Text(
            stringResource(note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 72.dp, end = 20.dp, top = 4.dp),
        )
    }
}

@Composable
fun updateChannelName(c: UpdateChannel): String = stringResource(
    when (c) {
        UpdateChannel.STABLE -> R.string.update_channel_stable
        UpdateChannel.PRERELEASE -> R.string.update_channel_prerelease
    },
)

/** 预览只显示开头这么多（长文本放进 Text 里会卡），复制、分享的是全部 */
private const val CRASH_PREVIEW_CHARS = 8_000

fun validServer(v: String) = Relay.validAddress(v)

@Composable
private fun ServerDialog(settings: Settings, original: String?, onDismiss: () -> Unit) {
    val app = AirhandApp.instance
    val old = original?.let { settings.relay(it) }
    val primary = original == settings.server
    val builtin = original != null && isBuiltinServer(original)
    if (builtin && original != null) {
        var confirmDelete by rememberSaveable { mutableStateOf(false) }
        if (confirmDelete) {
            ConfirmDialog(
                title = stringResource(R.string.server_remove),
                text = "删除后，需要添加其他中转服务器才能连接。",
                confirm = stringResource(R.string.server_remove),
                destructive = true,
                onDismiss = { confirmDelete = false },
                onConfirm = {
                    if (!app.serverInUse(original)) app.updateSettings { it.withoutRelay(original) }
                    onDismiss()
                },
            )
            return
        }
        val inUse = app.serverInUse(original)
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("内置服务器") },
            text = {
                Text(
                    if (inUse) "正在使用内置服务器，地址和证书无法修改。"
                    else "内置服务器的地址和证书无法修改。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            dismissButton = {
                if (!inUse) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.server_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("关闭") }
            },
        )
        return
    }
    var address by rememberSaveable { mutableStateOf(original.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var fp by rememberSaveable { mutableStateOf(old?.fingerprint.orEmpty()) }
    var forget by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val addressError = when {
        !validServer(address) -> R.string.server_address_invalid
        settings.servers.any { it.server != original && it.server.equals(address.trim(), true) } -> R.string.server_duplicate
        else -> null
    }
    val badFp = Relay.normalizeFp(fp) == null
    val inUse = original != null && (app.serverInUse(original) || primary && HostState.value.running)
    val onlyRename = old != null && name.trim() != old.name && address == original && fp == old.fingerprint && !forget
    if (removing && original != null && !primary) {
        ConfirmDialog(
            title = stringResource(R.string.server_remove),
            text = stringResource(R.string.server_remove_text, original),
            confirm = stringResource(R.string.server_remove),
            destructive = true,
            onDismiss = { removing = false },
            onConfirm = {
                if (!app.serverInUse(original)) app.updateSettings { it.withoutRelay(original) }
                onDismiss()
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(when {
            primary -> R.string.server_primary
            old == null -> R.string.server_add
            else -> R.string.server_edit
        })) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (inUse) Text(stringResource(R.string.server_in_use), color = MaterialTheme.colorScheme.primary)
                if (!primary) OutlinedTextField(
                    name, { name = it.filterNot(Char::isISOControl).take(Relay.MAX_NAME) },
                    label = { Text(stringResource(R.string.server_name)) }, singleLine = true,
                )
                OutlinedTextField(
                    address, { address = it }, label = { Text(stringResource(R.string.server_address)) },
                    placeholder = { Text("relay.example.com:4433") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    readOnly = inUse, isError = addressError != null && address.isNotEmpty(),
                    supportingText = { Text(stringResource(addressError?.takeIf { address.isNotEmpty() } ?: R.string.server_address_hint)) },
                )
                OutlinedTextField(
                    fp, { fp = it }, label = { Text(stringResource(R.string.server_fingerprint)) },
                    readOnly = inUse, isError = badFp, maxLines = 4,
                    supportingText = { Text(stringResource(if (badFp) R.string.fingerprint_invalid else R.string.fingerprint_hint)) },
                )
                if (old?.remembered != null && address.trim().equals(original, true) && fp.isBlank()) {
                    Text(stringResource(R.string.fingerprint_learned, old.remembered), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.toggleable(forget, enabled = !inUse, role = Role.Checkbox) { forget = it },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(forget, onCheckedChange = null, enabled = !inUse)
                        Text(stringResource(R.string.server_forget), Modifier.padding(10.dp))
                    }
                }
                if (old != null && !primary) TextButton(onClick = { removing = true }, enabled = !inUse) {
                    Text(stringResource(R.string.server_remove), color = if (inUse) Color.Unspecified else MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = addressError == null && !badFp && (!inUse || onlyRename),
                onClick = {
                    app.updateSettings { it.withRelay(original, address, fp, name, forget) }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun GlassControls(onSave: (GlassStyle) -> Unit) {
    var style by LocalGlassStyle.current
    val refractionAvailable = LocalGlassBackdrop.current?.canRefract == true
    val default = GlassStyle()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        GlassSlider(
            stringResource(R.string.glass_transparency), style.transparency,
            onChange = { style = style.copy(transparency = it) },
            onFinish = { onSave(style) },
        )
        if (refractionAvailable) {
            GlassSlider(
                stringResource(R.string.glass_refraction), style.refraction,
                onChange = { style = style.copy(refraction = it) },
                onFinish = { onSave(style) },
            )
        }
        TextButton(
            modifier = Modifier.align(Alignment.End),
            enabled = style != default,
            onClick = { style = default; onSave(default) },
        ) { Text(stringResource(R.string.glass_reset)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlassSlider(title: String, value: Int, onChange: (Int) -> Unit, onFinish: () -> Unit) {
    val percent = "$value%"
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(percent, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    Slider(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = title
            stateDescription = percent
        },
        value = value.toFloat(),
        valueRange = 0f..100f,
        onValueChange = { onChange((it + .5f).toInt().coerceIn(0, 100)) },
        onValueChangeFinished = onFinish,
        thumb = {
            Box(
                Modifier.size(22.dp).shadow(3.dp, CircleShape)
                    .background(Color.White, CircleShape)
                    .border(1.dp, colors.primary.copy(alpha = .3f), CircleShape),
            )
        },
        track = { slider ->
            Box(Modifier.fillMaxWidth().height(6.dp).background(colors.surfaceContainerHighest, CircleShape)) {
                Box(Modifier.fillMaxWidth(slider.value / 100f).height(6.dp).background(colors.primary, CircleShape))
            }
        },
    )
}

@Composable
private fun Item(
    icon: ImageVector,
    title: String,
    value: String,
    enabled: Boolean = true,
    warn: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (value.isBlank()) null else {
            { Text(value, color = if (warn) Brand.warn else Color.Unspecified, maxLines = 3) }
        },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = if (onClick != null && enabled) {
            { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp),
    )
}

@Composable
internal fun Toggle(icon: ImageVector, title: String, desc: String, value: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(
        icon, title, desc,
        modifier = Modifier.toggleable(value, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(checked = value, onCheckedChange = null)
    }
}

/** 开关和权限按钮只占标题行，说明可用到右边缘，不被挤成一窄列。 */
@Composable
internal fun SettingRow(
    icon: ImageVector,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    problem: String? = null,
    trailing: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val showIcon = maxWidth >= 200.dp * LocalDensity.current.fontScale
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showIcon) {
                    Icon(icon, null, tint = colors.primary)
                    Spacer(Modifier.width(16.dp))
                }
                Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium)
                trailing()
            }
        }
        if (desc.isNotBlank()) Text(desc, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.warn) }
    }
}

@Composable
fun touchModeName(m: TouchMode): String = stringResource(
    when (m) {
        TouchMode.AUTO -> R.string.mode_auto
        TouchMode.TRACKPAD -> R.string.mode_trackpad
        TouchMode.TOUCH -> R.string.mode_touch
    },
)

@Composable
fun touchModeDesc(m: TouchMode): String = stringResource(
    when (m) {
        TouchMode.AUTO -> R.string.mode_auto_desc
        TouchMode.TRACKPAD -> R.string.mode_trackpad_desc
        TouchMode.TOUCH -> R.string.mode_touch_desc
    },
)

@Composable
fun wheelModeName(m: WheelMode): String = stringResource(
    when (m) {
        WheelMode.ADAPTIVE -> R.string.wheel_mode_adaptive
        WheelMode.LINEAR -> R.string.wheel_mode_linear
    },
)

@Composable
fun wheelModeDesc(m: WheelMode): String = stringResource(
    when (m) {
        WheelMode.ADAPTIVE -> R.string.wheel_mode_adaptive_desc
        WheelMode.LINEAR -> R.string.wheel_mode_linear_desc
    },
)

/** 百分比设置（[min]..[max]，按 [step] 取整）：拖动滑块，保存时才写进设置 */
@Composable
private fun PercentSliderDialog(
    title: String,
    initial: Int,
    min: Int,
    max: Int,
    step: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var value by remember(initial, min, max) { mutableIntStateOf(initial.coerceIn(min, max)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.percent, min), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.percent, value), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.percent, max), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Slider(
                    value = value.toFloat(),
                    onValueChange = { value = snapPercent(it, min, max, step) },
                    valueRange = min.toFloat()..max.toFloat(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
