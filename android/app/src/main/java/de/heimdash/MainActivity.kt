package de.heimdash

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.heimdash.data.AppUpdate
import de.heimdash.data.Calendars
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HostedWidgets
import de.heimdash.data.Kiosk
import de.heimdash.data.TimerAlarm
import de.heimdash.ui.HeimDashApp
import de.heimdash.ui.components.WindowCover
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import de.heimdash.ui.theme.HeimDashTheme

class MainActivity : ComponentActivity() {
    /** Zählt Home-Drücke, während HeimDash schon vorne ist. */
    private val homePresses = mutableIntStateOf(0)

    private val wakeScreen: (Boolean) -> Unit = { on ->
        setShowWhenLocked(on)
        setTurnScreenOn(on)
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Zuerst: So landen auch Fehler beim Start im Log (WLAN-Zugriff siehe data/DevLog.kt).
        de.heimdash.data.DevLog.init(this)
        // Vor Wakeword, Satellit und Sprachausgabe: Sie alle nutzen Lautsprecher und Mikrofon des Tablets.
        de.heimdash.assistant.TabletSpeaker.init(this)
        de.heimdash.data.MusicServices.init(this)
        de.heimdash.ui.components.WallpaperRenderer.builtIn = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.wallpaper_glass)
        de.heimdash.data.PhotoDrop.init(this)
        de.heimdash.data.TabletCamera.init(this)
        Calendars.init(this)
        de.heimdash.data.PickupReminders.init(this)
        de.heimdash.data.Parcels.init(this)
        de.heimdash.data.FuelPrices.init(this)
        de.heimdash.data.Car.init(this)
        HomeAssistant.init(this)
        de.heimdash.intercom.IntercomSender.cleanupStale()
        de.heimdash.data.RoomIcons.init(this)
        de.heimdash.data.WeatherService.init(this)
        de.heimdash.data.ShoppingList.init(this)
        AppUpdate.init(this)
        Kiosk.init(this)
        if (intent.getBooleanExtra(AppUpdate.EXTRA_OPEN_UPDATE, false)) AppUpdate.openRequests++
        // Ein klingelnder Timer schaltet den Bildschirm ein und zeigt HeimDash auch über der Sperre.
        TimerAlarm.wakeScreen = wakeScreen
        if (intent.action == TimerAlarm.ACTION) TimerAlarm.wakeScreen?.invoke(true)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        // HeimDash zeigt die Systemleisten nie. Damit das kurze show() in dismissBars nichts verschiebt, sieht das Layout
        // die Leisten gar nicht: Ihr Platz wird schon an der Wurzel aus den Insets gestrichen, auch während Animationen.
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            noticeSwipeHome(insets)
            ViewCompat.onApplyWindowInsets(view, withoutSystemBars(insets))
        }
        ViewCompat.setWindowInsetsAnimationCallback(
            window.decorView,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(insets: WindowInsetsCompat, running: List<WindowInsetsAnimationCompat>) =
                    withoutSystemBars(insets)
            },
        )
        // Kein Fensterhintergrund: Er würde bei jedem Frame unter dem deckenden Hintergrund von HeimDash mitgezeichnet.
        // Die Grundfarbe kommt nur dann, wenn HeimDash den Bildschirm nicht selbst füllt (siehe WindowCover).
        window.setBackgroundDrawable(null)
        setContent {
            HeimDashTheme {
                Box(Modifier.fillMaxSize().drawBehind { if (!WindowCover.opaque) drawRect(WindowBackground) }) {
                    HeimDashApp(homePresses = homePresses.intValue)
                }
            }
        }
    }

    /**
     * Ein Wisch vom Bildschirmrand blendet die Systemleisten vorübergehend ein. Unter MagicOS im Kiosk blendet das System
     * sie danach nicht wieder aus, und ein erneutes hide() ändert nichts, weil HeimDash sie ja schon ausgeblendet will.
     * Erst ein kurzes show() mit sofortigem hide() bricht das vorübergehende Einblenden ab.
     */
    private val dismissBars = Runnable {
        selfShowUntil = SystemClock.uptimeMillis() + 600
        window.insetsController?.show(WindowInsets.Type.systemBars())
        window.decorView.postDelayed({ hideSystemBars() }, 32)
    }

    private fun withoutSystemBars(insets: WindowInsetsCompat): WindowInsetsCompat {
        val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.tappableElement()
        return WindowInsetsCompat.Builder(insets)
            .setInsets(bars, Insets.NONE)
            .setInsetsIgnoringVisibility(bars, Insets.NONE)
            .setVisible(bars, false)
            .build()
    }

    /** Bis dahin stammt ein Einblenden der Leisten von [dismissBars] selbst und ist keine Geste. */
    private var selfShowUntil = 0L
    /** Letzte Berührung, die HeimDash selbst am oberen bzw. unteren Rand bekommen hat. */
    private var topTouchAt = -10_000L
    private var bottomTouchAt = -10_000L
    private var navBarShown = false

    /**
     * Home-Geste vom äußersten unteren Rand: Diesen Wisch fängt die Gestensteuerung von MagicOS ab, HeimDash bekommt
     * die Berührung gar nicht, nur die untere Leiste blendet kurz ein. Taucht sie auf, ohne dass HeimDash selbst eine
     * Berührung am Rand hatte (dann regelt das edgeSwipe), gilt das als Home-Druck: aus einer App zum Startbildschirm,
     * von dort zu den Faces. Danach werden die Leisten gleich wieder ausgeblendet.
     */
    private fun noticeSwipeHome(insets: WindowInsetsCompat) {
        val shown = insets.isVisible(WindowInsetsCompat.Type.navigationBars())
        val was = navBarShown
        navBarShown = shown
        if (!shown || was) return
        val now = SystemClock.uptimeMillis()
        if (now < selfShowUntil || now - topTouchAt < 1_500 || now - bottomTouchAt < 1_500) return
        Log.i("HeimDash", "Untere Leiste eingeblendet: Home-Geste")
        homePresses.intValue++
        window.decorView.removeCallbacks(dismissBars)
        window.decorView.postDelayed(dismissBars, 250)
    }

    /** Die laufende Berührung begann am oberen oder unteren Rand, wo das System die Leisten einblendet. */
    private var touchedEdge = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val top = ev.y < 48 * density
                val bottom = ev.y > window.decorView.height - 48 * density
                touchedEdge = top || bottom
                if (top) topTouchAt = SystemClock.uptimeMillis()
                if (bottom) bottomTouchAt = SystemClock.uptimeMillis()
            }
            // Erst wenn die Leisten fertig eingeblendet sind, lässt sich das Einblenden abbrechen.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (touchedEdge) {
                touchedEdge = false
                window.decorView.removeCallbacks(dismissBars)
                window.decorView.postDelayed(dismissBars, 400)
            }
        }
        return super.dispatchTouchEvent(ev)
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

/** Grundfarbe aus dem Theme (android:windowBackground), solange HeimDash den Bildschirm nicht selbst füllt. */
private val WindowBackground = Color(0xFF0B0E14)
