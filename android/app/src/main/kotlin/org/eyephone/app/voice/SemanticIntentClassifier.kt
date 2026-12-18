package org.eyephone.app.voice

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.components.containers.Embedding
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder.TextEmbedderOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.eyephone.core.tracker.IrisVoiceAgent
import org.eyephone.core.tracker.ListTargetKind
import org.eyephone.core.tracker.NavGuidanceMode
import org.eyephone.core.tracker.VoiceCommand

/**
 * Offline semantic intent classifier powered by MediaPipe TextEmbedder
 * (`universal_sentence_encoder.tflite`, ~5.8 MB).
 *
 * Pre-computes exemplar sentence embeddings once on a background thread and matches unseen,
 * natural user phrasings by cosine similarity (~15-25 ms on CPU), then combines the matched
 * intent with pure-Kotlin slot extraction (ordinals, list targets, search queries).
 *
 * Degrades cleanly to `null` if the model asset is absent or unavailable.
 */
class SemanticIntentClassifier(private val context: Context) {

    private enum class IntentId {
        SELECT_LIST_ITEM,
        SELECT_SAFEST_ROUTE,
        READ_OPTIONS,
        START_SELECTED_ROUTE,
        OPEN_HOME,
        OPEN_ROUTES,
        OPEN_IRIS,
        OPEN_TOUCH,
        OPEN_SETTINGS,
        OPEN_PROFILE,
        READ_PROFILE,
        READ_EMERGENCY,
        READ_BLOOD,
        START_REFLEX,
        STOP_REFLEX,
        READ_SCENE,
        SHOW_HUD,
        HIDE_HUD,
        REFRESH_LOCATION,
        STOP_NAVIGATION,
        READ_NEXT_TURN,
        NAV_HAPTICS_ONLY,
        NAV_VOICE_ONLY,
        NAV_VOICE_HAPTICS,
        START_TOUCH_CAMERA,
        STOP_TOUCH_CAMERA,
        ENTER_TOUCH_REGISTER,
        ENTER_TOUCH_GUIDE,
        CAPTURE_TOUCH_PANEL,
        LOAD_SAMPLE_PANEL,
        CYCLE_AUDIO_MODE,
        FUSED_AUDIO_ON,
        FUSED_AUDIO_OFF,
        TORCH_ON,
        TORCH_OFF,
        PLAY_SPATIAL_PING,
        HELP,
        STOP_LISTENING,
    }

    private data class IntentPrototype(
        val id: IntentId,
        val screenScope: String?,
        val phrases: List<String>,
    )

    private data class EmbeddedPrototype(
        val id: IntentId,
        val screenScope: String?,
        val embedding: Embedding,
    )

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "eyePhone-SemanticNLU").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val initStarted = AtomicBoolean(false)

    @Volatile
    private var embedder: TextEmbedder? = null

    @Volatile
    private var prototypes: List<EmbeddedPrototype> = emptyList()

    val isReady: Boolean
        get() = embedder != null && prototypes.isNotEmpty()

    /** Loads the offline TFLite text embedder and pre-computes exemplar embeddings asynchronously. */
    fun initAsync() {
        if (!initStarted.compareAndSet(false, true)) return
        executor.execute {
            try {
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET_PATH)
                    .build()
                val options = TextEmbedderOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setL2Normalize(true)
                    .build()
                val instance = TextEmbedder.createFromOptions(context.applicationContext, options)
                val embedded = ArrayList<EmbeddedPrototype>(ACTION_REGISTRY.size * 3)
                for (proto in ACTION_REGISTRY) {
                    for (phrase in proto.phrases) {
                        val emb = instance.embed(phrase).embeddingResult().embeddings().firstOrNull()
                        if (emb != null) {
                            embedded.add(EmbeddedPrototype(proto.id, proto.screenScope, emb))
                        }
                    }
                }
                embedder = instance
                prototypes = embedded
                Log.i(TAG, "Offline MediaPipe TextEmbedder ready with ${embedded.size} semantic prototypes.")
            } catch (t: Throwable) {
                Log.w(TAG, "Offline TextEmbedder unavailable; falling back to pure-Kotlin intent matcher.", t)
            }
        }
    }

    /**
     * Classifies a natural-language utterance into a [VoiceCommand] using cosine similarity
     * against the registered action prototypes, boosted slightly for the [currentScreen].
     * Returns `null` if the embedder is not ready or confidence is below threshold.
     */
    fun classify(rawText: String, currentScreen: String): VoiceCommand? {
        val text = rawText.trim()
        if (text.length < 3) return null
        val localEmbedder = embedder ?: return null
        val localProtos = prototypes
        if (localProtos.isEmpty()) return null

        val queryEmbedding = try {
            localEmbedder.embed(text).embeddingResult().embeddings().firstOrNull()
        } catch (t: Throwable) {
            Log.w(TAG, "TextEmbedder inference failed", t)
            return null
        } ?: return null

        val screenUpper = currentScreen.uppercase()
        var bestId: IntentId? = null
        var bestScore = -1.0
        var secondBestScore = -1.0

        // Track best score per IntentId so multiple phrases for the same intent don't suppress margin.
        val perIntentBest = HashMap<IntentId, Double>(IntentId.entries.size)
        for (proto in localProtos) {
            val rawSim = try {
                TextEmbedder.cosineSimilarity(queryEmbedding, proto.embedding)
            } catch (_: Throwable) {
                continue
            }
            val boost = if (proto.screenScope != null && proto.screenScope == screenUpper) SCREEN_BOOST else 0.0
            val score = rawSim + boost
            val prev = perIntentBest[proto.id]
            if (prev == null || score > prev) {
                perIntentBest[proto.id] = score
            }
        }

        for ((id, score) in perIntentBest) {
            if (score > bestScore) {
                secondBestScore = bestScore
                bestScore = score
                bestId = id
            } else if (score > secondBestScore) {
                secondBestScore = score
            }
        }

        val winner = bestId ?: return null
        if (bestScore < MIN_COSINE_SIMILARITY) return null
        if (bestScore < HIGH_CONFIDENCE_SIMILARITY && (bestScore - secondBestScore) < MIN_MARGIN) {
            return null
        }

        Log.d(TAG, "Semantic match: \"$text\" -> $winner (score=${"%.3f".format(bestScore)}, screen=$screenUpper)")
        return materializeCommand(winner, text)
    }

    private fun materializeCommand(id: IntentId, rawText: String): VoiceCommand? {
        val lower = rawText.lowercase()
        return when (id) {
            IntentId.SELECT_LIST_ITEM -> {
                val ordinal = IrisVoiceAgent.extractOrdinalIndex(rawText) ?: return null
                val kind = IrisVoiceAgent.detectListTargetKind(rawText)
                val startNow = lower.contains("go") || lower.contains("start") || lower.contains("walk") || lower.contains("navigate")
                VoiceCommand.SelectListItem(index = ordinal, kind = kind, startImmediately = startNow)
            }
            IntentId.SELECT_SAFEST_ROUTE -> VoiceCommand.SelectSafestRoute
            IntentId.READ_OPTIONS -> VoiceCommand.ReadOptions
            IntentId.START_SELECTED_ROUTE -> VoiceCommand.StartSelectedRoute
            IntentId.OPEN_HOME -> VoiceCommand.OpenScreen("HOME")
            IntentId.OPEN_ROUTES -> VoiceCommand.OpenScreen("ROUTES")
            IntentId.OPEN_IRIS -> VoiceCommand.OpenScreen("IRIS")
            IntentId.OPEN_TOUCH -> VoiceCommand.OpenScreen("TOUCH")
            IntentId.OPEN_SETTINGS -> VoiceCommand.OpenScreen("SETTINGS")
            IntentId.OPEN_PROFILE -> VoiceCommand.OpenProfile
            IntentId.READ_PROFILE -> VoiceCommand.ReadProfile
            IntentId.READ_EMERGENCY -> VoiceCommand.ReadEmergencyContact
            IntentId.READ_BLOOD -> VoiceCommand.ReadBloodGroup
            IntentId.START_REFLEX -> VoiceCommand.StartReflex
            IntentId.STOP_REFLEX -> VoiceCommand.StopReflex
            IntentId.READ_SCENE -> VoiceCommand.ReadScene
            IntentId.SHOW_HUD -> VoiceCommand.SetDebugHud(true)
            IntentId.HIDE_HUD -> VoiceCommand.SetDebugHud(false)
            IntentId.REFRESH_LOCATION -> VoiceCommand.RefreshLocation
            IntentId.STOP_NAVIGATION -> VoiceCommand.StopNavigation
            IntentId.READ_NEXT_TURN -> VoiceCommand.ReadNextTurn
            IntentId.NAV_HAPTICS_ONLY -> VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.HAPTICS_ONLY)
            IntentId.NAV_VOICE_ONLY -> VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.VOICE_ONLY)
            IntentId.NAV_VOICE_HAPTICS -> VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.VOICE_AND_HAPTICS)
            IntentId.START_TOUCH_CAMERA -> VoiceCommand.StartTouchCamera
            IntentId.STOP_TOUCH_CAMERA -> VoiceCommand.StopTouchCamera
            IntentId.ENTER_TOUCH_REGISTER -> VoiceCommand.EnterTouchRegisterMode
            IntentId.ENTER_TOUCH_GUIDE -> VoiceCommand.EnterTouchGuideMode
            IntentId.CAPTURE_TOUCH_PANEL -> VoiceCommand.CaptureTouchPanel()
            IntentId.LOAD_SAMPLE_PANEL -> VoiceCommand.LoadSampleTouchPanel
            IntentId.CYCLE_AUDIO_MODE -> VoiceCommand.CycleAudioMode
            IntentId.FUSED_AUDIO_ON -> VoiceCommand.SetFusedAudio(true)
            IntentId.FUSED_AUDIO_OFF -> VoiceCommand.SetFusedAudio(false)
            IntentId.TORCH_ON -> VoiceCommand.SetTorch(true)
            IntentId.TORCH_OFF -> VoiceCommand.SetTorch(false)
            IntentId.PLAY_SPATIAL_PING -> VoiceCommand.PlaySpatialPing
            IntentId.HELP -> VoiceCommand.Help
            IntentId.STOP_LISTENING -> VoiceCommand.StopListening
        }
    }

    fun release() {
        executor.execute {
            try {
                embedder?.close()
            } catch (_: Throwable) {
            }
            embedder = null
            prototypes = emptyList()
        }
        executor.shutdown()
    }

    private companion object {
        const val TAG = "SemanticNLU"
        const val MODEL_ASSET_PATH = "models/universal_sentence_encoder.tflite"
        const val MIN_COSINE_SIMILARITY = 0.56
        const val HIGH_CONFIDENCE_SIMILARITY = 0.72
        const val MIN_MARGIN = 0.03
        const val SCREEN_BOOST = 0.05

        val ACTION_REGISTRY = listOf(
            IntentPrototype(
                IntentId.SELECT_LIST_ITEM,
                "ROUTES",
                listOf(
                    "select the third destination",
                    "pick the second option from the list",
                    "choose number one",
                    "I will take the third route",
                    "go with the last place",
                ),
            ),
            IntentPrototype(
                IntentId.SELECT_SAFEST_ROUTE,
                "ROUTES",
                listOf(
                    "pick the safest route",
                    "choose the path with the fewest obstacles",
                    "take the lowest risk way",
                ),
            ),
            IntentPrototype(
                IntentId.READ_OPTIONS,
                "ROUTES",
                listOf(
                    "read the options out loud",
                    "what are the destinations found",
                    "list the available routes",
                    "tell me my choices",
                ),
            ),
            IntentPrototype(
                IntentId.START_SELECTED_ROUTE,
                "ROUTES",
                listOf(
                    "start walking navigation now",
                    "begin turn by turn guidance on this route",
                    "let us start this path",
                ),
            ),
            IntentPrototype(
                IntentId.OPEN_HOME,
                null,
                listOf("go back to the home screen", "return to main dashboard"),
            ),
            IntentPrototype(
                IntentId.OPEN_ROUTES,
                null,
                listOf("open safe routes and navigation", "plan a walking path to a place"),
            ),
            IntentPrototype(
                IntentId.OPEN_IRIS,
                null,
                listOf("open iris vision live obstacle camera", "switch to walking vision screen"),
            ),
            IntentPrototype(
                IntentId.OPEN_TOUCH,
                null,
                listOf("open invisible touchscreen appliance panel", "help me use microwave buttons"),
            ),
            IntentPrototype(
                IntentId.OPEN_SETTINGS,
                null,
                listOf("open app settings and preferences", "change audio and hardware options"),
            ),
            IntentPrototype(
                IntentId.OPEN_PROFILE,
                null,
                listOf("open my personal profile page", "show my medical and emergency card"),
            ),
            IntentPrototype(
                IntentId.READ_PROFILE,
                "PROFILE",
                listOf("read my entire profile aloud", "tell me my saved personal details"),
            ),
            IntentPrototype(
                IntentId.READ_EMERGENCY,
                "PROFILE",
                listOf("who is my emergency contact", "call or read my family guardian number"),
            ),
            IntentPrototype(
                IntentId.READ_BLOOD,
                "PROFILE",
                listOf("what is my blood group", "tell me my blood type"),
            ),
            IntentPrototype(
                IntentId.START_REFLEX,
                "IRIS",
                listOf("start obstacle detection while walking", "begin watching the path ahead for hazards"),
            ),
            IntentPrototype(
                IntentId.STOP_REFLEX,
                "IRIS",
                listOf("pause obstacle detection camera", "stop live walking alerts"),
            ),
            IntentPrototype(
                IntentId.READ_SCENE,
                "IRIS",
                listOf("what is directly in front of me", "describe obstacles and people ahead"),
            ),
            IntentPrototype(
                IntentId.SHOW_HUD,
                "IRIS",
                listOf("show the camera preview and depth overlay", "display sighted telemetry"),
            ),
            IntentPrototype(
                IntentId.HIDE_HUD,
                "IRIS",
                listOf("hide the camera preview to save battery", "turn off sighted overlay"),
            ),
            IntentPrototype(
                IntentId.REFRESH_LOCATION,
                "ROUTES",
                listOf("update my current GPS position", "where am I right now"),
            ),
            IntentPrototype(
                IntentId.STOP_NAVIGATION,
                "ROUTES",
                listOf("cancel active walking navigation", "end route guidance"),
            ),
            IntentPrototype(
                IntentId.READ_NEXT_TURN,
                "ROUTES",
                listOf("what is my next turn", "how far until the next direction"),
            ),
            IntentPrototype(
                IntentId.NAV_HAPTICS_ONLY,
                "ROUTES",
                listOf("use vibrations only for navigation", "silent haptic turn guidance"),
            ),
            IntentPrototype(
                IntentId.NAV_VOICE_ONLY,
                "ROUTES",
                listOf("use spoken voice only without vibrations", "voice only directions"),
            ),
            IntentPrototype(
                IntentId.NAV_VOICE_HAPTICS,
                "ROUTES",
                listOf("use both voice and vibrations together", "spoken and haptic guidance"),
            ),
            IntentPrototype(
                IntentId.START_TOUCH_CAMERA,
                "TOUCH",
                listOf("turn on the appliance panel camera", "start scanning the control panel"),
            ),
            IntentPrototype(
                IntentId.STOP_TOUCH_CAMERA,
                "TOUCH",
                listOf("turn off the appliance panel camera", "stop scanning the panel"),
            ),
            IntentPrototype(
                IntentId.ENTER_TOUCH_REGISTER,
                "TOUCH",
                listOf("register a new appliance control panel", "add a new microwave or washer panel"),
            ),
            IntentPrototype(
                IntentId.ENTER_TOUCH_GUIDE,
                "TOUCH",
                listOf("guide my finger to appliance buttons", "switch to finger guidance mode"),
            ),
            IntentPrototype(
                IntentId.CAPTURE_TOUCH_PANEL,
                "TOUCH",
                listOf("save the detected buttons inside the box", "capture this appliance layout"),
            ),
            IntentPrototype(
                IntentId.LOAD_SAMPLE_PANEL,
                "TOUCH",
                listOf("load the demo microwave panel", "add sample appliance controls"),
            ),
            IntentPrototype(
                IntentId.CYCLE_AUDIO_MODE,
                "SETTINGS",
                listOf("switch between earcons speech and haptics", "change the audio feedback mode"),
            ),
            IntentPrototype(
                IntentId.FUSED_AUDIO_ON,
                "SETTINGS",
                listOf("enable experimental fused depth and stairs audio", "turn on fused guidance cues"),
            ),
            IntentPrototype(
                IntentId.FUSED_AUDIO_OFF,
                "SETTINGS",
                listOf("put fused audio back in silent shadow mode", "disable fused audio alerts"),
            ),
            IntentPrototype(
                IntentId.TORCH_ON,
                "SETTINGS",
                listOf("it is too dark here turn on the light", "enable automatic flashlight in the dark"),
            ),
            IntentPrototype(
                IntentId.TORCH_OFF,
                "SETTINGS",
                listOf("it is bright enough turn off the flashlight", "disable auto torch"),
            ),
            IntentPrototype(
                IntentId.PLAY_SPATIAL_PING,
                "SETTINGS",
                listOf("play left center right stereo sound test", "calibrate 3D spatial audio"),
            ),
            IntentPrototype(
                IntentId.HELP,
                null,
                listOf("what commands can I say on this screen", "help me with voice controls"),
            ),
            IntentPrototype(
                IntentId.STOP_LISTENING,
                null,
                listOf("go to sleep and stop listening", "pause hey iris voice assistant"),
            ),
        )
    }
}
