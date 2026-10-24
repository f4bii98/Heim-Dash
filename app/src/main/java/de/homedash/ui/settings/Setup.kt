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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.homedash.R
import de.homedash.data.Calendars
import de.homedash.data.HomeAssistant
import de.homedash.data.Playback
import de.homedash.ui.components.frostedBackground
import de.homedash.ui.components.pressable
import de.homedash.ui.theme.HdColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * Ob die Einrichtung abgeschlossen wurde; sonst erscheint sie beim Start.
 * Kommt ein neuer Schritt hinzu, wird [VERSION] erhöht – dann erscheint sie genau einmal wieder.
 */
object SetupPrefs {
    private const val VERSION = 3
    private const val KEY_VERSION = "setup_version"
    private fun prefs(context: Context) = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    fun isDone(context: Context) = prefs(context).getInt(KEY_VERSION, 0) >= VERSION
    fun markDone(context: Context) = prefs(context).edit { putInt(KEY_VERSION, VERSION) }
}

/** Ein Schritt der Einrichtung: eine Freigabe oder Verbindung, die nur die Person selbst erteilen kann. */
private class SetupStep(
    @DrawableRes val icon: Int,
    /** Verlauf der Icon-Kachel, hell oben, dunkel unten – wie ein App-Icon. */
    val colors: List<Color>,
    val title: String,
    val description: String,
    val done: Boolean,
    val action: () -> Unit,
    val actionLabel: String = "Erlauben",
    /** Ersetzt Beschreibung und Knopf, z. B. das Anmeldeformular für Home Assistant. */
    val form: (@Composable () -> Unit)? = null,
)

/**
 * Einrichtung beim ersten Start als Timeline von oben nach unten: immer ein Schritt groß in der Mitte,
 * die Nachbarn nur angedeutet. Erledigte Schritte wandern von selbst weiter; links zeigt die Leiste,
 * wo man gerade ist, und springt per Tippen zu jedem Schritt.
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
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Calendars.refresh()
        checks++
    }

    var connectingMusic by remember { mutableStateOf(false) }
    val musicConnected = de.homedash.data.ytmusic.DirectMusic.connected
    var connectingHa by remember { mutableStateOf(false) }
    val haConfigured = HomeAssistant.configured

    val steps = remember(checks, connectingHa, haConfigured, musicConnected) {
        listOf(
            SetupStep(
                R.drawable.ic_home, listOf(Color(0xFF6AB8FF), Color(0xFF1F6FEB)), "Startbildschirm",
                "Der Home-Knopf führt immer zurück zu Home-Dash.",
                done = roles.isRoleHeld(RoleManager.ROLE_HOME),
                action = { requestHome.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) },
                actionLabel = "Festlegen",
            ),
            SetupStep(
                R.drawable.ic_music_note, listOf(Color(0xFFFF7A8E), Color(0xFFE5294B)), "Musik",
                "Verbinde YouTube Music direkt auf diesem Tablet. Suche, Playlists und Wiedergabe bleiben in Home-Dash.",
                done = musicConnected,
                action = { connectingMusic = true },
                actionLabel = "YouTube Music verbinden",
            ),
            SetupStep(
                R.drawable.ic_calendar_month, listOf(Color(0xFFFFA25C), Color(0xFFF0532B)), "Kalender",
                "Deine Termine auf einen Blick. Home-Dash liest nur.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED,
                action = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) },
            ),
            SetupStep(
                R.drawable.ic_faces, listOf(Color(0xFFC39BFF), Color(0xFF7A4DF0)), "Widgets",
                "Widgets anderer Apps ohne ständiges Nachfragen.",
                done = widgetProbe.allowed(),
                action = { widgetProbe.request()?.let(requestWidgets::launch) },
            ),
            SetupStep(
                R.drawable.ic_lightbulb, listOf(Color(0xFF5FD3FF), Color(0xFF1A8AD4)), "Home Assistant",
                "Lichter, Heizung, Rollläden und Szenen aus deinem Zuhause.",
                done = haConfigured,
                action = { connectingHa = true },
                actionLabel = "Verbinden",
                form = if (connectingHa && !haConfigured) ({ HomeAssistantConnect() }) else null,
            ),
        )
    }

    if (connectingMusic) {
        de.homedash.ui.music.YouTubeLogin(onDone = { connectingMusic = false }, modifier.fillMaxSize().background(Color(0xFF131724)).padding(24.dp))
        return
    }

    // Seiten: Begrüßung, die Schritte, Abschluss.
    val pager = rememberPagerState { steps.size + 2 }
    val scope = rememberCoroutineScope()
    fun goTo(page: Int) {
        scope.launch { pager.animateScrollToPage(page.coerceIn(0, steps.size + 1), animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessLow)) }
    }

    // Wird der gezeigte Schritt erledigt, geht es nach einem kurzen Moment von selbst weiter.
    val current = pager.currentPage - 1
    val currentDone = steps.getOrNull(current)?.done
    var seenUndone by remember(current) { mutableStateOf(currentDone == false) }
    LaunchedEffect(current, currentDone) {
        if (currentDone == false) seenUndone = true
        if (currentDone == true && seenUndone) {
            delay(700)
            goTo(current + 2)
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Nur der unscharfe Hintergrund, ohne Faces dahinter.
            .frostedBackground(Color.Black.copy(alpha = 0.35f))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val wide = maxWidth >= 900.dp
        val peek = maxHeight * 0.12f
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                Timeline(steps, pager, onSelect = ::goTo, Modifier.width(300.dp).fillMaxHeight())
            }
            VerticalPager(
                state = pager,
                contentPadding = PaddingValues(vertical = peek),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { page ->
                val offset = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 1f - 0.82f * offset
                            scaleX = 1f - 0.08f * offset
                            scaleY = 1f - 0.08f * offset
                        }
                        .padding(horizontal = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (page) {
                        // Schon erledigte Schritte überspringen.
                        0 -> WelcomePage(onStart = { goTo(steps.indexOfFirst { !it.done }.let { if (it < 0) steps.size else it } + 1) })
                        steps.size + 1 -> FinishPage(steps, onDone)
                        else -> StepPage(steps[page - 1], onSkip = { goTo(page + 1) })
                    }
                }
            }
        }
        Text(
            "Später",
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextSecondary,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(24.dp)
                .clip(CircleShape)
                .pressable(onClick = onDone)
                .padding(horizontal = 22.dp, vertical = 14.dp),
        )
    }
}

/**
 * Leiste links: der aktive Schritt steht immer mittig und trägt als einziger seinen Namen.
 * Die Nachbarn darüber und darunter sind gedimmt, der übernächste nur noch angedeutet, dahinter endet die Liste.
 * Folgt dem Wischen fließend, weil die Lage direkt aus dem Pager kommt.
 */
@Composable
private fun Timeline(steps: List<SetupStep>, pager: PagerState, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    // Lage der Timeline in Schritten: 0 = erster Schritt mittig, -1 = Begrüßung.
    fun position() = pager.currentPage - 1 + pager.currentPageOffsetFraction
    fun visibility(distance: Float) = when {
        distance <= 1f -> 1f - 0.55f * distance
        distance <= 2f -> 0.45f - 0.3f * (distance - 1f)
        else -> (0.15f * (3f - distance)).coerceAtLeast(0f)
    }
    val spacing = 92.dp
    Box(modifier.padding(start = 48.dp), contentAlignment = Alignment.CenterStart) {
        steps.forEachIndexed { i, step ->
            if (i > 0) {
                // Verbindungslinie zwischen diesem und dem vorigen Schritt.
                Box(
                    Modifier
                        .padding(start = 21.dp)
                        .width(2.dp)
                        .height(spacing - 52.dp)
                        .graphicsLayer {
                            translationY = (i - 0.5f - position()) * spacing.toPx()
                            alpha = visibility((i - 0.5f - position()).absoluteValue + 0.5f)
                        }
                        .background(if (steps[i - 1].done) HdColors.Lock else Color.White.copy(alpha = 0.35f)),
                )
            }
            Row(
                Modifier
                    .graphicsLayer {
                        val offset = i - position()
                        translationY = offset * spacing.toPx()
                        alpha = visibility(offset.absoluteValue)
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .pressable(pressedScale = 0.96f, onClick = { if ((i - position()).absoluteValue < 2.5f) onSelect(i + 1) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Nachbarn etwas kleiner, um die Mitte skaliert, damit sie auf der Linie bleiben.
                Box(
                    Modifier.graphicsLayer {
                        val scale = 1f - 0.12f * (i - position()).absoluteValue.coerceAtMost(1f)
                        scaleX = scale
                        scaleY = scale
                    },
                ) {
                    IconTile(step, size = 44.dp)
                    if (step.done) CheckBadge(Modifier.align(Alignment.BottomEnd), size = 18.dp)
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    step.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    // Nur der aktive Schritt zeigt seinen Namen.
                    modifier = Modifier.graphicsLayer { alpha = (1f - (i - position()).absoluteValue * 1.6f).coerceIn(0f, 1f) },
                )
            }
        }
    }
}

@Composable
private fun WelcomePage(onStart: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
        Image(
            painterResource(R.drawable.app_home), contentDescription = null,
            modifier = Modifier.size(128.dp).clip(RoundedCornerShape(30.dp)),
        )
        Spacer(Modifier.height(32.dp))
        Text("Willkommen", fontSize = 48.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text("In wenigen Schritten ist alles bereit.", fontSize = 20.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(40.dp))
        PrimaryButton("Los geht's", onStart)
    }
}

@Composable
private fun StepPage(step: SetupStep, onSkip: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
        Box {
            IconTile(step, size = 112.dp)
            if (step.done) CheckBadge(Modifier.align(Alignment.BottomEnd), size = 36.dp)
        }
        Spacer(Modifier.height(28.dp))
        Text(step.title, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        AnimatedContent(
            targetState = step.form,
            transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut() },
            label = "step",
        ) { form ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (form != null) {
                    Spacer(Modifier.height(14.dp))
                    form()
                } else {
                    Text(step.description, fontSize = 20.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(36.dp))
                    if (step.done) {
                        PrimaryButton("Erledigt", onClick = onSkip, done = true)
                    } else {
                        PrimaryButton(step.actionLabel, step.action)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Überspringen",
                            fontSize = 18.sp, fontWeight = FontWeight.Medium, color = HdColors.TextSecondary,
                            modifier = Modifier.clip(CircleShape).pressable(onClick = onSkip).padding(horizontal = 24.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishPage(steps: List<SetupStep>, onDone: () -> Unit) {
    val open = steps.count { !it.done }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 560.dp)) {
        CheckBadge(size = 112.dp)
        Spacer(Modifier.height(32.dp))
        Text("Alles bereit", fontSize = 48.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            if (open == 0) "Viel Spaß mit Home-Dash." else "Offene Schritte findest du in den Einstellungen.",
            fontSize = 20.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        PrimaryButton("Fertig", onDone)
    }
}

/** Icon-Kachel im Stil eines App-Icons: weiche Ecken, Verlauf, weißes Symbol. */
@Composable
private fun IconTile(step: SetupStep, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.27f))
            .background(Brush.verticalGradient(step.colors)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(step.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
    }
}

@Composable
private fun CheckBadge(modifier: Modifier = Modifier, size: Dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF5EDB7E), HdColors.Lock))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = "Erledigt", tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/** Großer, gut treffbarer Knopf: helle Kapsel, mindestens 64 dp hoch. */
@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit, done: Boolean = false) {
    val background by animateColorAsState(if (done) HdColors.Lock else HdColors.TileOn, label = "button")
    Box(
        Modifier
            .widthIn(min = 300.dp)
            .heightIn(min = 64.dp)
            .clip(CircleShape)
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
