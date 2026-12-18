package org.eyephone.core.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Minimal Text-to-Speech override reserved strictly for CRITICAL hazards where a short
 * 2-3 word callout prevents a collision without drowning out TalkBack or street sounds.
 */
class VoiceCueEngine(context: Context) {
    @Volatile
    private var ready = false

    private val utteranceCounter = AtomicLong(0L)
    private val completionCallbacks = ConcurrentHashMap<String, () -> Unit>()

    private val tts = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
        }
    }.also { engine ->
        engine.language = Locale.US
        engine.setSpeechRate(1.15f)
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    notifyDone(utteranceId)
                }

                @Deprecated("Required on older Android API levels")
                override fun onError(utteranceId: String?) {
                    notifyDone(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    notifyDone(utteranceId)
                }
            },
        )
    }

    private fun notifyDone(utteranceId: String?) {
        if (utteranceId == null) return
        completionCallbacks.remove(utteranceId)?.invoke()
    }

    fun speakCritical(label: String, distanceMeters: Float, bearing: Float) {
        if (!ready) return
        val dir = when {
            bearing < -0.35f -> "left"
            bearing > 0.35f -> "right"
            else -> "ahead"
        }
        val rounded = ((distanceMeters * 10f).roundToInt() / 10f)
        val phrase = "$label $dir, $rounded meters"
        try {
            tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "eyePhone-critical")
        } catch (_: Throwable) {
        }
    }

    /** Speaks a concise non-metric orientation cue (e.g. "Possible stairs ahead"). */
    fun speakGuidance(phrase: String, onComplete: (() -> Unit)? = null) {
        if (!ready || phrase.isBlank()) {
            onComplete?.invoke()
            return
        }
        val utteranceId = "eyePhone-guidance-${utteranceCounter.incrementAndGet()}"
        if (onComplete != null) {
            // Cancel any pending callbacks from flushed previous utterances.
            completionCallbacks.clear()
            completionCallbacks[utteranceId] = onComplete
        }
        try {
            val res = tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res != TextToSpeech.SUCCESS) {
                notifyDone(utteranceId)
            }
        } catch (_: Throwable) {
            notifyDone(utteranceId)
        }
    }

    fun release() {
        ready = false
        completionCallbacks.clear()
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Throwable) {
        }
    }
}
