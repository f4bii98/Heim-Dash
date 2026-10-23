package de.homedash.ui.settings

import android.Manifest
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.homedash.R
import de.homedash.data.Calendars
import de.homedash.data.Playback
import de.homedash.ui.components.glass
import de.homedash.ui.components.pressable
import de.homedash.ui.theme.HdColors

/**
 * Ob die Einrichtung abgeschlossen wurde; sonst erscheint sie beim Start.
 * Kommt ein neuer Schritt hinzu, wird [VERSION] erhöht – dann erscheint sie genau einmal wieder.
 */
object SetupPrefs {
    private const val VERSION = 2
    private const val KEY_VERSION = "setup_version"
    private fun prefs(context: Context) = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    fun isDone(context: Context) = prefs(context).getInt(KEY_VERSION, 0) >= VERSION
    fun markDone(context: Context) = prefs(context).edit { putInt(KEY_VERSION, VERSION) }
}

/** Ein Schritt der Einrichtung: eine Freigabe, die Android nur der Person selbst erlaubt zu erteilen. */
private class SetupStep(
    @DrawableRes val icon: Int,
    val title: String,
    val description: String,
    val done: Boolean,
    val action: () -> Unit,
)

/**
 * Einrichtung beim ersten Start: alle Freigaben auf einer Seite, damit später nichts mehr nachfragt.
 * Jeder Schritt zeigt einen Haken, sobald Android die Freigabe meldet. Weitere Freigaben
 * (z. B. Kalender oder Mikrofon) kommen als zusätzlicher Schritt hier hinzu.
 */
@Composable
fun SetupScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Zählt Rückkehr aus Systemseiten; jede Rückkehr prüft alle Freigaben neu.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }

    val roles = context.getSystemService(RoleManager::class.java)
    val requestHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { checks++ }
    val widgetProbe = remember { WidgetProbe(context) }
    val requestWidgets = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        widgetProbe.release()
        checks++
    }
    val playback = remember { Playback(context.applicationContext) }
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Calendars.refresh()
        checks++
    }

    val steps = remember(checks) {
        listOf(
            SetupStep(
                R.drawable.ic_home, "Als Startbildschirm verwenden",
                "Home-Knopf und Home-Geste führen immer zu Home-Dash zurück – auch aus Chrome oder Spotify.",
                done = roles.isRoleHeld(RoleManager.ROLE_HOME),
                action = { requestHome.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) },
            ),
            SetupStep(
                R.drawable.ic_music_note, "Musik anzeigen und steuern",
                "Zeigt, was Spotify, YouTube Music oder Apple Music spielen. Im nächsten Fenster Home-Dash einschalten.",
                done = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
                action = playback::requestAccess,
            ),
            SetupStep(
                R.drawable.ic_calendar_month, "Kalender anzeigen",
                "Termine aus Google Kalender & Co., so wie Android sie über dein Konto synchronisiert. Home-Dash liest nur, ändert nichts.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED,
                action = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) },
            ),
            SetupStep(
                R.drawable.ic_faces, "Widgets anderer Apps",
                "Im nächsten Fenster „Immer erlauben“ ankreuzen, dann fragt Android beim Hinzufügen nicht jedes Mal.",
                done = widgetProbe.allowed(),
                action = { widgetProbe.request()?.let(requestWidgets::launch) },
            ),
        )
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .glass(RoundedCornerShape(40.dp), HdColors.GlassFillStrong)
                .verticalScroll(rememberScrollState())
                .padding(36.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column {
                Text("Willkommen bei Home-Dash", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Einmal alles freigeben, danach fragt nichts mehr nach. Jeden Schritt kannst du auch später in den Einstellungen nachholen.",
                    fontSize = 17.sp, color = HdColors.TextSecondary,
                )
            }
            steps.forEach { StepRow(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                val allDone = steps.all { it.done }
                if (!allDone) {
                    Text(
                        "Später",
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary,
                        modifier = Modifier.pressable(onClick = onDone).padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (allDone) "Los geht's" else "Fertig",
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextOnLight,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(HdColors.TileOn)
                        .pressable(onClick = onDone)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun StepRow(step: SetupStep) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(step.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(step.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(step.description, fontSize = 15.sp, color = HdColors.TextSecondary)
        }
        Spacer(Modifier.width(18.dp))
        if (step.done) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(HdColors.Lock), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = "Erledigt", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        } else {
            Text(
                "Erlauben",
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .pressable(onClick = step.action)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

/**
 * „Widgets immer erlauben“ lässt sich nur über den Systemdialog für ein konkretes Widget erteilen.
 * Dafür wird kurz eine Widget-Nummer reserviert und danach wieder freigegeben – es entsteht kein Widget.
 */
private class WidgetProbe(context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val host = AppWidgetHost(context, PROBE_HOST_ID)
    private val provider: ComponentName? = manager.installedProviders
        .firstOrNull { it.provider.packageName != context.packageName }?.provider
    private var pendingId: Int? = null

    /** Ob Android neue Widgets ohne Rückfrage erlaubt. Prüft mit einer sofort wieder freigegebenen Nummer. */
    fun allowed(): Boolean {
        val target = provider ?: return true
        val id = host.allocateAppWidgetId()
        return try {
            manager.bindAppWidgetIdIfAllowed(id, target)
        } finally {
            host.deleteAppWidgetId(id)
        }
    }

    fun request(): Intent? {
        val target = provider ?: return null
        val id = host.allocateAppWidgetId().also { pendingId = it }
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, target)
    }

    fun release() {
        pendingId?.let(host::deleteAppWidgetId)
        pendingId = null
    }

    private companion object {
        const val PROBE_HOST_ID = 4713
    }
}
