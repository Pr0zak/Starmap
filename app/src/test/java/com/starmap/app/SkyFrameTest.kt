package com.starmap.app

import com.starmap.app.astro.AstroMath
import com.starmap.app.astro.TleParser
import com.starmap.app.astro.Sgp4
import com.starmap.app.net.RateLimiter
import com.starmap.app.sky.SkyRender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class SkyFrameTest {

    @Test
    fun catalogueStarsLandWhereTheyAreToday() {
        // Meeus, Astronomical Algorithms, example 21.b: theta Persei, already corrected for
        // proper motion, carried from J2000 to 2028 November 13.19.
        val jd = 2_462_088.69
        val j2000 = AstroMath.equatorialToVec(41.054063, 49.227750)
        val ofDate = AstroMath.equatorialToVec(41.547214, 49.348483)
        val basis = AstroMath.enuBasis(123.0, 39.0)
        val viaCatalogue = AstroMath.toEnu(j2000, AstroMath.j2000Basis(basis, jd))
        val direct = AstroMath.toEnu(ofDate, basis)
        for (i in 0..2) assertEquals(direct[i], viaCatalogue[i], 1e-6)
        // And without the correction it is visibly off.
        val uncorrected = AstroMath.toEnu(j2000, basis)
        assertTrue((0..2).any { abs(uncorrected[it] - direct[it]) > 1e-3 })
    }

    @Test
    fun j2000BasisIsUnchangedAtJ2000() {
        val basis = AstroMath.enuBasis(200.0, -33.0)
        val same = AstroMath.j2000Basis(basis, 2_451_545.0)
        for (i in 0..2) assertEquals(basis.up[i], same.up[i], 1e-12)
    }

    @Test
    fun moonShadowCoversExactlyTheUnlitPart() {
        for (k in listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.95f, 1f)) {
            val p = SkyRender.moonShadowOutline(k, steps = 400)
            var twice = 0.0
            val n = p.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                twice += p[i * 2].toDouble() * p[j * 2 + 1] - p[j * 2].toDouble() * p[i * 2 + 1]
            }
            assertEquals("illuminated $k", (1.0 - k) * PI, abs(twice) / 2, 0.01)
        }
    }

    @Test
    fun moonShadowSitsOnTheSideAwayFromTheSun() {
        val p = SkyRender.moonShadowOutline(0.8f)
        for (i in p.indices step 2) assertTrue(p[i] > -1e-4f)
    }

    // The same ISS elements as CelesTrak served them in both formats on 2026-12-22.
    private val tle = """
        ISS (ZARYA)
        1 25544U 98067A   26355.96305320  .00003915  00000+0  76697-4 0  9995
        2 25544  51.6326  90.7088 0006854 153.8566 206.2770 15.49944934600860
    """.trimIndent()
    private val header = "OBJECT_NAME,OBJECT_ID,EPOCH,MEAN_MOTION,ECCENTRICITY,INCLINATION,RA_OF_ASC_NODE," +
        "ARG_OF_PERICENTER,MEAN_ANOMALY,EPHEMERIS_TYPE,CLASSIFICATION_TYPE,NORAD_CAT_ID,ELEMENT_SET_NO," +
        "REV_AT_EPOCH,BSTAR,MEAN_MOTION_DOT,MEAN_MOTION_DDOT"
    private val row = "ISS (ZARYA),1998-067A,2026-12-21T23:06:47.796480,15.49944934,.00068542,51.6326,90.7088," +
        "153.8566,206.2770,0,U,25544,999,60086,.76697021E-4,.3915E-4,0"

    @Test
    fun csvAndTwoLineElementsGiveTheSamePosition() {
        val a = TleParser.parse(tle).single()
        val b = TleParser.parse("$header\r\n$row\r\n").single()
        assertEquals("ISS (ZARYA)", b.name)
        assertEquals(a.jdEpoch, b.jdEpoch, 1e-7)
        val pa = Sgp4(a).positionTeme(90.0)!!
        val pb = Sgp4(b).positionTeme(90.0)!!
        val gap = sqrt((0..2).sumOf { (pa[it] - pb[it]) * (pa[it] - pb[it]) })
        assertTrue("positions differ by $gap km", gap < 1.0)
    }

    @Test
    fun csvKeepsSixDigitSatellitesAndSkipsBadRows() {
        val six = row.replace("ISS (ZARYA)", "\"STARLINK, NEW\"").replace(",25544,", ",101750,")
        val parsed = TleParser.parse("$header\n$six\nBROKEN,row\n")
        assertEquals(listOf("STARLINK, NEW"), parsed.map { it.name })
    }

    @Test
    fun rateLimiterHoldsTheNextCallUntilTheWindowMoves() {
        var now = 0L
        val limiter = RateLimiter(max = 2, windowMillis = 1_000L) { now }
        assertEquals(0L, limiter.tryTake())
        now = 400L
        assertEquals(0L, limiter.tryTake())
        assertEquals(600L, limiter.tryTake())
        now = 1_000L
        assertEquals(0L, limiter.tryTake())
        assertEquals(400L, limiter.tryTake())
    }
}
