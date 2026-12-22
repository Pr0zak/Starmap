package com.starmap.app

import com.starmap.app.update.ReportPrivacy.removeLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReportPrivacyTest {
    // Made-up coordinates.
    @Test
    fun removesCoordinatesLoggedByOlderVersions() {
        listOf(
            "Landmarks loop: fix=12.3456,-65.4321 gps range=40km — fetching",
            "Landmarks: fetch lat=12.3456 lon=-65.4321 r=40000m",
            // A phone set to a language with decimal commas.
            "Landmarks loop: fix=12,3456,-65,4321 gps range=40km — fetching",
            "Landmarks: fetch lat=12,3456 lon=-65,4321 r=40000m",
            "FileNotFoundException: https://example.org/v2/lat/12.3456/lon/-65.4321/dist/40",
            "https://example.org/?latitude=12.3&longitude=-65.4",
            "bbox=11.985,-65.800,12.705,-65.063",
        ).forEach { line ->
            val out = removeLocation(line)
            listOf("12.3", "12,3", "3456", "65.4", "65,4", "4321", "11.9", "12.7", "65.8", "65.0", "985", "705").forEach {
                assertFalse("$it left in: $out", it in out)
            }
        }
    }

    @Test
    fun keepsWhatIsNeededToFindAProblem() {
        val text = """
            Starmap 2.6.0 (build 65)
            Time: 2026-12-22T14:03:11Z
            12-22 08:03:11  Landmarks: overpass-api.de -> 200, 18234B, raw=80 parsed=77
            failed to connect to /192.168.100.200 (port 443) after 10000ms
            at com.starmap.app.sky.SkyBuilder.build(SkyModel.kt:412)
        """.trimIndent()
        assertEquals(text, removeLocation(text))
    }
}
