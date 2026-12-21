package de.heimdash.data.ytmusic

import android.content.Context
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.*
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import de.heimdash.data.ytmusic.potoken.PoTokenGenerator
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject

/** A local client, not a proxy service. Account headers stay within InnerTube's origin checks. */
class YouTubeMusicClient(context: Context) {
    private val http = HttpClient(OkHttp) {
        followRedirects = false
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }) }
        install(HttpTimeout) { requestTimeoutMillis = 25_000; connectTimeoutMillis = 12_000 }
    }
    private val tube = InnerTube(http).apply { locale = YouTubeLocale("DE", de.heimdash.AppLanguage.current()) }
    private val tokens = PoTokenGenerator(context.applicationContext)
    private val tokenProvider = object : TokenProvider {
        override val capabilities = TokenProviderCapabilities(setOf(PoTokenProviderKind.WEB_BOTGUARD), usesWebView = true)
        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?): PoTokenResult? =
            tokens.getWebClientPoToken(videoId, visitorData)?.let { PoTokenResult(it.playerRequestPoToken, it.streamingDataPoToken, visitorData) }
        override suspend fun close() = tokens.close()
        override suspend fun invalidateAttestation() = tokens.close()
    }
    private val configs = RemotePlayerConfigStore(http, PlayerConfigRepository.disabled())
    private val cipher = YouTubeCipherService(http, configs)
    private val extractor = InnerTubeExtractor(YtConfigParserImpl(http, tube, configs, cipherService = cipher), cipher, tube, tokenProvider = tokenProvider)

    fun account(account: YouTubeAccount?) {
        // ytcfg's DATASYNC_ID looks like "<id>||"; InnerTube answers 500 unless only the part before "||" is sent.
        val dataSyncId = account?.dataSyncId?.substringBefore("||")?.takeIf { it.isNotBlank() }
        tube.replaceSession(cookie = account?.cookie, visitorData = account?.visitor, dataSyncId = dataSyncId,authUser = account?.authUser ?: "0", useLoginForBrowse = account != null)
        tube.useLoginForBrowse = account != null
    }
    suspend fun accountName(): String = withContext(Dispatchers.IO) {
        val response = tube.accountMenu(YouTubeClient.WEB_REMIX)
        check(response.status.value == 200) { "account_menu HTTP ${response.status.value} ${response.headers["Location"]?.substringBefore('?').orEmpty()}" }
        val header = MusicCatalog.findObject(JSONObject(response.bodyAsText()), "activeAccountHeaderRenderer") ?: error("Account not authenticated")
        MusicCatalog.text(header.optJSONObject("accountName")).ifBlank { error("Account not authenticated") }
    }
    suspend fun browse(id: String, params: String? = null, continuation: String? = null): MusicPage = withContext(Dispatchers.IO) {
        MusicCatalog.parse(JSONObject(tube.browse(YouTubeClient.WEB_REMIX, browseId = if (continuation == null) id else null, params = params, continuation = continuation).bodyAsText()))
    }
    suspend fun search(query: String, continuation: String? = null): MusicPage = withContext(Dispatchers.IO) {
        MusicCatalog.parse(JSONObject(tube.search(YouTubeClient.WEB_REMIX, query = query, continuation = continuation).bodyAsText()))
    }
    suspend fun stream(id: String): ExtractedStream = withContext(Dispatchers.IO) {
        extractor.extract(id, hints = ContentHints(wantVideo = false).withStreamCapabilities(allowHls = true, allowSabr = false, allowBoundedRange = false), audioQuality = AudioQuality.HIGH)
            ?: error("No playable stream")
    }
    suspend fun close() {
        tokens.close()
        cipher.dispose()
        tube.close()
        http.close()
    }
}
