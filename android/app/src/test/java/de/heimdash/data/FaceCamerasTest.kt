package de.heimdash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FaceCamerasTest {
    @Test
    fun automaticIsNotStored() {
        assertNull(encodeFaceCameras(null))
        assertNull(decodeFaceCameras(emptyList()))
        assertNull(decodeFaceCameras(listOf("devices=light.a")))
    }

    @Test
    fun noneSurvivesRoundTrip() {
        assertEquals(emptyList<String>(), decodeFaceCameras(listOf(encodeFaceCameras(emptyList())!!)))
    }

    @Test
    fun selectionSurvivesRoundTripInAnyPosition() {
        val field = encodeFaceCameras(listOf("camera.haustuer", "camera.garten"))!!
        assertEquals(listOf("camera.haustuer", "camera.garten"), decodeFaceCameras(listOf("devices=x", field)))
    }

    @Test
    fun tooManyCamerasAreCut() {
        val ids = (1..6).map { "camera.c$it" }
        assertEquals(ids.take(MaxFaceCameras), decodeFaceCameras(listOf(encodeFaceCameras(ids)!!)))
    }
}
