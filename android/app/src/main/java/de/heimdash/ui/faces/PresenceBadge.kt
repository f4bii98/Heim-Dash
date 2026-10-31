package de.heimdash.ui.faces

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heimdash.data.Profile
import de.heimdash.ui.launcher.ProfileAvatar

/**
 * Kleines rundes Profilbild ganz oben rechts in der Ecke der Faces, rechts neben der Uhrzeit, solange die Kamera
 * [profile] vor dem Tablet erkennt.
 * Neu erkannt ploppt es mit einer Feder auf, wie eine Benachrichtigung bei Apple; beim Gehen verblasst es ruhig.
 */
@Composable
fun BoxScope.PresenceBadge(profile: Profile?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = profile,
        contentKey = { it?.id },
        transitionSpec = {
            (
                scaleIn(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.3f) +
                    fadeIn(tween(220))
                ) togetherWith (scaleOut(tween(260), targetScale = 0.85f) + fadeOut(tween(260)))
        },
        contentAlignment = Alignment.Center,
        label = "presence",
        modifier = modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 16.dp, end = 16.dp),
    ) { shown ->
        if (shown != null) ProfileAvatar(shown, size = 38.dp) else Box(Modifier)
    }
}
