package de.heimdash.ui.recipes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.heimdash.R
import de.heimdash.data.clockText
import de.heimdash.data.recipes.Attention
import de.heimdash.data.recipes.CookingSession
import de.heimdash.data.recipes.RecipeHub
import de.heimdash.data.recipes.RecipeScreen
import de.heimdash.data.recipes.Step
import de.heimdash.data.recipes.StepProgress
import de.heimdash.data.recipes.minutesLabel
import de.heimdash.ui.components.AppHeader
import de.heimdash.ui.components.glass
import de.heimdash.ui.components.pressable
import de.heimdash.ui.theme.InterDisplay
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Kochmodus, aufs Nötige reduziert: oben eine schmale Schrittleiste, links groß der aktuelle Schritt mit seinen
 * Zutaten, rechts laufende Timer, Fragen an HeimDash und was danach kommt. Zeitplan, alle Schritte und Portionen
 * liegen hinter „Schritte“, Änderungen hinter „Ändern“. Der Bildschirm bleibt dabei an.
 */
@Composable
fun CookingPage() {
    val hub = RecipeHub
    val session = hub.session ?: return run { hub.screen = RecipeScreen.Library }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val now by produceState(Instant.now()) {
        while (true) {
            value = Instant.now()
            hub.tick(value)
            delay(1000)
        }
    }
    var overview by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    BackHandler {
        when {
            editing -> editing = false
            overview -> overview = false
            confirmStop -> confirmStop = false
            else -> hub.screen = RecipeScreen.Library
        }
    }
    val current = session.current(now)
    val zone = ZoneId.systemDefault()

    Box(Modifier.fillMaxSize()) {
        AppHeader(
            session.recipe.title,
            actions = {
                Row(
                    Modifier.clip(CircleShape).background(CookGreen.copy(alpha = 0.2f)).padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_schedule), null, tint = CookGreen, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("fertig ${session.finishAt(now).atZone(zone).format(RecipeHub.TimeFormat)}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = CookGreen)
                }
                Spacer(Modifier.width(10.dp))
                IconAction(R.drawable.ic_list, "Schritte") { overview = true }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_edit, "Ändern") { editing = true }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_close, "Beenden") { confirmStop = true }
                Spacer(Modifier.width(8.dp))
            },
        )
        Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 92.dp, bottom = 24.dp)) {
            StepStrip(session, current)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Box(Modifier.weight(0.6f).fillMaxHeight().glass(RoundedCornerShape(32.dp))) {
                    AnimatedContent(
                        current?.id ?: if (session.finished) "done" else "wait",
                        transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut()) },
                        label = "step",
                    ) { key ->
                        val step = session.recipe.step(key)
                        when {
                            step != null -> StepCard(session, step, now)
                            key == "done" -> DoneCard()
                            else -> WaitCard(session, now)
                        }
                    }
                }
                Column(Modifier.weight(0.4f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    session.running().forEach { RunningRow(session, it, now) }
                    AskPanel(cookingSuggestions(session, current))
                    session.next(now)?.let { NextRow(session, it, now) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillButton("Zurück", icon = R.drawable.ic_chevron_left, filled = false, color = Color.White, big = true, enabled = session.history.isNotEmpty()) { hub.back() }
                Spacer(Modifier.weight(1f))
                when {
                    current != null -> PillButton(
                        if (current.attention == Attention.Passive) "Starten" + (current.timer?.let { " · ${minutesLabel(it.seconds / 60)}" } ?: "") else "Erledigt",
                        icon = R.drawable.ic_chevron_right, color = CookGreen, big = true,
                    ) { hub.complete(current) }
                    session.finished -> PillButton("Abschließen", icon = R.drawable.ic_check, color = CookGreen, big = true) { hub.finishCooking() }
                    else -> Spacer(Modifier.width(1.dp))
                }
            }
        }
        if (overview) StepOverview(session, now, onClose = { overview = false })
        if (editing) RecipeEditor(session.recipe, session.progress, onClose = { editing = false })
        if (confirmStop) ConfirmStop(onFinish = { confirmStop = false; hub.finishCooking() }, onCancel = { confirmStop = false; hub.cancelCooking() }, onBack = { confirmStop = false })
    }
}

/** Ein Segment pro Schritt: erledigt grün, läuft blau, aktuell weiß. Antippen blättert zu einem offenen Schritt. */
@Composable
private fun StepStrip(session: CookingSession, current: Step?) {
    val hub = RecipeHub
    val steps = session.recipe.steps
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            current?.let { "Schritt ${steps.indexOf(it) + 1} von ${steps.size}" } ?: "${session.doneCount()} von ${steps.size} erledigt",
            Modifier.width(170.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = RecipeAccent,
        )
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            steps.forEach { s ->
                val p = session.progress[s.id]
                val color by animateColorAsState(
                    when {
                        p is StepProgress.Done -> CookGreen.copy(alpha = 0.75f)
                        p is StepProgress.Running -> StoveBlue
                        s.id == current?.id -> Color.White
                        else -> Color.White.copy(alpha = 0.16f)
                    },
                    label = "seg",
                )
                Box(
                    Modifier.weight(1f).height(26.dp).pressable(pressedScale = 0.9f) { if (p == null) hub.update(session.focus(s)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(color))
                }
            }
        }
        val running = session.running().size
        if (running > 0) {
            Spacer(Modifier.width(14.dp))
            Text("$running läuft", fontSize = 15.sp, color = StoveBlue, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StepCard(session: CookingSession, step: Step, now: Instant) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            step.resource?.let { Badge(it.label, resourceColor(it), resourceIcon(it)) }
            if (step.attention == Attention.Passive) Badge("läuft allein · ${minutesLabel(step.minutes)}", Color(0xFFBF5AF2), R.drawable.ic_schedule)
            else Badge("ca. ${minutesLabel(step.minutes)}", Color.White, R.drawable.ic_schedule)
        }
        Spacer(Modifier.height(20.dp))
        Text(step.text, fontSize = 36.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        val ingredients = step.ingredients.mapNotNull { session.recipe.ingredient(it) }
        if (ingredients.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ingredients.forEach { i ->
                    Row(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        i.amountLabel(session.factor)?.let { Text("$it ", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Text(i.name, fontSize = 21.sp, color = Color.White)
                    }
                }
            }
        }
        val timer = step.timer
        if (timer != null && step.attention == Attention.Active) {
            Spacer(Modifier.height(26.dp))
            val left = RecipeHub.timerLeft(timer.name, now)
            if (left == null) PillButton("Timer „${timer.name}“ · ${minutesLabel(timer.seconds / 60)}", icon = timerIcon(timer.name), color = OvenOrange) { RecipeHub.startTimer(timer) }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(timerIcon(timer.name)), null, tint = OvenOrange, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text("${timer.name}: ${left.clockText()}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = OvenOrange)
            }
        }
        if (session.focus == step.id) {
            Spacer(Modifier.height(16.dp))
            Text("Vorgeblättert – laut Plan ist gerade etwas anderes dran", fontSize = 15.sp, color = SoftWhite)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color, icon: Int? = null) {
    Row(Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Laufender Schritt mit seinem Timer: Symbol, Name, Restzeit, Balken und „Fertig“. */
@Composable
private fun RunningRow(session: CookingSession, step: Step, now: Instant) {
    val hub = RecipeHub
    val end = session.endOf(step)
    val timer = step.timer
    val left = timer?.let { hub.timerLeft(it.name, now) } ?: end?.let { Duration.between(now, it).coerceAtLeastZero() }
    val ringing = timer?.let { hub.timerRinging(it.name) } == true || (left != null && left.isZero)
    val fraction = if (left != null && step.minutes > 0) (left.seconds / (step.minutes * 60f)).coerceIn(0f, 1f) else 0f
    val accent = if (ringing) OvenOrange else step.resource?.let(::resourceColor) ?: StoveBlue
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (ringing) OvenOrange.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.08f))
            .then(if (ringing) Modifier.border(2.dp, OvenOrange, RoundedCornerShape(22.dp)) else Modifier).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(step.resource?.let(::resourceIcon) ?: timerIcon(timer?.name)), null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(timer?.name ?: step.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (ringing) "Fertig – nächster Handgriff" else step.text, fontSize = 13.sp, color = SoftWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                left?.clockText() ?: "–",
                style = TextStyle(fontFamily = InterDisplay, fontSize = 28.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", color = if (ringing) OvenOrange else Color.White),
            )
            Spacer(Modifier.width(10.dp))
            RoundIcon(R.drawable.ic_check, size = 40.dp, color = if (ringing) OvenOrange else Color.White.copy(alpha = 0.14f)) {
                timer?.let { hub.stopTimer(it.name) }
                hub.update(session.finishRunning(step, now))
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(1f - fraction).height(5.dp).clip(CircleShape).background(accent))
        }
    }
}

/** Was nach dem aktuellen Schritt kommt, eine Zeile. Antippen blättert dorthin. */
@Composable
private fun NextRow(session: CookingSession, step: Step, now: Instant) {
    val at = session.plan(now).of(step.id)?.start?.let { session.startedAt.plusSeconds(it * 60L) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.05f))
            .pressable(pressedScale = 0.98f) { RecipeHub.update(session.focus(step)) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Danach", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
        Spacer(Modifier.width(12.dp))
        Text(step.text, Modifier.weight(1f), fontSize = 16.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        at?.takeIf { it.isAfter(now.plusSeconds(60)) }?.let {
            Spacer(Modifier.width(10.dp))
            Text("um ${it.atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)}", fontSize = 14.sp, color = SoftWhite)
        }
    }
}

/** Vorschläge passend zum Schritt: Ersatz für die Zutat, woran man erkennt, dass es fertig ist. */
private fun cookingSuggestions(session: CookingSession, step: Step?): List<String> = buildList {
    step?.ingredients?.firstNotNullOfOrNull { session.recipe.ingredient(it) }?.let { add("Ersatz für ${it.name}?") }
    if (step?.attention == Attention.Passive || step?.resource != null) add("Woran sehe ich, dass es fertig ist?")
    add("Was kann ich nebenbei schon machen?")
    add("Wie bewahre ich Reste auf?")
}

@Composable
private fun WaitCard(session: CookingSession, now: Instant) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
        Icon(painterResource(R.drawable.ic_schedule), null, tint = StoveBlue, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text("Jetzt nur noch warten", fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(10.dp))
        val at = session.finishAt(now).atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)
        Text("Alles läuft. Fertig um $at – die Timer melden sich.", fontSize = 21.sp, color = SoftWhite)
    }
}

@Composable
private fun DoneCard() {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
        Icon(painterResource(R.drawable.ic_restaurant), null, tint = CookGreen, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text("Fertig!", fontSize = 56.sp, fontWeight = FontWeight.Bold, color = CookGreen)
        Spacer(Modifier.height(8.dp))
        Text("Guten Appetit. Tipp auf „Abschließen“, um zu bewerten und ein Foto zu machen.", fontSize = 21.sp, color = SoftWhite)
    }
}

/** Alle Schritte mit Portionen und, auf Wunsch, dem Zeitplan. */
@Composable
private fun StepOverview(session: CookingSession, now: Instant, onClose: () -> Unit) {
    val hub = RecipeHub
    var timeline by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(Modifier.width(820.dp).fillMaxHeight(0.88f).glass(RoundedCornerShape(32.dp)).pressable(pressedScale = 1f) {}.padding(26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Alle Schritte", Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                IconAction(R.drawable.ic_schedule, "Zeitplan", active = timeline) { timeline = !timeline }
                Spacer(Modifier.width(10.dp))
                ServingsStepper(session.servings, { hub.update(session.withServings(it)) })
                Spacer(Modifier.width(10.dp))
                RoundIcon(R.drawable.ic_close, onClick = onClose)
            }
            if (timeline) {
                Spacer(Modifier.height(14.dp))
                Timeline(
                    session.recipe, session.plan(now), session.minute(now), session.progress,
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 14.dp, vertical = 10.dp),
                    current = session.current(now)?.id,
                    startClock = session.startedAt.atZone(zone).toLocalTime(),
                ) { id -> session.recipe.step(id)?.takeIf { it.id !in session.progress }?.let { hub.update(session.focus(it)); onClose() } }
            }
            Spacer(Modifier.height(14.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(session.recipe.steps) { i, s ->
                    val p = session.progress[s.id]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (s.id == session.current(now)?.id) 0.14f else 0.05f))
                            .pressable(pressedScale = 0.99f) { if (p == null) { hub.update(session.focus(s)); onClose() } }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", Modifier.width(32.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
                        s.resource?.let {
                            Icon(painterResource(resourceIcon(it)), null, tint = resourceColor(it), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(s.text, Modifier.weight(1f), fontSize = 17.sp, color = if (p is StepProgress.Done) SoftWhite else Color.White)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            when (p) { is StepProgress.Done -> "✓"; is StepProgress.Running -> "läuft"; null -> minutesLabel(s.minutes) },
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (p != null) CookGreen else SoftWhite,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmStop(onFinish: () -> Unit, onCancel: () -> Unit, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f, onClick = onBack), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).glass(RoundedCornerShape(32.dp)).pressable(pressedScale = 1f) {}.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Kochmodus beenden?", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(20.dp))
            PillButton("Fertig gekocht – bewerten", Modifier.fillMaxWidth(), icon = R.drawable.ic_star, color = CookGreen, big = true, onClick = onFinish)
            Spacer(Modifier.height(10.dp))
            PillButton("Abbrechen, nicht gekocht", Modifier.fillMaxWidth(), icon = R.drawable.ic_close, color = Color(0xFFFF453A), filled = false, big = true, onClick = onCancel)
            Spacer(Modifier.height(10.dp))
            PillButton("Weiterkochen", Modifier.fillMaxWidth(), icon = R.drawable.ic_restaurant, color = Color.White, filled = false, big = true, onClick = onBack)
        }
    }
}

private fun Duration.coerceAtLeastZero(): Duration = if (isNegative) Duration.ZERO else this
