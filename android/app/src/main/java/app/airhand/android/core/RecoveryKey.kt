package app.airhand.android.core

import android.content.Context
import app.airhand.android.R
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The installation proof key is separate from the per-use, biometric-gated signing key. */
internal class RecoveryKey(context: Context) {
    private val prefs = context.getSharedPreferences("recovery", Context.MODE_PRIVATE)
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val alias get() = prefs.getString("alias", null)
    val username get() = prefs.getString("username", null)

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun clear() {
        val old = alias
        prefs.edit().clear().apply()
        if (old != null) runCatching { store.deleteEntry(old) }
    }

    suspend fun enroll(activity: FragmentActivity, user: String, save: suspend (JSONObject) -> Unit) {
        checkAvailable(activity)
        val fresh = "airhand.recovery." + UUID.randomUUID()
        try {
            val pair = withContext(Dispatchers.IO) {
                val spec = KeyGenParameterSpec.Builder(fresh, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true)
                if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                    initialize(spec.build())
                    generateKeyPair()
                }
            }
            val proof = sign(activity, pair.private, activity.getString(R.string.bio_on), "Airhandup/enroll/v1\n$user")
            save(JSONObject().put("publicKey", b64(pair.public.encoded)).put("signature", proof))
            clear()
            prefs.edit().putString("alias", fresh).putString("username", user).apply()
        } finally {
            if (alias != fresh) runCatching { store.deleteEntry(fresh) }
        }
    }

    suspend fun resetProof(activity: FragmentActivity, user: String, nonce: String, password: String): String {
        checkAvailable(activity)
        val privateKey = withContext(Dispatchers.IO) {
            alias?.let { store.getKey(it, null) as? PrivateKey }
        } ?: error(activity.getString(R.string.bio_invalid))
        val digest = b64(MessageDigest.getInstance("SHA-256").digest(password.toByteArray()))
        return sign(activity, privateKey, activity.getString(R.string.account_reset), "Airhandup/reset/v1\n$user\n$nonce\n$digest")
    }

    private fun checkAvailable(activity: FragmentActivity) {
        val result = BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        check(result == BiometricManager.BIOMETRIC_SUCCESS) { activity.getString(R.string.bio_not_enrolled) }
    }

    private suspend fun sign(activity: FragmentActivity, key: PrivateKey, title: String, data: String): String =
        withContext(Dispatchers.Main.immediate) {
            val signer = runCatching { Signature.getInstance("SHA256withECDSA").apply { initSign(key) } }
                .getOrElse { error(activity.getString(R.string.bio_invalid)) }
            suspendCancellableCoroutine { cont ->
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException(errString.toString()))
                    }
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (!cont.isActive) return
                        val signature = runCatching {
                            val authorized = requireNotNull(result.cryptoObject?.signature)
                            authorized.update(data.toByteArray())
                            b64(authorized.sign())
                        }.getOrNull()
                        if (signature == null) cont.resumeWithException(IllegalStateException(activity.getString(R.string.bio_failed)))
                        else cont.resume(signature)
                    }
                })
                cont.invokeOnCancellation { executor.execute { prompt.cancelAuthentication() } }
                val info = BiometricPrompt.PromptInfo.Builder().setTitle(title)
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButtonText(activity.getString(R.string.cancel)).build()
                prompt.authenticate(info, BiometricPrompt.CryptoObject(signer))
            }
        }
}
