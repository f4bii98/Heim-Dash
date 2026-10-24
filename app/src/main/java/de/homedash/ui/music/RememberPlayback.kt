package de.homedash.ui.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.homedash.data.Playback

@Composable
fun rememberDevicePlayback(): Playback {
    val context = LocalContext.current.applicationContext
    val playback = remember { Playback(context) }
    LifecycleResumeEffect(playback) {
        playback.start()
        onPauseOrDispose { playback.stop() }
    }
    return playback
}
