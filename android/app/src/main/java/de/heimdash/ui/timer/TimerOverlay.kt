package de.heimdash.ui.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heimdash.data.Timers
import de.heimdash.ui.island.DynamicIsland
import de.heimdash.ui.live.rememberCornerActivities

/**
 * Laufende und abgelaufene Timer und die Live-Aktivitäten (Müllabfuhr, Heimfahrt) in der Lasche am oberen Rand
 * ([DynamicIsland]). [live]: Live-Aktivitäten zeigen. [resting]: Ruhezustand, die Aktivitäten stehen groß.
 * [chrome]: In einer App schwebt die Lasche unter deren Kopfzeile statt am Rand zu hängen. [appOpen]: In der
 * Timer-App und im Kochmodus bleibt sie weg, dort steht alles groß.
 */
@Composable
fun TimerOverlay(
    timers: Timers,
    appOpen: Boolean,
    chrome: Boolean,
    live: Boolean,
    resting: Boolean,
    dimmed: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (activities, liveNow) = rememberCornerActivities(live && !appOpen)
    DynamicIsland(
        timers = timers,
        activities = activities,
        liveNow = liveNow,
        hidden = appOpen,
        resting = resting,
        dimmed = dimmed,
        attached = !chrome,
        top = if (chrome) 84.dp else 0.dp,
        onOpenTimers = onOpen,
        modifier = modifier,
    )
}
