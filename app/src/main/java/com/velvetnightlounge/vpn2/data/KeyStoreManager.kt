package com.velvetnightlounge.vpn2.data
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
class KeyStoreManager(context: Context) {
    private val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    private val prefs = EncryptedSharedPreferences.create(context, "velvet_vpn2_secure_prefs", masterKey, EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    fun saveToken(token: String) = prefs.edit().putString("access_token", token).apply()
    fun getToken(): String? = prefs.getString("access_token", null)
    fun clearToken() = prefs.edit().remove("access_token").apply()
    fun getOrCreateKeyPair(): KeyPair {
        val saved = prefs.getString("wg_private_key", null)
        if (!saved.isNullOrBlank()) return KeyPair(Key.fromBase64(saved))
        val pair = KeyPair()
        prefs.edit().putString("wg_private_key", pair.privateKey.toBase64()).apply()
        return pair
    }
}