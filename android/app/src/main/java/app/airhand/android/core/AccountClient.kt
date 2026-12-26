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
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.sync.Mutex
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
    private val protection = AccountProtection()
    internal val recovery = RecoveryKey(context)
    private val covers = File(context.cacheDir, "account-covers.json")
    private val syncLock = Mutex()
    private var restored = false
    private val file = File(context.filesDir, "account.json")
    val baseUrl: String = BuildConfig.DEFAULT_ACCOUNT_URL.trim().trimEnd('/')

    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AccountState> = _flow.asStateFlow()

    private fun load(): AccountState {
        val text = JsonFile.read(file) ?: return AccountState()
        return runCatching {
            val o = JSONObject(text)
            if (o.has("service") && o.getString("service") != baseUrl) return AccountState()
            val token = if (o.has("sealed")) protection.open(o.getString("sealed")) else o.optString("token")
            if (token.isEmpty()) return AccountState()
            if (!o.has("sealed")) {
                o.put("service", baseUrl).put("sealed", protection.seal(token))
                o.remove("token")
                JsonFile.write(file, o.toString())
            }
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
        if (user == null) {
            android.util.AtomicFile(file).delete()
            android.util.AtomicFile(covers).delete()
            app.airhand.android.host.HostService.setAccountId(null)
            return
        }
        val o = JSONObject()
            .put("service", baseUrl)
            .put("sealed", protection.seal(token))
            .put("user", user.toJson())
            .put("cloudCodes", JSONArray(cloudCodes.toList()))
        JsonFile.write(file, o.toString())
        app.airhand.android.host.HostService.setAccountId(user.id.toString())
    }

    @Synchronized
    private fun restoreCovers() {
        if (restored) return
        restored = true
        val snapshot = _flow.value
        if (snapshot.user == null || covers.length() > 5 * 1024 * 1024) return
        val cached = runCatching {
            val data = JSONObject(protection.open(JsonFile.read(covers) ?: return))
            if (data.getLong("owner") != snapshot.user.id || data.getString("service") != baseUrl) return
            val images = data.getJSONObject("images")
            images.keys().asSequence().associateWith { images.getString(it) }
        }.getOrNull() ?: return
        _flow.compareAndSet(snapshot, snapshot.copy(wallpapers = cached))
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        token: String = _flow.value.token,
    ): JSONObject {
        require(baseUrl.startsWith("https://")) { "账户连接需要 HTTPS" }
        val conn = URL("$baseUrl$path").openConnection() as HttpsURLConnection
        try {
            conn.requestMethod = method
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 12_000
            conn.readTimeout = 12_000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (token.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $token")
            val bytes = body?.toString()?.toByteArray() ?: byteArrayOf()
            if (token.isNotEmpty() || path.startsWith("/api/auth/biometric/") || path == "/api/auth/login" || path == "/api/auth/register") {
                protection.sign(conn, path, token, bytes)
            }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(bytes) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val error = runCatching { JSONObject(text).getString("error") }.getOrNull()
                throw AccountHttpException(status, error ?: "请求失败 ($status)")
            }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun init() = withContext(Dispatchers.IO) {
        if (baseUrl.isEmpty()) return@withContext
        val snapshot = _flow.value
        restoreCovers()
        val token = snapshot.token
        try {
            val res = request("GET", if (token.isEmpty()) "/health" else "/api/auth/me", token = token)
            synchronized(this@AccountStore) {
                if (_flow.value.token == token) {
                    val user = res.optJSONObject("user")?.let(AccountUser::parse)
                    if (user != null) persist(token, user)
                    _flow.value = _flow.value.copy(user = user, smtpConfigured = res.optBoolean("smtp"))
                }
            }
        } catch (e: AccountHttpException) {
            if (e.status == 401) clearSession(token)
        } catch (_: Exception) {
            // A temporary Keystore or service failure must not break the home screen.
        }
    }

    @Synchronized
    private fun clearSession(token: String) {
        if (_flow.value.token != token) return
        persist("", null)
        _flow.value = AccountState(smtpConfigured = _flow.value.smtpConfigured)
    }

    @Synchronized
    private fun signedIn(res: JSONObject): AccountUser {
        val token = res.getString("token")
        val user = AccountUser.parse(res.getJSONObject("user"))
        persist(token, user, emptySet())
        _flow.value = AccountState(token = token, user = user, smtpConfigured = res.optBoolean("smtp"))
        return user
    }

    suspend fun login(account: String, password: String): AccountUser = withContext(Dispatchers.IO) {
        val res = request("POST", "/api/auth/login", JSONObject().put("account", account.trim()).put("password", password))
        signedIn(res)
    }

    suspend fun register(username: String, password: String, email: String): AccountUser = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username.trim()).put("password", password)
        if (email.trim().isNotEmpty()) body.put("email", email.trim())
        val res = request("POST", "/api/auth/register", body)
        signedIn(res)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val token = _flow.value.token
        clearSession(token)
        if (token.isNotEmpty()) runCatching { request("POST", "/api/auth/logout", JSONObject(), token) }
        Unit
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

    suspend fun bindEmail(email: String, code: String, password: String): AccountUser = withContext(Dispatchers.IO) {
        val token = _flow.value.token
        val body = JSONObject().put("email", email.trim()).put("code", code.trim()).put("password", password)
        val res = request("POST", "/api/account/email", body, token)
        val user = AccountUser.parse(res.getJSONObject("user"))
        synchronized(this@AccountStore) {
            if (_flow.value.token == token) {
                persist(token, user)
                _flow.value = _flow.value.copy(user = user)
            }
        }
        user
    }

    suspend fun setRecovery(activity: androidx.fragment.app.FragmentActivity, password: String, enable: Boolean) {
        val snapshot = _flow.value
        val user = snapshot.user ?: error("请先登录")
        suspend fun save(body: JSONObject) = withContext(Dispatchers.IO) {
            request("POST", "/api/account/biometric", body, snapshot.token)
        }
        if (enable) {
            recovery.enroll(activity, user.username) { save(it.put("password", password)) }
        } else {
            save(JSONObject().put("disable", true))
            recovery.clear()
        }
    }

    suspend fun resetWithBiometric(activity: androidx.fragment.app.FragmentActivity, username: String, password: String) {
        val snapshot = _flow.value
        check(username.isNotBlank() && username.equals(recovery.username, ignoreCase = true)) {
            activity.getString(app.airhand.android.R.string.bio_wrong_user)
        }
        val body = JSONObject().put("username", username)
        val response = withContext(Dispatchers.IO) {
            request("POST", "/api/auth/biometric/challenge", body, "")
        }
        val signature = recovery.resetProof(activity, response.getString("username"), response.getString("challenge"), password)
        withContext(Dispatchers.IO) {
            request("POST", "/api/auth/biometric/reset", body.put("signature", signature).put("newPassword", password), "")
            recovery.clear()
            clearSession(snapshot.token)
        }
    }

    suspend fun changePassword(oldPassword: String, newPassword: String) = withContext(Dispatchers.IO) {
        request(
            "POST",
            "/api/account/password",
            JSONObject().put("oldPassword", oldPassword).put("newPassword", newPassword),
        )
        if (_flow.value.user?.username == recovery.username) recovery.clear()
    }

    suspend fun syncDevices(
        deviceStore: DeviceStore,
        primaryServer: String,
        localCode: String?,
        localName: String,
    ) = withContext(Dispatchers.IO) {
        restoreCovers()
        val snapshot = _flow.value
        val user = snapshot.user ?: return@withContext
        if (snapshot.token.isEmpty() || baseUrl.isEmpty()) return@withContext
        syncLock.lock()
        if (_flow.value.token != snapshot.token) {
            syncLock.unlock()
            return@withContext
        }
        synchronized(this@AccountStore) {
            if (_flow.value.token == snapshot.token) _flow.value = _flow.value.copy(syncing = true)
        }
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
            val res = request("POST", "/api/devices/sync", JSONObject().put("devices", arr), snapshot.token)
            val cloud = res.getJSONArray("devices")
            if (_flow.value.token != snapshot.token) return@withContext
            val wpMap = mutableMapOf<String, String>()
            val codeSet = mutableSetOf<String>()
            for (i in 0 until cloud.length()) {
                if (_flow.value.token != snapshot.token) return@withContext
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
            synchronized(this@AccountStore) {
                if (_flow.value.token != snapshot.token) return@withContext
                val current = _flow.value
                _flow.value = current.copy(lastSyncedAt = System.currentTimeMillis(), wallpapers = wpMap, cloudCodes = codeSet)
                persist(current.token, current.user, codeSet)
                if (current.wallpapers != wpMap) runCatching {
                    val data = JSONObject().put("owner", user.id).put("service", baseUrl).put("images", JSONObject(wpMap))
                    JsonFile.write(covers, protection.seal(data.toString()))
                }
            }
        } catch (e: AccountHttpException) {
            if (e.status == 401) clearSession(snapshot.token)
            throw e
        } finally {
            synchronized(this@AccountStore) {
                if (_flow.value.token == snapshot.token) _flow.value = _flow.value.copy(syncing = false)
            }
            syncLock.unlock()
        }
    }
}
