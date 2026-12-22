package com.starmap.app.ui

import com.starmap.app.aircraft.Metar
import com.starmap.app.landmark.LandmarkManager
import com.starmap.app.sky.LandmarkEnu
import com.starmap.app.sky.RadarMath
import kotlin.math.hypot

/**
 * The airports worth drawing at one radar range: runways long enough to matter, the
 * wind stations there is room for, and which airport landmarks to leave out.
 */
internal class RadarAirports private constructor(
    val runways: List<Strip>,
    val stations: List<RadarMath.Spot<Metar.Station>>,
    private val hidden: Set<LandmarkEnu>,
) {
    /** A runway's two ends in km east and north of the observer. */
    class Strip(val e1: Float, val n1: Float, val e2: Float, val n2: Float) {
        val lengthMeters: Double get() = hypot(e2 - e1, n2 - n1) * 1000.0
    }

    fun hides(landmark: LandmarkEnu): Boolean = landmark in hidden

    companion object {
        /** A runway this close to an airport's reference point belongs to it. */
        private const val SAME_AIRPORT_KM = 4f

        /** Wind barbs closer together than this share of the range would run into each other. */
        private const val BARB_SPACING = 0.22f

        fun of(
            lat: Double,
            lon: Double,
            runways: List<LandmarkManager.Runway>,
            metars: List<Metar.Station>,
            landmarks: List<LandmarkEnu>,
            rangeNm: Float,
        ): RadarAirports {
            val strips = runways.map { rw ->
                val (e1, n1) = groundEnu(lat, lon, rw.lat1, rw.lon1)
                val (e2, n2) = groundEnu(lat, lon, rw.lat2, rw.lon2)
                Strip(e1, n1, e2, n2)
            }
            fun longestNear(e: Float, n: Float): Double = strips
                .filter { hypot(it.e1 - e, it.n1 - n) < SAME_AIRPORT_KM }
                .maxOfOrNull { it.lengthMeters } ?: 0.0

            val shortest = RadarMath.minRunwayMeters(rangeNm)
            val spots = metars.map { st ->
                val (e, n) = groundEnu(lat, lon, st.lat, st.lon)
                RadarMath.Spot(st, e, n, longestNear(e, n))
            }
            // Without runway data (the layer is off or still loading) there is nothing to
            // judge an airport by, so all of them stay.
            val hidden = if (strips.isEmpty()) {
                emptySet()
            } else {
                landmarks.filterTo(HashSet()) {
                    it.type == "airport" &&
                        longestNear(it.enu[0] * it.distanceKm, it.enu[1] * it.distanceKm) < shortest
                }
            }
            return RadarAirports(
                strips.filter { it.lengthMeters >= shortest },
                RadarMath.spread(spots, rangeNm * 1.852f * BARB_SPACING),
                hidden,
            )
        }
    }
}
