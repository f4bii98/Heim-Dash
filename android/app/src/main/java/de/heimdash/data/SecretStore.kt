package de.heimdash.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Sealed strings, one per entry name (default "session"): AES-GCM with a non-exportable Android Keystore key. Values are never logged. */
class SecretStore(context: Context, prefsName: String, private val keyAlias: String) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private fun key(): SecretKey = keystoreKey(keyAlias)
    fun save(plain: String, entry: String = "session") {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs.edit().putString(entry, sealed).commit()) { "Secret could not be saved" }
    }
    fun load(entry: String = "session"): String? = runCatching {
        val sealed = Base64.decode(prefs.getString(entry, null) ?: return null, Base64.NO_WRAP)
        require(sealed.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12)) }
        String(cipher.doFinal(sealed, 12, sealed.size - 12), Charsets.UTF_8)
    }.getOrNull()
    fun remove(entry: String) { check(prefs.edit().remove(entry).commit()) }
    fun clear() { check(prefs.edit().clear().commit()) }
}

/** AES-Schlüssel im Android Keystore; wird beim ersten Zugriff angelegt und verlässt das Gerät nie. */
internal fun keystoreKey(alias: String): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        generateKey()
    }
}
