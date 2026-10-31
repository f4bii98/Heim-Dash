package de.heimdash

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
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
        setContent {
            HeimDashTheme {
                HeimDashApp(homePresses = homePresses.intValue)
            }
        }
    }

    /**
     * Ein Wisch vom Bildschirmrand blendet die Systemleisten vorübergehend ein. Unter MagicOS im Kiosk blendet das System
     * sie danach nicht wieder aus, und ein erneutes hide() ändert nichts, weil HeimDash sie ja schon ausgeblendet will.
     * Erst ein kurzes show() mit sofortigem hide() bricht das vorübergehende Einblenden ab.
     */
    private val dismissBars = Runnable {
        window.insetsController?.show(WindowInsets.Type.systemBars())
        window.decorView.postDelayed({ hideSystemBars() }, 32)
    }

    /** Die laufende Berührung begann am oberen oder unteren Rand, wo das System die Leisten einblendet. */
    private var touchedEdge = false

    /** Wisch von der unteren Kante nach oben, wie die Home-Geste: einen Schritt Richtung Faces. Im Kiosk ist die Systemgeste aus. */
    private var edgeStart = Float.NaN
    private var edgeSwallow = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                edgeSwallow = false
                touchedEdge = ev.y < 48 * density || ev.y > window.decorView.height - 48 * density
                edgeStart = if (ev.y > window.decorView.height - 28 * density) ev.y else Float.NaN
            }
            MotionEvent.ACTION_MOVE -> if (!edgeStart.isNaN() && edgeStart - ev.y > 64 * density) {
                edgeStart = Float.NaN
                edgeSwallow = true
                homePresses.intValue++
                // Was darunter lag, bekommt den Wisch nicht als Tippen oder Ziehen mit.
                val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                edgeStart = Float.NaN
                if (touchedEdge) {
                    touchedEdge = false
                    // Erst wenn die Leisten fertig eingeblendet sind, lässt sich das Einblenden abbrechen.
                    window.decorView.removeCallbacks(dismissBars)
                    window.decorView.postDelayed(dismissBars, 400)
                }
                if (edgeSwallow) {
                    edgeSwallow = false
                    return true
                }
            }
        }
        return edgeSwallow || super.dispatchTouchEvent(ev)
    }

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
