package de.heimdash.data

import de.heimdash.tr
import androidx.annotation.StringRes
import de.heimdash.R
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.provider.Settings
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

/**
 * Eine auf dem Tablet installierte Android-App, z. B. Spotify.
 * [fullBleed]: Das Icon füllt die Fläche und kann wie die eigenen Icons rund-eckig beschnitten werden.
 */
data class NativeApp(val packageName: String, val label: String, val icon: ImageBitmap, val fullBleed: Boolean)

/** Wie eine Android-App geöffnet wird. Fenster und Geteilt gehen nur, wenn das Tablet Mehrfenster kann. */
enum class LaunchMode(@StringRes val labelRes: Int) {
    Fullscreen(R.string.lm_fullscreen),
    Split(R.string.lm_split),
    Window(R.string.lm_window),;

    val label: String get() = tr(labelRes)

}

/**
 * Android-Apps, die zusätzlich im App-Raster liegen, und der Weg zurück ins normale Android.
 * Die Apps laufen als eigene Android-Apps; HeimDash startet sie nur (einbetten lässt Android nicht zu).
 */
class NativeApps(private val context: Context) {
    private val prefs = context.getSharedPreferences("native_apps", Context.MODE_PRIVATE)

    /** Angeheftete Apps in der Reihenfolge, in der sie hinzugefügt wurden. */
    val pinned = mutableStateListOf<NativeApp>()

    /** Alles, was einen Starter-Eintrag hat – außer HeimDash selbst. */
    var installed by mutableStateOf<List<NativeApp>>(emptyList())
        private set

    var launchMode by mutableStateOf(
        LaunchMode.entries.firstOrNull { it.name == prefs.getString(KEY_MODE, null) } ?: LaunchMode.Fullscreen,
    )
        private set

    /** Neu einlesen, z. B. nachdem im Hintergrund eine App installiert oder entfernt wurde. */
    suspend fun refresh() {
        // Icons laden dauert bei vielen Apps spürbar, daher nicht auf dem Hauptthread.
        installed = withContext(Dispatchers.Default) {
            val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            context.packageManager.queryIntentActivities(launchable, 0)
                .map { it.activityInfo.applicationInfo }
                .filter { it.packageName != context.packageName && it.packageName != YOUTUBE_MUSIC_PACKAGE }
                .distinctBy { it.packageName }
                .map { it.toNativeApp() }
                .sortedBy { it.label.lowercase() }
        }
        val byPackage = installed.associateBy { it.packageName }
        pinned.clear()
        pinned += pinnedPackages().mapNotNull(byPackage::get)
    }

    fun isPinned(packageName: String) = pinned.any { it.packageName == packageName }

    fun toggle(app: NativeApp) {
        val packages = pinnedPackages().toMutableList()
        if (!packages.remove(app.packageName)) packages += app.packageName
        prefs.edit { putString(KEY_PINNED, packages.joinToString(",")) }
        if (!pinned.removeAll { it.packageName == app.packageName }) pinned += app
    }

    fun updateLaunchMode(mode: LaunchMode) {
        launchMode = mode
        prefs.edit { putString(KEY_MODE, mode.name) }
    }

    fun launch(app: NativeApp) {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        val options = ActivityOptions.makeBasic()
        when (launchMode) {
            LaunchMode.Fullscreen -> Unit
            // Auf Tablets mit geteiltem Bildschirm landet die App neben HeimDash.
            LaunchMode.Split -> intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            // Mittiges Fenster; Tablets ohne Fenstermodus öffnen die App einfach im Vollbild.
            LaunchMode.Window -> {
                val screen = context.resources.displayMetrics
                val w = (screen.widthPixels * 0.7f).toInt()
                val h = (screen.heightPixels * 0.8f).toInt()
                val left = (screen.widthPixels - w) / 2
                val top = (screen.heightPixels - h) / 2
                options.setLaunchBounds(Rect(left, top, left + w, top + h))
            }
        }
        start(intent, options)
    }

    /**
     * Zurück ins normale Android: öffnet den Startbildschirm des Systems.
     * Ist HeimDash selbst als Startbildschirm eingestellt, wird gezielt der andere Launcher gewählt.
     */
    fun exitToAndroid() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val other = context.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName }
            .sortedByDescending { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            .firstOrNull()
        start(if (other != null) home.setComponent(ComponentName(other.packageName, other.name)) else home)
    }

    fun openAndroidSettings() = start(Intent(Settings.ACTION_SETTINGS))

    /** Systemseite, auf der man den Standard-Startbildschirm wählt. */
    fun openHomeSettings() = start(Intent(Settings.ACTION_HOME_SETTINGS))

    /** Play Store, um weitere Apps zu installieren. */
    fun openStore() {
        start(context.packageManager.getLaunchIntentForPackage("com.android.vending") ?: return)
    }

    private fun pinnedPackages() = prefs.getString(KEY_PINNED, null).orEmpty().split(",").filter { it.isNotBlank() }

    private fun ApplicationInfo.toNativeApp(): NativeApp {
        val pm = context.packageManager
        val px = (128 * context.resources.displayMetrics.density).toInt()
        val drawable = loadIcon(pm)
        return NativeApp(packageName, loadLabel(pm).toString(), drawable.squareBitmap(px).asImageBitmap(), drawable is AdaptiveIconDrawable)
    }

    /** Adaptive Icons ohne die Maske des Systems zeichnen, damit sie dieselbe Form wie die eigenen Icons bekommen. */
    private fun Drawable.squareBitmap(px: Int): Bitmap {
        if (this !is AdaptiveIconDrawable) return toBitmap(px, px)
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Die Ebenen sind 108 dp groß, sichtbar sind die inneren 72 dp.
        val inset = px / 4
        listOfNotNull(background, foreground).forEach {
            it.setBounds(-inset, -inset, px + inset, px + inset)
            it.draw(canvas)
        }
        return bitmap
    }

    private fun start(intent: Intent, options: ActivityOptions? = null) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options?.toBundle())
        } catch (_: ActivityNotFoundException) {
        }
    }

    private companion object {
        const val KEY_PINNED = "pinned"
        const val KEY_MODE = "launch_mode"
    }
}
