package org.eyephone.app.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eyephone.core.audio.HapticAlertEngine
import org.eyephone.core.audio.VoiceCueEngine
import org.eyephone.core.tracker.IrisVoiceAgent
import org.eyephone.core.tracker.TurnDirection
import org.eyephone.core.tracker.VoiceCommand
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

enum class VoiceAgentStatus(val label: String) {
    LOADING_MODEL("Loading Offline Voice Model…"),
    IDLE("Hey Iris Paused"),
    LISTENING_WAKE_WORD("Listening for \"Hey Iris\"…"),
    LISTENING_COMMAND("Listening for Command…"),
    UNAVAILABLE("Offline Voice Unavailable"),
}

data class VoiceAgentUiState(
    val status: VoiceAgentStatus = VoiceAgentStatus.IDLE,
    val isModelReady: Boolean = false,
    val isListeningEnabled: Boolean = false,
    val liveTranscript: String = "",
    val lastCommandSummary: String = "",
    val lastError: String? = null,
)

/**
 * 100% offline two-stage "Hey Iris" voice agent powered by Vosk:
 * - Stage 1 (Wake Grammar): restricts Vosk's search graph strictly to "hey iris" + core
 *   single-breath commands + "[unk]" so "Hey Iris" is never dropped or rewritten to random words.
 * - Stage 2 (Full Vocabulary): opens unconstrained offline speech recognition after "Hey Iris"
 *   for natural sentences, names, addresses, and destinations.
 */
class OfflineVoiceAgentCoordinator(
    context: Context,
    private val currentScreenProvider: () -> String = { "HOME" },
    private val onCommand: (VoiceCommand) -> String?,
) : RecognitionListener {
    private val appContext = context.applicationContext
    private val haptics = HapticAlertEngine(appContext)
    private val voice = VoiceCueEngine(appContext)
    private val semanticClassifier = SemanticIntentClassifier(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var voskModel: Model? = null
    private var speechService: SpeechService? = null
    private var modelInitStarted = false
    private var inFullCommandStage = false
    private var isSpeakingTts = false
    private var commandTimeoutRunnable: Runnable? = null
    private var resumeAfterTtsRunnable: Runnable? = null
    private var ttsSafetyRunnable: Runnable? = null
    private var partialWakeCommitRunnable: Runnable? = null

    @Volatile private var lastWakeTriggerMs: Long = 0L

    private val _state = MutableStateFlow(VoiceAgentUiState())
    val state: StateFlow<VoiceAgentUiState> = _state.asStateFlow()

    fun preloadModel() {
        semanticClassifier.initAsync()
        if (modelInitStarted) return
        modelInitStarted = true
        _state.value = _state.value.copy(status = VoiceAgentStatus.LOADING_MODEL, lastError = null)
        StorageService.unpack(
            appContext,
            ASSET_MODEL_DIR,
            UNPACK_TARGET_DIR,
            { model ->
                voskModel = model
                val wantsListen = _state.value.isListeningEnabled
                _state.value = _state.value.copy(
                    isModelReady = true,
                    status = if (wantsListen) VoiceAgentStatus.LISTENING_WAKE_WORD else VoiceAgentStatus.IDLE,
                    lastError = null,
                )
                if (wantsListen) {
                    startWakeWordStage()
                }
            },
            { exception ->
                Log.w(TAG, "Failed to unpack offline Vosk model", exception)
                _state.value = _state.value.copy(
                    isModelReady = false,
                    isListeningEnabled = false,
                    status = VoiceAgentStatus.UNAVAILABLE,
                    lastError = "Offline voice model failed to load: ${exception.message}",
                )
            },
        )
    }

    fun startListening() {
        _state.value = _state.value.copy(isListeningEnabled = true, lastError = null)
        if (voskModel == null) {
            preloadModel()
            return
        }
        startWakeWordStage()
    }

    fun stopListening() {
        cancelCommandTimeout()
        cancelPendingResume()
        inFullCommandStage = false
        isSpeakingTts = false
        stopVoskService()
        _state.value = _state.value.copy(
            isListeningEnabled = false,
            status = if (voskModel != null) VoiceAgentStatus.IDLE else _state.value.status,
            liveTranscript = "",
        )
    }

    /**
     * Speaks [message] while physically stopping the Vosk microphone so Iris can NEVER
     * hear her own speaker output or trigger actions from her own voice.
     */
    fun speak(message: String, resumeIntoCommandStage: Boolean = false) {
        if (message.isBlank()) {
            if (_state.value.isListeningEnabled) {
                if (resumeIntoCommandStage) startFullCommandStage() else startWakeWordStage()
            }
            return
        }
        mainHandler.post {
            cancelCommandTimeout()
            cancelPendingResume()
            isSpeakingTts = true
            // Physically close AudioRecord/Vosk before TTS starts so zero echo enters the buffer.
            stopVoskService()

            val finishAndResume = {
                mainHandler.post {
                    if (!isSpeakingTts) return@post
                    isSpeakingTts = false
                    cancelPendingResume()
                    if (!_state.value.isListeningEnabled) return@post
                    val settleMs = if (resumeIntoCommandStage) FAST_YES_SETTLE_MS else ECHO_SETTLE_DELAY_MS
                    val resumeTask = Runnable {
                        if (_state.value.isListeningEnabled && !isSpeakingTts) {
                            if (resumeIntoCommandStage) {
                                startFullCommandStage()
                            } else {
                                startWakeWordStage()
                            }
                        }
                    }
                    resumeAfterTtsRunnable = resumeTask
                    mainHandler.postDelayed(resumeTask, settleMs)
                }
            }

            // Safety fallback in case a device TTS engine ever drops the onDone callback.
            val safety = Runnable { finishAndResume() }
            ttsSafetyRunnable = safety
            mainHandler.postDelayed(safety, MAX_TTS_WAIT_MS)

            voice.speakGuidance(message) {
                finishAndResume()
            }
        }
    }

    /** Executes a command directly (for quick test chips or UI buttons). */
    fun runTextCommand(rawText: String) {
        val wake = IrisVoiceAgent.detectWakeWord(rawText)
        val cmdText = if (wake.detected && wake.trailingCommand.isNotBlank()) wake.trailingCommand else rawText
        val parsed = resolveCommand(cmdText)
        executeCommand(parsed, cmdText)
    }

    /**
     * Resolves an offline spoken command using a two-layer NLU stack:
     * 1. Fast pure-Kotlin slot & fuzzy matcher (< 1 ms) for exact/parameterized intents.
     * 2. Offline MediaPipe TextEmbedder (`universal_sentence_encoder.tflite`, ~15 ms)
     *    for unseen natural phrasings matched by semantic cosine similarity.
     */
    private fun resolveCommand(cmdText: String): VoiceCommand {
        val primary = IrisVoiceAgent.parseCommand(cmdText)
        if (primary !is VoiceCommand.Unknown) return primary
        return semanticClassifier.classify(cmdText, currentScreenProvider()) ?: primary
    }

    fun release() {
        cancelCommandTimeout()
        cancelPendingResume()
        stopVoskService()
        semanticClassifier.release()
        try {
            voskModel?.close()
        } catch (_: Throwable) {
        }
        voskModel = null
        voice.release()
    }

    /** Stage 1: Restricted JSON grammar so "Hey Iris" is never mis-decoded into unrelated words. */
    private fun startWakeWordStage() {
        val model = voskModel ?: return
        cancelCommandTimeout()
        stopVoskService()
        inFullCommandStage = false
        try {
            val recognizer = Recognizer(model, SAMPLE_RATE_HZ, WAKE_GRAMMAR_JSON)
            val service = SpeechService(recognizer, SAMPLE_RATE_HZ)
            service.startListening(this)
            speechService = service
            _state.value = _state.value.copy(
                status = VoiceAgentStatus.LISTENING_WAKE_WORD,
                lastError = null,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to start Stage 1 Vosk grammar recognizer", t)
            _state.value = _state.value.copy(
                isListeningEnabled = false,
                status = VoiceAgentStatus.UNAVAILABLE,
                lastError = "Microphone error: ${t.message}",
            )
        }
    }

    /** Stage 2: Full-vocabulary recognizer for natural sentences after "Hey Iris". */
    private fun startFullCommandStage() {
        val model = voskModel ?: return
        cancelCommandTimeout()
        stopVoskService()
        inFullCommandStage = true
        try {
            val recognizer = Recognizer(model, SAMPLE_RATE_HZ)
            val service = SpeechService(recognizer, SAMPLE_RATE_HZ)
            service.startListening(this)
            speechService = service
            _state.value = _state.value.copy(
                status = VoiceAgentStatus.LISTENING_COMMAND,
                liveTranscript = "Listening…",
                lastError = null,
            )
            val timeout = Runnable {
                if (inFullCommandStage && _state.value.isListeningEnabled) {
                    startWakeWordStage()
                }
            }
            commandTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, COMMAND_WINDOW_MS)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to start Stage 2 Vosk full recognizer", t)
            startWakeWordStage()
        }
    }

    private fun stopVoskService() {
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (_: Throwable) {
        }
        speechService = null
    }

    private fun cancelCommandTimeout() {
        commandTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        commandTimeoutRunnable = null
    }

    private fun cancelPendingResume() {
        resumeAfterTtsRunnable?.let { mainHandler.removeCallbacks(it) }
        resumeAfterTtsRunnable = null
        ttsSafetyRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsSafetyRunnable = null
        partialWakeCommitRunnable?.let { mainHandler.removeCallbacks(it) }
        partialWakeCommitRunnable = null
    }

    override fun onPartialResult(hypothesis: String?) {
        if (isSpeakingTts) return
        val text = cleanTranscript(extractField(hypothesis, "partial"))
        if (text.isBlank()) return

        if (inFullCommandStage) {
            _state.value = _state.value.copy(
                status = VoiceAgentStatus.LISTENING_COMMAND,
                liveTranscript = text,
            )
        } else {
            val wake = IrisVoiceAgent.detectWakeWord(text)
            if (wake.detected) {
                _state.value = _state.value.copy(
                    status = VoiceAgentStatus.LISTENING_COMMAND,
                    liveTranscript = text,
                )
                // Cancel any prior partial commit timer whenever the partial transcript grows.
                partialWakeCommitRunnable?.let { mainHandler.removeCallbacks(it) }
                partialWakeCommitRunnable = null

                // If user said just "Hey Iris" (no trailing words), commit after 280ms instead of
                // waiting ~1.5s for Vosk's end-of-utterance silence timeout!
                if (wake.trailingCommand.isBlank()) {
                    val commitTask = Runnable {
                        val now = SystemClock.elapsedRealtime()
                        if (!inFullCommandStage && !isSpeakingTts && _state.value.isListeningEnabled &&
                            now - lastWakeTriggerMs >= WAKE_DEBOUNCE_MS
                        ) {
                            lastWakeTriggerMs = now
                            haptics.pulseDirection(TurnDirection.STRAIGHT)
                            speak("Yes?", resumeIntoCommandStage = true)
                        }
                    }
                    partialWakeCommitRunnable = commitTask
                    mainHandler.postDelayed(commitTask, PARTIAL_WAKE_COMMIT_MS)
                }
            }
        }
    }

    override fun onResult(hypothesis: String?) {
        if (isSpeakingTts) return
        partialWakeCommitRunnable?.let { mainHandler.removeCallbacks(it) }
        partialWakeCommitRunnable = null
        val now = SystemClock.elapsedRealtime()
        val text = cleanTranscript(extractField(hypothesis, "text"))
        if (text.isBlank()) return

        if (!inFullCommandStage) {
            // Stage 1 (Wake Grammar)
            val wake = IrisVoiceAgent.detectWakeWord(text)
            if (!wake.detected) return
            if (now - lastWakeTriggerMs < WAKE_DEBOUNCE_MS) return
            lastWakeTriggerMs = now

            if (wake.trailingCommand.isNotBlank()) {
                // Single-breath command like "Hey Iris open my profile" -> execute immediately!
                haptics.pulseDirection(TurnDirection.STRAIGHT)
                val parsed = resolveCommand(wake.trailingCommand)
                executeCommand(parsed, wake.trailingCommand)
            } else {
                // Wake word alone ("Hey Iris") -> speak "Yes?" with mic stopped, then open Stage 2!
                haptics.pulseDirection(TurnDirection.STRAIGHT)
                speak("Yes?", resumeIntoCommandStage = true)
            }
        } else {
            // Stage 2 (Full Vocabulary Command)
            val wake = IrisVoiceAgent.detectWakeWord(text)
            val cmdText = if (wake.detected && wake.trailingCommand.isNotBlank()) {
                wake.trailingCommand
            } else if (wake.detected) {
                return
            } else {
                text
            }
            val parsed = resolveCommand(cmdText)
            executeCommand(parsed, cmdText)
        }
    }

    override fun onFinalResult(hypothesis: String?) {
        onResult(hypothesis)
    }

    override fun onError(exception: Exception?) {
        Log.w(TAG, "Vosk recognition error", exception)
        _state.value = _state.value.copy(lastError = exception?.message)
    }

    override fun onTimeout() {
        if (_state.value.isListeningEnabled) {
            mainHandler.post { startWakeWordStage() }
        }
    }

    private fun executeCommand(command: VoiceCommand, rawText: String) {
        if (command is VoiceCommand.StopListening) {
            mainHandler.post {
                stopListening()
                voice.speakGuidance("Going to sleep. Tap Start Hey Iris anytime to wake me.")
            }
            return
        }
        mainHandler.post {
            val reply = onCommand(command)
            _state.value = _state.value.copy(
                liveTranscript = rawText,
                lastCommandSummary = reply ?: rawText,
            )
            if (!reply.isNullOrBlank()) {
                // Stops mic during TTS playback and cleanly restarts Stage 1 after onDone + echo settle.
                speak(reply, resumeIntoCommandStage = false)
            } else if (_state.value.isListeningEnabled && inFullCommandStage) {
                startWakeWordStage()
            } else if (_state.value.isListeningEnabled) {
                _state.value = _state.value.copy(status = VoiceAgentStatus.LISTENING_WAKE_WORD)
            }
        }
    }

    private fun cleanTranscript(raw: String): String {
        return raw.replace("[unk]", "", ignoreCase = true).trim().replace(Regex("\\s+"), " ")
    }

    private fun extractField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString(key, "").trim()
        } catch (_: Throwable) {
            ""
        }
    }

    private companion object {
        const val TAG = "OfflineVoiceAgent"
        const val ASSET_MODEL_DIR = "models/vosk-en"
        const val UNPACK_TARGET_DIR = "vosk-en"
        const val SAMPLE_RATE_HZ = 16_000.0f
        const val COMMAND_WINDOW_MS = 8_500L
        const val WAKE_DEBOUNCE_MS = 900L
        const val PARTIAL_WAKE_COMMIT_MS = 280L
        const val FAST_YES_SETTLE_MS = 140L
        const val ECHO_SETTLE_DELAY_MS = 320L
        const val MAX_TTS_WAIT_MS = 12_000L

        /**
         * Stage 1 constrained grammar: keeps wake word "hey iris" rock-solid while supporting
         * instant single-breath commands and discarding unrelated speech into "[unk]".
         */
        const val WAKE_GRAMMAR_JSON = """[
            "hey iris",
            "hi iris",
            "ok iris",
            "hello iris",
            "hey iris open my profile",
            "hey iris read my profile",
            "hey iris show my profile",
            "hey iris read emergency contact",
            "hey iris what is my blood group",
            "hey iris open home",
            "hey iris go home",
            "hey iris open routes",
            "hey iris open safe routes",
            "hey iris open maps",
            "hey iris search for bus stop",
            "hey iris search bus stop",
            "hey iris search pharmacy",
            "hey iris search hospital",
            "hey iris search park",
            "hey iris select first destination",
            "hey iris select second destination",
            "hey iris select third destination",
            "hey iris select first route",
            "hey iris select second route",
            "hey iris select third route",
            "hey iris pick safest route",
            "hey iris read options",
            "hey iris start navigation",
            "hey iris refresh location",
            "hey iris open touch display screen",
            "hey iris open touch screen",
            "hey iris go to touch display",
            "hey iris open touch",
            "hey iris open settings",
            "hey iris open camera",
            "hey iris open vision",
            "hey iris start detection",
            "hey iris stop detection",
            "hey iris pause camera",
            "hey iris what is ahead",
            "hey iris show preview",
            "hey iris hide preview",
            "hey iris stop navigation",
            "hey iris next turn",
            "hey iris vibrations only",
            "hey iris voice only",
            "hey iris start panel camera",
            "hey iris stop panel camera",
            "hey iris register panel",
            "hey iris save panel",
            "hey iris load sample panel",
            "hey iris change audio mode",
            "hey iris turn on fused audio",
            "hey iris turn off fused audio",
            "hey iris turn on flashlight",
            "hey iris turn off flashlight",
            "hey iris test spatial ping",
            "hey iris what screen am i on",
            "hey iris help",
            "hey iris stop listening",
            "[unk]"
        ]"""
    }
}
