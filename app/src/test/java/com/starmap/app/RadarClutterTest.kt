package com.starmap.app

import com.starmap.app.aircraft.Metar
import com.starmap.app.landmark.LandmarkManager
import com.starmap.app.sky.LabelPlacer
import com.starmap.app.sky.LandmarkEnu
import com.starmap.app.sky.RadarMath
import com.starmap.app.ui.RadarAirports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarClutterTest {

    @Test
    fun labelMovesToAnotherSideBeforeGivingUp() {
        val p = LabelPlacer()
        val sides = (1..4).map {
            assertTrue(p.placeBeside(100f, 100f, 40f, 10f, 5f, 500f))
            p.placedX to p.placedY
        }
        assertEquals(4, sides.toSet().size)
        assertFalse(p.placeBeside(100f, 100f, 40f, 10f, 5f, 500f))
    }

    @Test
    fun labelNearTheRightEdgeGoesToTheLeft() {
        val p = LabelPlacer()
        assertTrue(p.placeBeside(190f, 100f, 40f, 10f, 5f, maxRight = 200f))
        assertEquals(145f, p.placedX, 0.01f)
    }

    @Test
    fun zoomButtonsStepThroughTheScaleAndStopAtTheEnds() {
        assertEquals(30f, RadarMath.nextRange(40f, zoomIn = true))
        assertEquals(50f, RadarMath.nextRange(40f, zoomIn = false))
        // From an in-between range left by a pinch.
        assertEquals(40f, RadarMath.nextRange(43.7f, zoomIn = true))
        assertNull(RadarMath.nextRange(5f, zoomIn = true))
        assertNull(RadarMath.nextRange(150f, zoomIn = false))
    }

    @Test
    fun planesStaySolidUntilStaleThenFade() {
        assertEquals(1f, RadarMath.freshness(12_000), 0f)
        assertEquals(1f, RadarMath.freshness(RadarMath.STALE_AFTER_MILLIS), 0f)
        assertTrue(RadarMath.freshness(60_000) in 0.5f..0.7f)
        assertEquals(0.25f, RadarMath.freshness(600_000), 0f)
    }

    private fun runway(lat: Double, lon: Double, meters: Double) =
        LandmarkManager.Runway("", lat, lon, lat + meters / 111_195.0, lon)

    @Test
    fun smallFieldsAppearOnlyWhenZoomedIn() {
        val runways = listOf(runway(39.1, -94.6, 3_000.0), runway(38.9, -94.5, 1_200.0), runway(39.0, -94.9, 500.0))
        val strip = LandmarkEnu("Grass strip", "airport", floatArrayOf(-1f, 0f, 0f), 17.3f)
        val town = LandmarkEnu("Town", "city", floatArrayOf(0f, 1f, 0f), 5f)
        fun at(range: Float) = RadarAirports.of(39.0, -94.7, runways, emptyList(), listOf(strip, town), range)
        assertEquals(1, at(40f).runways.size)
        assertEquals(2, at(25f).runways.size)
        assertEquals(3, at(10f).runways.size)
        assertTrue(at(40f).hides(strip))
        assertFalse(at(10f).hides(strip))
        assertFalse(at(40f).hides(town))
    }

    @Test
    fun crowdedWindStationsKeepTheBiggerAirport() {
        fun station(id: String, lat: Double) = Metar.Station(id, id, lat, -94.7, 180, 10, null)
        val metars = listOf(station("SMALL", 39.0), station("BIG", 39.05), station("FAR", 39.5))
        val runways = listOf(runway(39.05, -94.7, 3_000.0))
        val shown = RadarAirports.of(39.0, -94.7, runways, metars, emptyList(), 40f).stations.map { it.item.icao }
        assertEquals(setOf("BIG", "FAR"), shown.toSet())
    }
}
