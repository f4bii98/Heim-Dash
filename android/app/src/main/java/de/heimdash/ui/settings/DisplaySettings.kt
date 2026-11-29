package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.heimdash.data.AmbientLight
import de.heimdash.data.AmbientPhotos
import de.heimdash.data.DisplayRest
import de.heimdash.data.DisplayScene
import de.heimdash.data.FaceStore
import de.heimdash.data.DisplaySettings
import de.heimdash.data.HomeAssistant
import de.heimdash.data.LiveActivities
import de.heimdash.data.LiveActivitySettings
import de.heimdash.data.ChristmasMode
import de.heimdash.data.Seasonal
import de.heimdash.data.SeasonalSettings
import de.heimdash.data.isChristmasSeason
import java.time.LocalDate
import de.heimdash.identity.FaceIdentity
import de.heimdash.identity.Proximity

/** Anzeige: Live-Aktivitäten, Ruhezustand, Szenen je nach Nähe, schwarzes Nacht-Fenster, Wecken per Bewegung und automatische Helligkeit. */
@Composable
internal fun DisplaySettingsPage() {
    val context = LocalContext.current
    val settings = DisplayRest.settings
    fun update(new: DisplaySettings) = DisplayRest.update(context, new)
    val camera = remember { FaceIdentity.of(context).cameraAllowed() }
    val sensor = remember { AmbientLight.hasSensor(context) }

    LiveActivitySection()

    val dimChoices = DisplaySettings.DimChoices
    RowSection(
        "Ruhezustand",
        footnote = "Schützt vor Einbrennen.",
    ) {
        PickerRow(
            "Abdunkeln nach",
            dimChoices.map { if (it == 0) "Nie" else if (it == 1) "1 Minute" else "$it Minuten" },
            dimChoices.indexOf(settings.dimAfterMin).coerceAtLeast(0),
            onSelect = { update(settings.copy(dimAfterMin = dimChoices[it])) },
            icon = Sym.Dim,
        )
        RowDivider()
        ToggleRow(
            "Bei Bewegung aufwecken",
            settings.motionWake && camera,
            { update(settings.copy(motionWake = it)) },
            // Zeigt live, was die Kamera an Nähe erkennt, zum Ausprobieren der Abstände.
            value = if (!camera) "Kamera nicht freigegeben" else Proximity.state.label.takeIf { settings.motionWake },
            error = !camera,
            icon = Sym.Motion,
        )
    }

    // Was in welchem Zustand zu sehen ist. Die Faces stammen aus derselben Liste wie auf dem Startbildschirm.
    val faces = remember { FaceStore(context).faces.toList() }
    val faceScenes = faces.map { f ->
        val same = faces.filter { it.kind == f.kind }
        val label = if (same.size > 1) "${f.kind.label} ${same.indexOf(f) + 1}" else f.kind.label
        DisplayScene.Face(f.id) to "Face: $label"
    }
    val photos = AmbientPhotos.isNotEmpty()
    fun choices(apps: Boolean) = buildList {
        add(DisplayScene.Photo to if (photos) "Foto mit Uhr" else "Foto mit Uhr (kein Foto)")
        add(DisplayScene.LastFace to "Zuletzt genutztes Face")
        if (apps) add(DisplayScene.Apps to "App-Übersicht")
        addAll(faceScenes)
    }
    @Composable
    fun SceneRow(title: String, current: DisplayScene, apps: Boolean, icon: RowIcon, onSelect: (DisplayScene) -> Unit) {
        val list = choices(apps)
        val index = list.indexOfFirst { it.first == current }.takeIf { it >= 0 }
            ?: list.indexOfFirst { it.first == DisplayScene.LastFace }
        PickerRow(title, list.map { it.second }, index, onSelect = { onSelect(list[it].first) }, icon = icon)
    }
    RowSection(
        "Anzeige je nach Nähe",
        footnote = "Die Frontkamera erkennt, ob jemand im Raum oder direkt davor ist. Eine offene App bleibt offen.",
    ) {
        SceneRow("Abgedunkelt", settings.sleepScene, apps = false, icon = Sym.Sleep) { update(settings.copy(sleepScene = it)) }
        RowDivider()
        SceneRow("Bewegung im Raum", settings.roomScene, apps = true, icon = Sym.Room2) { update(settings.copy(roomScene = it)) }
        RowDivider()
        SceneRow("Nah dran", settings.nearScene, apps = true, icon = Sym.Near) { update(settings.copy(nearScene = it)) }
    }

    ChristmasSection()

    val hours = (0 until 24).map { "%02d:00".format(it) }
    RowSection(
        "Nachts schwarz",
        footnote = "Ganz schwarz statt nur dunkel. Berührung oder Bewegung weckt sie.",
    ) {
        ToggleRow("Zeitfenster", settings.nightBlack, { update(settings.copy(nightBlack = it)) }, icon = Sym.Night)
        if (settings.nightBlack) {
            RowDivider()
            PickerRow("Von", hours, settings.nightFrom / 60, onSelect = { update(settings.copy(nightFrom = it * 60)) }, icon = Sym.From)
            RowDivider()
            PickerRow("Bis", hours, settings.nightUntil / 60, onSelect = { update(settings.copy(nightUntil = it * 60)) }, icon = Sym.From)
        }
    }

    RowSection(
        "Helligkeit",
        footnote = if (sensor) null else "Ohne Lichtsensor misst die Frontkamera die Helligkeit. Bilder werden nicht gespeichert.",
    ) {
        ToggleRow(
            "Automatische Helligkeit",
            settings.autoBrightness,
            { update(settings.copy(autoBrightness = it)) },
            value = AmbientLight.reading?.takeIf { settings.autoBrightness },
            icon = Sym.Brightness,
        )
    }
}

/**
 * Live-Aktivitäten: generell an oder aus, Müllabfuhr aus einem Kalender von Home Assistant und eine Vorschau ohne
 * Home Assistant. Eigene Aktivitäten entstehen in Home Assistant über das Attribut `heimdash_live: true`.
 */
@Composable
private fun LiveActivitySection() {
    val context = LocalContext.current
    remember(context) { LiveActivities.load(context.applicationContext) }
    val live = LiveActivities.settings
    fun update(new: LiveActivitySettings) = LiveActivities.update(context, new)
    RowSection(
        "Live-Aktivitäten",
        // Einrichtung in Home Assistant (input_text.heimdash_live_<id> mit JSON, Attribut heimdash_live, Event
        // heimdash_live_activity nur als Admin) steht in docs, nicht in der Oberfläche.
        footnote = "Laufendes aus Home Assistant, etwa die Heimfahrt. Die Müllabfuhr erscheint ab 16 Uhr am Vortag.",
    ) {
        val count = LiveActivities.fromHomeAssistant.size + LiveActivities.fromEvents.size
        ToggleRow(
            "Live-Aktivitäten", live.enabled, { update(live.copy(enabled = it)) }, icon = Sym.Live,
            value = if (!live.enabled) null else LiveActivities.eventChannelError ?: count.takeIf { it > 0 }?.let { "$it aus Home Assistant" },
            error = live.enabled && LiveActivities.eventChannelError != null,
        )
        if (live.enabled) {
            RowDivider()
            ToggleRow(
                "Müllabfuhr", live.waste, { update(live.copy(waste = it)) }, icon = Sym.Waste,
                value = LiveActivities.wasteError.takeIf { live.waste && HomeAssistant.configured },
                error = LiveActivities.wasteError != null,
            )
            if (live.waste) {
                val calendars = HomeAssistant.calendarEntities.ifEmpty { listOf(live.wasteCalendar to live.wasteCalendar) }
                    .let { list -> if (list.none { it.first == live.wasteCalendar }) listOf(live.wasteCalendar to live.wasteCalendar) + list else list }
                RowDivider()
                PickerRow(
                    "Müllkalender",
                    calendars.map { (id, name) -> if (name == id) id else name },
                    calendars.indexOfFirst { it.first == live.wasteCalendar }.coerceAtLeast(0),
                    onSelect = { update(live.copy(wasteCalendar = calendars[it].first)) },
                    icon = Sym.Calendar,
                )
            }
            RowDivider()
            ToggleRow("Vorschau ohne Home Assistant", live.preview, { update(live.copy(preview = it)) }, icon = Sym.LivePreview)
        }
    }
}

/** Weihnachten: Schnee, Schnee auf Kacheln, Besuch und Lichterkette auf Sperrbildschirm und Faces. */
@Composable
private fun ChristmasSection() {
    val context = LocalContext.current
    remember(context) { Seasonal.load(context.applicationContext) }
    val seasonal = Seasonal.settings
    fun update(new: SeasonalSettings) = Seasonal.update(context, new)
    val modes = ChristmasMode.entries
    val inSeason = isChristmasSeason(LocalDate.now())
    RowSection(
        "Weihnachten",
        footnote = "Auf dem Sperrbildschirm und den Faces, solange jemand da ist. Schnee auf den Kacheln rutscht beim Wischen " +
            "oder Antippen herunter. Ab und zu kommt Besuch vorbei.",
    ) {
        PickerRow(
            "Weihnachtsstimmung",
            modes.map { it.label },
            modes.indexOf(seasonal.christmas),
            onSelect = { update(seasonal.copy(christmas = modes[it])) },
            icon = Sym.Christmas,
        )
        if (seasonal.christmas != ChristmasMode.Off) {
            RowDivider()
            ToggleRow("Schneefall", seasonal.snow, { update(seasonal.copy(snow = it)) }, icon = Sym.Snow)
            RowDivider()
            ToggleRow("Schnee auf Kacheln", seasonal.snowOnTiles, { update(seasonal.copy(snowOnTiles = it)) }, icon = Sym.SnowTiles)
            RowDivider()
            ToggleRow("Besuch vom Weihnachtsmann", seasonal.visitors, { update(seasonal.copy(visitors = it)) }, icon = Sym.Visitors)
            RowDivider()
            ToggleRow("Lichterkette", seasonal.lights, { update(seasonal.copy(lights = it)) }, icon = Sym.Lights)
            RowDivider()
            ActionRow(
                "Besuch jetzt vorführen",
                value = if (seasonal.christmas == ChristmasMode.Season && !inSeason) "Erst ab dem 1. Advent" else null,
                icon = Sym.Visitors,
                onClick = { Seasonal.demo() },
            )
        }
    }
}
