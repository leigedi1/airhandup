package app.airhand.android.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import app.airhand.android.AirhandApp
import app.airhand.android.R
import app.airhand.android.controller.RemoteSession
import app.airhand.android.core.CrashLog
import app.airhand.android.core.UpdateState
import app.airhand.android.host.HostState
import app.airhand.android.ui.phone.ConnectTab
import app.airhand.android.ui.phone.SettingsCategory
import app.airhand.android.ui.phone.SettingsTab
import app.airhand.android.ui.phone.ShareTab
import app.airhand.android.ui.session.SessionActivity
import app.airhand.android.ui.terminal.TerminalActivity
import app.airhand.android.ui.theme.AirhandTheme
import app.airhand.android.ui.tv.TvActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * 手机 / 平板的主界面：三个页签
 *
 * * **远程**：输入控制码连接别的设备，下面是连接过的设备，点一下就连；
 * * **共享本机**：让别人看 / 操作这台手机（控制码、谁在看、权限）；
 * * **设置**：服务器、本机名称、默认画质和操作方式等。
 *
 * 从电视的桌面打开（或者在电视上点了手机图标）时转到 [TvActivity]。
 */
class MainActivity : AirhandActivity() {
    private val tab = mutableIntStateOf(TAB_CONNECT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AirhandApp.isTv(this)) {
            startActivity(Intent(this, TvActivity::class.java))
            finish()
            return
        }
        tab.intValue = savedInstanceState?.getInt(EXTRA_TAB) ?: intent.getIntExtra(EXTRA_TAB, TAB_CONNECT)
        enableEdgeToEdge()
        setContent {
            AirhandTheme {
                PhoneHome(tab.intValue) { tab.intValue = it }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(EXTRA_TAB, tab.intValue)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_TAB)) tab.intValue = intent.getIntExtra(EXTRA_TAB, TAB_CONNECT)
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_CONNECT = 0
        const val TAB_SHARE = 1
        const val TAB_SETTINGS = 2
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneHome(tab: Int, onTab: (Int) -> Unit) {
    val app = AirhandApp.instance
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val host by HostState.flow.collectAsState()
    val session by app.session.collectAsState()
    val terminal by app.terminal.collectAsState()
    var category by rememberSaveable { mutableStateOf(SettingsCategory.GENERAL) }

    // 在主界面初始化一次，切换底部标签时不重复拉取账户。
    LaunchedEffect(app) { app.account.init() }

    // 连上了（或者在等对方上线时对方上线了）：打开远程画面
    LaunchedEffect(session) {
        val s = session ?: return@LaunchedEffect
        var opened = false
        s.phase.collect { p ->
            if (p is RemoteSession.Phase.Live && !opened && s.server == app.controller.address) {
                opened = true
                ctx.startActivity(Intent(ctx, SessionActivity::class.java))
            }
        }
    }

    // 远程终端也一样：连上了（或者等的电脑上线了）打开终端界面
    LaunchedEffect(terminal) {
        val s = terminal ?: return@LaunchedEffect
        s.phase.collect { p ->
            if (p is RemoteSession.Phase.Live && !s.presented && app.terminal.value === s && s.server == app.controller.address) {
                s.presented = true
                ctx.startActivity(Intent(ctx, TerminalActivity::class.java))
            }
        }
    }

    // 自动检查更新（打开了的话，最多 6 小时一次）。自动检查找到了新版本：提示一次，点"更新"就下载安装
    LaunchedEffect(Unit) {
        app.updater.autoCheck()
        app.updater.state.collect { st ->
            if (st is UpdateState.Available && app.updater.announce(st.release)) {
                val r = snackbar.showSnackbar(
                    ctx.getString(R.string.update_found, st.release.displayVersion),
                    ctx.getString(R.string.update_now),
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (r == SnackbarResult.ActionPerformed) app.updater.install(ctx)
            }
        }
    }

    // 之前意外退出过（闪退、无响应、正在用的时候被系统杀掉，见 CrashLog）：提示一次，可以去设置里复制崩溃日志反馈
    LaunchedEffect(Unit) {
        CrashLog.unseen.first { it }
        withContext(Dispatchers.IO) { CrashLog.markSeen() }
        val r = snackbar.showSnackbar(
            ctx.getString(R.string.crash_log_notice),
            ctx.getString(R.string.crash_log_view),
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (r == SnackbarResult.ActionPerformed) {
            category = SettingsCategory.ABOUT
            onTab(MainActivity.TAB_SETTINGS)
        }
    }

    val backdrop = rememberGlassBackdrop()
    // 拖动中只更新玻璃预览，结束后由设置页保存。
    val glass = remember(app) { mutableStateOf(app.settings.value.glass) }
    val keyboardOpen = WindowInsets.isImeVisible
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalGlassStyle provides glass) {
        Scaffold(
            modifier = Modifier.imePadding(),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { if (!keyboardOpen) FloatingNavigation(tab, host.running, onTab) },
        ) { padding ->
            // 底部留白放在各页滚动内容的末尾，让页面经过悬浮按钮下方。
            CompositionLocalProvider(LocalNavigationHeight provides padding.calculateBottomPadding()) {
                Box(Modifier.fillMaxSize().padding(
                    start = padding.calculateStartPadding(direction),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(direction),
                )) {
                    val page = Modifier.fillMaxSize()
                    when (tab) {
                        MainActivity.TAB_SETTINGS -> SettingsTab(
                            page, snackbar, category, onCategory = { category = it },
                            onOpenShare = { onTab(MainActivity.TAB_SHARE) },
                        )
                        MainActivity.TAB_SHARE -> Box(page.glassSource()) { ShareTab(page, snackbar) }
                        else -> Box(page.glassSource()) {
                            ConnectTab(page, snackbar, onOpenSettings = {
                                category = SettingsCategory.NETWORK_DEVICE
                                onTab(MainActivity.TAB_SETTINGS)
                            })
                        }
                    }
                }
            }
        }
    }
}
