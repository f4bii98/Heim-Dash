package de.heimdash.ui.recipes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
 * Kochmodus: der aktuelle Schritt groß, daneben laufende Timer und was als Nächstes kommt, unten der Zeitplan.
 * Bedienbar per Touch und per Sprache („weiter“, „wie viel Mehl?“). Der Bildschirm bleibt dabei an.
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
    var confirmStop by remember { mutableStateOf(false) }
    BackHandler { hub.screen = RecipeScreen.Library }
    val current = session.current(now)
    val total = session.recipe.steps.size
    val zone = ZoneId.systemDefault()
    val plan = session.plan(now)

    Box(Modifier.fillMaxSize()) {
        AppHeader(
            session.recipe.title,
            actions = {
                Text(
                    "fertig ${session.finishAt(now).atZone(zone).format(RecipeHub.TimeFormat)}",
                    Modifier.clip(CircleShape).background(CookGreen).padding(horizontal = 18.dp, vertical = 12.dp),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
                Spacer(Modifier.width(10.dp))
                PillButton("Alle Schritte", filled = false, color = Color.White) { overview = true }
                Spacer(Modifier.width(10.dp))
                PillButton("Beenden", filled = false, color = Color.White) { confirmStop = true }
                Spacer(Modifier.width(8.dp))
            },
        )
        Column(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 92.dp, bottom = 24.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(0.62f).fillMaxHeight().glass(RoundedCornerShape(32.dp))) {
                    AnimatedContent(
                        current?.id ?: if (session.finished) "done" else "wait",
                        transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut()) },
                        label = "step",
                    ) { key ->
                        val step = session.recipe.step(key)
                        when {
                            step != null -> StepCard(session, step, total, now)
                            key == "done" -> DoneCard()
                            else -> WaitCard(session, now)
                        }
                    }
                }
                Column(Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val running = session.running()
                    if (running.isNotEmpty()) {
                        Text("Läuft gerade", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        running.forEach { RunningRow(session, it, now) }
                    }
                    val upcoming = session.pending(now).filter { it.id != current?.id }.take(3)
                    if (upcoming.isNotEmpty()) {
                        Text("Als Nächstes", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(top = 6.dp))
                        upcoming.forEach { s ->
                            val at = plan.of(s.id)?.start?.let { session.startedAt.plusSeconds(it * 60L) }
                            Row(
                                Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).pressable(pressedScale = 0.98f) { hub.update(session.focus(s)) }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${session.recipe.steps.indexOf(s) + 1}", Modifier.width(30.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
                                Text(s.text, Modifier.weight(1f), fontSize = 16.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                at?.let {
                                    Spacer(Modifier.width(10.dp))
                                    Text(if (it.isAfter(now.plusSeconds(60))) "um ${it.atZone(zone).format(RecipeHub.TimeFormat)}" else "jetzt", fontSize = 14.sp, color = SoftWhite)
                                }
                            }
                        }
                    }
                    Text(
                        "Sag „Hey Jarvis, weiter“, „wie viel Olivenöl?“ oder „wann ist es fertig?“",
                        fontSize = 14.sp, color = Color.White.copy(alpha = 0.45f), modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Timeline(
                session.recipe, plan, session.minute(now), session.progress,
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
                current = current?.id,
                startClock = session.startedAt.atZone(zone).toLocalTime(),
            ) { id -> session.recipe.step(id)?.takeIf { it.id !in session.progress }?.let { hub.update(session.focus(it)) } }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillButton("Zurück", icon = R.drawable.ic_chevron_left, filled = false, color = Color.White, big = true, enabled = session.history.isNotEmpty()) { hub.back() }
                Spacer(Modifier.weight(1f))
                Text("${session.doneCount()} von $total erledigt", fontSize = 17.sp, color = SoftWhite)
                Spacer(Modifier.weight(1f))
                when {
                    current != null -> PillButton(
                        if (current.attention == Attention.Passive) "Starten" + (current.timer?.let { " · Timer ${minutesLabel(it.seconds / 60)}" } ?: "") else "Erledigt",
                        icon = R.drawable.ic_chevron_right, color = CookGreen, big = true,
                    ) { hub.complete(current) }
                    session.finished -> PillButton("Abschließen", icon = R.drawable.ic_check, color = CookGreen, big = true) { hub.finishCooking() }
                    else -> Spacer(Modifier.width(1.dp))
                }
            }
        }
        if (overview) StepOverview(session, now, onClose = { overview = false })
        if (confirmStop) ConfirmStop(onFinish = { confirmStop = false; hub.finishCooking() }, onCancel = { confirmStop = false; hub.cancelCooking() }, onBack = { confirmStop = false })
    }
}

@Composable
private fun StepCard(session: CookingSession, step: Step, total: Int, now: Instant) {
    val n = session.recipe.steps.indexOf(step) + 1
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Schritt $n von $total", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
            step.resource?.let { Badge(it.label, if (it.label == "Ofen") OvenOrange else StoveBlue) }
            if (step.attention == Attention.Passive) Badge("läuft allein · ${minutesLabel(step.minutes)}", Color(0xFFBF5AF2))
            else Badge("ca. ${minutesLabel(step.minutes)}", Color.White)
        }
        Spacer(Modifier.height(18.dp))
        Text(step.text, fontSize = 36.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        val ingredients = step.ingredients.mapNotNull { session.recipe.ingredient(it) }
        if (ingredients.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            Text("Dafür brauchst du", fontSize = 17.sp, color = SoftWhite, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ingredients.forEach { i ->
                    Text(
                        i.label(session.factor), Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 10.dp),
                        fontSize = 20.sp, color = Color.White,
                    )
                }
            }
        }
        val timer = step.timer
        if (timer != null && step.attention == Attention.Active) {
            Spacer(Modifier.height(26.dp))
            val left = RecipeHub.timerLeft(timer.name, now)
            if (left == null) PillButton("Timer ${minutesLabel(timer.seconds / 60)} „${timer.name}“", icon = R.drawable.ic_timer, color = OvenOrange) { RecipeHub.startTimer(timer) }
            else Text("Timer ${timer.name}: ${left.clockText()}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = OvenOrange)
        }
        if (session.focus == step.id) {
            Spacer(Modifier.height(16.dp))
            Text("Vorgeblättert – laut Plan ist gerade etwas anderes dran", fontSize = 15.sp, color = SoftWhite)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, Modifier.clip(CircleShape).background(color.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 5.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = color)
}

@Composable
private fun RunningRow(session: CookingSession, step: Step, now: Instant) {
    val hub = RecipeHub
    val end = session.endOf(step)
    val timer = step.timer
    val left = timer?.let { hub.timerLeft(it.name, now) } ?: end?.let { Duration.between(now, it).coerceAtLeastZero() }
    val ringing = timer?.let { hub.timerRinging(it.name) } == true || (left != null && left.isZero)
    val fraction = if (left != null && step.minutes > 0) (left.seconds / (step.minutes * 60f)).coerceIn(0f, 1f) else 0f
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (ringing) OvenOrange.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.08f))
            .then(if (ringing) Modifier.border(2.dp, OvenOrange, RoundedCornerShape(22.dp)) else Modifier).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(timer?.name ?: step.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (ringing) "Fertig! " + step.text else step.text, fontSize = 14.sp, color = SoftWhite, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                left?.clockText() ?: "–",
                style = TextStyle(fontFamily = InterDisplay, fontSize = 30.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", color = if (ringing) OvenOrange else Color.White),
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(1f - fraction).height(6.dp).clip(CircleShape).background(if (ringing) OvenOrange else StoveBlue))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(if (ringing) "Erledigt" else "Schon fertig", color = if (ringing) OvenOrange else Color.White, filled = ringing) {
                timer?.let { hub.stopTimer(it.name) }
                hub.update(session.finishRunning(step, now))
            }
        }
    }
}

@Composable
private fun WaitCard(session: CookingSession, now: Instant) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
        Text("Jetzt nur noch warten", fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(10.dp))
        val at = session.finishAt(now).atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)
        Text("Alles läuft. Fertig um $at – die Timer melden sich.", fontSize = 21.sp, color = SoftWhite)
    }
}

@Composable
private fun DoneCard() {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
        Text("Fertig!", fontSize = 56.sp, fontWeight = FontWeight.Bold, color = CookGreen)
        Spacer(Modifier.height(8.dp))
        Text("Guten Appetit. Tipp auf „Abschließen“, um zu bewerten und ein Foto zu machen.", fontSize = 21.sp, color = SoftWhite)
    }
}

@Composable
private fun StepOverview(session: CookingSession, now: Instant, onClose: () -> Unit) {
    val hub = RecipeHub
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(Modifier.width(720.dp).fillMaxHeight(0.86f).glass(RoundedCornerShape(32.dp)).pressable(pressedScale = 1f) {}.padding(28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Alle Schritte", Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                ServingsStepper(session.servings, { hub.update(session.withServings(it)) })
            }
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(session.recipe.steps) { i, s ->
                    val p = session.progress[s.id]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (s.id == session.current(now)?.id) 0.14f else 0.05f))
                            .pressable(pressedScale = 0.99f) { if (p == null) { hub.update(session.focus(s)); onClose() } }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", Modifier.width(32.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = RecipeAccent)
                        Text(s.text, Modifier.weight(1f), fontSize = 17.sp, color = if (p is StepProgress.Done) SoftWhite else Color.White)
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
            PillButton("Fertig gekocht – bewerten", Modifier.fillMaxWidth(), color = CookGreen, big = true, onClick = onFinish)
            Spacer(Modifier.height(10.dp))
            PillButton("Abbrechen, nicht gekocht", Modifier.fillMaxWidth(), color = Color(0xFFFF453A), filled = false, big = true, onClick = onCancel)
            Spacer(Modifier.height(10.dp))
            PillButton("Weiterkochen", Modifier.fillMaxWidth(), color = Color.White, filled = false, big = true, onClick = onBack)
        }
    }
}

private fun Duration.coerceAtLeastZero(): Duration = if (isNegative) Duration.ZERO else this
