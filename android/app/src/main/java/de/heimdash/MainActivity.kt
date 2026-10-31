package de.heimdash

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.heimdash.data.AppUpdate
import de.heimdash.data.Calendars
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HostedWidgets
import de.heimdash.data.Kiosk
import de.heimdash.data.TimerAlarm
import de.heimdash.ui.HeimDashApp
import de.heimdash.ui.theme.HeimDashTheme

class MainActivity : ComponentActivity() {
    /** Zählt Home-Drücke, während HeimDash schon vorne ist. */
    private val homePresses = mutableIntStateOf(0)

    private val wakeScreen: (Boolean) -> Unit = { on ->
        setShowWhenLocked(on)
        setTurnScreenOn(on)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        de.heimdash.data.MusicServices.init(this)
        de.heimdash.ui.components.WallpaperRenderer.glass = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.wallpaper_glass)
        Calendars.init(this)
        HomeAssistant.init(this)
        de.heimdash.data.WeatherService.init(this)
        AppUpdate.init(this)
        Kiosk.init(this)
        if (intent.getBooleanExtra(AppUpdate.EXTRA_OPEN_UPDATE, false)) AppUpdate.openRequests++
        // Ein klingelnder Timer schaltet den Bildschirm ein und zeigt HeimDash auch über der Sperre.
        TimerAlarm.wakeScreen = wakeScreen
        if (intent.action == TimerAlarm.ACTION) TimerAlarm.wakeScreen?.invoke(true)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        // Ein Wisch vom Rand blendet die Leisten kurz ein. Im Kiosk lässt MagicOS sie dann leer stehen; daher wieder weg.
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            if (insets.isVisible(WindowInsetsCompat.Type.systemBars())) {
                view.removeCallbacks(hideBars)
                view.postDelayed(hideBars, 1500)
            }
            ViewCompat.onApplyWindowInsets(view, insets)
        }
        setContent {
            HeimDashTheme {
                HeimDashApp(homePresses = homePresses.intValue)
            }
        }
    }

    private val hideBars = Runnable { hideSystemBars() }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /** Stand eine andere App im Vordergrund? Dann ist ein Home-Intent eine Rückkehr und kein Home-Druck. */
    private var stopped = true

    override fun onStop() {
        super.onStop()
        stopped = true
        Kiosk.onStopped(this)
    }

    override fun onResume() {
        super.onResume()
        stopped = false
        // Die Kalender-Freigabe kann sich inzwischen geändert haben, z. B. in den Android-Einstellungen.
        Calendars.refresh()
        de.heimdash.data.TabletAudio.restore()
        Kiosk.apply(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (TimerAlarm.wakeScreen === wakeScreen) TimerAlarm.wakeScreen = null
    }

    @Deprecated("Die Einrichtungsseiten von Widgets lassen sich nur so starten (AppWidgetHost).")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        HostedWidgets.onActivityResult(requestCode, resultCode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppUpdate.EXTRA_OPEN_UPDATE, false)) AppUpdate.openRequests++
        if (TimerAlarm.onAlarmIntent(intent)) return
        // Aus einer anderen App zurück: HeimDash bleibt, wo es war. Schon vorne: einen Schritt Richtung Faces.
        // Die Home-Geste nimmt dem Fenster vorher den Fokus, daher zählt nur, ob HeimDash dazwischen gestoppt war.
        val broughtToFront = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !stopped && !broughtToFront) {
            homePresses.intValue++
        }
    }
}
