package de.homedash

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import de.homedash.data.*
import kotlinx.coroutines.*
import org.json.JSONObject

/** Runs only against the local test server. Restores the emulator's original HA credentials. */
class MusicIntegrationTest : Instrumentation() {
    private lateinit var arguments: Bundle
    override fun onCreate(arguments: Bundle?) { this.arguments = arguments ?: Bundle(); start() }
    override fun onStart() {
        val result = Bundle()
        var activity: Activity? = null
        try {
            val url = arguments.getString("server") ?: error("Pass -e server http://127.0.0.1:<port> for the local simulator")
            check(url.startsWith("http://127.0.0.1:")) { "This test only accepts a local simulator" }
            val context = targetContext.applicationContext
            runBlocking {
                val old = withContext(Dispatchers.Main) { HomeAssistant.init(context); HomeAssistant.credentials }
                check(!TabletAudio.enabled) { "Stop existing tablet playback before running this test" }
                val prefs = context.getSharedPreferences("tablet_audio", 0)
                val receiverWasEnabled = prefs.getBoolean("enabled", false)
                try {
                    activity = startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    withContext(Dispatchers.Main) {
                        check(HomeAssistant.connectWith(HaCredentials(url, "local-test")) == null)
                    }
                    await { HomeAssistant.status == HaStatus.Connected && HaMusic.youtubePlayers.any { it.id == ENTITY } }
                    withContext(Dispatchers.Main) {
                        val root = HaMusic.browse(ENTITY)
                        check(root.children.single().expandable)
                        val album = HaMusic.browse(ENTITY, root.children.single())
                        check(album.children.single().playable)
                        val search = HaMusic.search(ENTITY, "Testmusik", "songs")
                        check(search.children.single().title == "Testmusik")
                        check(runCatching { HaMusic.search(ENTITY, "fail", "songs") }.isFailure)
                        TabletAudio.start()
                    }
                    await { TabletAudio.connected }
                    withContext(Dispatchers.Main) {
                        HaMusic.action(ENTITY, "select_source", JSONObject().put("source", "Test Tablet"))
                        HaMusic.play(ENTITY, MusicNode("test-track", "track", "Testmusik", null, true, false, emptyList()))
                    }
                    await { TabletAudio.service?.snapshot()?.optString("state") == "playing" }
                    withContext(Dispatchers.Main) { HaMusic.action(ENTITY, "media_pause") }
                    await { TabletAudio.service?.snapshot()?.optString("state") == "paused" }
                    withContext(Dispatchers.Main) { HaMusic.action(ENTITY, "media_seek", JSONObject().put("seek_position", 1.0)) }
                    await { (TabletAudio.service?.snapshot()?.optDouble("position") ?: 0.0) >= 0.8 }
                    withContext(Dispatchers.Main) { HaMusic.action(ENTITY, "media_play") }
                    await { TabletAudio.service?.snapshot()?.optString("state") == "playing" }
                    // Let the first track end. The simulator advances only after receiving idle from the tablet.
                    await { TabletAudio.service?.snapshot()?.optString("title") == "Testmusik 2" }
                    await { TabletAudio.service?.snapshot()?.optString("state") == "playing" }
                    withContext(Dispatchers.Main) { HaMusic.action(ENTITY, "volume_set", JSONObject().put("volume_level", 0.3)) }
                    await { kotlin.math.abs((TabletAudio.service?.snapshot()?.optDouble("volume") ?: 0.0) - 0.3) < 0.02 }
                    withContext(Dispatchers.Main) { HaMusic.action(ENTITY, "media_stop") }
                    await { TabletAudio.service?.snapshot()?.optString("state") == "idle" }
                    result.putString("stream", "PASS: library, search, service errors, tablet pairing, real MP3 decoding, pause/resume, seek, track-end feedback and auto-advance, volume, stop\n")
                } finally {
                    withContext(Dispatchers.Main) {
                        TabletAudio.stop()
                        val store = HaCredentialStore(context)
                        if (old != null) store.save(old) else store.clear()
                        HomeAssistant.reloadSavedCredentials()
                        prefs.edit().putBoolean("enabled", receiverWasEnabled).apply()
                    }
                }
            }
            finish(Activity.RESULT_OK, result)
        } catch (t: Throwable) {
            result.putString("stream", "FAIL: ${t.javaClass.simpleName}: ${t.message}\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }
    private suspend fun await(predicate: () -> Boolean) {
        withTimeout(45000) { while (!withContext(Dispatchers.Main) { predicate() }) delay(200) }
    }
    private companion object { const val ENTITY = "media_player.test_youtube" }
}
