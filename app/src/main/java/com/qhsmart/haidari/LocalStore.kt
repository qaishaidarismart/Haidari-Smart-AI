package com.qhsmart.haidari

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("haidari_local_v1", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    fun isConfigured() = prefs.contains("pin_hash")
    fun createPin(pin: CharArray) {
        require(pin.size >= 6) { "PIN must contain at least 6 digits" }
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = derive(pin, salt)
        prefs.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
        pin.fill('\u0000')
    }

    fun verifyPin(pin: CharArray): Boolean {
        val saltText = prefs.getString("pin_salt", null) ?: return false
        val hashText = prefs.getString("pin_hash", null) ?: return false
        val salt = Base64.decode(saltText, Base64.NO_WRAP)
        val expected = Base64.decode(hashText, Base64.NO_WRAP)
        val actual = derive(pin, salt)
        pin.fill('\u0000')
        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, 210_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    fun saveAvatar(uri: String) = prefs.edit().putString("avatar_uri", uri).apply()
    fun avatar() = prefs.getString("avatar_uri", null)
    fun saveBaseUrl(url: String) = prefs.edit().putString("base_url", url.trim().trimEnd('/')).apply()
    fun baseUrl() = prefs.getString("base_url", "") ?: ""
    fun saveModel(model: String) = prefs.edit().putString("model", model.trim()).apply()
    fun model() = prefs.getString("model", "gpt-4o-mini") ?: "gpt-4o-mini"
    fun saveHistory(value: String) = prefs.edit().putString("history", value.takeLast(30000)).apply()
    fun history() = prefs.getString("history", "") ?: ""
    fun clearHistory() = prefs.edit().remove("history").apply()
}
