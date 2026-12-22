package com.starmap.app.sky

import android.hardware.GeomagneticField
import com.starmap.app.aircraft.AircraftTrack
import com.starmap.app.landmark.Landmark
import com.starmap.app.astro.Asteroids
import com.starmap.app.astro.AstroMath
import com.starmap.app.astro.Comets
import com.starmap.app.astro.Constellation
import com.starmap.app.astro.ConstellationArt
import com.starmap.app.astro.Messier
import com.starmap.app.astro.MeteorShowers
import com.starmap.app.astro.MilkyWay
import com.starmap.app.astro.Planets
import com.starmap.app.astro.ReferenceLines
import com.starmap.app.astro.Satellites
import com.starmap.app.astro.StarCatalog
import com.starmap.app.astro.SunMoon
import com.starmap.app.satellite.NamedSat
import com.starmap.app.sensors.LocationProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/** A celestial object reduced to a true-north ENU unit vector ready for projection. */
class BodyEnu(val enu: FloatArray, val label: String)

class MoonEnu(val enu: FloatArray, val illuminatedFraction: Float, val waxing: Boolean, val label: String)

class PlanetEnu(val name: String, val enu: FloatArray, val colorArgb: Long, val sizeDp: Float)

/**
 * A comet placed in the local frame: its head direction plus a unit ENU vector
 * tangent to the sky pointing anti-sunward (the direction to draw its tail).
 */
class CometEnu(
    val name: String,
    val enu: FloatArray,
    val tailEnu: FloatArray,
    val sizeDp: Float,
    val magnitude: Float,
)

/** A meteor shower radiant (the point meteors stream from) for the current night. */
class RadiantEnu(val name: String, val enu: FloatArray, val sublabel: String)

/** A Messier deep-sky object placed in the local frame. */
class DsoEnu(
    val name: String,
    val common: String,
    val type: String,
    val category: String,
    val mag: Float,
    val enu: FloatArray,
)

/** A rendered aircraft: its direction, a fading trail, and details for the info card. */
class AircraftRender(
    val enu: FloatArray,
    val icaoHex: String,
    val callsign: String,
    val isHelicopter: Boolean,
    val typeCode: String,
    val altitudeMeters: Double,
    val groundSpeedKts: Double,
    val trackDeg: Double,
    val rangeKm: Double,
    val registration: String,
    val verticalRateFpm: Double,
    val squawk: String,
    val isEmergency: Boolean,
    val emergencyText: String,
    /** Flattened ENU trail positions in km, x,y,z,… (oldest→newest). */
    val trail: FloatArray,
    /** Wall-clock time (ms) the position fix was taken, for dead-reckoning. */
    val updatedAtMillis: Long,
    /** [com.starmap.app.aircraft.RadarKind] bit. */
    val kind: Int = com.starmap.app.aircraft.RadarKind.OTHER,
    val latitude: Double = Double.NaN,
    val longitude: Double = Double.NaN,
    /** Altitude (m) at each trail point, oldest→newest, for the climb history. */
    val trailAltM: FloatArray = FloatArray(0),
)

/**
 * Dead-reckoned ENU position (km) as of [nowMillis]: the aircraft's fixed position
 * advanced along its ground track at its ground speed for the time since its last
 * fix. Written into [out] (size 3) to avoid per-frame allocation. Projecting this
 * smooths the ~12-second jumps between ADS-B updates in both the sky and radar views.
 */
fun AircraftRender.positionInto(nowMillis: Long, out: FloatArray) {
    val ageSeconds = ((nowMillis - updatedAtMillis).coerceIn(0L, 30_000L)) / 1000f
    val travelledKm = (groundSpeedKts * 1.852 / 3600.0) * ageSeconds
    val track = Math.toRadians(trackDeg)
    out[0] = (enu[0] * rangeKm + travelledKm * kotlin.math.sin(track)).toFloat()
    out[1] = (enu[1] * rangeKm + travelledKm * kotlin.math.cos(track)).toFloat()
    out[2] = (enu[2] * rangeKm).toFloat()
}

/** A ground landmark on the horizon: its direction (alt 0) at its bearing, plus distance. */
class LandmarkEnu(val name: String, val type: String, val enu: FloatArray, val distanceKm: Float)

class ConstellationEnu(
    val name: String,
    val labelEnu: FloatArray,
    val segments: List<FloatArray>, // each: x0,y0,z0,x1,y1,z1,... in ENU
)

/** A constellation artwork with its 3 anchor points in the local frame. */
class ConstellationArtEnu(
    val file: String,
    val imgFrac: FloatArray,   // fx0,fy0, fx1,fy1, fx2,fy2
    val anchorEnu: FloatArray, // 3 anchor ENU unit vectors (x,y,z ×3)
)

/**
 * A snapshot of the sky in the observer's local ENU frame for a specific instant
 * and location. Recomputed every couple of seconds; the per-frame render loop only
 * applies the device orientation on top of this.
 */
class SkyModel(
    val count: Int,
    val starEnu: FloatArray,
    val starMag: FloatArray,
    val starCi: FloatArray,
    val labels: Map<Int, String>,
    /** count*3 ENU vectors and matching 1..5 brightness levels for Milky Way dots. */
    val milkyWayEnu: FloatArray,
    val milkyWayLevel: ByteArray,
    val constellations: List<ConstellationEnu>,
    val constellationArt: List<ConstellationArtEnu>,
    val eclipticLine: FloatArray,
    val equatorLine: FloatArray,
    val gridLines: List<FloatArray>,
    val planets: List<PlanetEnu>,
    val radiants: List<RadiantEnu>,
    val messier: List<DsoEnu>,
    val asteroids: List<PlanetEnu>,
    /** Each entry is a flattened ENU polyline of an asteroid's track over time. */
    val asteroidPaths: List<FloatArray>,
    val comets: List<CometEnu>,
    /** Each entry is a flattened ENU polyline of a comet's track over time. */
    val cometPaths: List<FloatArray>,
    val sun: BodyEnu?,
    val moon: MoonEnu?,
    /** Pre-formatted info shown when the Sun / Moon is identified (rise-set, phases). */
    val sunDetail: String,
    val moonDetail: String,
    /** count*3 ENU vectors for visible satellites. */
    val satEnu: FloatArray,
    val satNames: List<String>,
    val satIsIss: BooleanArray,
    val aircraft: List<AircraftRender>,
    /** Ground landmarks placed on the horizon at their bearing. */
    val landmarks: List<LandmarkEnu>,
    val declinationDeg: Float,
    val location: LocationProvider.Fix,
    val timeMillis: Long,
) {
    val satCount: Int get() = satNames.size
}

object SkyBuilder {

    fun build(
        catalog: StarCatalog,
        constellations: List<Constellation>,
        fix: LocationProvider.Fix,
        timeMillis: Long,
        includeConstellations: Boolean,
        includeConstellationArt: Boolean,
        constellationArt: List<ConstellationArt.Art>,
        includeEcliptic: Boolean,
        includeEquator: Boolean,
        includeGrid: Boolean,
        includeMeteors: Boolean,
        includeMessier: Boolean,
        messierDsos: List<Messier.Dso>,
        includePlanets: Boolean,
        includeAsteroids: Boolean,
        asteroidElements: List<Asteroids.Element>,
        includeAsteroidPaths: Boolean,
        includeComets: Boolean,
        cometElements: List<Comets.Element>,
        includeCometPaths: Boolean,
        includeMilkyWay: Boolean,
        milkyWay: MilkyWay?,
        includeRefraction: Boolean,
        satellites: List<NamedSat>,
        aircraft: List<AircraftTrack>,
        includeLandmarks: Boolean,
        landmarks: List<Landmark>,
        showBelowHorizon: Boolean,
    ): SkyModel {
        val jd = AstroMath.julianDay(timeMillis)
        val lst = AstroMath.lstDegrees(jd, fix.longitude)
        val basis = AstroMath.enuBasis(lst, fix.latitude)
        // Catalogue objects are J2000; Sun, Moon, planets and reference lines are of date.
        val catBasis = AstroMath.j2000Basis(basis, jd)

        val n = catalog.count
        val starEnu = FloatArray(n * 3)
        val tmp = DoubleArray(3)
        for (i in 0 until n) {
            tmp[0] = catalog.eqVec[i * 3].toDouble()
            tmp[1] = catalog.eqVec[i * 3 + 1].toDouble()
            tmp[2] = catalog.eqVec[i * 3 + 2].toDouble()
            starEnu[i * 3] = AstroMath.dot(tmp, catBasis.east).toFloat()
            starEnu[i * 3 + 1] = AstroMath.dot(tmp, catBasis.north).toFloat()
            starEnu[i * 3 + 2] = AstroMath.dot(tmp, catBasis.up).toFloat()
            if (includeRefraction) AstroMath.refract(starEnu, i * 3)
        }

        // Milky Way dot cloud: rotate each equatorial vector into the local frame.
        val mwLevel: ByteArray
        val mwEnu: FloatArray
        if (includeMilkyWay && milkyWay != null) {
            mwEnu = FloatArray(milkyWay.count * 3)
            for (i in 0 until milkyWay.count) {
                tmp[0] = milkyWay.eqVec[i * 3].toDouble()
                tmp[1] = milkyWay.eqVec[i * 3 + 1].toDouble()
                tmp[2] = milkyWay.eqVec[i * 3 + 2].toDouble()
                mwEnu[i * 3] = AstroMath.dot(tmp, catBasis.east).toFloat()
                mwEnu[i * 3 + 1] = AstroMath.dot(tmp, catBasis.north).toFloat()
                mwEnu[i * 3 + 2] = AstroMath.dot(tmp, catBasis.up).toFloat()
            }
            mwLevel = milkyWay.level
        } else {
            mwEnu = FloatArray(0)
            mwLevel = ByteArray(0)
        }

        val sunEq = SunMoon.sun(jd)
        val sunVec = AstroMath.equatorialToVec(sunEq.raDeg, sunEq.decDeg)
        val sunEnu = toEnu(sunVec, basis)
        if (includeRefraction) AstroMath.refract(sunEnu, 0)
        val sun = BodyEnu(sunEnu, "Sun")

        val moonEq = SunMoon.moon(jd, fix.latitude, lst)
        val moonVec = AstroMath.equatorialToVec(moonEq.raDeg, moonEq.decDeg)
        val phase = SunMoon.moonPhase(jd)
        val moonEnu = toEnu(moonVec, basis)
        if (includeRefraction) AstroMath.refract(moonEnu, 0)
        val moon = MoonEnu(
            moonEnu,
            phase.illuminatedFraction.toFloat(),
            phase.waxing,
            "Moon",
        )

        // Pre-formatted Sun / Moon info for the identify card.
        val hm = SimpleDateFormat("h:mm a", Locale.getDefault())
        val md = SimpleDateFormat("MMM d", Locale.getDefault())
        val rs = SunMoon.sunRiseSet(timeMillis, fix.latitude, fix.longitude)
        val riseSet = rs.note ?: "Rise ${rs.riseMillis?.let { hm.format(Date(it)) } ?: "—"}" +
            " · Set ${rs.setMillis?.let { hm.format(Date(it)) } ?: "—"}"
        val sunDetail = "%s\n%s".format(altAzText(sunEnu), riseSet)
        val phases = SunMoon.nextMoonPhases(jd)
            .joinToString("  ") { "${it.symbol} ${md.format(Date(it.timeMillis))}" }
        val moonDetail = "%s · %d%%\n%s".format(
            SunMoon.phaseName(phase.illuminatedFraction, phase.waxing),
            (phase.illuminatedFraction * 100).toInt(),
            phases,
        )

        val eclipticLine = if (includeEcliptic) eqLineToEnu(ReferenceLines.ecliptic, basis) else FloatArray(0)
        val equatorLine = if (includeEquator) eqLineToEnu(ReferenceLines.equator, basis) else FloatArray(0)
        val gridLines = if (includeGrid) ReferenceLines.grid.map { eqLineToEnu(it, basis) } else emptyList()

        val planets = if (includePlanets) {
            Planets.positions(jd).map { p ->
                val v = AstroMath.equatorialToVec(p.raDeg, p.decDeg)
                val enu = toEnu(v, basis)
                if (includeRefraction) AstroMath.refract(enu, 0)
                PlanetEnu(p.name, enu, p.colorArgb, p.sizeDp)
            }
        } else {
            emptyList()
        }

        val radiants = if (includeMeteors) {
            MeteorShowers.active(timeMillis).map { sh ->
                val v = AstroMath.equatorialToVec(sh.raDeg, sh.decDeg)
                val sub = when {
                    sh.daysToPeak == 0L -> "peak tonight · ZHR ${sh.zhr}"
                    sh.daysToPeak in 1L..30L -> "peak in ${sh.daysToPeak}d · ZHR ${sh.zhr}"
                    else -> "active · ZHR ${sh.zhr}"
                }
                RadiantEnu(sh.name, toEnu(v, basis), sub)
            }
        } else {
            emptyList()
        }

        val messierEnu = if (includeMessier) {
            messierDsos.map { d ->
                DsoEnu(d.name, d.common, d.type, d.category, d.mag, eqVecToEnu(d.eqVec, catBasis))
            }
        } else {
            emptyList()
        }

        val asteroids = if (includeAsteroids) {
            Asteroids.positions(asteroidElements, jd).map { a ->
                val v = AstroMath.equatorialToVec(a.raDeg, a.decDeg)
                PlanetEnu(a.name, toEnu(v, basis), 0xFFC8C0A0, a.sizeDp)
            }
        } else {
            emptyList()
        }
        val asteroidPaths = if (includeAsteroids && includeAsteroidPaths) {
            asteroidElements.map { el ->
                val pts = FloatArray((PATH_SAMPLES * 2 + 1) * 3)
                var idx = 0
                var k = -PATH_SAMPLES
                while (k <= PATH_SAMPLES) {
                    val rd = Asteroids.raDec(el, jd + k * PATH_STEP_DAYS)
                    val v = AstroMath.equatorialToVec(rd[0], rd[1])
                    pts[idx] = AstroMath.dot(v, basis.east).toFloat()
                    pts[idx + 1] = AstroMath.dot(v, basis.north).toFloat()
                    pts[idx + 2] = AstroMath.dot(v, basis.up).toFloat()
                    idx += 3
                    k++
                }
                pts
            }
        } else {
            emptyList()
        }

        val comets = if (includeComets) {
            Comets.positions(cometElements, jd).map { c ->
                val v = AstroMath.equatorialToVec(c.raDeg, c.decDeg)
                val enu = toEnu(v, basis)
                CometEnu(c.name, enu, antiSolarTangent(enu, sun.enu), c.sizeDp, c.magnitude.toFloat())
            }
        } else {
            emptyList()
        }
        val cometPaths = if (includeComets && includeCometPaths) {
            cometElements.map { el ->
                val pts = FloatArray((PATH_SAMPLES * 2 + 1) * 3)
                var idx = 0
                var k = -PATH_SAMPLES
                while (k <= PATH_SAMPLES) {
                    val rd = Comets.raDec(el, jd + k * PATH_STEP_DAYS)
                    val v = AstroMath.equatorialToVec(rd[0], rd[1])
                    pts[idx] = AstroMath.dot(v, basis.east).toFloat()
                    pts[idx + 1] = AstroMath.dot(v, basis.north).toFloat()
                    pts[idx + 2] = AstroMath.dot(v, basis.up).toFloat()
                    idx += 3
                    k++
                }
                pts
            }
        } else {
            emptyList()
        }

        val cons = if (includeConstellations) {
            constellations.map { c ->
                ConstellationEnu(
                    name = c.name,
                    labelEnu = toEnu(
                        doubleArrayOf(
                            c.labelVec[0].toDouble(),
                            c.labelVec[1].toDouble(),
                            c.labelVec[2].toDouble(),
                        ),
                        catBasis,
                    ),
                    segments = c.segments.map { seg ->
                        val out = FloatArray(seg.size)
                        var p = 0
                        while (p < seg.size) {
                            tmp[0] = seg[p].toDouble()
                            tmp[1] = seg[p + 1].toDouble()
                            tmp[2] = seg[p + 2].toDouble()
                            out[p] = AstroMath.dot(tmp, catBasis.east).toFloat()
                            out[p + 1] = AstroMath.dot(tmp, catBasis.north).toFloat()
                            out[p + 2] = AstroMath.dot(tmp, catBasis.up).toFloat()
                            p += 3
                        }
                        out
                    },
                )
            }
        } else {
            emptyList()
        }

        val artEnu = if (includeConstellationArt) {
            constellationArt.map { art ->
                val enu = FloatArray(9)
                for (k in 0 until 3) {
                    tmp[0] = art.eqVec[k * 3].toDouble()
                    tmp[1] = art.eqVec[k * 3 + 1].toDouble()
                    tmp[2] = art.eqVec[k * 3 + 2].toDouble()
                    enu[k * 3] = AstroMath.dot(tmp, catBasis.east).toFloat()
                    enu[k * 3 + 1] = AstroMath.dot(tmp, catBasis.north).toFloat()
                    enu[k * 3 + 2] = AstroMath.dot(tmp, catBasis.up).toFloat()
                }
                ConstellationArtEnu(art.file, art.imgFrac, enu)
            }
        } else {
            emptyList()
        }

        // Satellites: propagate each TLE and convert to a local ENU direction.
        val satCoords = ArrayList<Float>()
        val satNames = ArrayList<String>()
        val satIss = ArrayList<Boolean>()
        if (satellites.isNotEmpty()) {
            val gmstRad = Math.toRadians(AstroMath.gmstDegrees(jd))
            val obsEcef = Satellites.observerEcef(fix.latitude, fix.longitude, fix.altitude)
            for (sat in satellites) {
                val tsince = (jd - sat.sgp4.tle.jdEpoch) * 1440.0
                val teme = sat.sgp4.positionTeme(tsince) ?: continue
                val enu = Satellites.lookEnu(teme, obsEcef, gmstRad, fix.latitude, fix.longitude)
                val e = enu[0]; val north = enu[1]; val up = enu[2]
                if (!showBelowHorizon && up < 0.0) continue
                val range = sqrt(e * e + north * north + up * up)
                if (range <= 0.0) continue
                satCoords.add((e / range).toFloat())
                satCoords.add((north / range).toFloat())
                satCoords.add((up / range).toFloat())
                satNames.add(sat.name)
                satIss.add(sat.isIss)
            }
        }
        val satEnu = FloatArray(satCoords.size) { satCoords[it] }
        val satIsIss = BooleanArray(satIss.size) { satIss[it] }

        // Aircraft: convert each ADS-B position (and its trail) to local ENU.
        val aircraftRenders = ArrayList<AircraftRender>()
        if (aircraft.isNotEmpty()) {
            val obsEcef = Satellites.observerEcef(fix.latitude, fix.longitude, fix.altitude)
            for (ac in aircraft) {
                val acEcef = Satellites.observerEcef(ac.latitude, ac.longitude, ac.altitudeMeters)
                val enu = Satellites.enuFromEcef(acEcef, obsEcef, fix.latitude, fix.longitude)
                val range = sqrt(enu[0] * enu[0] + enu[1] * enu[1] + enu[2] * enu[2])
                if (range <= 0.0) continue
                if (!showBelowHorizon && enu[2] < 0.0) continue
                val unit = floatArrayOf(
                    (enu[0] / range).toFloat(), (enu[1] / range).toFloat(), (enu[2] / range).toFloat(),
                )
                val trail = FloatArray(ac.trail.size * 3)
                var ti = 0
                for (p in ac.trail) {
                    val pe = Satellites.observerEcef(p[0], p[1], p[2])
                    val penu = Satellites.enuFromEcef(pe, obsEcef, fix.latitude, fix.longitude)
                    val pr = sqrt(penu[0] * penu[0] + penu[1] * penu[1] + penu[2] * penu[2])
                    if (pr > 0.0) {
                        trail[ti] = penu[0].toFloat()
                        trail[ti + 1] = penu[1].toFloat()
                        trail[ti + 2] = penu[2].toFloat()
                    }
                    ti += 3
                }
                aircraftRenders.add(
                    AircraftRender(
                        unit, ac.icaoHex, ac.callsign, ac.isHelicopter, ac.typeCode,
                        ac.altitudeMeters, ac.groundSpeedKts, ac.trackDeg, range,
                        ac.registration, ac.verticalRateFpm, ac.squawk, ac.isEmergency, ac.emergencyText,
                        trail, ac.updatedAtMillis, ac.kind, ac.latitude, ac.longitude,
                        FloatArray(ac.trail.size) { ac.trail[it][2].toFloat() },
                    ),
                )
            }
        }

        // Landmarks: place each on the horizon at its great-circle bearing from the observer.
        val landmarksEnu = if (includeLandmarks && landmarks.isNotEmpty()) {
            val lat1 = fix.latitude * AstroMath.DEG2RAD
            landmarks.map { lm ->
                val lat2 = lm.latitude * AstroMath.DEG2RAD
                val dLon = (lm.longitude - fix.longitude) * AstroMath.DEG2RAD
                val dLat = lat2 - lat1
                val y = kotlin.math.sin(dLon) * kotlin.math.cos(lat2)
                val x = kotlin.math.cos(lat1) * kotlin.math.sin(lat2) -
                    kotlin.math.sin(lat1) * kotlin.math.cos(lat2) * kotlin.math.cos(dLon)
                val bearing = atan2(y, x) // radians, 0 = north, clockwise
                val a = kotlin.math.sin(dLat / 2).let { it * it } +
                    kotlin.math.cos(lat1) * kotlin.math.cos(lat2) *
                    kotlin.math.sin(dLon / 2).let { it * it }
                val distKm = (2.0 * 6371.0 * asin(sqrt(a).coerceIn(0.0, 1.0))).toFloat()
                val enu = floatArrayOf(kotlin.math.sin(bearing).toFloat(), kotlin.math.cos(bearing).toFloat(), 0f)
                LandmarkEnu(lm.name, lm.type, enu, distKm)
            }
        } else {
            emptyList()
        }

        val declination = GeomagneticField(
            fix.latitude.toFloat(),
            fix.longitude.toFloat(),
            fix.altitude.toFloat(),
            timeMillis,
        ).declination

        return SkyModel(
            n, starEnu, catalog.mag, catalog.ci, catalog.labels, mwEnu, mwLevel,
            cons, artEnu, eclipticLine, equatorLine, gridLines, planets, radiants, messierEnu, asteroids,
            asteroidPaths, comets, cometPaths, sun, moon, sunDetail, moonDetail, satEnu, satNames, satIsIss,
            aircraftRenders, landmarksEnu, declination, fix, timeMillis,
        )
    }

    /**
     * Unit ENU vector tangent to the sky at the comet's position [c], pointing
     * directly away from the Sun [s] — the screen direction along which to draw
     * the tail. Falls back to the head direction if the comet is near the Sun or
     * anti-Sun point (no well-defined tangent).
     */
    private fun antiSolarTangent(c: FloatArray, s: FloatArray): FloatArray {
        val ax = -s[0]; val ay = -s[1]; val az = -s[2]
        val dotp = ax * c[0] + ay * c[1] + az * c[2]
        var tx = ax - dotp * c[0]
        var ty = ay - dotp * c[1]
        var tz = az - dotp * c[2]
        val len = sqrt(tx * tx + ty * ty + tz * tz)
        if (len < 1e-4f) return c.copyOf()
        tx /= len; ty /= len; tz /= len
        return floatArrayOf(tx, ty, tz)
    }

    private const val PATH_SAMPLES = 15      // each side of "now"
    private const val PATH_STEP_DAYS = 4.0   // ⇒ ±60 days of track

    private fun altAzText(enu: FloatArray): String {
        val alt = Math.toDegrees(asin(enu[2].coerceIn(-1f, 1f).toDouble()))
        val az = (Math.toDegrees(atan2(enu[0].toDouble(), enu[1].toDouble())) + 360.0) % 360.0
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val compass = dirs[(((az + 22.5) % 360.0) / 45.0).toInt() % 8]
        return "Alt %.0f° · Az %.0f° %s".format(alt, az, compass)
    }

    private fun toEnu(vecEq: DoubleArray, basis: AstroMath.EnuBasis): FloatArray = floatArrayOf(
        AstroMath.dot(vecEq, basis.east).toFloat(),
        AstroMath.dot(vecEq, basis.north).toFloat(),
        AstroMath.dot(vecEq, basis.up).toFloat(),
    )

    /** Rotate a single equatorial unit vector (Float xyz) into the ENU frame. */
    private fun eqVecToEnu(v: FloatArray, basis: AstroMath.EnuBasis): FloatArray {
        val tmp = doubleArrayOf(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
        return floatArrayOf(
            AstroMath.dot(tmp, basis.east).toFloat(),
            AstroMath.dot(tmp, basis.north).toFloat(),
            AstroMath.dot(tmp, basis.up).toFloat(),
        )
    }

    /** Rotate a flattened equatorial-vector polyline into the ENU frame. */
    private fun eqLineToEnu(eq: FloatArray, basis: AstroMath.EnuBasis): FloatArray {
        val out = FloatArray(eq.size)
        val tmp = DoubleArray(3)
        var i = 0
        while (i < eq.size) {
            tmp[0] = eq[i].toDouble(); tmp[1] = eq[i + 1].toDouble(); tmp[2] = eq[i + 2].toDouble()
            out[i] = AstroMath.dot(tmp, basis.east).toFloat()
            out[i + 1] = AstroMath.dot(tmp, basis.north).toFloat()
            out[i + 2] = AstroMath.dot(tmp, basis.up).toFloat()
            i += 3
        }
        return out
    }
}
