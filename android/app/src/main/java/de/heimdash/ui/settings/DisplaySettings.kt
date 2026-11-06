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
        footnote = "Wird das Tablet nicht benutzt, dunkelt die Anzeige ab. Das schützt vor Einbrennen.",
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
        footnote = "Die Frontkamera erkennt, ob jemand im Raum oder direkt vor dem Tablet ist. Eine offene App bleibt offen. " +
            "Fotos fürs „Foto mit Uhr“ schickt man unter Einstellungen → Fotos senden vom Handy (Ziel „Sperrbildschirm“).",
    ) {
        SceneRow("Abgedunkelt", settings.sleepScene, apps = false, icon = Sym.Sleep) { update(settings.copy(sleepScene = it)) }
        RowDivider()
        SceneRow("Bewegung im Raum", settings.roomScene, apps = true, icon = Sym.Room2) { update(settings.copy(roomScene = it)) }
        RowDivider()
        SceneRow("Nah dran", settings.nearScene, apps = true, icon = Sym.Near) { update(settings.copy(nearScene = it)) }
    }

    val hours = (0 until 24).map { "%02d:00".format(it) }
    RowSection(
        "Nachts schwarz",
        footnote = "In dieser Zeit wird die Anzeige ganz schwarz statt nur dunkel. Berührung oder Bewegung weckt sie.",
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
        footnote = if (sensor) null else "Ohne Lichtsensor schätzt HeimDash das Umgebungslicht über die Frontkamera. Bilder werden nicht gespeichert.",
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
        footnote = "Laufende Dinge aus Home Assistant, etwa die Heimfahrt: im Ruhezustand als Karte unten, sonst als Pille oben. " +
            "Am einfachsten über ein input_text.heimdash_live_<id> in Home Assistant, dessen Wert ein JSON-Objekt ist. " +
            "Entitäten mit dem Attribut heimdash_live: true erscheinen ebenfalls automatisch. Das Event heimdash_live_activity " +
            "funktioniert nur, wenn das Tablet als Administrator angemeldet ist. " +
            "Die Müllabfuhr ist ab 16 Uhr am Vortag bis 10 Uhr am Abholtag zu sehen.",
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
