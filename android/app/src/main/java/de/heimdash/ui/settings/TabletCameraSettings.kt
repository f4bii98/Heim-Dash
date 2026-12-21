package de.heimdash.ui.settings

import de.heimdash.tr
import de.heimdash.R
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import de.heimdash.data.TabletCamera
import de.heimdash.data.TabletLens
import de.heimdash.ui.theme.HdColors
import kotlinx.coroutines.delay

/** Front- und Rückkamera für Home Assistant freigeben (siehe [TabletCamera]). */
@Composable
internal fun TabletCameraSettings() {
    var renewing by remember { mutableStateOf(false) }
    LaunchedEffect(TabletCamera.serving) {
        while (TabletCamera.serving) {
            TabletCamera.refreshAddress()
            delay(10_000)
        }
    }

    RowSection(
        tr(R.string.tcam_title),
        footnote = tr(R.string.tcam_note1) +
            tr(R.string.tcam_note2),
    ) {
        ToggleRow(
            tr(R.string.tcam_share), TabletCamera.enabled, onChange = TabletCamera::updateEnabled,
            value = when {
                !TabletCamera.enabled -> null
                TabletCamera.activeLens != null -> "${TabletCamera.activeLens?.label} an"
                TabletCamera.address != null -> TabletCamera.address
                TabletCamera.serving -> tr(R.string.photo_no_wifi)
                else -> tr(R.string.photo_starting)
            },
            icon = Sym.Videocam,
        )
        TabletCamera.lastAccess?.takeIf { TabletCamera.enabled }?.let {
            RowDivider()
            ValueRow(tr(R.string.tcam_last_fetched), it, icon = Sym.PhotoCamera)
        }
        if (TabletCamera.enabled && TabletCamera.address != null) {
            RowDivider()
            InputRow {
                Text(tr(R.string.tcam_addresses), fontSize = 15.sp, color = HdColors.TextSecondary)
                SelectionContainer {
                    androidx.compose.foundation.layout.Column {
                        TabletLens.entries.forEach { lens ->
                            Text("${lens.label}: ${TabletCamera.streamUrl(lens)}", fontSize = 14.sp)
                            Text(tr(R.string.tcam_still, TabletCamera.snapshotUrl(lens)), fontSize = 14.sp, color = HdColors.TextSecondary)
                        }
                    }
                }
            }
            RowDivider()
            ActionRow(tr(R.string.photo_new_key), icon = Sym.Key, onClick = { renewing = true })
        }
    }

    SettingsDialog(
        visible = renewing,
        title = tr(R.string.photo_new_key_q),
        text = tr(R.string.tcam_new_key_text),
        confirmLabel = tr(R.string.photo_generate),
        destructive = true,
        onConfirm = { TabletCamera.renewKey(); renewing = false },
        onDismiss = { renewing = false },
    )
}
