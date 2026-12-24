package app.airhand.android.core

import android.content.Context
import app.airhand.android.BuildConfig
import app.airhand.android.data.DeviceStore
import app.airhand.android.data.JsonFile
import app.airhand.android.data.SavedDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private class AccountHttpException(val status: Int, message: String) : IllegalStateException(message)

data class PasswordCheck(
    val ok: Boolean,
    val lengthOk: Boolean,
    val hasUpper: Boolean,
    val hasLower: Boolean,
)

/** 与 PC 端及阿里云账户服务完全一致的校验规则 */
object AccountValidator {
    private val usernameRe = Regex("^[A-Za-z0-9_.-]{3,32}$")
    private val emailRe = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    /** 密码要求：8~32 位，必须同时包含大写字母和小写字母，特殊符号可有可无 */
    fun validatePassword(pw: String): PasswordCheck {
        val lengthOk = pw.length in 8..32
        val hasUpper = pw.any { it in 'A'..'Z' }
        val hasLower = pw.any { it in 'a'..'z' }
        return PasswordCheck(lengthOk && hasUpper && hasLower, lengthOk, hasUpper, hasLower)
    }

    fun validEmail(email: String): Boolean {
        val e = email.trim()
        return e.length in 1..120 && emailRe.matches(e)
    }

    fun validUsername(username: String): Boolean = usernameRe.matches(username.trim())
}

data class AccountUser(
    val id: Long,
    val username: String,
    val email: String = "",
    val emailVerified: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("username", username)
        .put("email", email)
        .put("emailVerified", emailVerified)

    companion object {
        fun parse(o: JSONObject) = AccountUser(
            id = o.optLong("id"),
            username = o.optString("username"),
            email = o.optString("email"),
            emailVerified = o.optBoolean("emailVerified"),
        )
    }
}

data class AccountState(
    val token: String = "",
    val user: AccountUser? = null,
    val smtpConfigured: Boolean = false,
    val syncing: Boolean = false,
    val lastSyncedAt: Long? = null,
    val wallpapers: Map<String, String> = emptyMap(),
    val cloudCodes: Set<String> = emptySet(),
)

fun AccountState.canTakeover(code: String): Boolean {
    val digits = code.filter { it.isDigit() }
    return user != null && digits.isNotEmpty() && digits in cloudCodes
}

class AccountStore(context: Context) {
    private val file = File(context.filesDir, "account.json")
    val baseUrl: String = BuildConfig.DEFAULT_ACCOUNT_URL.trim().trimEnd('/')

    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AccountState> = _flow.asStateFlow()

    private fun load(): AccountState {
        val text = JsonFile.read(file) ?: return AccountState()
        return runCatching {
            val o = JSONObject(text)
            val token = o.optString("token")
            val userObj = o.optJSONObject("user")
            val codesArr = o.optJSONArray("cloudCodes")
            val codes = buildSet {
                if (codesArr != null) {
                    for (i in 0 until codesArr.length()) {
                        val c = codesArr.optString(i).filter { it.isDigit() }
                        if (c.isNotEmpty()) add(c)
                    }
                }
            }
            AccountState(
                token = token,
                user = userObj?.let { AccountUser.parse(it) },
                cloudCodes = codes,
            )
        }.getOrDefault(AccountState())
    }

    private fun persist(token: String, user: AccountUser?, cloudCodes: Set<String> = _flow.value.cloudCodes) {
        val o = JSONObject()
            .put("token", token)
            .put("user", user?.toJson() ?: JSONObject.NULL)
            .put("cloudCodes", JSONArray(cloudCodes.toList()))
        JsonFile.write(file, o.toString())
        app.airhand.android.host.HostService.setAccountId(user?.id?.toString())
    }

    private fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
        if (baseUrl.isEmpty()) throw IllegalStateException("未配置账户服务器地址（AIRHAND_ACCOUNT_URL）")
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val tok = _flow.value.token
            if (tok.isNotEmpty()) setRequestProperty("Authorization", "Bearer $tok")
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
        }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        if (status !in 200..299) {
            throw AccountHttpException(status, json.optString("error").ifBlank { "请求失败 ($status)" })
        }
        return json
    }

    suspend fun init() = withContext(Dispatchers.IO) {
        if (baseUrl.isEmpty()) return@withContext
        runCatching {
            val h = request("GET", "/health")
            _flow.value = _flow.value.copy(smtpConfigured = h.optBoolean("smtp"))
        }
        if (_flow.value.token.isEmpty()) return@withContext
        runCatching {
            val res = request("GET", "/api/auth/me")
            val u = AccountUser.parse(res.getJSONObject("user"))
            persist(_flow.value.token, u)
            _flow.value = _flow.value.copy(user = u, smtpConfigured = res.optBoolean("smtp"))
        }.onFailure { err ->
            if (err is AccountHttpException && err.status == 401) {
                persist("", null)
                _flow.value = AccountState(smtpConfigured = _flow.value.smtpConfigured)
            }
        }
    }

    suspend fun login(account: String, password: String): AccountUser = withContext(Dispatchers.IO) {
        val res = request("POST", "/api/auth/login", JSONObject().put("account", account.trim()).put("password", password))
        val token = res.getString("token")
        val u = AccountUser.parse(res.getJSONObject("user"))
        persist(token, u)
        _flow.value = _flow.value.copy(token = token, user = u, smtpConfigured = res.optBoolean("smtp"))
        u
    }

    suspend fun register(username: String, password: String, email: String): AccountUser = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username.trim()).put("password", password)
        if (email.trim().isNotEmpty()) body.put("email", email.trim())
        val res = request("POST", "/api/auth/register", body)
        val token = res.getString("token")
        val u = AccountUser.parse(res.getJSONObject("user"))
        persist(token, u)
        _flow.value = _flow.value.copy(token = token, user = u, smtpConfigured = res.optBoolean("smtp"))
        u
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        if (_flow.value.token.isNotEmpty()) runCatching { request("POST", "/api/auth/logout", JSONObject()) }
        persist("", null)
        _flow.value = AccountState(smtpConfigured = _flow.value.smtpConfigured)
    }

    suspend fun sendEmailCode(email: String, purpose: String): Int = withContext(Dispatchers.IO) {
        val res = request("POST", "/api/auth/send-code", JSONObject().put("email", email.trim()).put("purpose", purpose))
        res.optInt("cooldown", 60)
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String) = withContext(Dispatchers.IO) {
        request(
            "POST",
            "/api/auth/reset-password",
            JSONObject().put("email", email.trim()).put("code", code.trim()).put("newPassword", newPassword),
        )
    }

    suspend fun bindEmail(email: String, code: String): AccountUser = withContext(Dispatchers.IO) {
        val res = request("POST", "/api/account/email", JSONObject().put("email", email.trim()).put("code", code.trim()))
        val u = AccountUser.parse(res.getJSONObject("user"))
        persist(_flow.value.token, u)
        _flow.value = _flow.value.copy(user = u)
        u
    }

    suspend fun changePassword(oldPassword: String, newPassword: String) = withContext(Dispatchers.IO) {
        request(
            "POST",
            "/api/account/password",
            JSONObject().put("oldPassword", oldPassword).put("newPassword", newPassword),
        )
    }

    suspend fun syncDevices(
        deviceStore: DeviceStore,
        primaryServer: String,
        localCode: String?,
        localName: String,
    ) = withContext(Dispatchers.IO) {
        if (_flow.value.token.isEmpty() || _flow.value.user == null || baseUrl.isEmpty()) return@withContext
        _flow.value = _flow.value.copy(syncing = true)
        try {
            val localList = deviceStore.flow.value
            val arr = JSONArray()
            for (d in localList) {
                arr.put(
                    JSONObject()
                        .put("server", d.server)
                        .put("code", d.code)
                        .put("name", d.hostName)
                        .put("alias", d.alias ?: JSONObject.NULL)
                        .put("os", d.hostOs)
                        .put("isSelf", false),
                )
            }
            if (!localCode.isNullOrBlank() && primaryServer.isNotBlank()) {
                arr.put(
                    JSONObject()
                        .put("server", primaryServer)
                        .put("code", localCode)
                        .put("name", localName)
                        .put("alias", JSONObject.NULL)
                        .put("os", "Android")
                        .put("isSelf", true),
                )
            }
            val res = request("POST", "/api/devices/sync", JSONObject().put("devices", arr))
            val cloud = res.optJSONArray("devices") ?: JSONArray()
            val wpMap = mutableMapOf<String, String>()
            val codeSet = mutableSetOf<String>()
            for (i in 0 until cloud.length()) {
                val o = cloud.optJSONObject(i) ?: continue
                val srv = o.optString("server").trim()
                val code = o.optString("code").trim()
                val name = o.optString("name").trim()
                val wp = o.optString("wallpaper").trim()
                if (srv.isEmpty() || code.isEmpty()) continue
                codeSet.add(code.filter { it.isDigit() })
                if (wp.isNotEmpty()) wpMap["${srv.lowercase()}/$code"] = wp
                // Remove older duplicate with same (server, name) and different code
                if (name.isNotEmpty()) {
                    deviceStore.flow.value
                        .filter { it.server.equals(srv, true) && it.code != code && it.hostName.equals(name, true) }
                        .forEach { deviceStore.delete(it.id) }
                }
                if (deviceStore.flow.value.none { it.server.equals(srv, true) && it.code == code }) {
                    deviceStore.restore(
                        SavedDevice(
                            code = code,
                            server = srv,
                            alias = o.optStringOrNull("alias"),
                            hostName = name,
                            hostOs = o.optString("os"),
                            lastUsed = o.optLong("updatedAt") * 1000L,
                        ),
                    )
                }
            }
            _flow.value = _flow.value.copy(syncing = false, lastSyncedAt = System.currentTimeMillis(), wallpapers = wpMap, cloudCodes = codeSet)
            persist(_flow.value.token, _flow.value.user, codeSet)
        } finally {
            if (_flow.value.syncing) _flow.value = _flow.value.copy(syncing = false)
        }
    }
}
