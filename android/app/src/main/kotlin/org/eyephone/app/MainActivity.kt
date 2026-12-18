package org.eyephone.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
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
import org.eyephone.app.routing.LiveNavigationCoordinator
import org.eyephone.app.touchscreen.InvisibleTouchscreenCoordinator
import org.eyephone.app.touchscreen.TouchscreenMode
import org.eyephone.app.ui.AppDestination
import org.eyephone.app.ui.EyePhoneScreen
import org.eyephone.app.ui.RouteVoiceAction
import org.eyephone.app.voice.OfflineVoiceAgentCoordinator
import org.eyephone.app.voice.ProfileStore
import org.eyephone.core.tracker.IrisVoiceAgent
import org.eyephone.core.tracker.ListTargetKind
import org.eyephone.core.tracker.PanelPerspectiveSolver
import org.eyephone.core.tracker.UserProfile
import org.eyephone.core.tracker.VoiceCommand

class MainActivity : ComponentActivity() {
    private lateinit var coordinator: ReflexCoordinator
    private lateinit var touchscreenCoordinator: InvisibleTouchscreenCoordinator
    private lateinit var routePlanner: AccessibleRoutePlanner
    private lateinit var navCoordinator: LiveNavigationCoordinator
    private lateinit var profileStore: ProfileStore
    private lateinit var voiceAgent: OfflineVoiceAgentCoordinator
    private var pendingSurfaceProvider: Preview.SurfaceProvider? = null
    private var hasLocationPermission by mutableStateOf(false)
    private var hasMicPermission by mutableStateOf(false)
    private var userPausedVoice by mutableStateOf(false)
    private var userProfile by mutableStateOf(UserProfile())
    private var showProfileScreen by mutableStateOf(false)
    private var showSightedHud by mutableStateOf(false)
    private var activeTab by mutableStateOf(AppDestination.HOME)
    private var requestedTab by mutableStateOf<AppDestination?>(null)
    private var pendingRouteSearchQuery by mutableStateOf<String?>(null)
    private var routeVoiceActionNonce = 0
    private var pendingRouteVoiceAction by mutableStateOf<Pair<Int, RouteVoiceAction>?>(null)
    private var routeLocationRefreshNonce by mutableStateOf(0)

    private fun currentScreenKey(): String = if (showProfileScreen) "PROFILE" else activeTab.name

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

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            voiceAgent.startListening()
        }
    }

    private fun handleVoiceAgentCommand(command: VoiceCommand): String {
        return when (command) {
            VoiceCommand.OpenProfile -> {
                showProfileScreen = true
                "Opening your profile."
            }
            VoiceCommand.ReadProfile -> {
                showProfileScreen = true
                userProfile.formatForSpeech()
            }
            VoiceCommand.ReadEmergencyContact -> {
                showProfileScreen = true
                userProfile.formatEmergencyContactForSpeech()
            }
            VoiceCommand.ReadBloodGroup -> {
                showProfileScreen = true
                userProfile.formatBloodGroupForSpeech()
            }
            is VoiceCommand.UpdateName -> {
                userProfile = profileStore.save(userProfile.copy(name = command.value))
                showProfileScreen = true
                "Saved your name as ${command.value}."
            }
            is VoiceCommand.UpdateBloodGroup -> {
                userProfile = profileStore.save(userProfile.copy(bloodGroup = command.value))
                showProfileScreen = true
                "Saved your blood group as ${command.value}."
            }
            is VoiceCommand.UpdateMobilityAid -> {
                userProfile = profileStore.save(userProfile.copy(mobilityAid = command.value))
                showProfileScreen = true
                "Saved your mobility aid as ${command.value}."
            }
            is VoiceCommand.UpdateEmergencyContact -> {
                userProfile = profileStore.save(userProfile.copy(emergencyContactName = command.value))
                showProfileScreen = true
                "Saved emergency contact as ${command.value}."
            }
            is VoiceCommand.UpdateHomeAddress -> {
                userProfile = profileStore.save(userProfile.copy(homeAddress = command.value))
                showProfileScreen = true
                "Saved your home address as ${command.value}."
            }
            is VoiceCommand.OpenScreen -> {
                showProfileScreen = false
                val target = when (command.screen) {
                    "ROUTES" -> AppDestination.ROUTES
                    "IRIS" -> AppDestination.IRIS
                    "TOUCH" -> AppDestination.TOUCH
                    "SETTINGS" -> AppDestination.SETTINGS
                    else -> AppDestination.HOME
                }
                requestedTab = target
                val spokenName = when (target) {
                    AppDestination.HOME -> "Home"
                    AppDestination.ROUTES -> "Safe Routes"
                    AppDestination.IRIS -> "Iris Vision"
                    AppDestination.TOUCH -> "Touch Display"
                    AppDestination.SETTINGS -> "Settings"
                }
                "Opening $spokenName."
            }
            VoiceCommand.ReadCurrentScreen -> {
                if (showProfileScreen) {
                    "You are on your Profile screen."
                } else {
                    when (activeTab) {
                        AppDestination.HOME -> "You are on the Home screen."
                        AppDestination.ROUTES -> "You are on the Safe Routes screen."
                        AppDestination.IRIS -> "You are on the Iris Vision camera screen."
                        AppDestination.TOUCH -> "You are on the Touch Display appliance screen."
                        AppDestination.SETTINGS -> "You are on the Settings screen."
                    }
                }
            }
            VoiceCommand.StartReflex -> {
                showProfileScreen = false
                requestedTab = AppDestination.IRIS
                if (!coordinator.state.value.hasCameraPermission) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    "Requesting camera permission to start obstacle detection."
                } else {
                    touchscreenCoordinator.stop()
                    coordinator.start(this, if (showSightedHud) pendingSurfaceProvider else null)
                    "Starting offline obstacle detection."
                }
            }
            VoiceCommand.StopReflex -> {
                coordinator.stop()
                "Paused obstacle detection."
            }
            VoiceCommand.ReadScene -> {
                val reflex = coordinator.state.value
                if (!reflex.isRunning) {
                    "Iris camera is paused. Say start detection to scan ahead."
                } else {
                    val decision = reflex.navigationDecision
                    decision?.message ?: "No active obstacle detected ahead."
                }
            }
            is VoiceCommand.SetDebugHud -> {
                showSightedHud = command.visible
                if (command.visible) "Camera preview HUD shown." else "Camera preview HUD hidden."
            }
            is VoiceCommand.SearchPlace -> {
                showProfileScreen = false
                requestedTab = AppDestination.ROUTES
                pendingRouteSearchQuery = command.query
                "Searching for ${command.query} on Safe Routes."
            }
            is VoiceCommand.SelectListItem -> {
                if (currentScreenKey() == "TOUCH" || command.kind == ListTargetKind.PANEL) {
                    showProfileScreen = false
                    requestedTab = AppDestination.TOUCH
                    val panels = touchscreenCoordinator.state.value.registeredPanels
                    if (panels.isEmpty()) {
                        "No saved appliance panels yet. Say load sample panel or register panel."
                    } else {
                        val idx = if (command.index == -1) panels.lastIndex else command.index - 1
                        if (idx in panels.indices) {
                            touchscreenCoordinator.selectPanel(panels[idx].id)
                            "Selected panel ${idx + 1}, ${panels[idx].name}."
                        } else {
                            "There are only ${panels.size} saved panels."
                        }
                    }
                } else {
                    showProfileScreen = false
                    requestedTab = AppDestination.ROUTES
                    pendingRouteVoiceAction = (++routeVoiceActionNonce) to RouteVoiceAction.SelectItem(
                        index = command.index,
                        kind = command.kind,
                        startImmediately = command.startImmediately,
                    )
                    ""
                }
            }
            VoiceCommand.SelectSafestRoute -> {
                showProfileScreen = false
                requestedTab = AppDestination.ROUTES
                pendingRouteVoiceAction = (++routeVoiceActionNonce) to RouteVoiceAction.SelectSafest
                ""
            }
            VoiceCommand.ReadOptions -> {
                if (currentScreenKey() == "TOUCH") {
                    val panel = touchscreenCoordinator.state.value.selectedPanel
                    if (panel == null) {
                        "No panel selected yet. Say load sample panel."
                    } else {
                        val controls = panel.controls.take(8).joinToString(", ") { it.label }
                        "${panel.name} has buttons: $controls."
                    }
                } else {
                    showProfileScreen = false
                    requestedTab = AppDestination.ROUTES
                    pendingRouteVoiceAction = (++routeVoiceActionNonce) to RouteVoiceAction.ReadOptions
                    ""
                }
            }
            VoiceCommand.StartSelectedRoute -> {
                showProfileScreen = false
                requestedTab = AppDestination.ROUTES
                pendingRouteVoiceAction = (++routeVoiceActionNonce) to RouteVoiceAction.StartSelected
                ""
            }
            VoiceCommand.RefreshLocation -> {
                showProfileScreen = false
                requestedTab = AppDestination.ROUTES
                routeLocationRefreshNonce++
                "Refreshing your GPS location."
            }
            is VoiceCommand.TestDirectionHaptic -> {
                navCoordinator.testDirectionHaptic(command.direction)
                ""
            }
            is VoiceCommand.NavigateTo -> {
                showProfileScreen = false
                requestedTab = AppDestination.ROUTES
                if (coordinator.state.value.hasCameraPermission && !coordinator.state.value.isRunning) {
                    touchscreenCoordinator.stop()
                    coordinator.start(this, null)
                }
                navCoordinator.navigateByVoice(command.destination)
                "Searching low obstacle route to ${command.destination}."
            }
            VoiceCommand.StopNavigation -> {
                navCoordinator.stopNavigation(silent = true)
                "Navigation stopped."
            }
            VoiceCommand.ReadNextTurn -> {
                val nav = navCoordinator.state.value
                val cue = nav.currentCue
                if (!nav.isNavigating || cue == null) {
                    "No active route right now. Say go to followed by a place."
                } else {
                    "${cue.spokenMessage} ${cue.totalRemainingMeters} meters remaining."
                }
            }
            is VoiceCommand.SetNavGuidanceMode -> {
                navCoordinator.setGuidanceMode(command.mode)
                "Navigation set to ${command.mode.label}."
            }
            VoiceCommand.StartTouchCamera -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                if (!coordinator.state.value.hasCameraPermission) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    "Requesting camera permission for Touch Display."
                } else {
                    coordinator.stop()
                    touchscreenCoordinator.start(this, null)
                    "Starting Touch Display panel camera."
                }
            }
            VoiceCommand.StopTouchCamera -> {
                touchscreenCoordinator.stop()
                "Stopped Touch Display camera."
            }
            VoiceCommand.EnterTouchRegisterMode -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                touchscreenCoordinator.setMode(TouchscreenMode.REGISTER)
                "Switched Touch Display to Register Panel mode."
            }
            VoiceCommand.EnterTouchGuideMode -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                touchscreenCoordinator.setMode(TouchscreenMode.GUIDE)
                "Switched Touch Display to Guide Finger mode."
            }
            VoiceCommand.ToggleTouchVoice -> {
                touchscreenCoordinator.toggleSpeech()
                if (touchscreenCoordinator.state.value.speechEnabled) {
                    "Touch Display voice guidance enabled."
                } else {
                    "Touch Display voice guidance muted."
                }
            }
            is VoiceCommand.CaptureTouchPanel -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                val ok = touchscreenCoordinator.registerFromLiveOcr(command.panelName)
                if (ok) "Panel captured and saved." else "No button labels found inside the scan box yet."
            }
            VoiceCommand.LoadSampleTouchPanel -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                touchscreenCoordinator.addSampleMicrowavePanel()
                "Loaded sample microwave panel on Touch Display."
            }
            is VoiceCommand.FindTouchControl -> {
                showProfileScreen = false
                requestedTab = AppDestination.TOUCH
                val panel = touchscreenCoordinator.state.value.selectedPanel
                if (panel == null) {
                    "No appliance panel selected yet. Say load sample panel or register a panel first."
                } else {
                    val norm = PanelPerspectiveSolver.normalizeLabel(command.controlQuery)
                    val match = panel.controls.firstOrNull {
                        val cNorm = PanelPerspectiveSolver.normalizeLabel(it.label)
                        cNorm == norm || cNorm.contains(norm) || norm.contains(cNorm)
                    }
                    if (match != null) {
                        touchscreenCoordinator.setMode(TouchscreenMode.GUIDE)
                        touchscreenCoordinator.selectTargetControl(match.id)
                        "Target set to ${match.label} on ${panel.name}. Point your index finger at the panel."
                    } else {
                        "Could not find ${command.controlQuery} on ${panel.name}."
                    }
                }
            }
            VoiceCommand.CycleAudioMode -> {
                val next = coordinator.cycleAudioMode()
                "Audio mode changed to ${next.label}."
            }
            is VoiceCommand.SetFusedAudio -> {
                if (coordinator.state.value.experimentalDecisionAudioEnabled != command.enabled) {
                    coordinator.toggleExperimentalDecisionAudio()
                }
                if (command.enabled) "Experimental fused guidance audio enabled." else "Fused guidance switched to silent shadow mode."
            }
            is VoiceCommand.SetTorch -> {
                if (coordinator.state.value.autoTorchEnabled != command.enabled) {
                    coordinator.toggleAutoTorch()
                }
                if (command.enabled) "Auto torch enabled." else "Auto torch disabled."
            }
            VoiceCommand.PlaySpatialPing -> {
                coordinator.playCalibrationPing()
                "Playing left, center, right stereo calibration ping."
            }
            VoiceCommand.Help -> IrisVoiceAgent.screenHintsFor(currentScreenKey())
            is VoiceCommand.OfflineAnswer -> command.answer
            VoiceCommand.StopListening -> "Going to sleep."
            is VoiceCommand.Unknown -> {
                val hints = IrisVoiceAgent.screenHintsFor(currentScreenKey())
                if (command.rawText.isBlank()) {
                    "I did not hear a command. $hints"
                } else {
                    "I did not recognize that command. $hints"
                }
            }
        }
    }

    private fun toggleHeyIrisListening() {
        if (voiceAgent.state.value.isListeningEnabled) {
            userPausedVoice = true
            voiceAgent.stopListening()
            return
        }
        userPausedVoice = false
        if (!hasMicPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            voiceAgent.startListening()
        }
    }

    private val voiceDestinationLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                requestedTab = AppDestination.ROUTES
                navCoordinator.navigateByVoice(spoken)
            }
        }
    }

    private fun launchVoiceDestinationPrompt() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say where you want to go (e.g., Friends Colony in Nagpur)")
        }
        try {
            voiceDestinationLauncher.launch(intent)
        } catch (_: Throwable) {
            requestedTab = AppDestination.ROUTES
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                launchVoiceDestinationPrompt()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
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
        navCoordinator = LiveNavigationCoordinator(this, routePlanner)
        profileStore = ProfileStore(this)
        userProfile = profileStore.load()
        voiceAgent = OfflineVoiceAgentCoordinator(
            context = this,
            currentScreenProvider = { currentScreenKey() },
            onCommand = { cmd -> handleVoiceAgentCommand(cmd) },
        )

        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        coordinator.setCameraPermission(granted)

        hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMicPermission) {
            // Auto-start hands-free "Hey Iris" listening immediately on app launch.
            voiceAgent.startListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        hasLocationPermission =
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        setContent {
            val uiState by coordinator.state.collectAsStateWithLifecycle()
            val touchState by touchscreenCoordinator.state.collectAsStateWithLifecycle()
            val navState by navCoordinator.state.collectAsStateWithLifecycle()
            val voiceState by voiceAgent.state.collectAsStateWithLifecycle()
            EyePhoneScreen(
                state = uiState,
                touchState = touchState,
                navState = navState,
                voiceState = voiceState,
                userProfile = userProfile,
                showProfileScreen = showProfileScreen,
                showSightedHud = showSightedHud,
                onToggleSightedHud = { showSightedHud = !showSightedHud },
                onActiveTabChanged = { activeTab = it },
                externalRouteSearchQuery = pendingRouteSearchQuery,
                onConsumeExternalRouteSearch = { pendingRouteSearchQuery = null },
                pendingRouteVoiceAction = pendingRouteVoiceAction,
                onConsumeRouteVoiceAction = { pendingRouteVoiceAction = null },
                onSpeakRouteFeedback = { msg -> voiceAgent.speak(msg) },
                routeLocationRefreshNonce = routeLocationRefreshNonce,
                hasMicPermission = hasMicPermission,
                requestedTab = requestedTab,
                onConsumeRequestedTab = { requestedTab = null },
                onOpenProfile = { showProfileScreen = true },
                onCloseProfile = { showProfileScreen = false },
                onSaveProfile = { updated ->
                    userProfile = profileStore.save(updated)
                    voiceAgent.speak("Profile saved.")
                },
                onReadProfileAloud = { voiceAgent.speak(userProfile.formatForSpeech()) },
                onToggleHeyIris = { toggleHeyIrisListening() },
                onRunVoiceTestCommand = { cmd -> voiceAgent.runTextCommand(cmd) },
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
                onLaunchVoiceDestination = { launchVoiceDestinationPrompt() },
                onStartRouteNavigation = { destName, option, origin ->
                    // Automatically run the 3-model offline reflex (YOLO11n + MiDaS + DeepLabV3)
                    // alongside live GPS/compass turn-by-turn navigation so obstacles are guarded live.
                    if (uiState.hasCameraPermission && !uiState.isRunning) {
                        touchscreenCoordinator.stop()
                        coordinator.start(this, null)
                    }
                    navCoordinator.startNavigation(destName, option, origin)
                },
                onStopRouteNavigation = { navCoordinator.stopNavigation() },
                onSetNavGuidanceMode = { navCoordinator.setGuidanceMode(it) },
                onTestNavDirectionHaptic = { navCoordinator.testDirectionHaptic(it) },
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
                onToggleAutoTorch = { coordinator.toggleAutoTorch() },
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

    override fun onStart() {
        super.onStart()
        if (hasMicPermission && !userPausedVoice && !voiceAgent.state.value.isListeningEnabled) {
            voiceAgent.startListening()
        }
    }

    override fun onStop() {
        super.onStop()
        coordinator.stop()
        touchscreenCoordinator.stop()
        voiceAgent.stopListening()
    }

    override fun onDestroy() {
        coordinator.release()
        touchscreenCoordinator.release()
        navCoordinator.release()
        voiceAgent.release()
        super.onDestroy()
    }
}
