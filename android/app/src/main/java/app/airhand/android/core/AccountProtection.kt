package app.airhand.android.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.HttpURLConnection
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Separate non-exportable Android Keystore keys for local storage and session proof. */
internal class AccountProtection {
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }
    private val storage by lazy {
        val alias = "airhand.account.storage.v1"
        store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private val signer by lazy {
        val alias = "airhand.account.proof.v1"
        if (!store.containsAlias(alias)) {
            KeyPairGenerator.getInstance("EC", "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKeyPair()
        }
        store.getEntry(alias, null) as KeyStore.PrivateKeyEntry
    }

    private fun base64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun seal(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, storage)
        return base64(cipher.iv + cipher.doFinal(text.toByteArray()))
    }

    fun open(text: String): String {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, storage, GCMParameterSpec(128, bytes, 0, 12))
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }

    fun sign(conn: HttpURLConnection, path: String, token: String, body: ByteArray) {
        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val nonce = UUID.randomUUID().toString()
        val sha = MessageDigest.getInstance("SHA-256")
        val message = listOf(conn.requestMethod, path, base64(sha.digest(token.toByteArray())),
            timestamp, nonce, base64(sha.digest(body))).joinToString("\n")
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(signer.privateKey)
            update(message.toByteArray())
            sign()
        }
        conn.setRequestProperty("X-Airhand-Key", base64(signer.certificate.publicKey.encoded))
        conn.setRequestProperty("X-Airhand-Time", timestamp)
        conn.setRequestProperty("X-Airhand-Nonce", nonce)
        conn.setRequestProperty("X-Airhand-Proof", base64(signature))
    }
}
