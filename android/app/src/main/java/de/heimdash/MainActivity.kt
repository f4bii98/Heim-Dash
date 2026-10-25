package de.heimdash

import android.content.Intent
import android.os.Bundle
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
import de.heimdash.ui.HeimDashApp
import de.heimdash.ui.theme.HeimDashTheme

class MainActivity : ComponentActivity() {
    /** Zählt Home-Drücke, während HeimDash schon vorne ist. */
    private val homePresses = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        de.heimdash.data.MusicServices.init(this)
        de.heimdash.ui.components.WallpaperRenderer.glass = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.wallpaper_glass)
        Calendars.init(this)
        HomeAssistant.init(this)
        de.heimdash.data.WeatherService.init(this)
        AppUpdate.init(this)
        if (intent.getBooleanExtra(AppUpdate.EXTRA_OPEN_UPDATE, false)) AppUpdate.openRequests++
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            HeimDashTheme {
                HeimDashApp(homePresses = homePresses.intValue)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Die Kalender-Freigabe kann sich inzwischen geändert haben, z. B. in den Android-Einstellungen.
        Calendars.refresh()
        de.heimdash.data.TabletAudio.restore()
    }

    @Deprecated("Die Einrichtungsseiten von Widgets lassen sich nur so starten (AppWidgetHost).")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        HostedWidgets.onActivityResult(requestCode, resultCode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppUpdate.EXTRA_OPEN_UPDATE, false)) AppUpdate.openRequests++
        // Aus einer anderen App zurück: HeimDash bleibt, wo es war. Schon vorne: zurück zu den Faces.
        // Android pausiert vor onNewIntent kurz, daher wie im System-Launcher über Fensterfokus und Flag prüfen.
        val broughtToFront = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
        if (intent.hasCategory(Intent.CATEGORY_HOME) && hasWindowFocus() && !broughtToFront) {
            homePresses.intValue++
        }
    }
}
