package de.heimdash.data.ytmusic

import android.content.Context
import de.heimdash.data.SecretStore
import org.json.JSONObject

/** Deliberately not a data class: its toString must never expose session data. */
class YouTubeAccount(val cookie: String, val name: String, val visitor: String?, val dataSyncId: String?, val authUser: String = "0")

class YouTubeAccountStore(context: Context) {
    private val secret = SecretStore(context, "youtube_account", "youtube_account_v1")
    fun save(account: YouTubeAccount) = secret.save(
        JSONObject().put("cookie", account.cookie).put("name", account.name).put("visitor", account.visitor)
            .put("dataSync", account.dataSyncId).put("authUser", account.authUser).toString(),
    )
    fun load(): YouTubeAccount? = runCatching {
        val json = JSONObject(secret.load() ?: return null)
        YouTubeAccount(json.getString("cookie"), json.getString("name"), json.optString("visitor").takeIf(String::isNotBlank), json.optString("dataSync").takeIf(String::isNotBlank), json.optString("authUser", "0"))
    }.getOrNull()
    fun clear() = secret.clear()
}
