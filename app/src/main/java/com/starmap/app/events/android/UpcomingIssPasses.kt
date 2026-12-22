package com.starmap.app.events.android

import android.content.Context
import android.util.Log
import com.starmap.app.events.AlertPrefs
import com.starmap.app.events.AlertType
import com.starmap.app.events.IssPass
import com.starmap.app.events.IssPasses
import com.starmap.app.events.Observer
import com.starmap.app.satellite.SatelliteManager

/**
 * The visible ISS passes of the next two nights, from the elements saved on the device.
 *
 * Everything that builds sky events has to pass these to the calculator, which cannot
 * load them itself. The scan and the delivery worker share this so an alert queued by
 * one can be found again by the other.
 */
internal object UpcomingIssPasses {

    /**
     * Empty when ISS alerts are off, there is no location, or the elements are missing.
     * [IssPasses] returns nothing rather than something wrong when they are stale.
     */
    suspend fun load(context: Context, prefs: AlertPrefs, observer: Observer?, now: Long): List<IssPass> {
        if (observer == null || !prefs[AlertType.IssPass]) return emptyList()
        val manager = SatelliteManager(context)
        if (!manager.isIssDownloaded) return emptyList()
        val sat = manager.loadIss().firstOrNull() ?: return emptyList()
        return runCatching {
            IssPasses.find(
                sgp4 = sat.sgp4,
                tleAgeMillis = manager.issAgeMillis,
                observer = observer,
                fromMillis = now,
                // Elements drift, so there is no point predicting further than a couple
                // of nights out; the next scan will extend it.
                toMillis = now + 2 * 86_400_000L,
                minPeakAltitudeDeg = prefs.issMinPeakAltDeg.toDouble(),
            )
        }.getOrElse {
            Log.w("Starmap", "ISS pass prediction failed", it)
            emptyList()
        }
    }
}
