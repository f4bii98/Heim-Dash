package de.homedash.data.ytmusic

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Deliberately not a data class: its toString must never expose session data. */
class YouTubeAccount(val cookie: String, val name: String, val visitor: String?, val dataSyncId: String?, val authUser: String = "0")

class YouTubeAccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("youtube_account", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("youtube_account_v1", null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("youtube_account_v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun save(account: YouTubeAccount) {
        val plain = JSONObject().put("cookie", account.cookie).put("name", account.name).put("visitor", account.visitor)
            .put("dataSync", account.dataSyncId).put("authUser", account.authUser).toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
        check(prefs.edit().putString("session", sealed).commit()) { "Account could not be saved" }
    }
    fun load(): YouTubeAccount? = runCatching {
        val sealed = Base64.decode(prefs.getString("session", null) ?: return null, Base64.NO_WRAP)
        require(sealed.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12)) }
        val json = JSONObject(String(cipher.doFinal(sealed, 12, sealed.size - 12), Charsets.UTF_8))
        YouTubeAccount(json.getString("cookie"), json.getString("name"), json.optString("visitor").takeIf(String::isNotBlank), json.optString("dataSync").takeIf(String::isNotBlank), json.optString("authUser", "0"))
    }.getOrNull()
    fun clear() { check(prefs.edit().clear().commit()) }
}
