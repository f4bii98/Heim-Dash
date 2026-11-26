package de.heimdash.ui.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heimdash.data.Timers
import de.heimdash.ui.island.DynamicIsland
import de.heimdash.ui.live.rememberCornerActivities

/**
 * Laufende und abgelaufene Timer und, beim Bedienen, die Live-Aktivitäten (Müllabfuhr, Heimfahrt) in der Dynamic
 * Island oben in der Mitte. [live]: Live-Aktivitäten in der Insel zeigen. [chrome]: In einer App sitzt die Insel
 * unter deren Kopfzeile. [appOpen]: In der Timer-App und im Kochmodus bleibt die Insel weg, dort steht alles groß.
 */
@Composable
fun TimerOverlay(timers: Timers, appOpen: Boolean, chrome: Boolean, live: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val (activities, liveNow) = rememberCornerActivities(live && !appOpen)
    DynamicIsland(
        timers = timers,
        activities = activities,
        liveNow = liveNow,
        hidden = appOpen,
        top = if (chrome) 84.dp else 10.dp,
        onOpenTimers = onOpen,
        modifier = modifier,
    )
}
