package de.homedash.ui.music

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.homedash.data.spotify.Spotify
import de.homedash.data.spotify.SpotifyAuth
import de.homedash.ui.components.pressable
import de.homedash.ui.settings.Field
import de.homedash.ui.settings.PillButton
import de.homedash.ui.settings.PrimaryButton
import de.homedash.ui.theme.HdColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Spotify-Grün für Icon-Kacheln und Akzente. */
internal val SpotifyGreen = Color(0xFF1ED760)

/**
 * Spotify verbinden: fehlt noch die Client ID der eigenen Spotify-App, wird sie zuerst abgefragt,
 * danach meldet man sich auf Spotifys eigener Seite an. Gleich in Einrichtung, Einstellungen und Musik-App.
 */
@Composable
fun SpotifyConnect(onDone: () -> Unit, modifier: Modifier = Modifier, editClientId: Boolean = false) {
    var askId by remember { mutableStateOf(editClientId || Spotify.clientId.isBlank()) }
    if (askId) SpotifyClientIdForm(onContinue = { askId = false }, onCancel = onDone, modifier)
    else SpotifyLogin(onDone, modifier)
}

@Composable
private fun SpotifyClientIdForm(onContinue: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    var id by remember { mutableStateOf(Spotify.clientId) }
    val valid = id.trim().matches(Regex("[0-9a-fA-F]{32}"))
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Spotify-App anlegen", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                "Spotify lässt eigene Player nur mit einer eigenen, kostenlosen Entwickler-App zu. Das dauert eine Minute und ist nur einmal nötig.",
                fontSize = 18.sp, color = HdColors.TextSecondary,
            )
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.08f)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Instruction(1, "Auf developer.spotify.com/dashboard anmelden und „Create app“ wählen, als API „Web API“ ankreuzen.")
                Instruction(2, "Diese Redirect URI eintragen:")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 44.dp)) {
                    Text(SpotifyAuth.REDIRECT_URI, fontFamily = FontFamily.Monospace, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    PillButton(null, "Kopieren", onClick = {
                        scope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("Redirect URI", SpotifyAuth.REDIRECT_URI))) }
                    })
                }
                Instruction(3, "Unter „User Management“ dein Spotify-Konto hinzufügen und die Client ID hier einfügen.")
            }
            Field(id, { id = it.take(64) }, "Client ID", KeyboardType.Ascii, onDone = { if (valid) { Spotify.updateClientId(id); onContinue() } })
            if (id.isNotBlank() && !valid) Text("Eine Client ID hat 32 Zeichen aus 0–9 und a–f.", fontSize = 15.sp, color = HdColors.Accent)
            PrimaryButton("Weiter", onClick = { if (valid) { Spotify.updateClientId(id); onContinue() } })
            Text(
                "Abbrechen", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary,
                modifier = Modifier.clip(RoundedCornerShape(50)).pressable(onClick = onCancel).padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun Instruction(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(50)).background(SpotifyGreen), contentAlignment = Alignment.Center) {
            Text("$number", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, fontSize = 17.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

/** Only Spotify's sign-in pages are rendered; the redirect with the one-time code never leaves the app. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SpotifyLogin(onDone: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { SpotifyAuth.begin(Spotify.clientId) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }

    fun finish(uri: Uri) {
        if (busy) return
        val code = uri.getQueryParameter("code")
        when {
            uri.getQueryParameter("state") != pending.state -> error = "Die Anmeldung konnte nicht zugeordnet werden. Bitte erneut versuchen."
            code == null -> error = when (uri.getQueryParameter("error")) {
                "access_denied" -> "Die Freigabe wurde abgelehnt."
                else -> "Spotify hat die Anmeldung abgelehnt. Prüfe Client ID, Redirect URI und User Management."
            }
            else -> {
                busy = true; error = null
                scope.launch {
                    try { Spotify.connect(code, pending.verifier); onDone() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        android.util.Log.w("SpotifyLogin", "Konto nicht bestätigt: ${e.javaClass.simpleName}")
                        error = if (e is de.homedash.data.spotify.SpotifyException && e.status == 403)
                            "Spotify kennt dieses Konto in deiner Entwickler-App noch nicht. Füge es unter „User Management“ hinzu."
                        else "Das Konto konnte nicht bestätigt werden. Bitte erneut versuchen."
                    } finally { busy = false }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            web?.apply { stopLoading(); loadUrl("about:blank"); clearHistory(); clearCache(true); destroy() }
            CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }
    BackHandler { if (!busy && web?.canGoBack() == true) web?.goBack() else onDone() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PillButton(null, "Abbrechen", onClick = { if (!busy) onDone() })
            Spacer(Modifier.weight(1f))
            Text(if (busy) "Konto wird geprüft …" else "Bei Spotify anmelden", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(120.dp))
        }
        Text("Melde dich mit E-Mail oder Benutzername an. Die Anmeldung über Google funktioniert hier nicht.", fontSize = 15.sp, color = HdColors.TextSecondary)
        error?.let { Text(it, fontSize = 16.sp, color = HdColors.Accent) }
        if (progress < 100 || busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = SpotifyGreen)
        AndroidView(factory = {
            WebView(context).apply {
                web = this
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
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
                        val url = request.url.toString()
                        if (url.startsWith(SpotifyAuth.REDIRECT_URI)) { finish(request.url); return true }
                        if (!request.isForMainFrame || url == "about:blank") return false
                        val permitted = SpotifyAuth.allowedLoginUrl(url)
                        if (!permitted) error = "Dieser Link (${request.url.host ?: request.url.scheme}) gehört nicht zur Anmeldung und wird hier nicht geöffnet."
                        return !permitted
                    }
                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { if (!busy) error = null }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                        if (request.isForMainFrame && !request.url.toString().startsWith(SpotifyAuth.REDIRECT_URI)) error = "Die Anmeldeseite konnte nicht geladen werden. Prüfe die Internetverbindung."
                    }
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        web = null; view.destroy()
                        error = "Die Anmeldeseite wurde beendet. Bitte Anmeldung schließen und erneut öffnen."
                        return true
                    }
                }
                loadUrl(pending.url)
            }
        }, modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(22.dp)))
    }
}
