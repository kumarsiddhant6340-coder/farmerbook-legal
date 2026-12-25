package `in`.farmerbook.app.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GoogleSessionData(
    val googleSub: String = "",
    val email: String = "",
    val displayName: String = "",
    val accessToken: String = "",
    val spreadsheetId: String = "",
    val spreadsheetName: String = "",
    val photoFolderId: String = "",
    val biltiFolderId: String = "",
    val billFolderId: String = "",
    val pendingSetupId: String = "",
) {
    val isSignedIn: Boolean get() = googleSub.isNotBlank()
    val hasDriveToken: Boolean get() = accessToken.isNotBlank()
    val hasLinkedSheet: Boolean get() = spreadsheetId.isNotBlank()
}

/**
 * Encrypts Google session metadata & short-lived access token using Android Keystore AES/GCM.
 * Never logs emails, tokens, or account identifiers.
 * Wiping on logout or account switch ensures zero cross-account data leakage.
 */
class SecureSessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): GoogleSessionData {
        val blob = prefs.getString(KEY_ENCRYPTED_SESSION, null) ?: return GoogleSessionData()
        return runCatching {
            val plain = decrypt(blob)
            val o = JSONObject(plain)
            GoogleSessionData(
                googleSub = o.optString("sub"),
                email = o.optString("email"),
                displayName = o.optString("name"),
                accessToken = o.optString("token"),
                spreadsheetId = o.optString("sheetId"),
                spreadsheetName = o.optString("sheetName"),
                photoFolderId = o.optString("photoFolderId"),
                biltiFolderId = o.optString("biltiFolderId"),
                billFolderId = o.optString("billFolderId"),
                pendingSetupId = o.optString("pendingSetupId"),
            )
        }.getOrDefault(GoogleSessionData())
    }

    fun write(data: GoogleSessionData) {
        val json = JSONObject().apply {
            put("sub", data.googleSub)
            put("email", data.email)
            put("name", data.displayName)
            put("token", data.accessToken)
            put("sheetId", data.spreadsheetId)
            put("sheetName", data.spreadsheetName)
            put("photoFolderId", data.photoFolderId)
            put("biltiFolderId", data.biltiFolderId)
            put("billFolderId", data.billFolderId)
            put("pendingSetupId", data.pendingSetupId)
        }.toString()
        val encrypted = runCatching { encrypt(json) }.getOrNull() ?: return
        prefs.edit().putString(KEY_ENCRYPTED_SESSION, encrypted).apply()
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ENCRYPTED_SESSION).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val parts = encoded.split(":")
        require(parts.size == 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "farmerbook_secure_session"
        private const val KEY_ENCRYPTED_SESSION = "session_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "farmerbook_session_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
