package app.airhand.android.controller

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.airhand.android.core.AccountStore
import app.airhand.android.core.Native
import app.airhand.android.core.OsKind
import app.airhand.android.core.Problem
import app.airhand.android.core.ServerState
import app.airhand.android.data.DeviceStore
import app.airhand.android.data.SavedDevice
import app.airhand.android.data.SettingsStore
import app.airhand.android.data.relay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * 控制端与中转服务器的连接（Rust 的 `ControllerService`）：应用在前台、或者有会话时保持连接，
 * 掉线后 Rust 那边自动重连。应用退到后台、也没有会话一段时间后断开，省电。
 */
class ControllerClient(private val settings: SettingsStore, val address: String, private val devices: DeviceStore, private val accounts: AccountStore) {
    private val lock = Any()

    @Volatile
    private var handle = 0L
    private var foreground = false
    private var disposed = false
    private var users = 0
    private val main = Handler(Looper.getMainLooper())
    private val stopLater = Runnable {
        synchronized(lock) {
            if (!foreground && users == 0) stopLocked()
        }
    }

    private val _server = MutableStateFlow<ServerState>(ServerState.Connecting)
    val server: StateFlow<ServerState> = _server.asStateFlow()

    private val presence = DevicePresence(address)
    val devicePresence = presence.online
    private var presenceJob: Job? = null

    /** watchDevices 只更新 Rust 本地订阅，不等待网络。在锁内提交，避免新旧列表乱序。 */
    private fun refreshPresenceLocked() {
        val active = handle != 0L && foreground && _server.value == ServerState.Connected
        val command = presence.replace(if (active) devices.flow.value else emptyList())
        syncPrivacyLocked(active)
        if (command == null) return
        if (handle != 0L) Native.ctlCall(handle, command.toString())
    }

    // 查询不占用设备操作队列。取消时即使旧 JNI 调用还在返回，也不能覆盖新指令的结果。
    private val privacyReads = mutableMapOf<String, Job>()
    private val privacyKeys = mutableMapOf<String, String>()
    // 授权和发送不能交错。特别是开关指令不能被同时发出的状态查询覆盖。
    private val privacyLock = Mutex()
    private val privacyAt = mutableMapOf<String, Long>()
    private val privacyCooldown = mutableMapOf<String, Long>()

    // Use a fresh permit on every connection, including reconnects and quick app requests.
    internal fun connectWithAccess(h: Long, cmd: JSONObject, cancelled: () -> Boolean): JSONObject {
        fun failure(kind: String) = JSONObject().put("err", JSONObject().put("kind", kind))
        val token = accounts.flow.value.token
        if (cmd.isNull("pairing") && token.isNotEmpty()) {
            val scope = when {
                cmd.optBoolean("terminal") -> "terminal"
                cmd.has("extension") -> "extension"
                cmd.optBoolean("viewOnly") -> "viewOnly"
                else -> "desktop"
            }
            val cloud = runCatching {
                val key = JSONObject(Native.ctlCall(h, """{"cmd":"controllerPublicKey"}""")).getString("key")
                accounts.prepareAccess(address, cmd.getString("code"), key, scope, cmd.has("takeoverAccount"))
            }.getOrNull()
            if (token != accounts.flow.value.token) return failure("pairingRequired")
            if (cloud != null) {
                if (!cmd.isNull("hostKey") && !cloud.equals(cmd.getString("hostKey"), true)) {
                    return failure("hostKeyChanged")
                }
                cmd.put("hostKey", cloud)
            }
        }
        if (cancelled() || h != handle) return failure("notConnected")
        return JSONObject(Native.ctlCall(h, cmd.toString()))
    }

    private suspend fun privacyCall(h: Long, device: SavedDevice, action: DeviceAction?): JSONObject? =
        privacyLock.withLock {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val token = accounts.flow.value.token
            val wire = action?.wire ?: "privacyStatus"
            val pinned = device.hostKey?.takeIf { it.isNotBlank() }
            val cloud = runCatching {
                val key = JSONObject(Native.ctlCall(h, """{"cmd":"controllerPublicKey"}""")).getString("key")
                accounts.preparePrivacy(device, key, wire)
            }.getOrNull()
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (token != accounts.flow.value.token) return@withLock null
            if (cloud != null && pinned != null && !cloud.equals(pinned, true)) {
                return@withLock JSONObject("""{"err":{"kind":"hostKeyChanged"}}""")
            }
            val key = pinned ?: cloud ?: return@withLock JSONObject("""{"ok":"pairingRequired"}""")
            val target = device.copy(hostKey = key)
            val command = if (action == null) Commands.privacyStatus(target) else Commands.deviceAction(target, action)
            val reply = runCatching { JSONObject(Native.ctlCall(h, command.toString())) }.getOrNull()
            if (reply?.optJSONObject("err")?.optString("kind") == "rateLimited") {
                synchronized(lock) { privacyCooldown[device.id] = android.os.SystemClock.elapsedRealtime() + 60_000 }
            }
            reply
        }
    private val _privacy = MutableStateFlow<Map<String, DevicePrivacy>>(emptyMap())
    internal val privacy = _privacy.asStateFlow()

    private fun invalidatePrivacyLocked(id: String) {
        privacyReads.remove(id)?.cancel()
        privacyKeys.remove(id)
        privacyAt.remove(id)
        _privacy.value -= id
    }

    private fun syncPrivacyLocked(active: Boolean) {
        val candidates = if (!active) emptyMap() else devices.flow.value.filter {
            it.server.equals(address, true) &&
                (OsKind.of(it.hostOs) == OsKind.WINDOWS || OsKind.of(it.hostOs) == OsKind.MAC)
        }.associateBy { it.id }
        val online = devicePresence.value
        for (id in privacyKeys.keys.toList()) {
            val d = candidates[id]
            if (d == null || d.hostKey.orEmpty() != privacyKeys[id] || online[d.code] == false) {
                invalidatePrivacyLocked(id)
            }
        }
    }

    // 只在打开菜单、回到前台或操作结束后刷新；不再为设备列表创建连接。
    internal fun refreshPrivacy(device: SavedDevice) = synchronized(lock) {
        val h = handle
        val id = device.id
        val key = device.hostKey.orEmpty()
        val parent = presenceJob ?: return@synchronized
        if (h == 0L || !foreground || _server.value != ServerState.Connected ||
            device.code in _pendingActions.value || !device.server.equals(address, true) ||
            devices.flow.value.none { it.id == id && it.hostKey.orEmpty() == key }
        ) return@synchronized
        if (privacyKeys[id] != key) invalidatePrivacyLocked(id)
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < (privacyCooldown[id] ?: 0L)) {
            _privacy.value += id to DevicePrivacy.UNKNOWN
            return@synchronized
        }
        if (id in privacyReads || now - (privacyAt[id] ?: -5000L) < 1200L) return@synchronized
        privacyKeys[id] = key
        privacyReads[id] = CoroutineScope(parent + Dispatchers.IO).launch {
            val reply = privacyCall(h, device, null)
            synchronized(lock) {
                ensureActive()
                privacyReads.remove(id)
                if (handle == h && foreground && privacyKeys[id] == key) {
                    privacyAt[id] = android.os.SystemClock.elapsedRealtime()
                    _privacy.value += id to DevicePrivacy.parse(reply)
                }
            }
        }
    }

    private val _hostOnline = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** 在等的被控端（6 位控制码）重新上线了 */
    val hostOnline: SharedFlow<String> = _hostOnline.asSharedFlow()

    private val _pendingActions = MutableStateFlow<Set<String>>(emptySet())
    val pendingActions = _pendingActions.asStateFlow()

    /** 与桌面和终端会话互不影响。即使页面重建，同一设备也只能有一个操作在途。 */
    suspend fun deviceAction(
        device: SavedDevice,
        action: DeviceAction,
        minutes: Int? = null,
        account: AccountStore? = null,
    ): Problem? {
        if (!device.server.equals(address, ignoreCase = true)) return Problem("notConnected")
        val isPrivacy = action == DeviceAction.PRIVACY_ON || action == DeviceAction.PRIVACY_OFF
        var feedback: DevicePrivacy? = null
        val h = synchronized(lock) {
            if (isPrivacy && android.os.SystemClock.elapsedRealtime() < (privacyCooldown[device.id] ?: 0L)) {
                return Problem("rateLimited")
            }
            if (handle == 0L || server.value != ServerState.Connected) return Problem("notConnected")
            if (device.code in _pendingActions.value) return Problem("hostBusy")
            _pendingActions.value += device.code
            if (isPrivacy) {
                invalidatePrivacyLocked(device.id)
            }
            acquire()
            handle
        }
        return try {
            withContext(Dispatchers.IO) {
                if (isPrivacy) {
                    val reply = privacyCall(h, device, action)
                    val report = DevicePrivacy.parse(reply)
                    feedback = report
                    return@withContext when (report) {
                        DevicePrivacy.ON, DevicePrivacy.OFF, DevicePrivacy.TEMPORARY, DevicePrivacy.PENDING -> null
                        DevicePrivacy.FAILED -> Problem("deviceActionFailed")
                        else -> DeviceAction.problem(reply)
                    }
                }
                // 单次账户授权不能覆盖已保存的设备身份。
                val target = run {
                    val token = accounts.flow.value.token
                    val pinned = device.hostKey?.takeIf { it.isNotBlank() }
                    val cloud = runCatching {
                        val key = JSONObject(Native.ctlCall(h, """{"cmd":"controllerPublicKey"}""")).getString("key")
                        if (action.isShutdownTimer) account?.prepareShutdownTimer(device, key, minutes ?: 0)
                        else accounts.prepareAccess(address, device.code, key, action.wire)
                    }.getOrNull()
                    ensureActive()
                    if (token != accounts.flow.value.token) return@withContext Problem("notConnected")
                    if (pinned != null && cloud != null && !pinned.equals(cloud, ignoreCase = true)) {
                        return@withContext Problem("hostKeyChanged")
                    }
                    val key = pinned ?: cloud ?: return@withContext Problem("pairingRequired")
                    device.copy(hostKey = key)
                }
                val cmd = Commands.deviceAction(target, action, minutes)
                val reply = runCatching { JSONObject(Native.ctlCall(h, cmd.toString())) }.getOrNull()
                DeviceAction.problem(reply)
            }
        } finally {
            synchronized(lock) {
                _pendingActions.value -= device.code
                if (isPrivacy && handle == h && foreground && _server.value == ServerState.Connected &&
                    devices.flow.value.any { it.id == device.id && it.hostKey == device.hostKey }) {
                    privacyKeys[device.id] = device.hostKey.orEmpty()
                    privacyAt[device.id] = android.os.SystemClock.elapsedRealtime()
                    _privacy.value += device.id to (feedback ?: DevicePrivacy.UNKNOWN)
                }
                release()
            }
        }
    }

    /** 应用进入 / 离开前台 */
    fun setForeground(fg: Boolean) = synchronized(lock) {
        foreground = fg
        if (fg) {
            main.removeCallbacks(stopLater)
            startLocked()
        } else if (users == 0) {
            main.removeCallbacks(stopLater)
            main.postDelayed(stopLater, IDLE_STOP_MS)
        }
        refreshPresenceLocked()
    }

    /** 会话开始用这条连接（会话结束时 [release]） */
    fun acquire() = synchronized(lock) {
        users++
        main.removeCallbacks(stopLater)
        startLocked()
    }

    fun release() = synchronized(lock) {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0 && !foreground) {
            main.removeCallbacks(stopLater)
            main.postDelayed(stopLater, IDLE_STOP_MS)
        }
    }

    /** 地址被删除或信任设置改变。旧会话即使稍后才 acquire，也不能用新设置重启。 */
    fun dispose() = synchronized(lock) {
        disposed = true
        main.removeCallbacks(stopLater)
        stopLocked()
    }

    private fun startLocked() {
        if (disposed || handle != 0L) return
        val s = settings.value.relay(address) ?: return
        val cfg = JSONObject()
            .put("server", s.server)
            .put("fingerprint", s.fingerprint)
            .put("trust", s.trustJson())
            .put("name", settings.deviceName())
            .put("os", osName())
            // 本机的端到端加密身份：配对过的电脑靠它认出本机
            .put("identity", settings.identity())
        val h = try {
            Native.ctlStart(cfg.toString())
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "can't start the controller: ${e.message}")
            _server.value = ServerState.Disconnected(Problem("failed", e.message))
            return
        }
        handle = h
        _server.value = ServerState.Connecting
        presenceJob = CoroutineScope(Dispatchers.Default).launch {
            devices.flow.collect {
                synchronized(lock) { if (handle == h) refreshPresenceLocked() }
            }
        }
        thread(name = "airhand-ctl-events", isDaemon = true) { pump(h) }
    }

    private fun stopLocked() {
        val h = handle
        if (h == 0L) return
        handle = 0L
        presenceJob?.cancel()
        presenceJob = null
        refreshPresenceLocked()
        Native.ctlStop(h)
        _server.value = ServerState.Connecting
    }

    private fun pump(h: Long) {
        while (handle == h) {
            val text = Native.ctlPollEvent(h, 500) ?: continue
            val e = runCatching { JSONObject(text) }.getOrNull() ?: continue
            when (e.optString("type")) {
                "server" -> synchronized(lock) {
                    if (handle == h) {
                        _server.value = ServerState.parse(e.getJSONObject("state"))
                        refreshPresenceLocked()
                    }
                }
                "devicePresence" -> synchronized(lock) {
                    if (handle == h && foreground && _server.value == ServerState.Connected) {
                        presence.snapshot(e)
                        syncPrivacyLocked(true)
                    }
                }
                "hostOnline" -> _hostOnline.tryEmit(e.optInt("code").toString())
                // 第一次连上服务器：记下它的证书指纹（不重新连接）
                "serverTrust" -> synchronized(lock) {
                    if (handle == h && e.optString("server") == address) settings.learnTrust(address, e.optString("fp"))
                }
                "identity" -> settings.learnIdentity(e.optString("key"))
            }
        }
    }

    /** 当前的句柄，没有连接（例如设置不对）时为 0。会话的命令见 [Commands] */
    fun handle(): Long = handle

    companion object {
        private const val TAG = "airhand"
        private const val IDLE_STOP_MS = 60_000L

        fun osName(): String = "Android ${Build.VERSION.RELEASE}"
    }
}
