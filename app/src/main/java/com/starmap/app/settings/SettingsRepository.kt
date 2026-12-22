package com.starmap.app.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** All user-tunable options for the sky view. */
data class Settings(
    val magnitudeLimit: Float = 4.0f,
    val labelMagnitudeLimit: Float = 2.5f,
    val fovDeg: Float = 55f,
    val showStarLabels: Boolean = true,
    val showConstellations: Boolean = true,
    val showConstellationNames: Boolean = true,
    val showConstellationArt: Boolean = false,
    val showMeteorShowers: Boolean = false,
    val showMessier: Boolean = false,
    val showMilkyWay: Boolean = false,
    val showHorizon: Boolean = true,
    val showCardinals: Boolean = true,
    val showEcliptic: Boolean = false,
    val showEquator: Boolean = false,
    val showGrid: Boolean = false,
    val showSun: Boolean = true,
    val showMoon: Boolean = true,
    val showPlanets: Boolean = true,
    val showAsteroids: Boolean = false,
    val showAsteroidPaths: Boolean = false,
    val showComets: Boolean = false,
    val showCometPaths: Boolean = false,
    val showIss: Boolean = true,
    val showStarlink: Boolean = false,
    val showAircraft: Boolean = false,
    val showAircraftTrails: Boolean = true,
    val showAircraftLabels: Boolean = true,
    val showLandmarks: Boolean = false,
    val landmarkRangeKm: Float = 20f,
    val landmarkCities: Boolean = true,
    val landmarkAirports: Boolean = true,
    val landmarkTowers: Boolean = true,
    val aircraftRangeNm: Float = 20f,
    val radarMode: Boolean = false,
    val radarHeadingUp: Boolean = false,
    val radarLandmarks: Boolean = true,
    val radarAircraft: Boolean = true,
    val radarRangeNm: Float = 40f,
    /** 0 = off, 1 = satellite imagery, 2 = street map, 3 = dark map. */
    val radarBasemap: Int = 0,
    val radarBasemapOpacity: Float = 0.6f,
    /** 0 = off, 1 = rain (radar), 2 = clouds (infrared satellite). */
    val radarWeather: Int = 0,
    val radarWeatherOpacity: Float = 0.7f,
    /** Radar distance units: 0 = nautical miles, 1 = statute miles, 2 = kilometres. */
    val radarUnits: Int = 0,
    /** On-scope labels: 0 = callsign, 1 = callsign + flight level, 2 = full data block. */
    val radarLabelMode: Int = 1,
    /** Aircraft list order: 0 = distance, 1 = closest approach, 2 = altitude, 3 = speed. */
    val radarSort: Int = 0,
    /** Aircraft kinds shown, as RadarKind bits (all on by default). */
    val radarKinds: Int = 0xFF,
    val radarSweep: Boolean = false,
    /** Banner + vibration when a plane will pass close or fly low nearby. */
    val radarHeadsUp: Boolean = true,
    val radarHeadsUpNm: Float = 2f,
    /** Side-view altitude/distance strip under the scope. */
    val radarProfile: Boolean = false,
    /** Runway outlines and METAR wind for airports in range. */
    val radarAirports: Boolean = true,
    val showBelowHorizon: Boolean = false,
    val applyRefraction: Boolean = true,
    val centerIdentify: Boolean = true,
    val arMode: Boolean = false,
    /** AR camera dimming: 0 = camera fully visible, 1 = fully black behind the sky overlay. */
    val arDim: Float = 0f,
    val nightMode: Boolean = false,
    /** 0 = follow system auto-rotate, 1 = portrait, 2 = landscape. */
    val orientationMode: Int = 0,
    /** Field-of-view guide rings: 0 = off, 1 = Telrad, 2 = binoculars, 3 = 1° eyepiece. */
    val fovCirclesMode: Int = 0,
    val useExtendedCatalog: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    /** Offer "Ask about this" where the phone has its own AI. */
    val askAi: Boolean = true,
    val manualLocation: Boolean = false,
    val manualLat: Double = 0.0,
    val manualLon: Double = 0.0,
)

// Shared with NotificationSettings.kt: preferencesDataStore is a process-wide singleton
// keyed by file name, so a second delegate over the same file would throw at runtime.
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "starmap_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val magnitudeLimit = floatPreferencesKey("magnitude_limit")
        val labelMagnitudeLimit = floatPreferencesKey("label_magnitude_limit")
        val fovDeg = floatPreferencesKey("fov_deg")
        val showStarLabels = booleanPreferencesKey("show_star_labels")
        val showConstellations = booleanPreferencesKey("show_constellations")
        val showConstellationNames = booleanPreferencesKey("show_constellation_names")
        val showConstellationArt = booleanPreferencesKey("show_constellation_art")
        val showMeteorShowers = booleanPreferencesKey("show_meteor_showers")
        val showMessier = booleanPreferencesKey("show_messier")
        val showMilkyWay = booleanPreferencesKey("show_milky_way")
        val showHorizon = booleanPreferencesKey("show_horizon")
        val showCardinals = booleanPreferencesKey("show_cardinals")
        val showEcliptic = booleanPreferencesKey("show_ecliptic")
        val showEquator = booleanPreferencesKey("show_equator")
        val showGrid = booleanPreferencesKey("show_grid")
        val showSun = booleanPreferencesKey("show_sun")
        val showMoon = booleanPreferencesKey("show_moon")
        val showPlanets = booleanPreferencesKey("show_planets")
        val showAsteroids = booleanPreferencesKey("show_asteroids")
        val showAsteroidPaths = booleanPreferencesKey("show_asteroid_paths")
        val showComets = booleanPreferencesKey("show_comets")
        val showCometPaths = booleanPreferencesKey("show_comet_paths")
        val showIss = booleanPreferencesKey("show_iss")
        val showStarlink = booleanPreferencesKey("show_starlink")
        val showAircraft = booleanPreferencesKey("show_aircraft")
        val showAircraftTrails = booleanPreferencesKey("show_aircraft_trails")
        val showAircraftLabels = booleanPreferencesKey("show_aircraft_labels")
        val showLandmarks = booleanPreferencesKey("show_landmarks")
        val landmarkRangeKm = floatPreferencesKey("landmark_range_km")
        val landmarkCities = booleanPreferencesKey("landmark_cities")
        val landmarkAirports = booleanPreferencesKey("landmark_airports")
        val landmarkTowers = booleanPreferencesKey("landmark_towers")
        val aircraftRangeNm = floatPreferencesKey("aircraft_range_nm")
        val radarMode = booleanPreferencesKey("radar_mode")
        val radarHeadingUp = booleanPreferencesKey("radar_heading_up")
        val radarLandmarks = booleanPreferencesKey("radar_landmarks")
        val radarAircraft = booleanPreferencesKey("radar_aircraft")
        val radarRangeNm = floatPreferencesKey("radar_range_nm")
        val showBelowHorizon = booleanPreferencesKey("show_below_horizon")
        val applyRefraction = booleanPreferencesKey("apply_refraction")
        val centerIdentify = booleanPreferencesKey("center_identify")
        val arMode = booleanPreferencesKey("ar_mode")
        val arDim = floatPreferencesKey("ar_dim")
        val nightMode = booleanPreferencesKey("night_mode")
        val radarBasemap = intPreferencesKey("radar_basemap")
        val radarBasemapOpacity = floatPreferencesKey("radar_basemap_opacity")
        val radarWeather = intPreferencesKey("radar_weather")
        val radarWeatherOpacity = floatPreferencesKey("radar_weather_opacity")
        val radarUnits = intPreferencesKey("radar_units")
        val radarLabelMode = intPreferencesKey("radar_label_mode")
        val radarSort = intPreferencesKey("radar_sort")
        val radarKinds = intPreferencesKey("radar_kinds")
        val radarSweep = booleanPreferencesKey("radar_sweep")
        val radarHeadsUp = booleanPreferencesKey("radar_heads_up")
        val radarHeadsUpNm = floatPreferencesKey("radar_heads_up_nm")
        val radarProfile = booleanPreferencesKey("radar_profile")
        val radarAirports = booleanPreferencesKey("radar_airports")
        val orientationMode = intPreferencesKey("orientation_mode")
        val fovCirclesMode = intPreferencesKey("fov_circles_mode")
        val useExtendedCatalog = booleanPreferencesKey("use_extended_catalog")
        val autoCheckUpdates = booleanPreferencesKey("auto_check_updates")
        val askAi = booleanPreferencesKey("ask_ai")
        val manualLocation = booleanPreferencesKey("manual_location")
        val manualLat = doublePreferencesKey("manual_lat")
        val manualLon = doublePreferencesKey("manual_lon")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            magnitudeLimit = p[Keys.magnitudeLimit] ?: 4.0f,
            labelMagnitudeLimit = p[Keys.labelMagnitudeLimit] ?: 2.5f,
            fovDeg = p[Keys.fovDeg] ?: 55f,
            showStarLabels = p[Keys.showStarLabels] ?: true,
            showConstellations = p[Keys.showConstellations] ?: true,
            showConstellationNames = p[Keys.showConstellationNames] ?: true,
            showConstellationArt = p[Keys.showConstellationArt] ?: false,
            showMeteorShowers = p[Keys.showMeteorShowers] ?: false,
            showMessier = p[Keys.showMessier] ?: false,
            showMilkyWay = p[Keys.showMilkyWay] ?: false,
            showHorizon = p[Keys.showHorizon] ?: true,
            showCardinals = p[Keys.showCardinals] ?: true,
            showEcliptic = p[Keys.showEcliptic] ?: false,
            showEquator = p[Keys.showEquator] ?: false,
            showGrid = p[Keys.showGrid] ?: false,
            showSun = p[Keys.showSun] ?: true,
            showMoon = p[Keys.showMoon] ?: true,
            showPlanets = p[Keys.showPlanets] ?: true,
            showAsteroids = p[Keys.showAsteroids] ?: false,
            showAsteroidPaths = p[Keys.showAsteroidPaths] ?: false,
            showComets = p[Keys.showComets] ?: false,
            showCometPaths = p[Keys.showCometPaths] ?: false,
            showIss = p[Keys.showIss] ?: true,
            showStarlink = p[Keys.showStarlink] ?: false,
            showAircraft = p[Keys.showAircraft] ?: false,
            showAircraftTrails = p[Keys.showAircraftTrails] ?: true,
            showAircraftLabels = p[Keys.showAircraftLabels] ?: true,
            showLandmarks = p[Keys.showLandmarks] ?: false,
            landmarkRangeKm = (p[Keys.landmarkRangeKm] ?: 20f).coerceIn(5f, 80f),
            landmarkCities = p[Keys.landmarkCities] ?: true,
            landmarkAirports = p[Keys.landmarkAirports] ?: true,
            landmarkTowers = p[Keys.landmarkTowers] ?: true,
            aircraftRangeNm = (p[Keys.aircraftRangeNm] ?: 20f).coerceAtMost(80f),
            radarMode = p[Keys.radarMode] ?: false,
            radarHeadingUp = p[Keys.radarHeadingUp] ?: false,
            radarLandmarks = p[Keys.radarLandmarks] ?: true,
            radarAircraft = p[Keys.radarAircraft] ?: true,
            radarRangeNm = (p[Keys.radarRangeNm] ?: 40f).coerceIn(5f, 150f),
            radarBasemap = (p[Keys.radarBasemap] ?: 0).coerceIn(0, 3),
            radarBasemapOpacity = (p[Keys.radarBasemapOpacity] ?: 0.6f).coerceIn(0f, 1f),
            radarWeather = (p[Keys.radarWeather] ?: 0).coerceIn(0, 2),
            radarWeatherOpacity = (p[Keys.radarWeatherOpacity] ?: 0.7f).coerceIn(0f, 1f),
            radarUnits = (p[Keys.radarUnits] ?: 0).coerceIn(0, 2),
            radarLabelMode = (p[Keys.radarLabelMode] ?: 1).coerceIn(0, 2),
            radarSort = (p[Keys.radarSort] ?: 0).coerceIn(0, 3),
            radarKinds = p[Keys.radarKinds] ?: 0xFF,
            radarSweep = p[Keys.radarSweep] ?: false,
            radarHeadsUp = p[Keys.radarHeadsUp] ?: true,
            radarHeadsUpNm = (p[Keys.radarHeadsUpNm] ?: 2f).coerceIn(0.5f, 10f),
            radarProfile = p[Keys.radarProfile] ?: false,
            radarAirports = p[Keys.radarAirports] ?: true,
            showBelowHorizon = p[Keys.showBelowHorizon] ?: false,
            applyRefraction = p[Keys.applyRefraction] ?: true,
            centerIdentify = p[Keys.centerIdentify] ?: true,
            arMode = p[Keys.arMode] ?: false,
            arDim = (p[Keys.arDim] ?: 0f).coerceIn(0f, 1f),
            nightMode = p[Keys.nightMode] ?: false,
            orientationMode = p[Keys.orientationMode] ?: 0,
            fovCirclesMode = p[Keys.fovCirclesMode] ?: 0,
            useExtendedCatalog = p[Keys.useExtendedCatalog] ?: true,
            autoCheckUpdates = p[Keys.autoCheckUpdates] ?: true,
            askAi = p[Keys.askAi] ?: true,
            manualLocation = p[Keys.manualLocation] ?: false,
            manualLat = p[Keys.manualLat] ?: 0.0,
            manualLon = p[Keys.manualLon] ?: 0.0,
        )
    }

    suspend fun setFloat(selector: FloatSetting, value: Float) =
        context.dataStore.edit { it[selector.key] = value }

    suspend fun setBool(selector: BoolSetting, value: Boolean) =
        context.dataStore.edit { it[selector.key] = value }

    suspend fun setManualLocation(enabled: Boolean, lat: Double, lon: Double) =
        context.dataStore.edit {
            it[Keys.manualLocation] = enabled
            it[Keys.manualLat] = lat
            it[Keys.manualLon] = lon
        }

    suspend fun setOrientation(mode: Int) =
        context.dataStore.edit { it[Keys.orientationMode] = mode }

    suspend fun setFovCircles(mode: Int) =
        context.dataStore.edit { it[Keys.fovCirclesMode] = mode }

    suspend fun setRadarBasemap(mode: Int) =
        context.dataStore.edit { it[Keys.radarBasemap] = mode }

    suspend fun setRadarWeather(mode: Int) =
        context.dataStore.edit { it[Keys.radarWeather] = mode }

    suspend fun setInt(selector: IntSetting, value: Int) =
        context.dataStore.edit { it[selector.key] = value }

    enum class IntSetting(val key: Preferences.Key<Int>) {
        RadarUnits(Keys.radarUnits),
        RadarLabelMode(Keys.radarLabelMode),
        RadarSort(Keys.radarSort),
        RadarKinds(Keys.radarKinds),
    }

    enum class FloatSetting(val key: Preferences.Key<Float>) {
        MagnitudeLimit(Keys.magnitudeLimit),
        LabelMagnitudeLimit(Keys.labelMagnitudeLimit),
        Fov(Keys.fovDeg),
        AircraftRange(Keys.aircraftRangeNm),
        LandmarkRange(Keys.landmarkRangeKm),
        RadarRange(Keys.radarRangeNm),
        ArDim(Keys.arDim),
        RadarBasemapOpacity(Keys.radarBasemapOpacity),
        RadarWeatherOpacity(Keys.radarWeatherOpacity),
        RadarHeadsUpNm(Keys.radarHeadsUpNm),
    }

    enum class BoolSetting(val key: Preferences.Key<Boolean>) {
        StarLabels(Keys.showStarLabels),
        Constellations(Keys.showConstellations),
        ConstellationNames(Keys.showConstellationNames),
        ConstellationArt(Keys.showConstellationArt),
        MeteorShowers(Keys.showMeteorShowers),
        Messier(Keys.showMessier),
        MilkyWay(Keys.showMilkyWay),
        Horizon(Keys.showHorizon),
        Cardinals(Keys.showCardinals),
        Ecliptic(Keys.showEcliptic),
        Equator(Keys.showEquator),
        Grid(Keys.showGrid),
        Sun(Keys.showSun),
        Moon(Keys.showMoon),
        Planets(Keys.showPlanets),
        Asteroids(Keys.showAsteroids),
        AsteroidPaths(Keys.showAsteroidPaths),
        Comets(Keys.showComets),
        CometPaths(Keys.showCometPaths),
        Iss(Keys.showIss),
        Starlink(Keys.showStarlink),
        Aircraft(Keys.showAircraft),
        AircraftTrails(Keys.showAircraftTrails),
        AircraftLabels(Keys.showAircraftLabels),
        RadarMode(Keys.radarMode),
        RadarHeadingUp(Keys.radarHeadingUp),
        RadarLandmarks(Keys.radarLandmarks),
        RadarAircraft(Keys.radarAircraft),
        RadarSweep(Keys.radarSweep),
        RadarHeadsUp(Keys.radarHeadsUp),
        RadarProfile(Keys.radarProfile),
        RadarAirports(Keys.radarAirports),
        Landmarks(Keys.showLandmarks),
        LandmarkCities(Keys.landmarkCities),
        LandmarkAirports(Keys.landmarkAirports),
        LandmarkTowers(Keys.landmarkTowers),
        BelowHorizon(Keys.showBelowHorizon),
        Refraction(Keys.applyRefraction),
        CenterIdentify(Keys.centerIdentify),
        ArMode(Keys.arMode),
        NightMode(Keys.nightMode),
        ExtendedCatalog(Keys.useExtendedCatalog),
        AutoCheckUpdates(Keys.autoCheckUpdates),
        AskAi(Keys.askAi),
    }
}
