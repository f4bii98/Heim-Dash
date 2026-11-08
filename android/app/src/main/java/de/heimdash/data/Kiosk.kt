package de.heimdash.data

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import de.heimdash.MainActivity

/** Nur nötig, damit Android HeimDash als Geräteverwaltung (Device Owner) eintragen kann. */
class KioskAdmin : DeviceAdminReceiver()

/**
 * Kiosk-Modus: HeimDash bleibt fest vorne, ohne Statusleiste, Benachrichtigungen und App-Übersicht.
 * Geht nur, wenn HeimDash per ADB als Device Owner eingetragen ist (siehe docs/KIOSK.md).
 * Ein Werksreset oder [release] macht alles rückgängig.
 */
object Kiosk {
    private lateinit var app: Context
    private val dpm get() = app.getSystemService(DevicePolicyManager::class.java)
    private val admin get() = ComponentName(app, KioskAdmin::class.java)
    private val prefs get() = app.getSharedPreferences("kiosk", Context.MODE_PRIVATE)

    /** HeimDash ist Device Owner; nur dann gibt es den Kiosk-Modus. */
    var available by mutableStateOf(false)
        private set

    var enabled by mutableStateOf(true)
        private set

    fun init(context: Context) {
        app = context.applicationContext
        available = dpm.isDeviceOwnerApp(app.packageName)
        enabled = prefs.getBoolean(KEY_ENABLED, true)
    }

    /** Bei jedem Zurückkehren: Freigaben auffrischen (neue Apps) und die Sperre setzen oder lösen. */
    fun apply(activity: Activity) {
        // Erneut prüfen: Das Einrichtungsskript macht HeimDash zum Device Owner, während es schon läuft.
        available = dpm.isDeviceOwnerApp(app.packageName)
        if (!available) return
        if (enabled) {
            configure()
            // Ist HeimDash beim Fortsetzen noch nicht ganz vorne (z. B. direkt nach einem Update), wirft Android hier.
            // Dann einfach beim nächsten Fortsetzen erneut versuchen, statt abzustürzen.
            if (lockTaskState(activity) == ActivityManager.LOCK_TASK_MODE_NONE) {
                runCatching { activity.startLockTask() }.onFailure { Log.w("Kiosk", "Sperre nicht gesetzt", it) }
            }
        } else {
            unpin(activity)
        }
    }

    fun updateEnabled(activity: Activity, on: Boolean) {
        enabled = on
        prefs.edit { putBoolean(KEY_ENABLED, on) }
        apply(activity)
    }

    /**
     * Nach dem Hochfahren schiebt MagicOS seine vorgeladene App-Übersicht noch einmal vor HeimDash; dann steht man vor
     * „Keine Apps“. In den ersten Minuten nach dem Start holt sich HeimDash deshalb sofort wieder nach vorne.
     * Später nicht mehr, damit Apps aus dem App-Raster und Systemseiten offen bleiben.
     */
    fun onStopped(activity: ComponentActivity) {
        if (!available || !enabled || SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) return
        Handler(Looper.getMainLooper()).postDelayed({
            if (!activity.isDestroyed && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                activity.startActivity(Intent(activity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
        }, 500)
    }

    /** Kurz raus ins normale Android; beim nächsten Öffnen von HeimDash greift die Sperre wieder. */
    fun suspend(activity: Activity) {
        if (available) unpin(activity)
    }

    /** Device Owner abgeben, z. B. vor dem Verkauf. Danach ist HeimDash wieder eine normale App. */
    fun release(activity: Activity) {
        if (!available) return
        unpin(activity)
        dpm.setLockTaskPackages(admin, emptyArray())
        dpm.clearPackagePersistentPreferredActivities(admin, app.packageName)
        dpm.setKeyguardDisabled(admin, false)
        dpm.clearDeviceOwnerApp(app.packageName)
        available = false
    }

    private fun configure() {
        // Apps aus dem App-Raster und Widget-Einrichtungen müssen sich auch im Kiosk öffnen lassen.
        val launchable = app.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }
        val widgets = AppWidgetManager.getInstance(app).installedProviders.map { it.provider.packageName }
        // Die Bildauswahl des Systems, etwa für eigene Hintergründe (Einstellungen → Hintergrund).
        val pickers = listOf(Intent(android.provider.MediaStore.ACTION_PICK_IMAGES), Intent(Intent.ACTION_GET_CONTENT).setType("image/*"))
            .flatMap { app.packageManager.queryIntentActivities(it, 0) }
            .map { it.activityInfo.packageName }
        dpm.setLockTaskPackages(admin, (listOf(app.packageName) + launchable + widgets + pickers).distinct().toTypedArray())
        // Nur der Ein/Aus-Dialog bleibt zum Neustarten. Ohne Home sperrt Android auch die Wischgesten; sonst öffnet
        // die Honor-Oberfläche beim Wischen von unten ihre App-Übersicht, aus der man nur mit „Zurück“ herauskommt.
        // Aus anderen Apps geht es mit „Zurück“ wieder zu HeimDash.
        dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS)
        // HeimDash ist fest der Startbildschirm, auch nach einem Neustart.
        val home = IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        dpm.addPersistentPreferredActivity(admin, home, ComponentName(app, MainActivity::class.java))
        // Statusleiste ganz aus: kein Herunterziehen von Benachrichtigungen oder Schnelleinstellungen.
        dpm.setStatusBarDisabled(admin, true)
        // Kein Sperrbildschirm an der Wand; mit eingerichteter PIN lehnt Android das ab und es bleibt, wie es ist.
        dpm.setKeyguardDisabled(admin, true)
    }

    private fun unpin(activity: Activity) {
        dpm.setStatusBarDisabled(admin, false)
        if (lockTaskState(activity) != ActivityManager.LOCK_TASK_MODE_NONE) activity.stopLockTask()
    }

    private fun lockTaskState(activity: Activity) = activity.getSystemService(ActivityManager::class.java).lockTaskModeState

    private const val KEY_ENABLED = "enabled"
    private const val BOOT_WINDOW_MS = 3 * 60_000L
}
