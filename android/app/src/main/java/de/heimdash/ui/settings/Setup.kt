package de.heimdash.ui.settings

import android.Manifest
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import de.heimdash.data.WeatherService
import de.heimdash.ui.components.LocalReducedMotion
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
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.drawBehind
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
import de.heimdash.R
import de.heimdash.ui.launcher.ProfileAvatar
import de.heimdash.assistant.wake.WakeWordEngine
import de.heimdash.data.ProfileStore
import de.heimdash.data.Calendars
import de.heimdash.data.EntityAccess
import de.heimdash.data.HomeAssistant
import de.heimdash.data.HomeState
import de.heimdash.assistant.VoicePrefs
import de.heimdash.data.MusicService
import de.heimdash.ui.components.LocalBackdrop
import de.heimdash.ui.components.frostedBackground
import de.heimdash.ui.components.pressable
import de.heimdash.ui.music.MusicServiceIcon
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay

/**
 * Ob die Einrichtung abgeschlossen wurde; sonst erscheint sie beim Start.
 * Kommt ein neuer Schritt hinzu, wird [VERSION] erhöht – dann erscheint sie genau einmal wieder.
 */
object SetupPrefs {
    private const val VERSION = 8
    private const val KEY_VERSION = "setup_version"
    private fun prefs(context: Context) = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    fun isDone(context: Context) = prefs(context).getInt(KEY_VERSION, 0) >= VERSION
    fun markDone(context: Context) = prefs(context).edit { putInt(KEY_VERSION, VERSION) }
    /** Die Gesten-Hinweise nach der Einrichtung erscheinen nur ein einziges Mal. */
    fun isCoached(context: Context) = prefs(context).getBoolean("coached", false)
    fun markCoached(context: Context) = prefs(context).edit { putBoolean("coached", true) }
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
    /** Dauerhaft abgelehnt: Android zeigt keinen Dialog mehr, der Knopf führt in die App-Einstellungen. */
    val blocked: Boolean = false,
)

/**
 * Systemfreigaben mit aktuellem Stand: Startbildschirm samt Widgets, Kalender, Standort, Mikrofon.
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
    val widgetProbe = remember { WidgetProbe(context) }
    val requestWidgets = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        widgetProbe.release()
        checks++
    }
    // Startbildschirm und Widgets sind ein Schritt: nach der Home-Rolle fragt Android gleich die Widgets ab.
    fun requestWidgetsIfNeeded() {
        if (!widgetProbe.allowed()) widgetProbe.request()?.let(requestWidgets::launch)
    }
    val requestHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (roles.isRoleHeld(RoleManager.ROLE_HOME)) requestWidgetsIfNeeded()
        checks++
    }
    val requestLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        WeatherService.refresh()
        checks++
    }
    // Nach „Nicht mehr fragen“ (oder zweimal Ablehnen) kommt sofort eine Absage ohne Dialog und ohne Begründungswunsch.
    val activity = LocalActivity.current
    var micBlocked by remember { mutableStateOf(false) }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micBlocked = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        checks++
    }
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Calendars.refresh()
        checks++
    }
    return remember(checks, micBlocked) {
        val isHome = roles.isRoleHeld(RoleManager.ROLE_HOME)
        listOf(
            SetupStep(
                R.drawable.ic_home, listOf(Color(0xFF6AB8FF), Color(0xFF1F6FEB)), "Startbildschirm",
                "Der Home-Knopf führt immer zurück zu HeimDash, Widgets anderer Apps erscheinen ohne Rückfrage.",
                done = isHome && widgetProbe.allowed(),
                action = {
                    if (isHome) requestWidgetsIfNeeded()
                    else requestHome.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                },
                actionLabel = if (isHome) "Widgets erlauben" else "Als Startbildschirm festlegen",
            ),
            SetupStep(
                R.drawable.ic_calendar_month, listOf(Color(0xFFFFA25C), Color(0xFFF0532B)), "Kalender",
                "Deine Termine auf einen Blick. HeimDash liest nur und ändert nichts.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED,
                action = { requestCalendar.launch(Manifest.permission.READ_CALENDAR) },
                actionLabel = "Kalender erlauben",
            ),
            SetupStep(
                R.drawable.ic_partly_cloudy_day, listOf(Color(0xFF6FC3FF), Color(0xFF2F7BEA)), "Standort",
                "Für das Wetter an deinem Ort.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED,
                action = { requestLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                actionLabel = "Standort erlauben",
            ),
            SetupStep(
                R.drawable.ic_mic, listOf(Color(0xFFFF8A80), Color(0xFFE53935)), "Mikrofon",
                "Für Sprachbefehle und Gegensprechen. Ist das Aktivierungswort an, wartet HeimDash darauf – erkannt wird es nur auf dem Tablet, gespeichert wird nichts. Erst danach oder im Sprachfenster wird verarbeitet, was du sagst.",
                done = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                action = {
                    if (micBlocked) {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else {
                        requestMic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                actionLabel = if (micBlocked) "In Einstellungen erlauben" else "Mikrofon erlauben",
                blocked = micBlocked,
            ),
        )
    }
}

internal sealed interface SetupPage {
    data object Welcome : SetupPage
    data object Language : SetupPage
    data class Permission(val index: Int) : SetupPage
    /** Verbinden und danach auf derselben Seite die Geräte auswählen. */
    data object HomeAssistant : SetupPage
    /** In welchem Raum das Tablet hängt: Ziel von „Mach das Licht aus“ ohne Raum. */
    data object Room : SetupPage
    data object People : SetupPage
    data object Finish : SetupPage

    companion object {
        /**
         * Erst das Allgemeine für das ganze Zuhause (Sprache, Home Assistant mit Geräten, Freigaben), dann die Personen.
         * Alles Persönliche (Bild, Gesicht, Stimme, Kalender, Musikkonto) richtet jede Person in ihrem Onboarding ein.
         */
        val order: List<SetupPage> = listOf(
            Welcome, Language, HomeAssistant, Room,
            Permission(0), Permission(1), Permission(2), Permission(3),
            People, Finish,
        )
    }
}

/** Home-Assistant-Logo im Original: blau auf Weiß. */
internal val haColors = listOf(Color.White, Color.White)
internal val HaBlue = Color(0xFF18BCF2)
internal val musicColors = listOf(Color(0xFFFF7A8E), Color(0xFFE5294B))

/**
 * Einrichtung wie bei iOS: eine ruhige Seite pro Schritt mit großem Symbol, kurzem Text und einem Knopf unten.
 * „Zurück“ oben links, Fortschritt oben in der Mitte, jeder Schritt lässt sich auf später verschieben.
 * Wird eine Freigabe erteilt, geht es von selbst weiter.
 */
@Composable
fun SetupScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    wake: WakeWordEngine? = null,
    /** Räume für die Frage nach dem Raum des Tablets; ohne sie entfällt die Seite nicht, zeigt aber nichts. */
    home: HomeState? = null,
    onReveal: () -> Unit = {},
) {
    // Am Ende zoomt die Einrichtung durch und gibt den Blick auf das App-Raster frei, das darunter schon geöffnet ist.
    val reveal = remember { Animatable(0f) }
    val revealScope = rememberCoroutineScope()
    val backdrop = LocalBackdrop.current
    val permissions = rememberPermissionSteps()
    val pages = SetupPage.order
    var index by rememberSaveable { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val people = remember { ProfileStore.of(context) }
    var hereRoom by remember { mutableStateOf(VoicePrefs.hereRoom(context)) }
    var onboarding by remember { mutableStateOf<OnboardingRequest?>(null) }
    fun goTo(next: Int) {
        forward = next > index
        index = next.coerceIn(0, pages.lastIndex)
    }
    val page = pages[index]
    fun pageDone(p: SetupPage) = when (p) {
        is SetupPage.Permission -> permissions[p.index].done
        SetupPage.HomeAssistant -> HomeAssistant.configured && EntityAccess.configured
        SetupPage.People -> people.profiles.isNotEmpty()
        SetupPage.Room -> hereRoom != null
        else -> false
    }

    // Wird die gezeigte Freigabe erteilt, geht es nach einem kurzen Moment von selbst weiter.
    val done = pageDone(page)
    var seenUndone by remember(index) { mutableStateOf(!done) }
    LaunchedEffect(index, done) {
        if (!done) seenUndone = true
        // Bei den Geräten setzt man viele Häkchen, bei den Personen kommen oft mehrere dazu: dort nur per Knopf weiter.
        if (done && seenUndone && page != SetupPage.HomeAssistant && page != SetupPage.People) {
            delay(700)
            goTo(index + 1)
        }
    }

    // Die Einrichtung lässt sich nicht als Ganzes überspringen: Zurück blättert nur, auf der ersten Seite passiert nichts.
    BackHandler { if (index > 0 && page != SetupPage.Finish) goTo(index - 1) }

    onboarding?.let { PersonOnboardingDialog(it, wake, onClose = { onboarding = null }) }

    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val r = reveal.value
                alpha = 1f - r
                scaleX = 1f + 0.35f * r
                scaleY = 1f + 0.35f * r
            }
            // Beim allerersten Start ist der unscharfe Hintergrund noch nicht berechnet; bis dahin deckt die
            // Fensterfarbe ab, damit der Homescreen darunter nicht kurz durchscheint.
            .drawBehind { if (backdrop?.blurred == null) drawRect(Color(0xFF0B0E14)) }
            .frostedBackground(Color(0xFF0B1A33).copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { } }
            // Wischen blättert wie bei iOS: nach links weiter, nach rechts zurück. Über die letzte Seite hinaus geht es nicht.
            .pointerInput(index) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        val threshold = 96.dp.toPx()
                        if (dx < -threshold && index < pages.lastIndex) goTo(index + 1)
                        else if (dx > threshold && index > 0 && page != SetupPage.Finish) goTo(index - 1)
                    },
                ) { change, amount -> change.consume(); dx += amount }
            },
    ) {
        SettingsDialogLayer {
        // Oben: Zurück links, Fortschritt in der Mitte.
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(380.dp)) {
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
            Box(Modifier.width(380.dp), contentAlignment = Alignment.CenterEnd) {
                // Rechts oben geht es immer einen Schritt weiter: offene Schritte „später einrichten“, erledigte „Weiter“,
                // vor der letzten Seite „Abschließen“. Begrüßung und Abschluss haben ihren eigenen Knopf.
                if (page != SetupPage.Welcome && page != SetupPage.Finish) {
                    val skippable = page is SetupPage.Permission || page == SetupPage.HomeAssistant || page == SetupPage.Room || page == SetupPage.People
                    val name = when (page) {
                        is SetupPage.Permission -> permissions[page.index].title
                        SetupPage.HomeAssistant -> "Home Assistant"
                        SetupPage.Room -> "Raum"
                        else -> "Personen"
                    }
                    val label = when {
                        // Verbunden, aber noch nichts abgehakt: Mit „Weiter“ gilt der Vorschlag „Empfohlen“.
                        page == SetupPage.HomeAssistant && HomeAssistant.configured -> "Weiter"
                        skippable && !done -> "$name später"
                        pages[index + 1] == SetupPage.Finish -> "Abschließen"
                        else -> "Weiter"
                    }
                    Row(
                        Modifier.clip(CircleShape).pressable(onClick = { goTo(index + 1) }).padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, fontSize = 19.sp, color = SetupBlue)
                        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = SetupBlue, modifier = Modifier.size(30.dp))
                    }
                }
            }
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
                SetupPage.Welcome -> WelcomePage(onStart = next)
                SetupPage.Language -> SetupPageLayout(
                    icon = { Image(painterResource(R.drawable.app_worldclock), contentDescription = null, modifier = Modifier.size(104.dp).clip(RoundedCornerShape(28.dp))) },
                    title = "Sprache",
                    description = "In welcher Sprache soll HeimDash mit dir sprechen?",
                    primary = "Weiter",
                    onPrimary = next,
                ) { LanguageList() }
                is SetupPage.Permission -> {
                    val step = permissions[p.index]
                    SetupPageLayout(
                        icon = { IconTile(step.icon, step.colors, 104.dp, done = step.done) },
                        title = step.title,
                        description = step.description,
                        primary = if (!step.done) step.actionLabel else if (pages[shown + 1] == SetupPage.Finish) "Abschließen" else "Weiter",
                        onPrimary = if (step.done) next else step.action,
                    ) { PermissionStatus(step) }
                }
                SetupPage.HomeAssistant -> HomeAssistantPage()
                SetupPage.Room -> RoomPage(home, hereRoom, onSelect = {
                    hereRoom = it
                    VoicePrefs.setHereRoom(context, it)
                }, onNext = next)
                SetupPage.People -> SetupPageLayout(
                    icon = { IconTile(R.drawable.ic_person, listOf(Color(0xFF5BC8F5), Color(0xFF1E88C7)), 104.dp, done = people.profiles.isNotEmpty()) },
                    title = "Wer wohnt hier?",
                    description = "Jede Person richtet Bild, Gesicht, Stimme, Kalender und Musik selbst ein.",
                    primary = if (people.profiles.isEmpty()) "Erste Person anlegen" else "Weiter",
                    onPrimary = { if (people.profiles.isEmpty()) onboarding = OnboardingRequest(null) else next() },
                ) {
                    if (people.profiles.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            InsetGroup {
                                people.profiles.forEachIndexed { i, person ->
                                    if (i > 0) GroupDivider(inset = 84.dp)
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        ProfileAvatar(person, 50.dp)
                                        Spacer(Modifier.width(16.dp))
                                        Text(person.displayName, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        if (person.fromDemo) {
                                            PillButton(null, "Anpassen", onClick = { onboarding = OnboardingRequest(person.id) })
                                        }
                                    }
                                }
                            }
                            PillButton(R.drawable.ic_add, "Weitere Person", onClick = { onboarding = OnboardingRequest(null) })
                        }
                    }
                }
                SetupPage.Finish -> FinishPage(onComplete = {
                    revealScope.launch {
                        onReveal()
                        reveal.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
                        onDone()
                    }
                })
            }
        }
        }
    }
}

/**
 * Home Assistant auf einer Seite: Vor der Verbindung das Anmeldeformular, danach links Name, Status und „Trennen“,
 * rechts über die volle Höhe die Geräteauswahl. Startet mit dem Vorschlag „Empfohlen“, damit eine große Installation
 * nicht ungefiltert auf dem Tablet landet.
 */
@Composable
private fun HomeAssistantPage() {
    val icon = @Composable { size: Dp -> IconTile(R.drawable.ic_logo_homeassistant, haColors, size, tint = HaBlue, done = HomeAssistant.configured) }
    if (!HomeAssistant.configured) {
        SetupPageLayout(
            icon = { icon(104.dp) },
            title = "Home Assistant",
            description = "Lichter, Heizung, Rollläden und Szenen aus deinem Zuhause.",
            primary = null,
            onPrimary = {},
        ) {
            InsetGroup { Box(Modifier.padding(20.dp)) { HomeAssistantConnect() } }
        }
        return
    }
    val catalog = HomeAssistant.accessCatalog
    LaunchedEffect(catalog) {
        if (catalog != null && !EntityAccess.configured) EntityAccess.update(catalog.recommended())
    }
    val description = "Nur was du abhakst, erscheint auf dem Tablet."
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 900.dp) {
            Row(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp)) {
                Column(Modifier.weight(0.34f).fillMaxHeight().padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    icon(104.dp)
                    Spacer(Modifier.height(24.dp))
                    Text("Home Assistant", fontSize = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    HomeAssistantStatus()
                    Spacer(Modifier.height(28.dp))
                    Text(description, fontSize = 17.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.width(48.dp))
                // Die Liste reicht bis an den unteren Rand.
                EntityAccessEditor(Modifier.weight(0.66f).fillMaxHeight())
            }
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                icon(72.dp)
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text("Home Assistant", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(description, fontSize = 16.sp, color = HdColors.TextSecondary)
                }
            }
            Spacer(Modifier.height(12.dp))
            HomeAssistantStatus()
            Spacer(Modifier.height(16.dp))
            EntityAccessEditor(Modifier.weight(1f).widthIn(max = 720.dp).fillMaxWidth())
        }
    }
}

/**
 * Raum des Tablets. Wer „Mach das Licht aus“ sagt, meint diesen Raum; „hier“ ebenso, auch für die KI. Nach der Wahl
 * geht es von selbst weiter; ändern lässt es sich unter Einstellungen → Sprache.
 */
@Composable
private fun RoomPage(home: HomeState?, selected: String?, onSelect: (String) -> Unit, onNext: () -> Unit) {
    val rooms = home?.rooms?.filter { it.id != HomeAssistant.NO_ROOM }.orEmpty()
    SetupPageLayout(
        icon = { IconTile(R.drawable.ic_home, listOf(Color(0xFFFFB35C), Color(0xFFF07B1F)), 104.dp, done = selected != null) },
        title = "Wo hängt das Tablet?",
        description = "„Mach das Licht aus“ ohne Raum meint dann diesen Raum.",
        primary = if (selected != null) "Weiter" else null,
        onPrimary = onNext,
    ) {
        if (rooms.isEmpty()) {
            Text(
                "Noch keine Räume. Verbinde zuerst Home Assistant oder wähle den Raum später unter Einstellungen → Sprache.",
                fontSize = 17.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
            )
            return@SetupPageLayout
        }
        InsetGroup {
            rooms.forEachIndexed { i, room ->
                if (i > 0) GroupDivider()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).pressable(onClick = { onSelect(room.id) }).padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(room.name, fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (room.id == selected) Icon(painterResource(R.drawable.ic_check), "Ausgewählt", tint = SetupBlue, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/** Systemblau für Textknöpfe wie „Zurück“ und „Verbinden“. */
internal val SetupBlue = Color(0xFF7CC0FF)

/** Gemeinsamer Aufbau jeder Seite: Symbol, Titel, Text, optional Inhalt, unten die Knöpfe. */
@Composable
internal fun SetupPageLayout(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    primary: String?,
    onPrimary: () -> Unit,
    content: (@Composable () -> Unit)? = null,
) {
    @Composable
    fun Buttons() {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (primary != null) PrimaryButton(primary, onPrimary, wide = true)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Querformat-Tablet: Seiten mit Inhalt zweispaltig, damit Formulare ganz sichtbar bleiben.
        if (content != null && (maxWidth >= 900.dp || (maxWidth >= 600.dp && maxHeight < 420.dp))) {
            Row(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, bottom = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(0.42f), horizontalAlignment = Alignment.CenterHorizontally) {
                    icon()
                    Spacer(Modifier.height(24.dp))
                    Text(title, fontSize = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(description, fontSize = 19.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(36.dp))
                    Buttons()
                }
                Spacer(Modifier.width(56.dp))
                Column(
                    Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Spacer(Modifier.weight(1f, fill = false))
                    content()
                }
            }
            return@BoxWithConstraints
        }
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
            if (primary != null) Box(Modifier.padding(bottom = 28.dp).heightIn(min = 72.dp), contentAlignment = Alignment.TopCenter) { Buttons() }
        }
    }
}

/** Begrüßungen, die nacheinander erscheinen; die letzte bleibt stehen. */
private class Greeting(val hello: String, val language: String, val welcome: String, val start: String, val available: Boolean = false)

private val greetings = listOf(
    Greeting("Hello", "English", "Welcome to HeimDash. Your home will be ready in a few steps.", "Get started"),
    Greeting("Bonjour", "Français", "Bienvenue dans HeimDash. Votre maison sera prête en quelques étapes.", "Commencer"),
    Greeting("Hola", "Español", "Te damos la bienvenida a HeimDash. Tu hogar estará listo en unos pasos.", "Empezar"),
    Greeting("Ciao", "Italiano", "Benvenuto in HeimDash. La tua casa sarà pronta in pochi passaggi.", "Inizia"),
    Greeting("Hej", "Svenska", "Välkommen till HeimDash. Ditt hem är klart på några steg.", "Kom igång"),
    Greeting("Olá", "Português", "Bem-vindo ao HeimDash. Sua casa estará pronta em poucos passos.", "Começar"),
    Greeting("Merhaba", "Türkçe", "HeimDash'e hoş geldin. Evin birkaç adımda hazır.", "Başla"),
    Greeting("こんにちは", "日本語", "HeimDashへようこそ。数ステップで準備が整います。", "はじめる"),
    Greeting("Hallo", "Deutsch", "Willkommen bei HeimDash. In ein paar Schritten ist dein Zuhause bereit.", "Los geht's", available = true),
)

/**
 * Auftakt wie beim ersten Einschalten eines iPhones: erst Dunkelheit, dann leuchtet das Symbol auf,
 * „Hallo“ wandert durch die Sprachen, erst danach erscheinen Text und Knopf. Ein Tippen spult vor;
 * überspringen lässt sich die Einrichtung hier nicht.
 */
@Composable
private fun WelcomePage(onStart: () -> Unit) {
    val reduced = LocalReducedMotion.current
    // 0 dunkel, 1 Symbol, 2 Begrüßungen, 3 bereit
    var stage by rememberSaveable { mutableIntStateOf(if (reduced) 3 else 0) }
    var greeting by rememberSaveable { mutableIntStateOf(if (reduced) greetings.lastIndex else 0) }
    LaunchedEffect(Unit) {
        if (stage < 3) {
            delay(600); stage = 1
            delay(1400); stage = 2
            while (stage < 3 && greeting < greetings.lastIndex) {
                delay(if (greeting == 0) 2600 else 2000)
                if (stage < 3) greeting = (greeting + 1).coerceAtMost(greetings.lastIndex)
            }
            delay(900); stage = 3
        }
        if (reduced) return@LaunchedEffect
        // Danach wechselt „Hallo“ ruhig weiter durch die Sprachen – auch wenn man später hierher zurückblättert.
        while (true) {
            delay(4000)
            greeting = (greeting + 1) % greetings.size
        }
    }
    var skipped by rememberSaveable { mutableStateOf(false) }
    fun fastForward() { skipped = true; greeting = greetings.lastIndex; stage = 3 }

    val light by animateFloatAsState(if (stage >= 1) 1f else 0f, tween(2200), label = "light")
    val iconIn by animateFloatAsState(if (stage >= 1) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessVeryLow), label = "icon")
    val lift by animateDpAsState(if (stage >= 3) 0.dp else 70.dp, spring(dampingRatio = 0.85f, stiffness = if (skipped) Spring.StiffnessMediumLow else Spring.StiffnessVeryLow), label = "lift")
    val drift = rememberInfiniteTransition(label = "aurora")
    val phase by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "phase")
    val pulse by drift.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")

    Box(
        Modifier.fillMaxSize().pointerInput(stage) { detectTapGestures { if (stage < 3) fastForward() } },
        contentAlignment = Alignment.Center,
    ) {
        // Polarlicht: drei weiche Farbflecken, die langsam wandern und mit dem Symbol aufleuchten.
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = light }) {
            val w = size.width
            val h = size.height
            fun blob(color: Color, x: Float, y: Float, r: Float) =
                drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), Offset(x, y), r), r, Offset(x, y))
            blob(Color(0x806AB8FF), w * (0.25f + 0.15f * phase), h * (0.35f - 0.1f * phase), w * 0.45f)
            blob(Color(0x70C39BFF), w * (0.78f - 0.12f * phase), h * (0.3f + 0.2f * phase), w * 0.4f)
            blob(Color(0x60FFA25C), w * (0.5f + 0.1f * phase), h * (0.9f - 0.15f * phase), w * 0.38f)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = lift).padding(horizontal = 40.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.graphicsLayer {
                alpha = iconIn.coerceIn(0f, 1f)
                scaleX = 0.55f + 0.45f * iconIn
                scaleY = 0.55f + 0.45f * iconIn
            }) {
                // Leuchten hinter dem Symbol, das ruhig atmet.
                Box(
                    Modifier
                        .size(260.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = 0.9f }
                        .background(Brush.radialGradient(listOf(Color(0x666AB8FF), Color.Transparent)), CircleShape),
                )
                Image(painterResource(R.drawable.app_heimdash), contentDescription = "HeimDash", modifier = Modifier.size(170.dp))
            }
            Spacer(Modifier.height(30.dp))
            Box(Modifier.height(96.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = if (stage >= 2) greeting else -1,
                    transitionSpec = {
                        (fadeIn(tween(900)) + scaleIn(tween(1000), initialScale = 0.9f)) togetherWith (fadeOut(tween(500)) + scaleOut(tween(500), targetScale = 1.06f))
                    },
                    label = "greeting",
                ) { i ->
                    if (i >= 0) Text(greetings[i].hello, fontSize = 72.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
            // Text und Knopf sprechen dieselbe Sprache wie die Begrüßung darüber.
            AnimatedVisibility(stage >= 3, enter = fadeIn(tween(if (skipped) 350 else 700, delayMillis = if (skipped) 0 else 150)) + slideInVertically(tween(if (skipped) 350 else 700)) { it / 2 }) {
                AnimatedContent(greeting, transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(500)) }, label = "welcome") { i ->
                    Text(
                        greetings[i].welcome,
                        fontSize = 21.sp, color = HdColors.TextSecondary, textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 560.dp).heightIn(min = 64.dp).padding(top = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(48.dp))
            AnimatedVisibility(stage >= 3, enter = fadeIn(tween(if (skipped) 350 else 600, delayMillis = if (skipped) 100 else 650)) + scaleIn(tween(if (skipped) 350 else 600, delayMillis = if (skipped) 100 else 650), initialScale = 0.9f)) {
                // Der Knopf bleibt stehen, nur seine Beschriftung blendet in die nächste Sprache über.
                PrimaryButton(onClick = onStart, wide = true) {
                    AnimatedContent(greeting, transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(500)) }, label = "start") { i ->
                        Text(greetings[i].start, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = HdColors.TextOnLight)
                    }
                }
            }
        }
    }
}

private class HomeNode(@DrawableRes val icon: Int, val color: Color)

private val homeNodes = listOf(
    HomeNode(R.drawable.ic_lightbulb, HdColors.Light),
    HomeNode(R.drawable.ic_thermostat, HdColors.Climate),
    HomeNode(R.drawable.ic_speaker, HdColors.Media),
    HomeNode(R.drawable.ic_lock, HdColors.Lock),
    HomeNode(R.drawable.ic_blinds, HdColors.Blinds),
    HomeNode(R.drawable.ic_videocam, Color(0xFF8E9AAF)),
    HomeNode(R.drawable.ic_tv, HdColors.Plug),
    HomeNode(R.drawable.ic_mode_fan, Color(0xFF41C9B4)),
)

private val finishSteps = listOf(
    0f to "Verbinde mit deinem Zuhause …",
    0.3f to "Richte Räume und Geräte ein …",
    0.6f to "Bereite deinen Startbildschirm vor …",
    0.88f to "Alles bereit",
)

/**
 * Abschluss: rund fünf Sekunden „wird eingerichtet“ im Smart-Home-Stil. Um das Symbol in der Mitte verbinden sich
 * nacheinander die Geräte, Impulse laufen über die Leitungen. Die Zeit bleibt auch für spätere Einrichtung im Hintergrund.
 * Danach öffnet [onComplete] den Blick auf das App-Raster.
 */
@Composable
private fun FinishPage(onComplete: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // In Schüben wie bei echter Arbeit: schnell, kurz stocken, wieder weiter.
        progress.animateTo(
            1f,
            if (reduced) tween(1500, easing = LinearEasing) else keyframes {
                durationMillis = 5400
                0.14f at 600 using FastOutSlowInEasing
                0.19f at 1300
                0.46f at 2200 using FastOutSlowInEasing
                0.52f at 3000
                0.78f at 3700 using FastOutSlowInEasing
                0.86f at 4600
                1f at 5400 using FastOutSlowInEasing
            },
        )
        delay(250)
        onComplete()
    }
    val flow = rememberInfiniteTransition(label = "flow")
    val pulse by flow.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "pulse")
    val spin by flow.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
    val p = progress.value
    // Gerät i verbindet sich in seinem Zeitfenster; 0 = noch unverbunden, 1 = verbunden.
    fun linked(i: Int) = ((p - 0.08f - i * 0.085f) / 0.1f).coerceIn(0f, 1f)
    val done = p >= 0.88f

    // Höher als mittig, damit der Fortschritt nicht am unteren Rand klebt.
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = 72.dp), contentAlignment = Alignment.Center) {
    val circle = minOf(520.dp, maxHeight - 120.dp).coerceAtLeast(280.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.size(circle), contentAlignment = Alignment.Center) {
            val radius = maxWidth * 0.38f
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = radius.toPx()
                // Zwei gestrichelte Ringe, die sich gegenläufig drehen.
                rotate(spin, c) {
                    drawCircle(Color.White.copy(alpha = 0.12f), r * 0.42f, c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 18f))))
                }
                rotate(-spin * 0.6f, c) {
                    drawCircle(Color.White.copy(alpha = 0.08f), r * 1.18f, c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 22f))))
                }
                homeNodes.forEachIndexed { i, node ->
                    val a = Math.toRadians((i * 360.0 / homeNodes.size) - 90.0)
                    val end = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
                    val l = linked(i)
                    if (l > 0f) {
                        val tip = Offset(c.x + (end.x - c.x) * l, c.y + (end.y - c.y) * l)
                        drawLine(node.color.copy(alpha = 0.55f), c, tip, 3.dp.toPx(), StrokeCap.Round)
                    }
                    if (l >= 1f) {
                        // Datenimpuls von der Mitte zum Gerät.
                        val t = (pulse + i * 0.17f) % 1f
                        val dot = Offset(c.x + (end.x - c.x) * t, c.y + (end.y - c.y) * t)
                        drawCircle(Brush.radialGradient(listOf(node.color, Color.Transparent), dot, 14.dp.toPx()), 14.dp.toPx(), dot)
                        drawCircle(Color.White, 3.dp.toPx(), dot)
                    }
                }
            }
            homeNodes.forEachIndexed { i, node ->
                val a = Math.toRadians((i * 360.0 / homeNodes.size) - 90.0)
                val l = linked(i)
                val pop by animateFloatAsState(if (l >= 1f) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow), label = "pop")
                Box(
                    Modifier
                        .offset(x = radius * cos(a).toFloat(), y = radius * sin(a).toFloat())
                        .size(64.dp)
                        .graphicsLayer {
                            val s = 0.82f + 0.18f * pop
                            scaleX = s; scaleY = s
                            alpha = 0.35f + 0.65f * maxOf(l, pop)
                        }
                        .clip(CircleShape)
                        .background(if (pop > 0.5f) node.color else Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(node.icon), null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
            // Mitte: HeimDash als Zentrale, die mit jedem verbundenen Gerät heller leuchtet.
            val glow = homeNodes.indices.sumOf { linked(it).toDouble() }.toFloat() / homeNodes.size
            Box(
                Modifier.size(220.dp).graphicsLayer { alpha = 0.3f + 0.7f * glow; scaleX = 0.9f + 0.2f * glow; scaleY = 0.9f + 0.2f * glow }
                    .background(Brush.radialGradient(listOf(Color(0x806AB8FF), Color.Transparent)), CircleShape),
            )
            Box(contentAlignment = Alignment.BottomEnd) {
                Image(painterResource(R.drawable.app_heimdash), contentDescription = "HeimDash", modifier = Modifier.size(140.dp))
                androidx.compose.animation.AnimatedVisibility(done, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) {
                    CheckBadge(Modifier.offset(x = 10.dp, y = 10.dp), size = 40.dp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        AnimatedContent(finishSteps.last { p >= it.first }.second, transitionSpec = { (fadeIn(tween(500)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(250)) }, label = "status") { text ->
            Text(text, fontSize = if (text == "Alles bereit") 40.sp else 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(22.dp))
        Box(Modifier.width(320.dp).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(CircleShape).background(Color.White))
        }
    }
    }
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
            // Ohne eigenen Status rechts (Einstellungen) zeigt das Symbol die Verbindung.
            if (account != null && trailing != null) CheckBadge(Modifier.align(Alignment.BottomEnd), size = 20.dp)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            // Info sitzt direkt am Namen, rechts bleibt Platz für den Verbindungsstatus.
            var info by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(service.label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier.padding(start = 2.dp).size(48.dp).clip(CircleShape).pressable(onClick = { info = true }).semantics { contentDescription = "Info zu ${service.label}"; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(22.dp).border(1.5.dp, SetupBlue, CircleShape), contentAlignment = Alignment.Center) {
                        Text("i", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SetupBlue)
                    }
                }
            }
            SettingsDialog(info, service.label, onConfirm = { info = false }, onDismiss = { info = false }, text = service.info, dismissLabel = null)
            if (account != null) Text(account, fontSize = 15.sp, color = HdColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
        else if (account == null) Text("Verbinden", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = SetupBlue)
        else ConnectedStatus()
    }
}

/** Grüner Haken, der beim Erscheinen hineinfedert, daneben „Verbunden“. */
@Composable
private fun ConnectedStatus() {
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(shown, enter = scaleIn(spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) + fadeIn()) {
            CheckBadge(size = 26.dp)
        }
        Spacer(Modifier.width(8.dp))
        AnimatedVisibility(shown, enter = fadeIn(tween(300, delayMillis = 150)) + slideInHorizontally(tween(300, delayMillis = 150)) { -it / 3 }) {
            Text("Verbunden", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = HdColors.Lock)
        }
    }
}

private val MusicService.info get() = when (this) {
    MusicService.YouTubeMusic -> "Melde dich mit deinem Google-Konto an. Die Musik spielt direkt auf dem Tablet oder einem verbundenen Bluetooth-Lautsprecher. " +
        "Es ist ein inoffizieller Client; Google kann gelegentlich eine erneute Anmeldung verlangen."
    MusicService.Spotify -> "Spotify spielt per Spotify Connect auf dem Tablet, einem Echo oder einem anderen Lautsprecher und braucht Premium. " +
        "Einmalig ist eine kostenlose Spotify-Entwickler-App nötig; die Anleitung erscheint beim Verbinden."
    MusicService.MusicAssistant -> "Music Assistant läuft in Home Assistant und spielt auf dessen Lautsprechern. Apple Music, Tidal und andere " +
        "Dienste meldest du dort an; HeimDash zeigt Bibliothek, Suche und Steuerung. Die Player müssen für das Tablet freigegeben sein."
}

/** Rechte Spalte einer Freigabe: aktueller Stand und was als Nächstes passiert. */
@Composable
private fun PermissionStatus(step: SetupStep) {
    InsetGroup {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(step.icon, step.colors, 48.dp)
            Spacer(Modifier.width(18.dp))
            Text(step.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (step.done) CheckBadge(size = 30.dp)
            else Text("Noch nicht erlaubt", fontSize = 16.sp, color = HdColors.TextSecondary)
        }
        GroupDivider(inset = 86.dp)
        Text(
            if (step.done) "Erledigt. Du kannst das jederzeit unter Einstellungen → Freigaben ändern."
            else if (step.blocked) "Android fragt nicht mehr nach. Erlaube es unter Berechtigungen in den App-Einstellungen, danach geht es hier weiter."
            else "Android fragt gleich in einem eigenen Fenster nach. Danach geht es hier automatisch weiter.",
            fontSize = 16.sp, color = HdColors.TextSecondary,
            modifier = Modifier.padding(start = 86.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
        )
    }
}

/** Sprachauswahl: Deutsch ist gewählt, die übrigen Sprachen folgen später. */
@Composable
private fun LanguageList() {
    InsetGroup {
        greetings.sortedByDescending { it.available }.forEachIndexed { i, language ->
            if (i > 0) GroupDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 12.dp)
                    .graphicsLayer { alpha = if (language.available) 1f else 0.5f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(language.language, fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (language.available) Icon(painterResource(R.drawable.ic_check), "Ausgewählt", tint = SetupBlue, modifier = Modifier.size(26.dp))
                else Text("Noch nicht verfügbar", fontSize = 16.sp, color = HdColors.TextSecondary)
            }
        }
    }
}

/** Apple Music ist angekündigt, aber noch nicht anbindbar; die Zeile ist ausgegraut. */
@Composable
internal fun AppleMusicRow() {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 18.dp, vertical = 14.dp).graphicsLayer { alpha = 0.55f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).background(Brush.verticalGradient(listOf(Color(0xFFFF5E7A), Color(0xFFFA233B)))),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_logo_applemusic), "Apple Music", tint = Color.White, modifier = Modifier.size(30.dp)) }
        Spacer(Modifier.width(18.dp))
        Text("Apple Music", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text("Noch nicht verfügbar", fontSize = 16.sp, color = HdColors.TextSecondary)
    }
}

/** Fortschritt als Punkte; der aktuelle ist breiter und hell. */
@Composable
internal fun ProgressDots(count: Int, current: Int) {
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
internal fun IconTile(@DrawableRes icon: Int, colors: List<Color>, size: Dp, modifier: Modifier = Modifier, done: Boolean = false, tint: Color = Color.White) {
    Box(modifier) {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.27f))
                .background(Brush.verticalGradient(colors)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(size * if (tint == Color.White) 0.56f else 0.66f))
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
internal fun PrimaryButton(label: String, onClick: () -> Unit, done: Boolean = false, wide: Boolean = false) =
    PrimaryButton(onClick, done, wide) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (done) Color.White else HdColors.TextOnLight)
    }

@Composable
internal fun PrimaryButton(onClick: () -> Unit, done: Boolean = false, wide: Boolean = false, label: @Composable () -> Unit) {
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
        label()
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
