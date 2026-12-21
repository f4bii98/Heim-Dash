package de.heimdash.ui.recipes

import de.heimdash.ui.AppText
import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.style.TextAlign
import de.heimdash.data.recipes.StepTimer
import de.heimdash.data.recipes.StepTimes
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import de.heimdash.ui.components.SquircleShape
import de.heimdash.ui.components.GlassCloseButton
import de.heimdash.ui.theme.HdColors
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
 * Kochmodus nach dem Vorbild von Apple: ein Schritt pro Seite, groß und mittig, Wischen blättert. Punkte oben zeigen,
 * wo man ist; laufende Timer stehen als Pillen darüber. Zeitangaben im Text starten per Tipp einen Timer, unten rechts
 * öffnet ein runder Knopf die Zutaten zum Abhaken. Der Zeitplan mit parallelen Schritten bleibt: Die Seite springt
 * nach jedem erledigten Schritt zu dem, der laut Plan dran ist. Der Bildschirm bleibt dabei an.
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
    var ingredients by remember { mutableStateOf(false) }
    BackHandler {
        when {
            editing -> editing = false
            ingredients -> ingredients = false
            overview -> overview = false
            confirmStop -> confirmStop = false
            else -> hub.screen = RecipeScreen.Library
        }
    }
    val steps = session.recipe.steps
    val current = session.current(now)
    val zone = ZoneId.systemDefault()
    val pager = rememberPagerState(initialPage = steps.indexOf(current).coerceAtLeast(0)) { steps.size }
    val scope = rememberCoroutineScope()
    // Nach „Erledigt“ oder „Zurück“ zu dem Schritt, der jetzt dran ist.
    LaunchedEffect(current?.id) {
        val i = current?.let { steps.indexOf(it) } ?: return@LaunchedEffect
        if (i >= 0 && i != pager.currentPage) pager.animateScrollToPage(i)
    }
    // Wer zu einem offenen Schritt wischt, zieht ihn vor.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val s = steps.getOrNull(page) ?: return@collect
            val live = hub.session ?: return@collect
            if (s.id !in live.progress && live.current(Instant.now())?.id != s.id) hub.update(live.focus(s))
        }
    }

    Box(Modifier.fillMaxSize()) {
        AppHeader(
            session.recipe.title,
            actions = {
                Row(
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_schedule), null, tint = Color.White, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rec_ready_at, session.finishAt(now).atZone(zone).format(RecipeHub.TimeFormat)), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                IconAction(R.drawable.ic_list, stringResource(R.string.rec_steps)) { overview = true }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_edit, stringResource(R.string.rec_edit)) { editing = true }
                Spacer(Modifier.width(8.dp))
                IconAction(R.drawable.ic_close, stringResource(R.string.rec_end)) { confirmStop = true }
                Spacer(Modifier.width(8.dp))
            },
        )
        Column(Modifier.fillMaxSize().padding(top = 92.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TimerPills(session, now)
            Spacer(Modifier.height(10.dp))
            PageDots(session, pager.currentPage) { scope.launch { pager.animateScrollToPage(it) } }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (session.finished) DoneCard()
                else HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                    StepPage(session, steps[page], page, now)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton(stringResource(R.string.rec_back), icon = R.drawable.ic_chevron_left, filled = false, color = Color.White, big = true, enabled = session.history.isNotEmpty()) { hub.back() }
                Spacer(Modifier.width(16.dp))
                Box(Modifier.weight(1f)) {
                    val next = session.next(now)
                    when {
                        session.finished -> Unit
                        current == null -> Text(stringResource(R.string.rec_just_wait, session.finishAt(now).atZone(zone).format(RecipeHub.TimeFormat)), fontSize = 17.sp, color = SoftWhite)
                        next != null -> NextRow(session, next, now)
                    }
                }
                Spacer(Modifier.width(16.dp))
                RoundIcon(R.drawable.ic_mic, stringResource(R.string.rec_ask_question), size = 64.dp) { hub.askByVoice() }
                Spacer(Modifier.width(10.dp))
                RoundIcon(R.drawable.ic_list, stringResource(R.string.rec_ingredients), size = 64.dp) { ingredients = true }
                Spacer(Modifier.width(14.dp))
                val viewed = steps.getOrNull(pager.currentPage)
                val p = viewed?.let { session.progress[it.id] }
                when {
                    session.finished -> PillButton(stringResource(R.string.rec_finish), icon = R.drawable.ic_check, color = CookGreen, big = true) { hub.finishCooking() }
                    viewed == null -> Unit
                    p == null -> PillButton(
                        if (viewed.attention == Attention.Passive) stringResource(R.string.rec_start) + (viewed.timer?.let { stringResource(R.string.rec_dot_minutes, minutesLabel(it.seconds / 60)) } ?: "") else stringResource(R.string.rec_done),
                        icon = R.drawable.ic_chevron_right, color = CookGreen, big = true,
                    ) { hub.complete(viewed) }
                    p is StepProgress.Running -> PillButton(stringResource(R.string.rec_ready), icon = R.drawable.ic_check, color = CookGreen, big = true) {
                        viewed.timer?.let { hub.stopTimer(it.name) }
                        hub.update(session.finishRunning(viewed, now))
                    }
                    current != null -> PillButton(stringResource(R.string.rec_to_current), icon = R.drawable.ic_chevron_right, filled = false, color = Color.White, big = true) {
                        scope.launch { pager.animateScrollToPage(steps.indexOf(current)) }
                    }
                }
            }
        }
        if (overview) StepOverview(session, now, onClose = { overview = false })
        if (ingredients) IngredientSheet(session.recipe, session.servings, { hub.update(session.withServings(it)) }, onClose = { ingredients = false })
        if (editing) RecipeEditor(session.recipe, session.progress, onClose = { editing = false })
        if (confirmStop) ConfirmStop(onFinish = { confirmStop = false; hub.finishCooking() }, onCancel = { confirmStop = false; hub.cancelCooking() }, onBack = { confirmStop = false })
    }
}

/**
 * Ein Punkt pro Schritt: angezeigt weiß, erledigt halb, laufend orange. Antippen blättert dorthin. Die Punkte bleiben
 * klein, jeder hat aber eine Tippfläche von 48 dp.
 */
@Composable
private fun PageDots(session: CookingSession, viewed: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        session.recipe.steps.forEachIndexed { i, s ->
            val p = session.progress[s.id]
            val stepDesc = stringResource(R.string.rec_step_n, i + 1)
            val color by animateColorAsState(
                when {
                    i == viewed -> Color.White
                    p is StepProgress.Running -> OvenOrange
                    p is StepProgress.Done -> Color.White.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.25f)
                },
                label = "dot",
            )
            Box(
                Modifier.size(MinTouch).clip(CircleShape)
                    .semantics { contentDescription = stepDesc }
                    .pressable(pressedScale = 0.85f) { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (i == viewed) 12.dp else 9.dp).clip(CircleShape).background(color))
            }
        }
    }
}

/** Ein Schritt als ganze Seite: wenige Merkmale oben, der Text groß und mittig, darunter seine Zutaten. */
@Composable
private fun StepPage(session: CookingSession, step: Step, index: Int, now: Instant) {
    val hub = RecipeHub
    val p = session.progress[step.id]
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().scrollFade(scroll).verticalScroll(scroll).padding(horizontal = 96.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.rec_step_of, index + 1, session.recipe.steps.size), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = SoftWhite)
            // Nur der Stand des Schritts; Gerät und „läuft allein“ ergeben sich aus dem Text.
            when (p) {
                is StepProgress.Done -> Badge(stringResource(R.string.rec_done), CookGreen, R.drawable.ic_check)
                is StepProgress.Running -> Badge(stringResource(R.string.rec_running), OvenOrange, R.drawable.ic_timer)
                null -> Unit
            }
        }
        Spacer(Modifier.height(24.dp))
        TimedText(
            step.text, fontSize = 40.sp, lineHeight = 54.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            color = if (p is StepProgress.Done) SoftWhite else Color.White,
            onTimer = if (p == null || p is StepProgress.Running) { m -> startFromText(session, step, index, m.seconds) } else null,
        )
        // Ohne Zeitangabe im Text, aber mit Timer: dann ein eigener Knopf.
        val timer = step.timer
        if (timer != null && p == null && step.attention == Attention.Active && StepTimes.find(step.text).isEmpty()) {
            Spacer(Modifier.height(22.dp))
            PillButton(stringResource(R.string.rec_timer_minutes, minutesLabel(timer.seconds / 60)), icon = R.drawable.ic_timer, color = OvenOrange) { hub.startTimer(timer, onlyIfIdle = true) }
        }
        val ingredients = step.ingredients.mapNotNull { session.recipe.ingredient(it) }
        if (ingredients.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ingredients.forEach { i ->
                    Row(
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        i.amountLabel(session.factor)?.let { Text("$it ", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                        Text(i.name, fontSize = 20.sp, color = Color.White)
                    }
                }
            }
        }
        if (session.focus == step.id && p == null) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.rec_pulled_forward), fontSize = 15.sp, color = SoftWhite)
        }
    }
}

/**
 * Tipp auf eine Zeitangabe. Passt sie zum Timer eines Schritts, der allein läuft, startet der Schritt selbst (der
 * Zeitplan weiß dann Bescheid); sonst ein Timer mit dem Namen des Schritts. Läuft er schon, passiert nichts.
 */
private fun startFromText(session: CookingSession, step: Step, index: Int, seconds: Int) {
    val hub = RecipeHub
    val own = step.timer
    if (own != null && step.attention == Attention.Passive && step.id !in session.progress && kotlin.math.abs(own.seconds - seconds) <= 60) {
        hub.complete(step)
        return
    }
    val name = own?.name ?: AppText.get(R.string.rec_step_n, index + 1)
    if (hub.timerLeft(name) != null) return
    hub.startTimer(StepTimer(name, seconds))
}

@Composable
private fun Badge(text: String, color: Color, icon: Int? = null) {
    // Weiß auf kräftiger Farbe: farbige Schrift auf hellem Glas war kaum zu lesen.
    Row(Modifier.clip(CircleShape).background(color.copy(alpha = 0.9f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/**
 * Laufende Zeiten als Pillen oben in der Mitte, wie bei Apple: Küchen-Timer und Schritte, die ohne Timer allein laufen.
 * Klingelt einer, wird die Pille orange; ein Tipp stellt ihn ab und schließt den Schritt. Lange drücken bricht ab.
 */
@Composable
private fun TimerPills(session: CookingSession, now: Instant) {
    val hub = RecipeHub
    val timers = hub.kitchenTimers()
    val untimed = session.running().filter { s -> s.timer == null || timers.none { it.name.equals(s.timer.name, ignoreCase = true) } }
    if (timers.isEmpty() && untimed.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        timers.forEach { t ->
            val ringing = t.phase == de.heimdash.data.TimerPhase.Ringing
            val step = session.running().firstOrNull { it.timer?.name.equals(t.name, ignoreCase = true) }
            TimerPill(t.name?.let(de.heimdash.data.TimerEmoji::label) ?: stringResource(R.string.rec_timer), t.remaining(now).clockText(), ringing,
                onClick = {
                    if (!ringing) return@TimerPill
                    hub.cancelTimer(t.id)
                    step?.let { hub.update(session.finishRunning(it, now)) }
                },
                onLongClick = { hub.cancelTimer(t.id) },
            )
        }
        untimed.forEach { s ->
            val left = session.endOf(s)?.let { Duration.between(now, it).coerceAtLeastZero() } ?: return@forEach
            TimerPill(s.text, left.clockText(), left.isZero, onClick = { if (left.isZero) hub.update(session.finishRunning(s, now)) }, onLongClick = null)
        }
    }
}

@Composable
private fun TimerPill(name: String, time: String, ringing: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Row(
        Modifier.clip(CircleShape).background(if (ringing) OvenOrange else Color.Black.copy(alpha = 0.55f))
            .pressable(pressedScale = 0.94f, onLongClick = onLongClick, onClick = onClick)
            .padding(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_timer), null, tint = if (ringing) Color.White else OvenOrange, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(time, style = TextStyle(fontFamily = InterDisplay, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum", color = if (ringing) Color.White else OvenOrange))
        Spacer(Modifier.width(10.dp))
        Text(if (ringing) stringResource(R.string.rec_name_done, name) else name, fontSize = 16.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
    }
}

/** Was nach dem aktuellen Schritt kommt, eine Zeile. Antippen blättert dorthin. */
@Composable
private fun NextRow(session: CookingSession, step: Step, now: Instant) {
    val at = session.plan(now).of(step.id)?.start?.let { session.startedAt.plusSeconds(it * 60L) }
    Row(
        Modifier.fillMaxWidth().clip(SquircleShape(20.dp))
            .pressable(pressedScale = 0.98f) { RecipeHub.update(session.focus(step)) }.padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.rec_after), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.width(12.dp))
        Text(step.text, Modifier.weight(1f), fontSize = 16.sp, color = SoftWhite, maxLines = 2, overflow = TextOverflow.Ellipsis)
        at?.takeIf { it.isAfter(now.plusSeconds(60)) }?.let {
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.rec_at_time, it.atZone(ZoneId.systemDefault()).format(RecipeHub.TimeFormat)), fontSize = 14.sp, color = SoftWhite)
        }
    }
}

/** Vorschläge passend zum Schritt: Ersatz für die Zutat, woran man erkennt, dass es fertig ist. */
private fun cookingSuggestions(session: CookingSession, step: Step?): List<String> = buildList {
    step?.ingredients?.firstNotNullOfOrNull { session.recipe.ingredient(it) }?.let { add(AppText.get(R.string.rec_sug_substitute, it.name)) }
    if (step?.attention == Attention.Passive || step?.resource != null) add(AppText.get(R.string.rec_sug_done))
    add(AppText.get(R.string.rec_sug_meanwhile))
    add(AppText.get(R.string.rec_sug_leftovers))
}

@Composable
private fun DoneCard() {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
        Icon(painterResource(R.drawable.ic_restaurant), null, tint = CookGreen, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.rec_all_done), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = CookGreen)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.rec_enjoy_hint), fontSize = 21.sp, color = SoftWhite)
    }
}

/** Alle Schritte mit Portionen und, auf Wunsch, dem Zeitplan. */
@Composable
private fun StepOverview(session: CookingSession, now: Instant, onClose: () -> Unit) {
    val hub = RecipeHub
    var timeline by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(pressedScale = 1f, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(Modifier.width(820.dp).fillMaxHeight(0.88f).glass(SquircleShape(32.dp)).pressable(pressedScale = 1f) {}.padding(26.dp)) {
            // Schließen oben links wie in allen Apps.
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCloseButton(onClose, useBackdrop = false)
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.rec_all_steps), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                IconAction(R.drawable.ic_schedule, stringResource(R.string.rec_schedule), active = timeline) { timeline = !timeline }
                Spacer(Modifier.width(10.dp))
                ServingsStepper(session.servings, { hub.update(session.withServings(it)) })
            }
            // Fragen und ihre Antworten; im Kochmodus selbst steht dafür nur der Mikrofon-Knopf.
            Spacer(Modifier.height(14.dp))
            AskPanel(cookingSuggestions(session, session.current(now)), show = 1)
            if (timeline) {
                Spacer(Modifier.height(14.dp))
                Timeline(
                    session.recipe, session.plan(now), session.minute(now), session.progress,
                    Modifier.fillMaxWidth().clip(SquircleShape(20.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 14.dp, vertical = 10.dp),
                    current = session.current(now)?.id,
                    startClock = session.startedAt.atZone(zone).toLocalTime(),
                ) { id -> session.recipe.step(id)?.takeIf { it.id !in session.progress }?.let { hub.update(session.focus(it)); onClose() } }
            }
            Spacer(Modifier.height(14.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(session.recipe.steps) { i, s ->
                    val p = session.progress[s.id]
                    Row(
                        Modifier.fillMaxWidth().clip(SquircleShape(18.dp)).background(Color.White.copy(alpha = if (s.id == session.current(now)?.id) 0.14f else 0.05f))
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
                            when (p) { is StepProgress.Done -> "✓"; is StepProgress.Running -> stringResource(R.string.rec_running_lc); null -> minutesLabel(s.minutes) },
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
        Column(Modifier.width(520.dp).glass(SquircleShape(32.dp)).pressable(pressedScale = 1f) {}.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.rec_end_cooking), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(20.dp))
            PillButton(stringResource(R.string.rec_cooked_rate), Modifier.fillMaxWidth(), icon = R.drawable.ic_star, color = CookGreen, big = true, onClick = onFinish)
            Spacer(Modifier.height(10.dp))
            PillButton(stringResource(R.string.rec_cancel_not_cooked), Modifier.fillMaxWidth(), icon = R.drawable.ic_close, color = HdColors.SystemRed, filled = false, big = true, onClick = onCancel)
            Spacer(Modifier.height(10.dp))
            PillButton(stringResource(R.string.rec_keep_cooking), Modifier.fillMaxWidth(), icon = R.drawable.ic_restaurant, color = Color.White, filled = false, big = true, onClick = onBack)
        }
    }
}

private fun Duration.coerceAtLeastZero(): Duration = if (isNegative) Duration.ZERO else this
