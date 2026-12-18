package org.eyephone.app

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eyephone.core.audio.HapticAlertEngine
import org.eyephone.core.audio.SpatialEarconEngine
import org.eyephone.core.audio.VoiceCueEngine
import org.eyephone.core.camera.CameraPipeline
import org.eyephone.core.camera.ImuMotionMonitor
import org.eyephone.core.camera.RgbFramePool
import org.eyephone.core.perception.DetectorStatus
import org.eyephone.core.perception.SceneDepth
import org.eyephone.core.perception.SurfaceDetector
import org.eyephone.core.perception.ProgressiveDepthSelector
import org.eyephone.core.perception.Yolo11LiteRtDetector
import org.eyephone.core.telemetry.AcceleratorTier
import org.eyephone.core.telemetry.AdaptiveFpsGovernor
import org.eyephone.core.telemetry.LatencySnapshot
import org.eyephone.core.telemetry.LatencyStats
import org.eyephone.core.telemetry.MotionState
import org.eyephone.core.telemetry.PipelineConfig
import org.eyephone.core.telemetry.ThermalLevel
import org.eyephone.core.tracker.DecisionSource
import org.eyephone.core.tracker.DepthEstimate
import org.eyephone.core.tracker.DepthSource
import org.eyephone.core.tracker.HazardSeverity
import org.eyephone.core.tracker.HazardTracker
import org.eyephone.core.tracker.LowLightTorchController
import org.eyephone.core.tracker.NavigationDecision
import org.eyephone.core.tracker.NavigationDecisionEngine
import org.eyephone.core.tracker.TrackedHazard

enum class AudioAlertMode(val label: String) {
    EARCONS_HAPTICS_SPEECH("Earcons + Haptics + Critical Speech"),
    EARCONS_AND_HAPTICS("Earcons + Haptics"),
    HAPTICS_ONLY("Haptics Only");

    fun next(): AudioAlertMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class ReflexUiState(
    val isRunning: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val audioMode: AudioAlertMode = AudioAlertMode.EARCONS_HAPTICS_SPEECH,
    val detectorStatus: DetectorStatus = DetectorStatus.ModelMissing(Yolo11LiteRtDetector.DEFAULT_MODEL_ASSET),
    val depthTier: DepthSource = DepthSource.PINHOLE_GEOMETRY,
    val motionState: MotionState = MotionState.WALKING,
    val thermalLevel: ThermalLevel = ThermalLevel.NOMINAL,
    val pipelineConfig: PipelineConfig = AdaptiveFpsGovernor.select(
        MotionState.WALKING,
        ThermalLevel.NOMINAL,
        AcceleratorTier.CPU_XNNPACK,
    ),
    val latency: LatencySnapshot = LatencySnapshot(0, 0f, 0f, 0f, 0f),
    val hazards: List<TrackedHazard> = emptyList(),
    val focus: TrackedHazard? = null,
    val recent: List<TrackedHazard> = emptyList(),
    val navigationDecision: NavigationDecision? = null,
    val experimentalDecisionAudioEnabled: Boolean = false,
    val autoTorchEnabled: Boolean = true,
    val isTorchOn: Boolean = false,
    val lastError: String? = null,
)

/**
 * Coordinates Brain 1 (Fast Reflex): CameraX + IMU -> LiteRT YOLO11n -> DepthProvider ->
 * HazardTracker -> SpatialEarcon / Haptics / Critical Speech.
 */
class ReflexCoordinator(context: Context) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val imuMonitor = ImuMotionMonitor(appContext)
    private val cameraPipeline = CameraPipeline(appContext)
    private val detector = Yolo11LiteRtDetector(appContext)
    private val depthProvider = ProgressiveDepthSelector.selectDefault()
    private val framePool = RgbFramePool(detector.modelInputSizePx)
    private val tracker = HazardTracker()
    private val decisionEngine = NavigationDecisionEngine()
    private val torchController = LowLightTorchController()
    private val sceneDepth = SceneDepth(appContext, detector.modelInputSizePx)
    private val surfaces = SurfaceDetector(appContext, detector.modelInputSizePx)
    val surfaceViews = surfaces.views
    val depthViews = sceneDepth.views
    private val latencyStats = LatencyStats(capacity = 60)

    private val earconEngine = SpatialEarconEngine(appContext)
    private val hapticEngine = HapticAlertEngine(appContext)
    private val voiceEngine = VoiceCueEngine(appContext)

    private val depthScratch = ArrayList<DepthEstimate>(24)
    @Volatile private var currentThermal: ThermalLevel = ThermalLevel.NOMINAL

    private val thermalListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            currentThermal = mapThermalStatus(status)
        }
    } else {
        null
    }

    private val activeAcceleratorTier: AcceleratorTier
        get() = (detector.status as? DetectorStatus.Ready)?.tier ?: AcceleratorTier.CPU_XNNPACK

    private val _state = MutableStateFlow(
        ReflexUiState(
            detectorStatus = detector.status,
            depthTier = depthProvider.tier,
            pipelineConfig = AdaptiveFpsGovernor.select(
                MotionState.WALKING,
                ThermalLevel.NOMINAL,
                activeAcceleratorTier,
            ),
        ),
    )
    val state: StateFlow<ReflexUiState> = _state.asStateFlow()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener is PowerManager.OnThermalStatusChangedListener) {
            try {
                powerManager?.addThermalStatusListener(thermalListener)
            } catch (_: Throwable) {
            }
        }
    }

    fun setCameraPermission(granted: Boolean) {
        _state.value = _state.value.copy(hasCameraPermission = granted)
    }

    fun cycleAudioMode(): AudioAlertMode {
        val next = _state.value.audioMode.next()
        _state.value = _state.value.copy(audioMode = next)
        return next
    }

    fun toggleExperimentalDecisionAudio(): Boolean {
        val next = !_state.value.experimentalDecisionAudioEnabled
        _state.value = _state.value.copy(experimentalDecisionAudioEnabled = next)
        return next
    }

    fun toggleAutoTorch(): Boolean {
        val next = !_state.value.autoTorchEnabled
        if (!next) {
            torchController.reset()
            cameraPipeline.setTorchEnabled(false)
        }
        _state.value = _state.value.copy(
            autoTorchEnabled = next,
            isTorchOn = if (next) _state.value.isTorchOn else false,
        )
        return next
    }

    fun playCalibrationPing() {
        earconEngine.playSpatialCalibrationPing()
    }

    fun start(lifecycleOwner: LifecycleOwner, surfaceProvider: Preview.SurfaceProvider?) {
        if (!_state.value.hasCameraPermission || _state.value.isRunning) return
        tracker.reset()
        decisionEngine.reset()
        torchController.reset()
        latencyStats.reset()
        sceneDepth.start()
        surfaces.start()
        imuMonitor.start()
        _state.value = _state.value.copy(
            isRunning = true,
            lastError = null,
            recent = emptyList(),
            navigationDecision = null,
        )

        cameraPipeline.start(
            lifecycleOwner = lifecycleOwner,
            surfaceProvider = surfaceProvider,
            onFrame = { image, tsMs -> processFrame(image, tsMs) },
            onError = { err ->
                _state.value = _state.value.copy(lastError = err.message ?: "Camera error")
            },
        )
    }

    fun stop() {
        cameraPipeline.stop()
        sceneDepth.reset()
        surfaces.reset()
        imuMonitor.stop()
        tracker.reset()
        decisionEngine.reset()
        torchController.reset()
        _state.value = _state.value.copy(
            isRunning = false,
            hazards = emptyList(),
            focus = null,
            navigationDecision = null,
            isTorchOn = false,
        )
    }

    fun release() {
        stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener is PowerManager.OnThermalStatusChangedListener) {
            try {
                powerManager?.removeThermalStatusListener(thermalListener)
            } catch (_: Throwable) {
            }
        }
        cameraPipeline.release()
        sceneDepth.close()
        surfaces.close()
        detector.release()
        earconEngine.release()
        voiceEngine.release()
    }

    private fun rememberFocus(
        focus: TrackedHazard?,
        recent: List<TrackedHazard>,
    ): List<TrackedHazard> {
        if (focus == null || recent.firstOrNull()?.trackId == focus.trackId) return recent
        return listOf(focus) + recent.filter { it.trackId != focus.trackId }.take(4)
    }

    private fun processFrame(image: ImageProxy, timestampMs: Long) {
        val startNs = System.nanoTime()
        val motion = imuMonitor.motionState
        val config = AdaptiveFpsGovernor.select(
            motion = motion,
            thermal = currentThermal,
            accelerator = activeAcceleratorTier,
        )
        cameraPipeline.targetFps = config.targetFps

        val inputSize = detector.modelInputSizePx
        val rgbaPlane = image.planes[0]
        val rgbBuffer = framePool.packRgbaToRgb(
            rgbaBuffer = rgbaPlane.buffer,
            srcWidth = image.width,
            srcHeight = image.height,
            rowStride = rgbaPlane.rowStride,
            dstSize = inputSize,
        )

        // Zero-alloc sampled luma check for automatic low-light torch while moving.
        val avgLuma = sampleAverageLuma(rgbBuffer, inputSize)
        val wantsTorch = torchController.evaluate(
            avgLuma = avgLuma,
            nowMs = timestampMs,
            isMoving = motion != MotionState.STATIONARY,
            autoEnabled = _state.value.autoTorchEnabled,
            ambientLux = imuMonitor.ambientLux,
        )
        cameraPipeline.setTorchEnabled(wantsTorch)

        sceneDepth.offer(rgbBuffer, config.enableMlDepth, motion == MotionState.STATIONARY, timestampMs)
        surfaces.offer(rgbBuffer, config.enableMlDepth, currentThermal >= ThermalLevel.LIGHT, timestampMs)
        val detections = detector.detect(rgbBuffer)
        depthScratch.clear()
        val pitch = imuMonitor.pitchRad
        val fov = cameraPipeline.verticalFovRad
        for (i in detections.indices) {
            val det = detections[i]
            depthScratch.add(depthProvider.estimate(det.box, det.label, pitch, fov))
        }

        val update = tracker.update(detections, depthScratch, timestampMs)
        val decision = decisionEngine.evaluate(
            nowMs = timestampMs,
            trackerUpdate = update,
            depth = sceneDepth.latestObservation,
            surface = surfaces.latestObservation,
            isTurningRapidly = imuMonitor.isTurningRapidly,
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f
        latencyStats.record(elapsedMs, timestampMs)

        val mode = _state.value.audioMode
        val cue = update.primaryCue
        if (cue != null) {
            if (mode != AudioAlertMode.HAPTICS_ONLY) {
                earconEngine.playCue(cue.distanceMeters, cue.bearing, cue.severity)
            }
            hapticEngine.pulse(cue.severity)
            if (cue.shouldSpeak && mode == AudioAlertMode.EARCONS_HAPTICS_SPEECH && config.speechEnabled) {
                if (cue.label.equals("person", ignoreCase = true) && decision.source == DecisionSource.OBJECT_TRACKER) {
                    voiceEngine.speakGuidance(decision.message)
                } else {
                    voiceEngine.speakCritical(cue.label, cue.distanceMeters, cue.bearing)
                }
            }
        } else if (_state.value.experimentalDecisionAudioEnabled && decision.shouldEmitAudio &&
            (decision.source == DecisionSource.STRUCTURAL_HAZARD || decision.source == DecisionSource.UNKNOWN_OBSTACLE)
        ) {
            val nominalCueDist = if (decision.severity == HazardSeverity.URGENT) 1.8f else 2.6f
            if (mode != AudioAlertMode.HAPTICS_ONLY) {
                earconEngine.playCue(nominalCueDist, decision.bearing, decision.severity)
            }
            hapticEngine.pulse(decision.severity)
            if (decision.shouldSpeak && mode == AudioAlertMode.EARCONS_HAPTICS_SPEECH && config.speechEnabled) {
                voiceEngine.speakGuidance(decision.message)
            }
        }

        _state.value = _state.value.copy(
            detectorStatus = detector.status,
            motionState = motion,
            thermalLevel = currentThermal,
            pipelineConfig = config,
            latency = latencyStats.snapshot(),
            hazards = update.hazards,
            focus = update.focus,
            recent = rememberFocus(update.focus, _state.value.recent),
            navigationDecision = decision,
            isTorchOn = wantsTorch,
            lastError = null,
        )
    }

    /** Samples packed RGB luma on a 16-pixel stride (< 0.05 ms, zero heap allocations). */
    private fun sampleAverageLuma(rgb: java.nio.ByteBuffer, size: Int): Float {
        val totalPixels = size * size
        if (totalPixels <= 0) return 128f
        val stride = 16
        var sum = 0L
        var count = 0
        var px = 0
        while (px < totalPixels) {
            val offset = px * 3
            val r = rgb.get(offset).toInt() and 0xFF
            val g = rgb.get(offset + 1).toInt() and 0xFF
            val b = rgb.get(offset + 2).toInt() and 0xFF
            sum += (r + 2 * g + b) shr 2
            count++
            px += stride
        }
        return if (count > 0) sum.toFloat() / count else 128f
    }

    private fun mapThermalStatus(status: Int): ThermalLevel {
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NOMINAL
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.CRITICAL
            else -> ThermalLevel.NOMINAL
        }
    }
}
