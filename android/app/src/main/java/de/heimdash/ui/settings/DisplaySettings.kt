package de.heimdash.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.heimdash.data.AmbientLight
import de.heimdash.data.DisplayRest
import de.heimdash.data.DisplaySettings
import de.heimdash.identity.FaceIdentity

/** Anzeige: Ruhezustand, schwarzes Nacht-Fenster, Wecken per Bewegung und automatische Helligkeit. */
@Composable
internal fun DisplaySettingsPage() {
    val context = LocalContext.current
    val settings = DisplayRest.settings
    fun update(new: DisplaySettings) = DisplayRest.update(context, new)
    val camera = remember { FaceIdentity.of(context).cameraAllowed() }
    val sensor = remember { AmbientLight.hasSensor(context) }

    val dimChoices = DisplaySettings.DimChoices
    RowSection(
        "Ruhezustand",
        footnote = "Ohne Berührung und ohne Bewegung vor der Kamera dunkelt die Anzeige nach dieser Zeit gegen Einbrennen ab.",
    ) {
        PickerRow(
            "Abdunkeln nach",
            dimChoices.map { if (it == 0) "Nie" else if (it == 1) "1 Minute" else "$it Minuten" },
            dimChoices.indexOf(settings.dimAfterMin).coerceAtLeast(0),
            onSelect = { update(settings.copy(dimAfterMin = dimChoices[it])) },
        )
        RowDivider()
        ToggleRow(
            "Bei Bewegung aufwecken",
            settings.motionWake && camera,
            { update(settings.copy(motionWake = it)) },
            value = if (!camera) "Kamera nicht freigegeben" else null,
            error = !camera,
        )
    }

    val hours = (0 until 24).map { "%02d:00".format(it) }
    RowSection(
        "Nachts schwarz",
        footnote = "Im Zeitfenster wird die Anzeige statt abgedunkelt ganz schwarz. Der Bildschirm bleibt an: Eine Berührung " +
            "oder Bewegung vor der Kamera weckt ihn.",
    ) {
        ToggleRow("Zeitfenster", settings.nightBlack, { update(settings.copy(nightBlack = it)) })
        if (settings.nightBlack) {
            RowDivider()
            PickerRow("Von", hours, settings.nightFrom / 60, onSelect = { update(settings.copy(nightFrom = it * 60)) })
            RowDivider()
            PickerRow("Bis", hours, settings.nightUntil / 60, onSelect = { update(settings.copy(nightUntil = it * 60)) })
        }
    }

    RowSection(
        "Helligkeit",
        footnote = if (sensor) {
            "Misst das Umgebungslicht mit dem Lichtsensor des Tablets."
        } else {
            "Schätzt das Umgebungslicht über die Frontkamera aus Bildhelligkeit und Belichtung. Bilder werden nicht gespeichert."
        },
    ) {
        ToggleRow(
            "Automatische Helligkeit",
            settings.autoBrightness,
            { update(settings.copy(autoBrightness = it)) },
            value = AmbientLight.reading?.takeIf { settings.autoBrightness },
        )
    }
}
