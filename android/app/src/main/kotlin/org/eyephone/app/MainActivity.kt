package org.eyephone.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Preview
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.eyephone.app.ui.EyePhoneScreen

class MainActivity : ComponentActivity() {
    private lateinit var coordinator: ReflexCoordinator
    private var pendingSurfaceProvider: Preview.SurfaceProvider? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        coordinator.setCameraPermission(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        coordinator = ReflexCoordinator(this)

        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        coordinator.setCameraPermission(granted)

        setContent {
            val uiState by coordinator.state.collectAsStateWithLifecycle()
            EyePhoneScreen(
                state = uiState,
                depthViews = coordinator.depthViews,
                surfaceViews = coordinator.surfaceViews,
                onRequestPermission = {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onToggleReflex = { surface ->
                    pendingSurfaceProvider = surface
                    if (uiState.isRunning) {
                        coordinator.stop()
                    } else {
                        coordinator.start(this, pendingSurfaceProvider)
                    }
                },
                onCycleAudioMode = { coordinator.cycleAudioMode() },
                onPlayCalibrationPing = { coordinator.playCalibrationPing() },
            )
        }
    }

    override fun onStop() {
        super.onStop()
        coordinator.stop()
    }

    override fun onDestroy() {
        coordinator.release()
        super.onDestroy()
    }
}
