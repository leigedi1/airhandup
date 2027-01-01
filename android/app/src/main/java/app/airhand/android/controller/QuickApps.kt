package app.airhand.android.controller

import app.airhand.android.AirhandApp
import app.airhand.android.core.AppVersion
import app.airhand.android.core.Codec
import app.airhand.android.core.Native
import app.airhand.android.core.Problem
import app.airhand.android.core.Quality
import app.airhand.android.data.SavedDevice
import app.airhand.android.ui.Messages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal data class QuickApp(val id: String, val name: String, val icon: String) {
    fun json(): JSONArray = JSONArray().put(id).put(name).put(icon)

    companion object {
        private val validId = Regex("[0-9a-f]{64}")
        fun parse(rows: JSONArray): List<QuickApp> = buildList {
            require(rows.length() <= 1500)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONArray(i)
                val id = row.getString(0)
                val name = row.getString(1)
                val icon = row.getString(2)
                require(validId.matches(id) && name.isNotBlank() && name.length <= 512 && icon.length <= 24 * 1024)
                add(QuickApp(id, name, icon))
            }
        }
    }
}

// 刷新图标不改变固定顺序，不丢弃电脑暂时未列出的快捷方式。
internal fun refreshQuickIcons(saved: List<QuickApp>, loaded: List<QuickApp>): List<QuickApp> {
    val byId = loaded.associateBy { it.id }
    return saved.map { old ->
        val icon = byId[old.id]?.icon
        if (icon.isNullOrEmpty() || icon == old.icon) old else old.copy(icon = icon)
    }
}

internal class QuickProblem(message: String) : IOException(message)

/** One authenticated request per session. Never replay a launch after a disconnect. */
internal suspend fun quickRequest(
    device: SavedDevice,
    launch: String?,
    verified: (String) -> Unit = {},
): List<QuickApp> = withContext(Dispatchers.IO) {
    val app = AirhandApp.instance
    val client = app.controller
    val saved = app.devices.get(device.id)
    if (client.address != device.server || saved == null || saved.hostKey != device.hostKey) {
        throw QuickProblem("请先连接一次这台电脑")
    }
    fun fail(problem: Problem): Nothing {
        throw QuickProblem(when {
            problem.needsPairing -> "请先连接桌面，完成配对"
            problem.kind == "terminalUnavailable" -> "请在电脑端开启「允许远程终端」"
            else -> Messages.problem(app, problem)
        })
    }
    client.acquire()
    try {
        val h = withTimeoutOrNull(6000) {
            while (client.handle() == 0L) delay(100)
            client.handle()
        } ?: throw QuickProblem("未连接到服务器")
        val cmd = Commands.connect(device.code, saved.resume, Quality(30, 4000, 1080, true, Codec.H264),
            device.hostKey, terminal = true, route = app.settings.value.route)
        val job = currentCoroutineContext()
        val reply = client.connectWithAccess(h, cmd) { job.ensureActive(); client !== app.controller }
        val ok = reply.optJSONObject("ok") ?: fail(Problem.parse(reply.optJSONObject("err")))
        val sid = ok.getInt("sid")
        try {
            val apps = mutableListOf<QuickApp>()
            var sent = false
            val deadline = android.os.SystemClock.elapsedRealtime() + 30_000
            while (true) {
                currentCoroutineContext().ensureActive()
                if (client.handle() != h || client !== app.controller) throw QuickProblem("连接已断开")
                if (android.os.SystemClock.elapsedRealtime() > deadline) throw QuickProblem("电脑没有响应")
                val bytes = Native.ctlPollSession(h, sid, 200) ?: continue
                if (bytes.firstOrNull() != '{'.code.toByte()) continue
                val event = JSONObject(String(bytes, Charsets.UTF_8))
                when (event.optString("type")) {
                    "closed" -> fail(Problem.parse(event.optJSONObject("reason")))
                    "hello" -> if (!sent) {
                        val version = AppVersion.parse(event.optString("version"))
                        if (version == null || version < AppVersion.parse("1.0.8")!!) {
                            throw QuickProblem("请将 Windows 端更新至 1.0.8 或更高版本")
                        }
                        val request = JSONObject().put("cmd", "quickApps").put("sid", sid)
                            .put("launch", launch ?: JSONObject.NULL)
                            .put("largeIcons", launch == null)
                        val result = JSONObject(Native.ctlCall(h, request.toString()))
                        if (result.has("err")) fail(Problem.parse(result.optJSONObject("err")))
                        sent = true
                    }
                    "quickApps" -> if (sent) {
                        if (!event.getBoolean("ok")) throw QuickProblem(
                            if (launch == null) "无法读取应用，请确认电脑已解锁" else "启动失败，请检查电脑是否解锁、应用是否已卸载",
                        )
                        apps.addAll(QuickApp.parse(event.getJSONArray("apps")))
                        require(apps.size <= 1500)
                        if (event.getBoolean("done")) break
                    }
                }
            }
            verified(ok.getString("hostKey"))
            apps.distinctBy { it.id }
        } finally {
            Native.ctlCall(h, Commands.disconnect(sid).toString())
        }
    } finally {
        client.release()
    }
}
