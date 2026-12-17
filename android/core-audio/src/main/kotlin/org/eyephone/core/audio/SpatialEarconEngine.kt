package org.eyephone.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.eyephone.core.tracker.HazardSeverity

/**
 * Synthesizes click-free 3D stereo-panned acoustic earcons mapped to obstacle distance and
 * horizontal bearing (DEC-005). Uses `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` so TalkBack and
 * ambient street sounds remain audible through open-ear / bone-conduction headphones.
 */
class SpatialEarconEngine(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "eyePhone-SpatialAudio").apply { priority = Thread.MAX_PRIORITY - 1 }
    }

    private val sampleRate = 48_000
    private val durationMs = 55
    private val frameCount = (sampleRate * durationMs) / 1000
    private val pcmScratch = ShortArray(frameCount * 2) // Stereo L/R interleaved, zero per-cue alloc.

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    private var track: AudioTrack? = createTrack()

    /** Plays a stereo-panned distance earcon without blocking the caller thread. */
    fun playCue(distanceMeters: Float, bearing: Float, severity: HazardSeverity) {
        audioExecutor.execute {
            synthesizeAndPlay(distanceMeters, bearing, severity)
        }
    }

    /** Plays a crisp test sequence (left -> center -> right) to verify earphone panning. */
    fun playSpatialCalibrationPing() {
        audioExecutor.execute {
            synthesizeAndPlay(2.2f, -1.0f, HazardSeverity.CAUTION)
            Thread.sleep(160)
            synthesizeAndPlay(1.5f, 0.0f, HazardSeverity.URGENT)
            Thread.sleep(160)
            synthesizeAndPlay(0.9f, 1.0f, HazardSeverity.CRITICAL)
        }
    }

    fun release() {
        audioExecutor.shutdownNow()
        try {
            track?.stop()
        } catch (_: Throwable) {
        }
        track?.release()
        track = null
    }

    private fun synthesizeAndPlay(
        distanceMeters: Float,
        bearing: Float,
        severity: HazardSeverity,
    ) {
        val activeTrack = track ?: createTrack().also { track = it } ?: return
        val clampedDist = distanceMeters.coerceIn(0.4f, 4.5f)
        val clampedPan = bearing.coerceIn(-1f, 1f)

        // Closer distance -> higher pitch (330 Hz far .. 1046 Hz very close).
        val proximity = 1f - ((clampedDist - 0.4f) / 4.1f)
        val freqHz = 330f + proximity * 716f

        val baseAmp = when (severity) {
            HazardSeverity.CRITICAL -> 0.55f
            HazardSeverity.URGENT -> 0.40f
            HazardSeverity.CAUTION -> 0.28f
            HazardSeverity.INFO -> 0.16f
        }

        // Constant-power stereo pan angle [0 .. pi/2].
        val panAngle = (clampedPan + 1f) * (PI / 4.0)
        val leftGain = (cos(panAngle) * baseAmp * Short.MAX_VALUE).toFloat()
        val rightGain = (sin(panAngle) * baseAmp * Short.MAX_VALUE).toFloat()

        val omega = 2.0 * PI * freqHz / sampleRate
        val envSamples = (frameCount * 0.25f).toInt().coerceAtLeast(1)

        for (i in 0 until frameCount) {
            val env = when {
                i < envSamples -> 0.5f * (1f - cos(PI * i / envSamples).toFloat())
                i > frameCount - envSamples -> {
                    val tail = frameCount - 1 - i
                    0.5f * (1f - cos(PI * tail / envSamples).toFloat())
                }
                else -> 1f
            }
            val wave = sin(omega * i).toFloat() * env
            pcmScratch[i * 2] = (wave * leftGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            pcmScratch[i * 2 + 1] = (wave * rightGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        try {
            audioManager?.requestAudioFocus(focusRequest)
            if (activeTrack.playState != AudioTrack.PLAYSTATE_PLAYING) {
                activeTrack.play()
            }
            activeTrack.write(pcmScratch, 0, pcmScratch.size)
        } catch (_: Throwable) {
            // Re-create track lazily on transient audio server error.
            try {
                activeTrack.release()
            } catch (_: Throwable) {
            }
            track = createTrack()
        } finally {
            audioManager?.abandonAudioFocusRequest(focusRequest)
        }
    }

    private fun createTrack(): AudioTrack? {
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufBytes = maxOf(minBuf, pcmScratch.size * 2 * 2)
            val builder = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            builder.build()
        } catch (_: Throwable) {
            null
        }
    }
}
