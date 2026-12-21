package de.heimdash.ui.recipes

import androidx.compose.ui.res.stringResource
import de.heimdash.ui.AppText
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.heimdash.R
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.WebRecipe
import de.heimdash.data.recipes.hostOf
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Rezeptseiten im Netz ansehen wie in Apples Home View: oben Schließen, die Adresse und Neu laden, darunter die Seite.
 * Unten rechts „Als Rezept“ macht aus der Seite ein Rezept mit Prüfliste und Kochmodus; mit schema.org-Daten
 * sofort und ohne KI, sonst liest die KI den Seitentext. Nur http(s), keine fremden Apps oder Dateien.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RecipeBrowserPage() {
    val hub = RecipeHub
    val start = hub.page ?: return run { hub.closePage() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportMultipleWindows(false)
            setBackgroundColor(android.graphics.Color.WHITE)
        }
    }

    fun inspect(then: ((List<String>, String, String) -> Unit)? = null) {
        web.evaluateJavascript(ReadPage) { raw ->
            val page = runCatching { JSONObject(JSONTokener(raw).nextValue() as String) }.getOrNull() ?: return@evaluateJavascript then?.invoke(emptyList(), web.url ?: start, "") ?: Unit
            val blocks = page.optJSONArray("b")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
            val url = web.url ?: start
            hub.pageHasRecipe = WebRecipe.read(blocks, url, "probe") != null
            hub.pageTitle = page.optString("t").takeIf { it.isNotBlank() }
            then?.invoke(blocks, url, page.optString("x"))
        }
    }

    fun convert() {
        if (hub.importing) return
        hub.importing = true
        inspect { blocks, url, text ->
            scope.launch {
                try {
                    hub.showRecipe(hub.importPage(blocks, url, text))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Eigene Hinweise (kein Rezept erkannt, kein KI-Schlüssel) bleiben, alles andere wird verständlich.
                    hub.notice = (e as? de.heimdash.data.recipes.VisionReader.Unavailable)?.message
                        ?: de.heimdash.ui.components.userMessage(e, AppText.get(R.string.rec_page_unreadable))
                } finally {
                    hub.importing = false
                }
            }
        }
    }

    DisposableEffect(web) {
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "https" && scheme != "http"
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                hub.pageUrl = url
                hub.pageHasRecipe = false
                canGoBack = view.canGoBack()
            }

            override fun onPageFinished(view: WebView, url: String) {
                hub.pageUrl = url
                // Kommt man von der Rezeptseite zurück, öffnet der Browser diese Seite statt der ersten wieder.
                hub.page = url
                canGoBack = view.canGoBack()
                inspect()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress = newProgress
            }
        }
        hub.convertPage = { convert() }
        onDispose {
            hub.convertPage = null
            web.stopLoading()
            web.destroy()
        }
    }
    // Neue Adresse (Suche, KI, Ideen-Karte) laden, auch wenn der Browser schon offen ist.
    LaunchedEffect(start) { if (web.url != start) web.loadUrl(start) }
    BackHandler { if (web.canGoBack()) web.goBack() else hub.closePage() }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 92.dp, bottom = 20.dp)
                .clip(SquircleShape(30.dp)).background(Color.White),
        ) {
            AndroidView({ web }, Modifier.fillMaxSize())
            if (progress in 1..99) Box(
                Modifier.fillMaxWidth(progress / 100f).height(3.dp).background(RecipeAccent),
            )
        }
        // Kopfzeile: Schließen, Zurück, Adresse mit Neu laden.
        Row(
            Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(R.drawable.ic_close, stringResource(R.string.rec_close), size = 52.dp) { hub.closePage() }
            Spacer(Modifier.width(10.dp))
            if (canGoBack) RoundIcon(R.drawable.ic_chevron_left, stringResource(R.string.rec_back), size = 52.dp) { web.goBack() }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.widthIn(max = 560.dp).glass(CircleShape).padding(start = 22.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (hub.pageUrl ?: start).let { hostOf(it) ?: it }, Modifier.weight(1f, fill = false),
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(10.dp))
                RoundIcon(R.drawable.ic_sync, stringResource(R.string.rec_reload), size = 40.dp, color = Color.Transparent) { web.reload() }
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(if (canGoBack) 114.dp else 52.dp))
        }
        // Unten rechts: aus der Seite ein Rezept machen.
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 44.dp, bottom = 40.dp).clip(CircleShape)
                .background(if (hub.pageHasRecipe) RecipeAccent else Color(0xE62C2C2E))
                .pressable(pressedScale = 0.94f) { convert() }
                .padding(horizontal = 26.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_restaurant), null, tint = Color.White, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    hub.importing -> stringResource(R.string.rec_reading)
                    hub.pageHasRecipe -> stringResource(R.string.rec_open_as_recipe)
                    else -> stringResource(R.string.rec_read_recipe)
                },
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White,
            )
        }
    }
}

/** Liefert schema.org-Blöcke, Titel und Text der Seite als JSON-Zeichenkette. */
private const val ReadPage = """(function(){
  var b = [].map.call(document.querySelectorAll('script[type="application/ld+json"]'), function(s){ return s.textContent; });
  var x = document.body ? document.body.innerText : '';
  return JSON.stringify({ b: b, t: document.title, x: x.slice(0, 20000) });
})()"""
