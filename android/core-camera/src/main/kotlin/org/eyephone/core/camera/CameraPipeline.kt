package org.eyephone.core.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors
import kotlin.math.atan

/**
 * CameraX pipeline configured with `STRATEGY_KEEP_ONLY_LATEST` and RGBA_8888 output so stale
 * frames never queue up during CPU inference.
 */
class CameraPipeline(private val context: Context) {
    private val analysisExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "eyePhone-CameraAnalysis").apply { priority = Thread.NORM_PRIORITY + 1 }
    }
    private var cameraProvider: ProcessCameraProvider? = null
    @Volatile private var boundCamera: Camera? = null
    @Volatile private var torchEnabledState: Boolean = false

    val hasFlashUnit: Boolean
        get() = boundCamera?.cameraInfo?.hasFlashUnit() == true

    @Volatile
    var targetFps: Int = 12

    @Volatile
    var verticalFovRad: Float = DEFAULT_VERTICAL_FOV_RAD
        private set

    private var lastDispatchedMs: Long = 0L

    fun start(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider?,
        onFrame: (ImageProxy, Long) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        verticalFovRad = queryRearVerticalFovRad()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider
                    bindUseCases(provider, lifecycleOwner, surfaceProvider, onFrame, onError)
                } catch (t: Throwable) {
                    onError(t)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun setTorchEnabled(enabled: Boolean) {
        if (torchEnabledState == enabled) return
        val cam = boundCamera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        try {
            cam.cameraControl.enableTorch(enabled)
            torchEnabledState = enabled
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        setTorchEnabled(false)
        torchEnabledState = false
        boundCamera = null
        cameraProvider?.unbindAll()
    }

    fun release() {
        stop()
        analysisExecutor.shutdownNow()
    }

    private fun bindUseCases(
        provider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider?,
        onFrame: (ImageProxy, Long) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        provider.unbindAll()

        val selector = CameraSelector.DEFAULT_BACK_CAMERA
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                ),
            )
            .build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            // Align detector bearings with the portrait preview, including rotated sensors.
            .setOutputImageRotationEnabled(true)
            .build()

        analysis.setAnalyzer(analysisExecutor) { image ->
            val nowMs = SystemClock.elapsedRealtime()
            val minIntervalMs = (1000L / targetFps.coerceAtLeast(1))
            if (nowMs - lastDispatchedMs < minIntervalMs) {
                image.close()
                return@setAnalyzer
            }
            lastDispatchedMs = nowMs
            try {
                onFrame(image, nowMs)
            } catch (t: Throwable) {
                onError(t)
            } finally {
                image.close()
            }
        }

        boundCamera = if (surfaceProvider != null) {
            val preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()
                .also { it.surfaceProvider = surfaceProvider }
            provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
        } else {
            provider.bindToLifecycle(lifecycleOwner, selector, analysis)
        }
        torchEnabledState = false
    }

    private fun queryRearVerticalFovRad(): Float {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return DEFAULT_VERTICAL_FOV_RAD
            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing != CameraCharacteristics.LENS_FACING_BACK) continue
                val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null && focalLengths[0] > 0f) {
                    val fov = 2f * atan((sensorSize.height / (2f * focalLengths[0])).toDouble()).toFloat()
                    if (fov.isFinite() && fov in 0.3f..2.2f) return fov
                }
            }
            DEFAULT_VERTICAL_FOV_RAD
        } catch (_: Throwable) {
            DEFAULT_VERTICAL_FOV_RAD
        }
    }

    private companion object {
        const val DEFAULT_VERTICAL_FOV_RAD = 0.9075712f // ~52 degrees
    }
}
