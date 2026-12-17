package org.eyephone.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Preview
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.eyephone.app.routing.AccessibleRoutePlanner
import org.eyephone.app.touchscreen.InvisibleTouchscreenCoordinator
import org.eyephone.app.ui.EyePhoneScreen

class MainActivity : ComponentActivity() {
    private lateinit var coordinator: ReflexCoordinator
    private lateinit var touchscreenCoordinator: InvisibleTouchscreenCoordinator
    private lateinit var routePlanner: AccessibleRoutePlanner
    private var pendingSurfaceProvider: Preview.SurfaceProvider? = null
    private var hasLocationPermission by mutableStateOf(false)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        coordinator.setCameraPermission(granted)
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasLocationPermission =
            results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        coordinator = ReflexCoordinator(this)
        touchscreenCoordinator = InvisibleTouchscreenCoordinator(this)
        routePlanner = AccessibleRoutePlanner(this)

        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        coordinator.setCameraPermission(granted)

        hasLocationPermission =
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        setContent {
            val uiState by coordinator.state.collectAsStateWithLifecycle()
            val touchState by touchscreenCoordinator.state.collectAsStateWithLifecycle()
            EyePhoneScreen(
                state = uiState,
                touchState = touchState,
                touchFingertip = touchscreenCoordinator.liveFingertip,
                depthViews = coordinator.depthViews,
                surfaceViews = coordinator.surfaceViews,
                routePlanner = routePlanner,
                hasLocationPermission = hasLocationPermission,
                onRequestPermission = {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onRequestLocationPermission = {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                },
                onToggleReflex = { surface ->
                    pendingSurfaceProvider = surface
                    if (uiState.isRunning) {
                        coordinator.stop()
                    } else {
                        touchscreenCoordinator.stop()
                        coordinator.start(this, pendingSurfaceProvider)
                    }
                },
                onStartReflexIfNeeded = { surface ->
                    pendingSurfaceProvider = surface
                    if (!uiState.isRunning && uiState.hasCameraPermission) {
                        touchscreenCoordinator.stop()
                        coordinator.start(this, pendingSurfaceProvider)
                    }
                },
                onCycleAudioMode = { coordinator.cycleAudioMode() },
                onToggleDecisionAudio = { coordinator.toggleExperimentalDecisionAudio() },
                onPlayCalibrationPing = { coordinator.playCalibrationPing() },
                onStartTouchCamera = { surface ->
                    coordinator.stop()
                    touchscreenCoordinator.start(this, surface)
                },
                onStopTouchCamera = { touchscreenCoordinator.stop() },
                onSetTouchMode = { touchscreenCoordinator.setMode(it) },
                onSelectTouchPanel = { touchscreenCoordinator.selectPanel(it) },
                onSelectTouchTarget = { touchscreenCoordinator.selectTargetControl(it) },
                onRegisterTouchPanel = { touchscreenCoordinator.registerFromLiveOcr(it) },
                onAddSampleTouchPanel = { touchscreenCoordinator.addSampleMicrowavePanel() },
                onDeleteTouchPanel = { touchscreenCoordinator.deletePanel(it) },
                onToggleTouchSpeech = { touchscreenCoordinator.toggleSpeech() },
                onSimulateTouchFingertip = { touchscreenCoordinator.simulateFingertipAt(it) },
            )
        }
    }

    override fun onStop() {
        super.onStop()
        coordinator.stop()
        touchscreenCoordinator.stop()
    }

    override fun onDestroy() {
        coordinator.release()
        touchscreenCoordinator.release()
        super.onDestroy()
    }
}
