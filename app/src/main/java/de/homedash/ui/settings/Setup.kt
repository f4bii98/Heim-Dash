package de.homedash.ui.settings

import android.Manifest
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.homedash.R
import de.homedash.data.Calendars
import de.homedash.data.HomeAssistant
import de.homedash.data.MusicService
import de.homedash.ui.components.frostedBackground
import de.homedash.ui.components.pressable
import de.homedash.ui.music.MusicServiceIcon
import de.homedash.ui.music.SpotifyConnect
import de.homedash.ui.music.YouTubeLogin
import de.homedash.ui.theme.HdColors
import kotlinx.coroutines.delay

/**
 * Ob die Einrichtung abgeschlossen wurde; sonst erscheint sie beim Start.
 * Kommt ein neuer Schritt hinzu, wird [VERSION] erhöht – dann erscheint sie genau einmal wieder.
 */
object SetupPrefs {
    private const val VERSION = 4
    private const val KEY_VERSION = "setup_version"
    private fun prefs(context: Context) = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    fun isDone(context: Context) = prefs(context).getInt(KEY_VERSION, 0) >= VERSION
    fun markDone(context: Context) = prefs(context).edit { putInt(KEY_VERSION, VERSION) }
}

/** Eine Freigabe, die nur die Person selbst in einem Systemdialog erteilen kann. */
internal class SetupStep(
    @DrawableRes val icon: Int,
    /** Verlauf der Icon-Kachel, hell oben, dunkel unten – wie ein App-Icon. */
    val colors: List<Color>,
    val title: String,
    val description: String,
    val done: Boolean,
    val action: () -> Unit,
    val actionLabel: String = "Erlauben",
)

/**
 * Systemfreigaben mit aktuellem Stand: Startbildschirm, Kalender, Widgets.
 * Prüft bei jeder Rückkehr aus einer Systemseite neu; genutzt von Einrichtung und Einstellungen.
 */
@Composable
internal fun rememberPermissionSteps(): List<SetupStep> {
    val context = LocalContext.current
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
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Calendars.refresh()
        checks++
    }
    return remember(checks) {
        listOf(
            SetupStep(
                R.drawable.ic_home, listOf(Color(0xFF6AB8FF), Color(0xFF1F6FEB)), "Startbildschirm",
                "Der Home-Knopf führt immer zurück zu HeimDash.",
                done = roles.isRoleHeld(RoleManager.ROLE_HOME),
                action = { requestHome.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) },
                actionLabel = "Als Startbildschirm festlegen",
            ),
            SetupStep(
                R.drawable.ic_calendar_month, listOf(Color(0xFFFFA25C), Color(0xFFF0532B)), "Kalender",
                "Deine Termine auf einen Blick. HeimDash liest nur und ändert nichts.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED,
                action = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) },
                actionLabel = "Kalender erlauben",
            ),
            SetupStep(
                R.drawable.ic_faces, listOf(Color(0xFFC39BFF), Color(0xFF7A4DF0)), "Widgets",
                "Widgets anderer Apps, ohne dass Android jedes Mal nachfragt.",
                done = widgetProbe.allowed(),
                action = { widgetProbe.request()?.let(requestWidgets::launch) },
                actionLabel = "Widgets erlauben",
            ),
        )
    }
}

private sealed interface SetupPage {
    data object Welcome : SetupPage
    data class Permission(val index: Int) : SetupPage
    data object HomeAssistant : SetupPage
    data object Music : SetupPage
    data object Finish : SetupPage
}

private val haColors = listOf(Color(0xFF5FD3FF), Color(0xFF1A8AD4))
private val musicColors = listOf(Color(0xFFFF7A8E), Color(0xFFE5294B))

/**
 * Einrichtung wie bei iOS: eine ruhige Seite pro Schritt mit großem Symbol, kurzem Text und einem Knopf unten.
 * „Zurück“ oben links, Fortschritt oben in der Mitte, jeder Schritt lässt sich auf später verschieben.
 * Wird eine Freigabe erteilt, geht es von selbst weiter.
 */
@Composable
fun SetupScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val permissions = rememberPermissionSteps()
    val pages = remember {
        listOf(SetupPage.Welcome, SetupPage.Permission(0), SetupPage.HomeAssistant, SetupPage.Music, SetupPage.Permission(1), SetupPage.Permission(2), SetupPage.Finish)
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var connecting by remember { mutableStateOf<MusicService?>(null) }
    fun goTo(next: Int) {
        forward = next > index
        index = next.coerceIn(0, pages.lastIndex)
    }
    val page = pages[index]
    fun pageDone(p: SetupPage) = when (p) {
        is SetupPage.Permission -> permissions[p.index].done
        SetupPage.HomeAssistant -> HomeAssistant.configured
        SetupPage.Music -> MusicService.entries.any { it.connected }
        else -> false
    }

    // Wird die gezeigte Freigabe erteilt, geht es nach einem kurzen Moment von selbst weiter.
    val done = pageDone(page)
    var seenUndone by remember(index) { mutableStateOf(!done) }
    LaunchedEffect(index, done) {
        if (!done) seenUndone = true
        // Bei Musik kann man beide Dienste verbinden wollen, dort geht es nur per Knopf weiter.
        if (done && seenUndone && page != SetupPage.Music) {
            delay(700)
            goTo(index + 1)
        }
    }

    BackHandler(enabled = connecting == null && index > 0) { goTo(index - 1) }

    when (connecting) {
        MusicService.YouTubeMusic -> {
            YouTubeLogin(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF131724)).padding(24.dp))
            return
        }
        MusicService.Spotify -> {
            SpotifyConnect(onDone = { connecting = null }, modifier.fillMaxSize().background(Color(0xFF121614)).padding(32.dp))
            return
        }
        null -> Unit
    }

    Box(
        modifier
            .fillMaxSize()
            .frostedBackground(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // Oben: Zurück links, Fortschritt in der Mitte.
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(160.dp)) {
                if (index > 0 && page != SetupPage.Finish) {
                    Row(
                        Modifier.clip(CircleShape).pressable(onClick = { goTo(index - 1) }).padding(start = 6.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_left), null, tint = SetupBlue, modifier = Modifier.size(30.dp))
                        Text("Zurück", fontSize = 19.sp, color = SetupBlue)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (page != SetupPage.Welcome && page != SetupPage.Finish) ProgressDots(count = pages.size - 2, current = index - 1)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(160.dp))
        }

        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val dir = if (forward) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 3 * dir } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 3 * dir } + fadeOut(tween(160)))
            },
            label = "setup",
            modifier = Modifier.fillMaxSize().padding(top = 72.dp),
        ) { shown ->
            val next = { goTo(shown + 1) }
            when (val p = pages[shown]) {
                SetupPage.Welcome -> WelcomePage(onStart = next, onLater = onDone)
                is SetupPage.Permission -> {
                    val step = permissions[p.index]
                    SetupPageLayout(
                        icon = { IconTile(step.icon, step.colors, 104.dp, done = step.done) },
                        title = step.title,
                        description = step.description,
                        primary = if (step.done) "Weiter" else step.actionLabel,
                        onPrimary = if (step.done) next else step.action,
                        secondary = if (step.done) null else "Später einrichten",
                        onSecondary = next,
                    )
                }
                SetupPage.HomeAssistant -> SetupPageLayout(
                    icon = { IconTile(R.drawable.ic_lightbulb, haColors, 104.dp, done = HomeAssistant.configured) },
                    title = "Home Assistant",
                    description = "Lichter, Heizung, Rollläden und Szenen aus deinem Zuhause.",
                    primary = if (HomeAssistant.configured) "Weiter" else null,
                    onPrimary = next,
                    secondary = if (HomeAssistant.configured) null else "Später einrichten",
                    onSecondary = next,
                ) {
                    InsetGroup { Box(Modifier.padding(20.dp)) { HomeAssistantConnect() } }
                }
                SetupPage.Music -> {
                    val any = MusicService.entries.any { it.connected }
                    SetupPageLayout(
                        icon = { IconTile(R.drawable.ic_music_note, musicColors, 104.dp, done = any) },
                        title = "Musik",
                        description = "Verbinde deine Musikdienste. Suche, Playlists und Steuerung bleiben in HeimDash.",
                        primary = if (any) "Weiter" else null,
                        onPrimary = next,
                        secondary = if (any) null else "Später einrichten",
                        onSecondary = next,
                    ) {
                        InsetGroup {
                            MusicService.entries.forEachIndexed { i, service ->
                                if (i > 0) GroupDivider(inset = 84.dp)
                                MusicServiceRow(service, onConnect = { connecting = service })
                            }
                        }
                        Text(
                            "Spotify spielt per Spotify Connect auf Tablet, Echo oder Lautsprecher und braucht Premium.",
                            fontSize = 15.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 12.dp, end = 12.dp),
                        )
                    }
                }
                SetupPage.Finish -> FinishPage(
                    open = permissions.count { !it.done } + (if (HomeAssistant.configured) 0 else 1) + (if (MusicService.entries.any { it.connected }) 0 else 1),
                    onDone = onDone,
                )
            }
        }
    }
}

/** Systemblau für Textknöpfe wie „Zurück“ und „Verbinden“. */
internal val SetupBlue = Color(0xFF4DA3FF)

/** Gemeinsamer Aufbau jeder Seite: Symbol, Titel, Text, optional Inhalt, unten die Knöpfe. */
@Composable
private fun SetupPageLayout(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    primary: String?,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
    content: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (content == null) 72.dp else 12.dp))
            icon()
            Spacer(Modifier.height(24.dp))
            Text(title, fontSize = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(description, fontSize = 19.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
            if (content != null) {
                Spacer(Modifier.height(28.dp))
                content()
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(Modifier.padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (primary != null) PrimaryButton(primary, onPrimary, wide = true)
            if (secondary != null) {
                Text(
                    secondary,
                    fontSize = 18.sp, fontWeight = FontWeight.Medium, color = SetupBlue,
                    modifier = Modifier.padding(top = 6.dp).clip(CircleShape).pressable(onClick = onSecondary).padding(horizontal = 24.dp, vertical = 14.dp),
                )
            } else if (primary != null) {
                Spacer(Modifier.height(58.dp))
            }
        }
    }
}

@Composable
private fun WelcomePage(onStart: () -> Unit, onLater: () -> Unit) {
    SetupPageLayout(
        icon = {
            Image(painterResource(R.drawable.app_home), contentDescription = null, modifier = Modifier.size(132.dp).clip(RoundedCornerShape(32.dp)))
        },
        title = "Hallo",
        description = "Richte HeimDash in wenigen Schritten ein. Alles lässt sich später in den Einstellungen ändern.",
        primary = "Weiter",
        onPrimary = onStart,
        secondary = "Später in den Einstellungen",
        onSecondary = onLater,
    )
}

@Composable
private fun FinishPage(open: Int, onDone: () -> Unit) {
    SetupPageLayout(
        icon = { CheckBadge(size = 112.dp) },
        title = "Alles bereit",
        description = if (open == 0) "Viel Spaß mit HeimDash." else "Offene Schritte findest du jederzeit unter Einstellungen.",
        primary = "Los geht's",
        onPrimary = onDone,
        secondary = null,
        onSecondary = {},
    )
}

/** Musikdienst als Zeile einer gruppierten Liste: Symbol, Name, Konto oder „Verbinden“. */
@Composable
internal fun MusicServiceRow(service: MusicService, onConnect: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val account = service.accountName
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).pressable(pressedScale = 0.98f, onClick = onConnect).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            MusicServiceIcon(service, 48.dp)
            if (account != null) CheckBadge(Modifier.align(Alignment.BottomEnd), size = 20.dp)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(service.label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(
                account ?: if (service == MusicService.Spotify) "Spotify Connect · Premium" else "Wiedergabe direkt auf dem Tablet",
                fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
        else if (account == null) Text("Verbinden", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = SetupBlue)
        else Text("Verbunden", fontSize = 16.sp, color = HdColors.TextSecondary)
    }
}

/** Fortschritt als Punkte; der aktuelle ist breiter und hell. */
@Composable
private fun ProgressDots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 26.dp else 8.dp, spring(dampingRatio = 0.8f), label = "dot")
            val color by animateColorAsState(if (i <= current) Color.White else Color.White.copy(alpha = 0.3f), label = "dotColor")
            Box(Modifier.size(width = width, height = 8.dp).clip(CircleShape).background(color))
        }
    }
}

/** Gruppierte Liste wie in den iOS-Einstellungen: abgerundete, leicht helle Fläche. */
@Composable
internal fun InsetGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.09f))) { content() }
}

@Composable
internal fun GroupDivider(inset: Dp = 18.dp) {
    Box(Modifier.padding(start = inset).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
}

/** Icon-Kachel im Stil eines App-Icons: weiche Ecken, Verlauf, weißes Symbol; erledigt mit grünem Haken. */
@Composable
internal fun IconTile(@DrawableRes icon: Int, colors: List<Color>, size: Dp, modifier: Modifier = Modifier, done: Boolean = false) {
    Box(modifier) {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.27f))
                .background(Brush.verticalGradient(colors)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
        }
        if (done) CheckBadge(Modifier.align(Alignment.BottomEnd), size = size * 0.34f)
    }
}

@Composable
internal fun CheckBadge(modifier: Modifier = Modifier, size: Dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF5EDB7E), HdColors.Lock))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = "Erledigt", tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/** Großer, gut treffbarer Knopf: helle Kapsel, mindestens 64 dp hoch. */
@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit, done: Boolean = false, wide: Boolean = false) {
    val background by animateColorAsState(if (done) HdColors.Lock else HdColors.TileOn, label = "button")
    Box(
        Modifier
            .widthIn(min = if (wide) 420.dp else 300.dp)
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .pressable(onClick = onClick)
            .padding(horizontal = 36.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (done) Color.White else HdColors.TextOnLight)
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
