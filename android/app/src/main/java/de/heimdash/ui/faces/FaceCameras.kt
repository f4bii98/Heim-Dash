package de.heimdash.ui.faces

import androidx.compose.ui.res.stringResource
import de.heimdash.R
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import de.heimdash.data.MaxFaceCameras
import de.heimdash.ui.cameras.cameraList
import de.heimdash.ui.theme.HdColors

/**
 * Abschnitt „Kameras“ im Anpassen-Editor des Home-Faces: automatisch (die erste Kamera), keine oder
 * eine eigene Auswahl. Antippen nimmt eine Kamera dazu oder heraus; die Reihenfolge ist die der Kacheln.
 */
@Composable
internal fun FaceCameraPicker(selected: List<String>?, onChange: (List<String>?) -> Unit) {
    val cameras = cameraList()
    Text(
        if (cameras.isEmpty()) stringResource(R.string.face_no_cameras) else stringResource(R.string.face_up_to_cameras, MaxFaceCameras),
        fontSize = 15.sp, color = HdColors.TextSecondary,
    )
    OptionPill(stringResource(R.string.face_automatic), selected == null) { onChange(null) }
    OptionPill(stringResource(R.string.face_none), selected?.isEmpty() == true) { onChange(emptyList()) }
    cameras.forEach { cam ->
        val chosen = selected.orEmpty()
        OptionPill(cam.name, cam.id in chosen) {
            onChange(
                when {
                    cam.id in chosen -> chosen - cam.id
                    chosen.size < MaxFaceCameras -> chosen + cam.id
                    else -> chosen
                },
            )
        }
    }
}
