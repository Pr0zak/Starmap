package com.starmap.app.sky

import android.util.Log
import com.starmap.app.aircraft.AircraftManager
import com.starmap.app.aircraft.AircraftTrack
import com.starmap.app.sensors.LocationProvider
import com.starmap.app.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Polls nearby aircraft from ADS-B while the layer (or radar) is on, keeping a short
 * geodetic trail per aircraft so the sky build can draw motion. Owned by [SkyViewModel]
 * and driven on its scope. The rebuild loop reads [currentTracks]; the detail card's
 * route/photo lookups go through the exposed [manager].
 */
class AircraftController(
    private val settings: StateFlow<Settings>,
    private val location: StateFlow<LocationProvider.Fix?>,
    scope: CoroutineScope,
    onScreen: StateFlow<Boolean>,
    /** Where every fetched aircraft is logged for the radar's "Seen today". */
    private val seenLog: SeenLog? = null,
) {
    val manager = AircraftManager()

    private var tracks: List<AircraftTrack> = emptyList()
    private val history = HashMap<String, ArrayDeque<DoubleArray>>()

    /** Aircraft heard of recently; empty once updates have failed for too long to trust them. */
    fun currentTracks(): List<AircraftTrack> =
        if (System.currentTimeMillis() - lastUpdateMillis > RadarMath.DROP_AFTER_MILLIS) emptyList() else tracks

    /** When aircraft were last fetched successfully, or 0 if not since the layer went on. */
    @Volatile
    var lastUpdateMillis = 0L
        private set

    /** When the layer went on, so a first fetch that never succeeds is noticed too. */
    @Volatile
    var pollingSinceMillis = 0L
        private set

    init {
        scope.launch {
            while (isActive) {
                if (!onScreen.value) {
                    onScreen.first { it }
                    startAfresh()
                }
                val s = settings.value
                val fix = location.value
                if ((s.showAircraft || s.radarMode) && fix != null) {
                    if (pollingSinceMillis == 0L) pollingSinceMillis = System.currentTimeMillis()
                    val acRange = if (s.radarMode) s.radarRangeNm.toInt() else s.aircraftRangeNm.toInt()
                    when (val r = manager.fetch(fix.latitude, fix.longitude, acRange)) {
                        is AircraftManager.Result.Ok -> {
                            val seen = HashSet<String>()
                            val now = System.currentTimeMillis()
                            tracks = r.aircraft.map { ac ->
                                seen.add(ac.id)
                                val dq = history.getOrPut(ac.id) { ArrayDeque() }
                                dq.addLast(doubleArrayOf(ac.latitude, ac.longitude, ac.altitudeMeters))
                                while (dq.size > 30) dq.removeFirst()
                                AircraftTrack(
                                    ac.id, ac.callsign, ac.isHelicopter, ac.latitude, ac.longitude,
                                    ac.altitudeMeters, ac.typeCode, ac.groundSpeedKts, ac.trackDeg,
                                    ac.registration, ac.verticalRateFpm, ac.squawk, ac.isEmergency,
                                    ac.emergencyText, dq.dropLast(1).toList(), now, ac.kind,
                                )
                            }
                            lastUpdateMillis = now
                            history.keys.retainAll(seen)
                            seenLog?.let { log ->
                                val sightings = r.aircraft.map { ac ->
                                    SeenLog.Sighting(
                                        ac.id, ac.callsign.takeIf { it != ac.id }.orEmpty(), ac.typeCode,
                                        ac.registration, ac.kind,
                                        RadarMath.distanceKm(fix.latitude, fix.longitude, ac.latitude, ac.longitude),
                                    )
                                }
                                withContext(Dispatchers.IO) { log.record(now, sightings) }
                            }
                        }
                        is AircraftManager.Result.Failed -> Log.w(TAG, "Aircraft fetch: ${r.message}")
                    }
                    delay(12_000)
                } else {
                    if (tracks.isNotEmpty()) {
                        tracks = emptyList()
                        history.clear()
                    }
                    lastUpdateMillis = 0L
                    pollingSinceMillis = 0L
                    delay(2_000)
                }
            }
        }
    }

    /**
     * Called on coming back to the screen. Positions from before are only kept if they are
     * recent; otherwise start over, so old planes don't flash up, no "out of date" warning
     * shows for a pause that was intended, and trails don't jump across the gap.
     */
    private fun startAfresh() {
        val now = System.currentTimeMillis()
        if (now - lastUpdateMillis <= RadarMath.STALE_AFTER_MILLIS) return
        tracks = emptyList()
        history.clear()
        lastUpdateMillis = 0L
        if (pollingSinceMillis != 0L) pollingSinceMillis = now
    }

    private companion object {
        const val TAG = "Starmap"
    }
}
