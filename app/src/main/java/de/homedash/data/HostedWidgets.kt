package de.homedash.data

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ein Widget, das eine installierte App anbietet, z. B. „Termine“ von Google Kalender. */
data class WidgetProvider(val info: AppWidgetProviderInfo, val label: String, val app: String, val preview: ImageBitmap?)

/**
 * Widgets anderer Apps im App-Raster – wie auf dem normalen Android-Startbildschirm.
 * Die App zeichnet ihr Widget selbst und bleibt dabei angemeldet; Home-Dash zeigt es nur an
 * und sieht weder Passwörter noch Inhalte.
 */
class HostedWidgets(private val context: Context) {
    val host = AppWidgetHost(context, HOST_ID)
    private val manager = AppWidgetManager.getInstance(context)
    private val prefs = context.getSharedPreferences("hosted_widgets", Context.MODE_PRIVATE)

    /** Hinzugefügte Widgets in Reihenfolge; nur solche, deren App noch installiert ist. */
    val ids = mutableStateListOf<Int>().apply {
        addAll(prefs.getString(KEY_IDS, null).orEmpty().split(",").mapNotNull(String::toIntOrNull).filter { manager.getAppWidgetInfo(it) != null })
    }

    /** Alle Widgets, die installierte Apps anbieten. Erst beim Öffnen der Auswahl geladen. */
    var providers by mutableStateOf<List<WidgetProvider>>(emptyList())
        private set

    suspend fun refreshProviders() {
        providers = withContext(Dispatchers.Default) {
            val pm = context.packageManager
            val density = context.resources.displayMetrics.densityDpi
            manager.installedProviders
                .filter { it.provider.packageName != context.packageName }
                .map { info ->
                    val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }.getOrDefault("")
                    val preview = info.loadPreviewImage(context, density) ?: info.loadIcon(context, density)
                    WidgetProvider(info, info.loadLabel(pm), app, preview?.thumbnail())
                }
                .sortedWith(compareBy({ it.app.lowercase() }, { it.label.lowercase() }))
        }
    }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    fun label(id: Int): String = info(id)?.loadLabel(context.packageManager).orEmpty()

    fun appLabel(id: Int): String {
        val pkg = info(id)?.provider?.packageName ?: return ""
        val pm = context.packageManager
        return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    /** Erster Schritt beim Hinzufügen: eine Nummer reservieren und, falls schon erlaubt, sofort verbinden. */
    fun allocate(provider: WidgetProvider): Pair<Int, Boolean> {
        val id = host.allocateAppWidgetId()
        return id to manager.bindAppWidgetIdIfAllowed(id, provider.info.provider)
    }

    /** Systemdialog „Home-Dash erlauben, Widgets zu erstellen?“. */
    fun bindIntent(id: Int, provider: WidgetProvider): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.info.provider)

    /** Manche Widgets wollen vorher eingerichtet werden, z. B. welches Gmail-Postfach. */
    fun needsConfiguration(id: Int): Boolean {
        val info = info(id) ?: return false
        return info.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL == 0
    }

    fun configure(activity: Activity, id: Int, onResult: (Boolean) -> Unit) {
        pendingConfiguration = onResult
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, null)
    }

    fun commit(id: Int) {
        ids += id
        save()
    }

    fun discard(id: Int) = host.deleteAppWidgetId(id)

    fun remove(id: Int) {
        ids.remove(id)
        host.deleteAppWidgetId(id)
        save()
    }

    /** Vorschaubilder sind teils riesig; für die Auswahl reichen höchstens 600 px Kantenlänge. */
    private fun Drawable.thumbnail(): ImageBitmap {
        val w = intrinsicWidth.coerceAtLeast(1)
        val h = intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(1f, 600f / maxOf(w, h))
        return toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1)).asImageBitmap()
    }

    private fun save() = prefs.edit { putString(KEY_IDS, ids.joinToString(",")) }

    companion object {
        private const val HOST_ID = 4711
        private const val KEY_IDS = "ids"
        private const val REQUEST_CONFIGURE = 4712
        private var pendingConfiguration: ((Boolean) -> Unit)? = null

        /** Von der Activity weitergereicht: Ergebnis der Einrichtungsseite eines Widgets. */
        fun onActivityResult(requestCode: Int, resultCode: Int) {
            if (requestCode != REQUEST_CONFIGURE) return
            pendingConfiguration?.invoke(resultCode == Activity.RESULT_OK)
            pendingConfiguration = null
        }
    }
}
