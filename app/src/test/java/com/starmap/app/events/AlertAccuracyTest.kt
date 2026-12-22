package com.starmap.app.events

import com.starmap.app.astro.Asteroids
import com.starmap.app.astro.Comets
import com.starmap.app.astro.ConstellationCatalog
import com.starmap.app.astro.Messier
import com.starmap.app.astro.MeteorShowers
import com.starmap.app.astro.StarCatalog
import com.starmap.app.sky.SearchIndex
import com.starmap.app.sky.SearchTarget
import java.io.File
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Alerts must be right about whether, when and where the thing can be seen. */
class AlertAccuracyTest {
    private val calc = SkyEventCalculator()
    private val allOn = AlertPrefs(enabled = true, types = AlertType.entries.associateWith { true })
    private val newYork = Observer(40.71, -74.01, 10.0, ZoneId.of("America/New_York"), 0L)
    private val kansasCity = Observer(39.1, -94.6, 300.0, ZoneId.of("America/Chicago"), 0L)
    private val london = Observer(51.5, 0.0, 10.0, ZoneId.of("Europe/London"), 0L)
    private val kolkata = Observer(22.57, 88.36, 10.0, ZoneId.of("Asia/Kolkata"), 0L)

    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    // Total lunar eclipse of 2026-03-03, deepest at 11:33 UT, in the umbra 09:50 to 13:17 UT.
    private fun marchEclipse(obs: Observer) =
        calc.events(obs, ms("2026-03-01T00:00:00Z"), ms("2026-03-05T00:00:00Z"), allOn)
            .single { it.kind == SkyEventKind.LunarEclipse }

    @Test
    fun anEclipseSeenOnlyBeforeMoonsetIsStillVisible() {
        val e = marchEclipse(newYork)
        assertTrue(e.visibleHere)
        assertTrue(e.body, e.body.contains("until the Moon sets around"))
        assertTrue(e.windowEndMillis < e.peakMillis)
        assertTrue(e.deliverAtMillis <= e.windowStartMillis)
    }

    @Test
    fun anEclipseAlreadyUnderWayAtMoonriseIsVisible() {
        val e = marchEclipse(kolkata)
        assertTrue(e.visibleHere)
        assertTrue(e.body, e.body.contains("The Moon rises around"))
        assertTrue(e.windowStartMillis > e.peakMillis)
        assertTrue(e.validUntilMillis >= e.windowStartMillis)
    }

    @Test
    fun anEclipseUpAtItsDeepestReadsAsBefore() {
        val e = marchEclipse(kansasCity)
        assertTrue(e.isVisibleEclipse)
        assertEquals(95, e.priority)
        assertTrue(e.body, e.body.contains("turns a deep red"))
    }

    @Test
    fun anUnseenEclipseRespectsQuietHours() {
        val e = marchEclipse(london)
        assertFalse(e.visibleHere)
        assertTrue(e.body, e.body.contains("below your horizon the whole time"))
        assertTrue(e.priority < 30)
        // Quiet all morning, with the evening before already gone: nowhere to put it.
        val prefs = allOn.copy(quietEnabled = true, quietStartHour = 23, quietEndHour = 7, quietAllowEclipses = true)
        val now = ms("2026-03-03T06:00:00Z")
        fun planned(event: SkyEvent) =
            AlertPlanner.plan(listOf(event), prefs, london.zone, now, emptySet()).size
        assertEquals(0, planned(e))
        assertEquals(1, planned(e.copy(visibleHere = true)))
    }

    @Test
    fun aMeteorAlertNamesTheNightFromWhenItIsRead() {
        val from = ms("2026-08-05T00:00:00Z")
        val to = ms("2026-08-20T00:00:00Z")
        fun perseids(lead: Int, now: Long) =
            calc.events(newYork, from, to, allOn.copy(leadDays = lead), nowMillis = now)
                .single { it.subject == "Perseids" }
        val dusk = perseids(0, from).windowStartMillis
        val hour = 3_600_000L
        assertTrue(perseids(2, from).title.endsWith("in 2 nights"))
        assertTrue(perseids(2, dusk - 26 * hour).title.endsWith("tomorrow night"))
        assertTrue(perseids(2, dusk - 12 * hour).title.endsWith("tonight")) // that morning
        assertTrue(perseids(2, dusk + 5 * hour).title.endsWith("tonight")) // after midnight
    }

    @Test
    fun aMorningPlanetIsDescribedBeforeSunrise() {
        val bodies = calc.events(newYork, ms("2026-01-01T00:00:00Z"), ms("2027-12-31T00:00:00Z"), allOn)
            .filter { it.kind == SkyEventKind.GreatestElongation }
            .map { it.title + it.body }
        assertTrue(bodies.any { it.contains("before sunrise") })
        assertTrue(bodies.none { it.contains("after sunrise") })
        for (b in bodies) if (b.contains("before sunrise")) assertTrue(b, b.contains("morning sky"))
    }

    @Test
    fun everyShowerCanBeFoundWithoutHidingItsConstellation() {
        fun asset(name: String) = File("src/main/assets/$name").inputStream()
        val index = SearchIndex()
        index.build(
            asset("stars.json").use { StarCatalog.parse(it) },
            asset("constellations.json").use { ConstellationCatalog.parse(it) },
            asset("asteroids.json").use { Asteroids.parse(it) },
            asset("comets.json").use { Comets.parse(it) },
            asset("messier.json").use { Messier.parse(it) },
        )
        for (s in MeteorShowers.all) {
            assertEquals(SearchTarget.ShowerT(s.name), index.search(s.name).first().target)
        }
        for ((typed, name) in listOf("leo" to "Leo", "pers" to "Perseus", "ori" to "Orion", "gem" to "Gemini", "lyr" to "Lyra")) {
            assertFalse("'$typed' should not lead with a shower", index.search(typed).first().target is SearchTarget.ShowerT)
            val hits = index.search(typed).map { it.display }
            assertTrue("$name should come before its shower", hits.indexOf(name) in 0..hits.indexOfFirst { it.endsWith("ids") }.let { if (it < 0) 99 else it })
        }
    }
}
