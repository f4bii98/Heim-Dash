package de.heimdash.ui.music

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.heimdash.data.ytmusic.DirectMusic
import de.heimdash.data.ytmusic.YouTubeSafety.allowedLoginUrl
import de.heimdash.data.ytmusic.YouTubeSafety.isMusicOrigin
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Only Google's first-party sign-in pages are rendered. No JavaScript bridge on login pages. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun YouTubeLogin(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var checking by remember { mutableStateOf<Job?>(null) }
    var ready by remember { mutableStateOf(false) }
    fun verify(view: WebView) {
        if (checking?.isActive == true || busy) return
        checking = scope.launch {
            repeat(12) {
                if (!isMusicOrigin(view.url)) return@launch
                val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                if (cookie.split(';').any { it.trim().startsWith("SAPISID=") || it.trim().startsWith("__Secure-3PAPISID=") }) {
                    val config = suspendCancellableCoroutine<String?> { continuation ->
                        // Read only non-password configuration after returning to the music origin.
                        view.evaluateJavascript("""(function(){if(location.origin!=='https://music.youtube.com')return null;var c=window.ytcfg&&ytcfg.data_||window.yt&&yt.config_||{};return JSON.stringify({visitor:c.VISITOR_DATA||null,sync:c.DATASYNC_ID||null,user:String(c.SESSION_INDEX||0)});})()""") { value ->
                            if (continuation.isActive) continuation.resume(runCatching { JSONTokener(value).nextValue() as? String }.getOrNull())
                        }
                    }
                    if (config != null) {
                        busy = true; error = null
                        try {
                            val json = JSONObject(config)
                            DirectMusic.connect(cookie, json.optString("visitor").takeUnless { it.isBlank() || it == "null" }, json.optString("sync").takeUnless { it.isBlank() || it == "null" }, json.optString("user", "0"))
                            onDone()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            // Type and message only; never the cookie or response body.
                            android.util.Log.w("YouTubeLogin", "Konto nicht bestätigt: ${e.javaClass.simpleName}: ${e.message?.take(200)}")
                            error ="Das Konto konnte nicht bestätigt werden. Prüfe die Anmeldung und tippe auf Konto übernehmen." }
                        finally { busy = false }
                        return@launch
                    }
                }
                delay(500)
            }
        }
    }
    DisposableEffect(Unit) {
        // An isolated one-time web login; durable auth is encrypted separately.
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            ready = true
        }
        onDispose {
            checking?.cancel()
            web?.apply { stopLoading(); loadUrl("about:blank"); clearHistory(); clearCache(true); destroy() }
            CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }
    BackHandler { if (!busy && web?.canGoBack() == true) web?.goBack() else onDone() }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onDone, enabled = !busy) { Text("Anmeldung schließen") }
            TextButton(onClick = { web?.let(::verify) }, enabled = !busy) { Text(if (busy) "Konto wird geprüft …" else "Konto übernehmen") }
        }
        if (!keyboardOpen) Text("Melde dich direkt bei Google an. HeimDash speichert die Sitzung verschlüsselt auf diesem Tablet.", Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
        if (progress < 100 || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ready) AndroidView(factory = {
            WebView(context).apply {
                web = this
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.setSupportMultipleWindows(false)
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?) = true
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame || request.url.toString() == "about:blank") return false
                        val permitted = allowedLoginUrl(request.url.toString())
                        if (!permitted) error = "Dieser Link (${request.url.host ?: request.url.scheme}) gehört nicht zur Anmeldung und wird hier nicht geöffnet."
                        return !permitted
                    }
                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { error = null }
                    override fun onPageFinished(view: WebView, url: String?) { if (isMusicOrigin(url)) verify(view) }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                        if (request.isForMainFrame) error = "Die Anmeldeseite konnte nicht geladen werden. Prüfe die Internetverbindung."
                    }
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        checking?.cancel(); web = null; view.destroy()
                        error = "Die Anmeldeseite wurde beendet. Schließe die Anmeldung und öffne sie erneut."
                        return true
                    }
                }
                loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com%2F")
            }
        }, modifier = Modifier.weight(1f).fillMaxWidth())
    }
}
