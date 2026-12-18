package org.eyephone.app.routing

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eyephone.core.audio.HapticAlertEngine
import org.eyephone.core.audio.VoiceCueEngine
import org.eyephone.core.tracker.ActiveNavCue
import org.eyephone.core.tracker.ActiveNavigationEngine
import org.eyephone.core.tracker.NavGuidanceMode
import org.eyephone.core.tracker.TurnDirection
import org.eyephone.core.tracker.VoiceDestinationParser

data class LiveNavUiState(
    val isNavigating: Boolean = false,
    val isSearchingVoice: Boolean = false,
    val destinationName: String? = null,
    val spokenQuery: String? = null,
    val guidanceMode: NavGuidanceMode = NavGuidanceMode.VOICE_AND_HAPTICS,
    val headingDeg: Float = 0f,
    val currentCue: ActiveNavCue? = null,
    val statusMessage: String? = null,
)

/**
 * Drives live outdoor turn-by-turn walking navigation using Android GPS + compass heading,
 * feeding into pure-Kotlin [ActiveNavigationEngine] and emitting distinct directional haptics
 * and/or concise voice cues based on the user's preferred [NavGuidanceMode].
 */
class LiveNavigationCoordinator(
    context: Context,
    private val planner: AccessibleRoutePlanner,
) : SensorEventListener, LocationListener {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val engine = ActiveNavigationEngine()
    private val haptics = HapticAlertEngine(appContext)
    private val voice = VoiceCueEngine(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    @Volatile private var currentHeadingDeg: Float = 0f
    @Volatile private var lastLat: Double? = null
    @Volatile private var lastLon: Double? = null

    private val _state = MutableStateFlow(LiveNavUiState())
    val state: StateFlow<LiveNavUiState> = _state.asStateFlow()

    fun setGuidanceMode(mode: NavGuidanceMode) {
        _state.value = _state.value.copy(guidanceMode = mode)
        if (mode != NavGuidanceMode.HAPTICS_ONLY) {
            voice.speakGuidance("Navigation mode: ${mode.label}")
        }
        if (mode != NavGuidanceMode.VOICE_ONLY) {
            haptics.pulseDirection(TurnDirection.STRAIGHT)
        }
    }

    fun testDirectionHaptic(direction: TurnDirection) {
        haptics.pulseDirection(direction)
        if (_state.value.guidanceMode != NavGuidanceMode.HAPTICS_ONLY) {
            val desc = when (direction) {
                TurnDirection.LEFT -> "Left turn vibration: two quick taps"
                TurnDirection.RIGHT -> "Right turn vibration: one long, one short"
                TurnDirection.STRAIGHT -> "Straight vibration: one gentle tap"
                TurnDirection.TURN_AROUND -> "Turn around vibration: three sharp taps"
                else -> direction.label
            }
            voice.speakGuidance(desc)
        }
    }

    /**
     * Handles a spoken destination from the side volume button or voice mic, searches for the
     * place, selects the recommended low-obstacle route, and starts live turn-by-turn guidance.
     */
    fun navigateByVoice(
        rawSpeech: String,
        onRouteReady: (PlaceResult, List<AccessibleRouteOption>) -> Unit = { _, _ -> },
    ) {
        val destinationQuery = VoiceDestinationParser.extractDestination(rawSpeech)
        if (destinationQuery.isBlank()) {
            voice.speakGuidance("I did not catch a destination. Press volume up to try again.")
            return
        }

        _state.value = _state.value.copy(
            isSearchingVoice = true,
            spokenQuery = destinationQuery,
            statusMessage = "Finding safest route to $destinationQuery…",
        )
        if (_state.value.guidanceMode != NavGuidanceMode.HAPTICS_ONLY) {
            voice.speakGuidance("Searching low obstacle route to $destinationQuery.")
        }
        if (_state.value.guidanceMode != NavGuidanceMode.VOICE_ONLY) {
            haptics.pulseDirection(TurnDirection.STRAIGHT)
        }

        scope.launch {
            val origin = planner.fetchCurrentLocation()
            val (places, _) = planner.searchPlaces(destinationQuery, origin)
            val bestPlace = places.firstOrNull()
            if (bestPlace == null) {
                _state.value = _state.value.copy(
                    isSearchingVoice = false,
                    statusMessage = "Could not find $destinationQuery",
                )
                if (_state.value.guidanceMode != NavGuidanceMode.HAPTICS_ONLY) {
                    voice.speakGuidance("Could not find $destinationQuery. Please try again.")
                }
                return@launch
            }

            val options = planner.planLowObstaclePaths(origin, bestPlace)
            val recommended = options.firstOrNull()
            onRouteReady(bestPlace, options)

            if (recommended == null || recommended.waypoints.isEmpty()) {
                _state.value = _state.value.copy(
                    isSearchingVoice = false,
                    statusMessage = "No walking route available to ${bestPlace.name}",
                )
                return@launch
            }

            startNavigation(
                destinationName = bestPlace.name,
                option = recommended,
                initialOrigin = origin,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startNavigation(
        destinationName: String,
        option: AccessibleRouteOption,
        initialOrigin: GeoPoint? = null,
    ) {
        if (option.waypoints.isEmpty()) return
        stopNavigation(silent = true)

        engine.start(destinationName, option.waypoints)
        val seedOrigin = initialOrigin ?: planner.getLastKnownLocation()
        seedOrigin?.let {
            lastLat = it.lat
            lastLon = it.lon
        }

        rotationSensor?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }

        try {
            val mgr = locationManager
            if (mgr != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mgr.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                    mgr.requestLocationUpdates(LocationManager.FUSED_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
                }
                if (mgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    mgr.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
                }
                if (mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    mgr.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2_000L, 1f, this, Looper.getMainLooper())
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Throwable) {
        }

        // Pull an immediate fresh fix so distance & bearing update dynamically right away.
        scope.launch {
            val fresh = planner.fetchCurrentLocation()
            if (fresh != null && _state.value.isNavigating) {
                lastLat = fresh.lat
                lastLon = fresh.lon
                tickNavigation(fresh.lat, fresh.lon)
            }
        }

        _state.value = _state.value.copy(
            isNavigating = true,
            isSearchingVoice = false,
            destinationName = destinationName,
            statusMessage = "Live guidance active · ${option.distanceMeters}m (${option.durationMinutes} min)",
        )

        if (_state.value.guidanceMode != NavGuidanceMode.HAPTICS_ONLY) {
            voice.speakGuidance(
                "Starting low obstacle guidance to $destinationName, ${option.distanceMeters} meters. " +
                    "Use alongside your white cane.",
            )
        }
        if (_state.value.guidanceMode != NavGuidanceMode.VOICE_ONLY) {
            haptics.pulseDirection(TurnDirection.STRAIGHT)
        }

        // Emit immediate first evaluation if we already have an origin coordinate.
        val lat = lastLat
        val lon = lastLon
        if (lat != null && lon != null) {
            tickNavigation(lat, lon)
        }
    }

    fun stopNavigation(silent: Boolean = false) {
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Throwable) {
        }
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Throwable) {
        }
        val wasActive = _state.value.isNavigating
        engine.stop()
        _state.value = _state.value.copy(
            isNavigating = false,
            isSearchingVoice = false,
            currentCue = null,
            statusMessage = null,
        )
        if (!silent && wasActive && _state.value.guidanceMode != NavGuidanceMode.HAPTICS_ONLY) {
            voice.speakGuidance("Navigation stopped.")
        }
    }

    fun release() {
        stopNavigation(silent = true)
        scope.cancel()
        voice.release()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR &&
            event.sensor.type != Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR
        ) {
            return
        }
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)
        val azimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()).toFloat()) + 360f) % 360f
        currentHeadingDeg = azimuthDeg
        if (_state.value.isNavigating) {
            val lat = lastLat
            val lon = lastLon
            if (lat != null && lon != null) {
                tickNavigation(lat, lon)
            } else {
                _state.value = _state.value.copy(headingDeg = azimuthDeg)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        lastLat = location.latitude
        lastLon = location.longitude
        if (location.hasBearing() && rotationSensor == null) {
            currentHeadingDeg = location.bearing
        }
        if (_state.value.isNavigating) {
            tickNavigation(location.latitude, location.longitude)
        }
    }

    @Deprecated("Required on older Android API levels")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) = Unit

    private fun tickNavigation(lat: Double, lon: Double) {
        val mode = _state.value.guidanceMode
        val cue = engine.evaluate(
            userLat = lat,
            userLon = lon,
            headingDeg = currentHeadingDeg,
            nowMs = SystemClock.elapsedRealtime(),
            guidanceMode = mode,
        ) ?: return

        if (cue.shouldVibrate) {
            haptics.pulseDirection(cue.turnDirection)
        }
        if (cue.shouldSpeak) {
            voice.speakGuidance(cue.spokenMessage)
        }

        _state.value = _state.value.copy(
            headingDeg = currentHeadingDeg,
            currentCue = cue,
            isNavigating = !cue.arrived,
            statusMessage = if (cue.arrived) "Arrived at ${_state.value.destinationName}" else _state.value.statusMessage,
        )

        if (cue.arrived) {
            try {
                sensorManager?.unregisterListener(this)
                locationManager?.removeUpdates(this)
            } catch (_: Throwable) {
            }
        }
    }
}
