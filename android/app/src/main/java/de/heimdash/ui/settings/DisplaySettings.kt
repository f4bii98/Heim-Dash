package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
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
import de.heimdash.data.OccasionMode
import de.heimdash.data.WasteReminderDay
import de.heimdash.data.WasteReminderSettings
import de.heimdash.data.WasteReminders
import de.heimdash.data.Seasonal
import de.heimdash.data.SeasonalSettings
import de.heimdash.data.SeasonalOccasion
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

    WasteReminderSection()

    val dimChoices = DisplaySettings.DimChoices
    RowSection(
        tr(R.string.set_sleep),
        footnote = tr(R.string.set_sleep_note),
    ) {
        PickerRow(
            tr(R.string.set_dim_after),
            dimChoices.map { if (it == 0) tr(R.string.cmn_never) else if (it == 1) tr(R.string.set_one_minute) else tr(R.string.set_n_minutes, it) },
            dimChoices.indexOf(settings.dimAfterMin).coerceAtLeast(0),
            onSelect = { update(settings.copy(dimAfterMin = dimChoices[it])) },
            icon = Sym.Dim,
        )
        RowDivider()
        ToggleRow(
            tr(R.string.set_wake_on_motion),
            settings.motionWake && camera,
            { update(settings.copy(motionWake = it)) },
            // Zeigt live, was die Kamera an Nähe erkennt, zum Ausprobieren der Abstände.
            value = if (!camera) tr(R.string.set_camera_not_allowed) else Proximity.state.label.takeIf { settings.motionWake },
            error = !camera,
            icon = Sym.Motion,
        )
    }

    // Was in welchem Zustand zu sehen ist. Die Faces stammen aus derselben Liste wie auf dem Startbildschirm.
    val faces = remember { FaceStore(context).faces.toList() }
    val faceScenes = faces.map { f ->
        val same = faces.filter { it.kind == f.kind }
        val label = if (same.size > 1) "${f.kind.label} ${same.indexOf(f) + 1}" else f.kind.label
        DisplayScene.Face(f.id) to tr(R.string.set_face_scene, label)
    }
    val photos = AmbientPhotos.isNotEmpty()
    fun choices(apps: Boolean) = buildList {
        add(DisplayScene.Photo to if (photos) tr(R.string.set_photo_clock) else tr(R.string.set_photo_clock_none))
        add(DisplayScene.LastFace to tr(R.string.set_last_face))
        if (apps) add(DisplayScene.Apps to tr(R.string.set_app_overview))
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
        tr(R.string.set_proximity_display),
        footnote = tr(R.string.set_proximity_note),
    ) {
        SceneRow(tr(R.string.set_scene_dimmed), settings.sleepScene, apps = false, icon = Sym.Sleep) { update(settings.copy(sleepScene = it)) }
        RowDivider()
        SceneRow(tr(R.string.set_scene_room_motion), settings.roomScene, apps = true, icon = Sym.Room2) { update(settings.copy(roomScene = it)) }
        RowDivider()
        SceneRow(tr(R.string.set_scene_near), settings.nearScene, apps = true, icon = Sym.Near) { update(settings.copy(nearScene = it)) }
    }

    SeasonalSection()

    val hours = (0 until 24).map { "%02d:00".format(it) }
    RowSection(
        tr(R.string.set_night_black),
        footnote = tr(R.string.set_night_black_note),
    ) {
        ToggleRow(tr(R.string.set_time_window), settings.nightBlack, { update(settings.copy(nightBlack = it)) }, icon = Sym.Night)
        if (settings.nightBlack) {
            RowDivider()
            PickerRow(tr(R.string.set_from), hours, settings.nightFrom / 60, onSelect = { update(settings.copy(nightFrom = it * 60)) }, icon = Sym.From)
            RowDivider()
            PickerRow(tr(R.string.set_until), hours, settings.nightUntil / 60, onSelect = { update(settings.copy(nightUntil = it * 60)) }, icon = Sym.From)
        }
    }

    RowSection(
        tr(R.string.set_brightness),
        footnote = tr(R.string.set_brightness_note) +
            if (sensor) "" else tr(R.string.set_brightness_sensor_note),
    ) {
        ToggleRow(
            tr(R.string.set_auto_brightness),
            settings.autoBrightness,
            {
                AmbientLight.resetUser()
                update(settings.copy(autoBrightness = it))
            },
            value = AmbientLight.reading?.takeIf { settings.autoBrightness },
            icon = Sym.Brightness,
        )
    }
}

/**
 * Live-Aktivitäten: generell an oder aus und Müllabfuhr aus einem Kalender von Home Assistant (die Vorschau ohne
 * Home Assistant steht unter Entwickler). Eigene Aktivitäten entstehen in Home Assistant über das Attribut `heimdash_live: true`.
 */
@Composable
private fun LiveActivitySection() {
    val context = LocalContext.current
    remember(context) { LiveActivities.load(context.applicationContext) }
    val live = LiveActivities.settings
    fun update(new: LiveActivitySettings) = LiveActivities.update(context, new)
    RowSection(
        tr(R.string.set_live_activities),
        // Einrichtung in Home Assistant (input_text.heimdash_live_<id> mit JSON, Attribut heimdash_live, Event
        // heimdash_live_activity nur als Admin) steht in docs, nicht in der Oberfläche.
        footnote = tr(R.string.set_live_note),
    ) {
        val count = LiveActivities.fromHomeAssistant.size + LiveActivities.fromEvents.size
        ToggleRow(
            tr(R.string.set_live_activities), live.enabled, { update(live.copy(enabled = it)) }, icon = Sym.Live,
            value = if (!live.enabled) null else LiveActivities.eventChannelError ?: count.takeIf { it > 0 }?.let { tr(R.string.set_n_from_ha, it) },
            error = live.enabled && LiveActivities.eventChannelError != null,
        )
        if (live.enabled) {
            RowDivider()
            ToggleRow(
                tr(R.string.set_waste_collection), live.waste, { update(live.copy(waste = it)) }, icon = Sym.Waste,
                value = LiveActivities.wasteError.takeIf { live.waste && HomeAssistant.configured },
                error = LiveActivities.wasteError != null,
            )
            if (live.waste) {
                val calendars = HomeAssistant.calendarEntities.ifEmpty { listOf(live.wasteCalendar to live.wasteCalendar) }
                    .let { list -> if (list.none { it.first == live.wasteCalendar }) listOf(live.wasteCalendar to live.wasteCalendar) + list else list }
                RowDivider()
                PickerRow(
                    tr(R.string.set_waste_calendar),
                    calendars.map { (id, name) -> if (name == id) id else name },
                    calendars.indexOfFirst { it.first == live.wasteCalendar }.coerceAtLeast(0),
                    onSelect = { update(live.copy(wasteCalendar = calendars[it].first)) },
                    icon = Sym.Calendar,
                )
            }
        }
    }
}

/** Symbol eines Anlasses in den Einstellungen. */
private fun occasionIcon(occasion: SeasonalOccasion) = when (occasion) {
    SeasonalOccasion.Christmas -> Sym.Christmas
}

/**
 * Saisonale Effekte: Hauptschalter, darunter je Anlass, wann er zu sehen ist, und danach die Einzeloptionen der
 * eingeschalteten Anlässe (bisher nur Weihnachten).
 */
@Composable
private fun SeasonalSection() {
    val context = LocalContext.current
    remember(context) { Seasonal.load(context.applicationContext) }
    val seasonal = Seasonal.settings
    fun update(new: SeasonalSettings) = Seasonal.update(context, new)
    val modes = OccasionMode.entries
    RowSection(
        tr(R.string.set_seasonal),
        footnote = tr(R.string.set_seasonal_note),
    ) {
        ToggleRow(tr(R.string.set_seasonal), seasonal.enabled, { update(seasonal.copy(enabled = it)) }, icon = Sym.Seasonal)
        if (seasonal.enabled) {
            for (occasion in SeasonalOccasion.entries) {
                RowDivider()
                PickerRow(
                    occasion.label,
                    modes.map { occasion.modeLabel(it) },
                    modes.indexOf(seasonal.mode(occasion)),
                    onSelect = { update(seasonal.withMode(occasion, modes[it])) },
                    icon = occasionIcon(occasion),
                )
            }
        }
    }
    if (seasonal.enabled && seasonal.mode(SeasonalOccasion.Christmas) != OccasionMode.Off) ChristmasSection(seasonal, ::update)
}

/** Weihnachten: Schnee, Schnee auf Kacheln, Besuch, Lichterkette und Adventskerzen auf Sperrbildschirm und Faces. */
@Composable
private fun ChristmasSection(seasonal: SeasonalSettings, update: (SeasonalSettings) -> Unit) {
    RowSection(
        tr(R.string.set_christmas),
        footnote = tr(R.string.set_christmas_note1) +
            tr(R.string.set_christmas_note2),
    ) {
        ToggleRow(tr(R.string.set_snowfall), seasonal.snow, { update(seasonal.copy(snow = it)) }, icon = Sym.Snow)
        RowDivider()
        ToggleRow(tr(R.string.set_snow_tiles), seasonal.snowOnTiles, { update(seasonal.copy(snowOnTiles = it)) }, icon = Sym.SnowTiles)
        RowDivider()
        ToggleRow(tr(R.string.set_santa_visit), seasonal.visitors, { update(seasonal.copy(visitors = it)) }, icon = Sym.Visitors)
        RowDivider()
        ToggleRow(tr(R.string.set_string_lights), seasonal.lights, { update(seasonal.copy(lights = it)) }, icon = Sym.Lights)
        RowDivider()
        ToggleRow(tr(R.string.set_advent_candles), seasonal.advent, { update(seasonal.copy(advent = it)) }, icon = Sym.Advent)
    }
}

/** Müll-Erinnerung: am Vorabend (oder Abholtag) ab einer Uhrzeit, wenn jemand da ist, per Stimme. */
@Composable
private fun WasteReminderSection() {
    val context = LocalContext.current
    remember(context) { WasteReminders.load(context.applicationContext) }
    val s = WasteReminders.settings
    fun update(new: WasteReminderSettings) = WasteReminders.update(new)
    val days = WasteReminderDay.entries
    val from = WasteReminderSettings.FromChoices
    val until = WasteReminderSettings.UntilChoices
    val intervals = WasteReminderSettings.IntervalChoices
    RowSection(
        tr(R.string.set_waste_reminder),
        footnote = tr(R.string.set_waste_reminder_note1) +
            tr(R.string.set_waste_reminder_note2),
    ) {
        ToggleRow(tr(R.string.set_remind_take_out), s.enabled, { update(s.copy(enabled = it)) }, icon = Sym.Waste)
        if (s.enabled) {
            RowDivider()
            PickerRow(tr(R.string.set_remind), days.map { it.label }, days.indexOf(s.day), onSelect = { update(s.copy(day = days[it])) }, icon = Sym.Calendar)
            RowDivider()
            PickerRow(
                tr(R.string.set_from_short), from.map { "%02d:00".format(it) }, from.indexOf(s.fromHour).coerceAtLeast(0),
                onSelect = { update(s.copy(fromHour = from[it])) }, icon = Sym.From,
            )
            RowDivider()
            PickerRow(
                tr(R.string.set_until), until.map { "%02d:00".format(it) }, until.indexOf(s.untilHour).coerceAtLeast(0),
                onSelect = { update(s.copy(untilHour = until[it])) }, icon = Sym.From,
            )
            RowDivider()
            PickerRow(
                tr(R.string.set_at_most_every), intervals.map { if (it % 60 == 0) (if (it == 60) tr(R.string.set_one_hour) else tr(R.string.set_n_hours, it / 60)) else tr(R.string.set_n_minutes, it) },
                intervals.indexOf(s.intervalMin).coerceAtLeast(0),
                onSelect = { update(s.copy(intervalMin = intervals[it])) }, icon = Sym.Interval,
            )
            RowDivider()
            ToggleRow(tr(R.string.set_speech_output), s.speak, { update(s.copy(speak = it)) }, icon = Sym.Preview)
            RowDivider()
            ActionRow(tr(R.string.set_try_now), icon = Sym.Test, onClick = { WasteReminders.test() })
        }
    }
}
