package de.heimdash.data

import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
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
        if (!available) return
        if (enabled) {
            configure()
            activity.startLockTask()
        } else {
            unpin(activity)
        }
    }

    fun updateEnabled(activity: Activity, on: Boolean) {
        enabled = on
        prefs.edit { putBoolean(KEY_ENABLED, on) }
        apply(activity)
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
        dpm.setLockTaskPackages(admin, (listOf(app.packageName) + launchable + widgets).distinct().toTypedArray())
        // Home führt zu HeimDash, der Ein/Aus-Dialog bleibt zum Neustarten; Statusleiste und Benachrichtigungen bleiben weg.
        dpm.setLockTaskFeatures(
            admin,
            DevicePolicyManager.LOCK_TASK_FEATURE_HOME or DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS,
        )
        // HeimDash ist fest der Startbildschirm, auch nach einem Neustart.
        val home = IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        dpm.addPersistentPreferredActivity(admin, home, ComponentName(app, MainActivity::class.java))
        // Kein Sperrbildschirm an der Wand; mit eingerichteter PIN lehnt Android das ab und es bleibt, wie es ist.
        dpm.setKeyguardDisabled(admin, true)
    }

    private fun unpin(activity: Activity) {
        if (activity.getSystemService(android.app.ActivityManager::class.java).lockTaskModeState !=
            android.app.ActivityManager.LOCK_TASK_MODE_NONE
        ) activity.stopLockTask()
    }

    private const val KEY_ENABLED = "enabled"
}
