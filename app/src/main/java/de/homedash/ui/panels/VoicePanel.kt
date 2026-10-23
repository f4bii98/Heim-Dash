package de.homedash.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.homedash.R
import de.homedash.ui.components.glass
import de.homedash.ui.theme.HdColors

/** Sprach-Overlay, von oben heruntergezogen. Platzhalter, bis die Sprachkette aus VOICE.md steht. */
@Composable
fun VoicePanel(modifier: Modifier = Modifier) {
    Row(
        modifier
            .widthIn(max = 560.dp)
            .glass(RoundedCornerShape(36.dp))
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF2FA8DE), Color(0xFF2DBE9A)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(18.dp))
        Column {
            Text("Sprachsteuerung", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("Kommt in einem der nächsten Schritte.", fontSize = 16.sp, color = HdColors.TextSecondary)
        }
    }
}
