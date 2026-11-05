package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplaySceneTest {
    private val defaults = DisplaySettings()
    private fun DisplaySettings.scene(phase: DisplayPhase, photos: Boolean = true, faces: Set<Long> = setOf(1, 2)) =
        sceneFor(phase, photos) { it in faces }

    @Test
    fun defaultsShowPhotoWhenIdleAndLastFaceWhenNear() {
        assertEquals(DisplayScene.Photo, defaults.scene(DisplayPhase.Sleep))
        assertEquals(DisplayScene.Photo, defaults.scene(DisplayPhase.Room))
        assertEquals(DisplayScene.LastFace, defaults.scene(DisplayPhase.Near))
        assertEquals(DisplayScene.LastFace, defaults.scene(DisplayPhase.Awake))
    }

    @Test
    fun photoWithoutPhotosFallsBackToLastFace() {
        assertEquals(DisplayScene.LastFace, defaults.scene(DisplayPhase.Room, photos = false))
    }

    @Test
    fun deletedFaceFallsBackToLastFace() {
        val s = defaults.copy(roomScene = DisplayScene.Face(7))
        assertEquals(DisplayScene.LastFace, s.scene(DisplayPhase.Room))
        assertEquals(DisplayScene.Face(2), defaults.copy(roomScene = DisplayScene.Face(2)).scene(DisplayPhase.Room))
    }

    @Test
    fun appsAreNeverShownDimmed() {
        val s = defaults.copy(sleepScene = DisplayScene.Apps, nearScene = DisplayScene.Apps)
        assertEquals(DisplayScene.LastFace, s.scene(DisplayPhase.Sleep))
        assertEquals(DisplayScene.Apps, s.scene(DisplayPhase.Near))
    }

    @Test
    fun scenesRoundTripThroughText() {
        listOf(DisplayScene.Photo, DisplayScene.LastFace, DisplayScene.Apps, DisplayScene.Face(42)).forEach {
            assertEquals(it, DisplayScene.decode(it.encode()))
        }
        assertNull(DisplayScene.decode("face:x"))
        assertNull(DisplayScene.decode("unbekannt"))
        assertNull(DisplayScene.decode(null))
    }
}
