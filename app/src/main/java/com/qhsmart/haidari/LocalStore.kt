package com.qhsmart.haidari

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("qh_smart_store", Context.MODE_PRIVATE)

    fun hasPin(): Boolean = prefs.contains("pin_hash") && prefs.contains("pin_salt")

    fun setPin(pin: String) {
        require(pin.length in 4..12)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        prefs.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString("pin_salt", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        val expected = prefs.getString("pin_hash", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        return MessageDigest.isEqual(expected, derive(pin, salt))
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 210_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun saveAvatar(uri: String) { prefs.edit().putString("avatar_uri", uri).apply() }
    fun avatar(): String? = prefs.getString("avatar_uri", null)

    fun saveEndpoint(value: String) { prefs.edit().putString("endpoint", value.trim()).apply() }
    fun endpoint(): String = prefs.getString("endpoint", "") ?: ""

    fun saveModel(value: String) { prefs.edit().putString("model", value.trim()).apply() }
    fun model(): String = prefs.getString("model", "") ?: ""

    fun saveApiKey(value: String) {
        prefs.edit().putString("api_key_enc", if (value.isBlank()) "" else SecureVault.encrypt(value)).apply()
    }
    fun apiKey(): String = SecureVault.decrypt(prefs.getString("api_key_enc", "") ?: "").orEmpty()

    fun saveHistory(lines: List<String>) {
        prefs.edit().putString("history_enc", SecureVault.encrypt(lines.joinToString("\n"))).apply()
    }
    fun history(): List<String> =
        SecureVault.decrypt(prefs.getString("history_enc", "") ?: "")
            ?.lines()?.filter { it.isNotBlank() } ?: emptyList()

    fun clearHistory() { prefs.edit().remove("history_enc").apply() }
}
