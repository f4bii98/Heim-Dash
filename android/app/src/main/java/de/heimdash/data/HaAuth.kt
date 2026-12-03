package de.heimdash.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Zugang zu Home Assistant. Entweder über die Anmeldung mit Benutzername und Passwort
 * (dann gibt es einen [refreshToken] und das [accessToken] läuft nach einer halben Stunde ab)
 * oder über ein langlebiges Token aus dem Home-Assistant-Profil.
 */
data class HaCredentials(
    val url: String,
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtMs: Long = Long.MAX_VALUE,
) {
    val expired get() = System.currentTimeMillis() > expiresAtMs - 60_000
}

/** Speichert den Zugang mit einem Schlüssel aus dem Android Keystore verschlüsselt. */
class HaCredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("home_assistant", Context.MODE_PRIVATE)

    fun load(): HaCredentials? {
        val url = prefs.getString("url", null) ?: return null
        val access = prefs.getString("access", null)?.let(::decrypt) ?: return null
        return HaCredentials(
            url = url,
            accessToken = access,
            refreshToken = prefs.getString("refresh", null)?.let(::decrypt),
            expiresAtMs = prefs.getLong("expires", Long.MAX_VALUE),
        )
    }

    fun save(credentials: HaCredentials) = prefs.edit {
        putString("url", credentials.url)
        putString("access", encrypt(credentials.accessToken))
        putString("refresh", credentials.refreshToken?.let(::encrypt))
        putLong("expires", credentials.expiresAtMs)
    }

    fun clear() = prefs.edit { clear() }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    /** Null, wenn sich der Wert nicht mehr entschlüsseln lässt, z. B. nach einer Wiederherstellung. */
    private fun decrypt(stored: String): String? = runCatching {
        val sealed = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_SIZE))
        String(cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE))
    }.getOrNull()

    private companion object {
        const val KEY_ALIAS = "home_assistant"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

/** Ergebnis eines Anmeldeschritts. */
sealed interface HaLoginStep {
    data class Done(val credentials: HaCredentials) : HaLoginStep

    /** Zwei-Faktor-Anmeldung: Home Assistant will noch einen Code aus der Authenticator-App. */
    data class NeedsCode(val flowId: String) : HaLoginStep

    data class Failed(val message: String) : HaLoginStep
}

/**
 * Anmeldung wie in der Weboberfläche von Home Assistant (Login-Flow mit Benutzer und Passwort),
 * aber ohne Browser. Client-ID und Weiterleitung liegen auf demselben Host, damit Home Assistant
 * sie ohne Abruf einer Webseite akzeptiert.
 */
class HaAuth(private val http: OkHttpClient) {

    suspend fun login(url: String, username: String, password: String): HaLoginStep = io {
        val flow = post(
            "$url/auth/login_flow",
            JSONObject()
                .put("client_id", CLIENT_ID)
                .put("handler", JSONArray().put("homeassistant").put(JSONObject.NULL))
                .put("redirect_uri", REDIRECT_URI)
                .json(),
        )
        val flowId = flow.optString("flow_id").ifEmpty { return@io HaLoginStep.Failed("Home Assistant bietet keine Anmeldung mit Passwort an.") }
        step(url, flowId, JSONObject().put("username", username).put("password", password))
    }

    suspend fun submitCode(url: String, flowId: String, code: String): HaLoginStep = io {
        step(url, flowId, JSONObject().put("code", code))
    }

    /**
     * Neues Zugangstoken mit dem Refresh-Token; null, wenn Home Assistant die Anmeldung nicht mehr kennt
     * ([RefreshFailure.Revoked]). Andere Ablehnungen (etwa 403 bei einer IP-Sperre) und Netzfehler werfen, damit
     * der Aufrufer es später erneut versucht.
     */
    suspend fun refresh(credentials: HaCredentials): HaCredentials? = io {
        val refresh = credentials.refreshToken ?: return@io null
        val token = try {
            post(
                "${credentials.url}/auth/token",
                FormBody.Builder()
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", refresh)
                    .add("client_id", CLIENT_ID)
                    .build(),
            )
        } catch (e: HaHttpException) {
            if (refreshFailureOf(e.code) == RefreshFailure.Revoked) return@io null else throw e
        }
        credentials.copy(
            accessToken = token.getString("access_token"),
            expiresAtMs = System.currentTimeMillis() + token.optLong("expires_in", 1800) * 1000,
        )
    }

    /** Meldet die App in Home Assistant ab, damit kein verwaister Zugang in der Benutzerliste bleibt. */
    suspend fun revoke(credentials: HaCredentials) = io {
        val refresh = credentials.refreshToken ?: return@io
        runCatching {
            post("${credentials.url}/auth/revoke", FormBody.Builder().add("token", refresh).build())
        }
    }

    private fun step(url: String, flowId: String, data: JSONObject): HaLoginStep {
        val result = post("$url/auth/login_flow/$flowId", data.put("client_id", CLIENT_ID).json())
        return when (result.optString("type")) {
            "create_entry" -> HaLoginStep.Done(exchange(url, result.getString("result")))
            "form" -> {
                val error = result.optJSONObject("errors")?.optString("base").orEmpty()
                when {
                    error == "invalid_auth" -> HaLoginStep.Failed("Benutzername oder Passwort stimmt nicht.")
                    error == "invalid_code" -> HaLoginStep.Failed("Der Code stimmt nicht.")
                    error.isNotEmpty() -> HaLoginStep.Failed("Anmeldung fehlgeschlagen ($error).")
                    result.optString("step_id") == "mfa" -> HaLoginStep.NeedsCode(flowId)
                    else -> HaLoginStep.Failed("Home Assistant verlangt einen unbekannten Anmeldeschritt.")
                }
            }
            "abort" -> HaLoginStep.Failed("Anmeldung abgebrochen (${result.optString("reason")}).")
            else -> HaLoginStep.Failed("Unerwartete Antwort von Home Assistant.")
        }
    }

    private fun exchange(url: String, code: String): HaCredentials {
        val token = post(
            "$url/auth/token",
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("client_id", CLIENT_ID)
                .build(),
        )
        return HaCredentials(
            url = url,
            accessToken = token.getString("access_token"),
            refreshToken = token.getString("refresh_token"),
            expiresAtMs = System.currentTimeMillis() + token.optLong("expires_in", 1800) * 1000,
        )
    }

    private fun post(url: String, body: RequestBody): JSONObject {
        http.newCall(Request.Builder().url(url).post(body).build()).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) throw HaHttpException(response.code, text)
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    private fun JSONObject.json() = toString().toRequestBody("application/json".toMediaType())

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        const val CLIENT_ID = "https://github.com/f4bii98/Heim-Dash"
        const val REDIRECT_URI = "https://github.com/f4bii98/Heim-Dash/auth"
    }
}

class HaHttpException(val code: Int, body: String) : IOException("HTTP $code: ${body.take(200)}")

/** Wie eine Ablehnung beim Erneuern des Tokens (`/auth/token`) zu behandeln ist. */
enum class RefreshFailure {
    /** Home Assistant kennt das Refresh-Token nicht mehr (400 `invalid_grant`): neu anmelden. */
    Revoked,

    /** Abgewiesen, aber womöglich nur vorübergehend (403 bei IP-Sperre, inaktiver Benutzer, 429): selten erneut versuchen. */
    Blocked,

    /** Serverfehler oder Ähnliches: mit dem normalen Backoff erneut versuchen. */
    Temporary,
}

/** Nur 400 ist endgültig; Home Assistant antwortet so auf ein widerrufenes oder unbekanntes Refresh-Token. */
fun refreshFailureOf(code: Int): RefreshFailure = when (code) {
    400 -> RefreshFailure.Revoked
    401, 403, 429 -> RefreshFailure.Blocked
    else -> RefreshFailure.Temporary
}

/**
 * Macht aus einer Eingabe wie „192.168.1.5“ oder „homeassistant.local:8123/“ eine Basis-URL.
 * Ohne Angabe wird http und Port 8123 angenommen, wie bei einer frischen Installation.
 */
fun normalizeHaUrl(input: String): String {
    var url = input.trim().trimEnd('/')
    if (url.isEmpty()) return url
    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://$url"
    val hostPart = url.substringAfter("://").substringBefore('/')
    if (':' !in hostPart.substringAfterLast(']') && url.startsWith("http://")) {
        url = url.replaceFirst(hostPart, "$hostPart:8123")
    }
    return url
}
