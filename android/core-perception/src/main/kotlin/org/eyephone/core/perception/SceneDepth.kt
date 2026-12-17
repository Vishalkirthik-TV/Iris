package org.eyephone.core.perception

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eyephone.core.tracker.DepthObservation
import org.eyephone.core.tracker.RelativeDepth
import org.eyephone.core.tracker.RelativeDepth.Band
import org.eyephone.core.tracker.RelativeDepth.Companion.INPUT
import android.os.SystemClock
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class DepthView(
    val message: String,
    val bitmap: Bitmap? = null,
    val capturedMs: Long = 0,
    val runtimeMs: Long = 0,
    val observation: DepthObservation? = null,
)

/** Single in-flight frame. Only the worker owns the interpreter and its mutable output. */
class SceneDepth(context: Context, private val size: Int) {
    private val assets = context.applicationContext.assets
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    private val generation = AtomicInteger()
    private val rgb = ByteArray(size * size * 3)
    private val input = ByteBuffer.allocateDirect(INPUT * INPUT * 12).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(INPUT * INPUT * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val previousRow = IntArray(INPUT)
    private val raw = FloatArray(INPUT * INPUT)
    private val summary = RelativeDepth()
    private val means = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val std = floatArrayOf(0.229f, 0.224f, 0.225f)
    private var interpreter: Interpreter? = null
    private var nextMs = 0L
    @Volatile private var failed = false
    @Volatile var latestObservation: DepthObservation? = null
        private set
    private val latest = MutableStateFlow<DepthView?>(null)
    val views = latest.asStateFlow()
    private val normalized = Array(3) { c -> FloatArray(256) { (it / 255f - means[c]) / std[c] } }
    private val source = IntArray(INPUT) { (2 * it + 1) * size / (2 * INPUT) }
    @Volatile private var active = false

    fun start() {
        reset()
        failed = false
        active = true
    }

    @Synchronized fun reset() {
        active = false
        generation.incrementAndGet()
        latestObservation = null
        latest.value = null
    }

    fun offer(
        frame: ByteBuffer,
        enabled: Boolean,
        stationary: Boolean = false,
        capturedMs: Long = SystemClock.elapsedRealtime(),
    ): DepthView? {
        val now = capturedMs
        if (!active) return null
        if (!enabled) {
            synchronized(this) {
                generation.incrementAndGet()
                latestObservation = null
                latest.value = PAUSED
            }
            return PAUSED
        }
        if (failed) return UNAVAILABLE
        if (now >= nextMs && busy.compareAndSet(false, true)) {
            val token = generation.get()
            try {
                frame.rewind()
                frame.get(rgb)
                frame.rewind()
                nextMs = now + if (stationary) 180 else 100
                worker.execute { infer(now, token) }
            } catch (e: Exception) {
                busy.set(false)
                frame.rewind()
                latest.value = UNAVAILABLE
                return UNAVAILABLE
            }
        }
        return latest.value
    }

    private fun load(): Interpreter {
        val model = assets.openFd("models/midas_small_128_fp16.tflite").use { fd ->
            fd.createInputStream().channel.use {
                it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
        return Interpreter(model, Interpreter.Options().setNumThreads(2).setUseXNNPACK(true))
    }

    private fun infer(captured: Long, token: Int) {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val engine = interpreter ?: load().also { interpreter = it }
            if (token != generation.get()) return
            input.clear()
            var edges = 0
            for (y in source.indices) {
                val row = source[y] * size
                var left = 0
                for (x in source.indices) {
                    val px = (row + source[x]) * 3
                    // Sparse texture gives little evidence of depth on a blank wall.
                    val luma = ((rgb[px].toInt() and 255) + 2 * (rgb[px + 1].toInt() and 255) +
                        (rgb[px + 2].toInt() and 255)) / 4
                    if ((x > 0 && kotlin.math.abs(luma - left) >= 16) ||
                        (y > 0 && kotlin.math.abs(luma - previousRow[x]) >= 16)) edges++
                    previousRow[x] = luma
                    left = luma
                    for (c in 0..2) {
                        input.putFloat(normalized[c][rgb[px + c].toInt() and 255])
                    }
                }
            }
            if (edges < INPUT * INPUT / 200) {
                val invalidObs = DepthObservation(
                    capturedMs = captured,
                    valid = false,
                    leftBand = Band.UNCERTAIN,
                    centerBand = Band.UNCERTAIN,
                    rightBand = Band.UNCERTAIN,
                )
                synchronized(this) {
                    if (token == generation.get()) {
                        latestObservation = invalidObs
                        latest.value = LOW_TEXTURE.copy(capturedMs = captured, observation = invalidObs)
                    }
                }
                return
            }
            input.rewind()
            output.clear()
            engine.run(input, output)
            output.rewind()
            output.get(raw)
            val valid = summary.analyze(raw)
            val ms = SystemClock.elapsedRealtime() - captured
            if (token != generation.get()) return
            val bands = summary.bands
            val medians = summary.sectorMedians
            val obs = DepthObservation(
                capturedMs = captured,
                valid = valid,
                leftBand = bands[0],
                centerBand = bands[1],
                rightBand = bands[2],
                leftScore = medians[0],
                centerScore = medians[1],
                rightScore = medians[2],
            )
            val message = if (valid) {
                "Left ${bands[0].name.lowercase()} · Center ${bands[1].name.lowercase()} · Right ${bands[2].name.lowercase()}"
            } else "Uncertain depth · insufficient contrast"
            val bitmap = if (valid) Bitmap.createBitmap(summary.pixels, INPUT, INPUT, Bitmap.Config.ARGB_8888) else null
            synchronized(this) {
                if (token == generation.get()) {
                    latestObservation = obs
                    latest.value = DepthView(message, bitmap, captured, ms, obs)
                }
            }
            if (android.util.Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "Depth ${ms}ms, valid=$valid")
        } catch (error: Throwable) {
            synchronized(this) {
                if (token == generation.get()) {
                    failed = true
                    latest.value = UNAVAILABLE
                }
            }
            Log.w(TAG, "Relative depth unavailable", error)
        } finally {
            busy.set(false)
        }
    }

    fun close() {
        reset()
        worker.execute { interpreter?.close() }
        worker.shutdown()
    }

    companion object {
        private const val TAG = "SceneDepth"
        private val LOW_TEXTURE = DepthView("Depth uncertain · too little surface detail")
        private val PAUSED = DepthView("Depth paused · device load or CPU fallback")
        private val UNAVAILABLE = DepthView("Depth unavailable · check model")
    }
}
