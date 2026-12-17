package org.eyephone.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eyephone.core.tracker.HorizontalSector
import org.eyephone.core.tracker.SurfaceObservation
import org.eyephone.core.tracker.SurfaceRegionEvidence
import org.eyephone.core.tracker.SurfaceRegions
import org.eyephone.core.tracker.SurfaceRegions.Feature
import org.tensorflow.lite.Interpreter

data class SurfaceView(
    val status: String,
    val captured: Long = 0,
    val runtimeMs: Long = 0,
    val mask: Bitmap? = null,
    val regions: List<Pair<Feature, String>> = emptyList(),
    val observation: SurfaceObservation? = null,
)

/** Optional scene preview. Never feeds the metric tracker, speech or travel instructions. */
class SurfaceDetector(context: Context, size: Int) {
    private val assets = context.applicationContext.assets
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    private val rgb = ByteArray(size * size * 3)
    private val input = ByteBuffer.allocateDirect(INPUT * INPUT * 12).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(SurfaceRegions.COUNT * 8)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val pairs = FloatArray(SurfaceRegions.COUNT * 2)
    private val offsets = IntArray(INPUT) { (2 * it + 1) * size / (2 * INPUT) * 3 }
    private val rows = IntArray(INPUT) { offsets[it] * size }
    private val normalized = FloatArray(256) { it / 127.5f - 1f }
    private val regions = SurfaceRegions()
    private var model: Interpreter? = null
    private var active = false
    private var generation = 0
    private var next = 0L
    private var failed = false
    @Volatile var latestObservation: SurfaceObservation? = null
        private set
    private val latest = MutableStateFlow<SurfaceView?>(null)
    val views = latest.asStateFlow()

    @Synchronized fun start() {
        reset()
        active = true
        failed = false
        next = 0
    }

    @Synchronized fun reset() {
        generation++
        active = false
        latestObservation = null
        latest.value = null
    }

    @Synchronized fun offer(
        frame: ByteBuffer,
        enabled: Boolean,
        warm: Boolean = false,
        capturedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        if (!active || failed) return
        if (!enabled) {
            if (latest.value !== PAUSED) generation++
            latestObservation = null
            latest.value = PAUSED
            return
        }
        val now = capturedMs
        if (now < next || !busy.compareAndSet(false, true)) return
        val token = generation
        val position = frame.position()
        try {
            frame.rewind()
            frame.get(rgb)
            // The busy flag drops frames throughout inference. Never accumulate a backlog.
            next = now + if (warm) 450L else 180L
            worker.execute {
                try {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    val result = segment(now)
                    synchronized(this) {
                        if (token == generation) {
                            latestObservation = result.observation
                            latest.value = result
                        }
                    }
                } catch (error: Throwable) {
                    disable(token, error)
                } finally {
                    busy.set(false)
                }
            }
        } catch (error: Exception) {
            busy.set(false)
            disable(token, error)
        } finally {
            frame.position(position)
        }
    }

    @Synchronized private fun disable(token: Int, error: Throwable) {
        if (token != generation) return
        failed = true
        latest.value = SurfaceView("Surface model unavailable")
        Log.w("SurfaceDetector", "Segmentation disabled for this session", error)
    }

    private fun load(): Interpreter {
        val mapped = assets.openFd("models/ade225.tflite").use { fd ->
            fd.createInputStream().channel.use {
                it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
        return Interpreter(mapped, Interpreter.Options().setNumThreads(1).setUseXNNPACK(true))
    }

    private fun segment(now: Long): SurfaceView {
        val engine = model ?: load().also { model = it }
        input.clear()
        var low = 255
        var high = 0
        for (row in rows) for (offset in offsets) {
            val pixel = row + offset
            val green = rgb[pixel + 1].toInt() and 255
            low = minOf(low, green)
            high = maxOf(high, green)
            for (c in 0..2) input.putFloat(normalized[rgb[pixel + c].toInt() and 255])
        }
        if (high - low < 16) {
            val invalidObs = SurfaceObservation(capturedMs = now, valid = false, regions = emptyList())
            return SurfaceView("Too little contrast to identify surfaces", now, observation = invalidObs)
        }
        input.rewind()
        output.clear()
        engine.run(input, output)
        output.rewind()
        output.get(pairs)
        regions.analyze(pairs)
        val items = ArrayList<Pair<Feature, String>>()
        val evidence = ArrayList<SurfaceRegionEvidence>()
        for (f in Feature.entries) {
            if (!regions.seen(f)) continue
            val pos = regions.position(f)
            items.add(f to pos)
            evidence.add(
                SurfaceRegionEvidence(
                    feature = f,
                    sector = HorizontalSector.fromPositionLabel(pos),
                    coveragePercent = regions.coveragePercent(f),
                    spansCenter = regions.spansCenter(f),
                ),
            )
        }
        val mask = if (items.isEmpty()) null else Bitmap.createBitmap(
            regions.pixels, SurfaceRegions.SIDE, SurfaceRegions.SIDE, Bitmap.Config.ARGB_8888,
        )
        val elapsed = SystemClock.elapsedRealtime() - now
        val title = if (items.isEmpty()) "No distinct surface recognized" else "Possible features"
        val obs = SurfaceObservation(capturedMs = now, valid = true, regions = evidence)
        return SurfaceView(title, now, elapsed, mask, items, obs)
    }

    fun close() {
        reset()
        worker.execute { model?.close() }
        worker.shutdown()
    }

    companion object {
        private const val INPUT = 225
        private val PAUSED = SurfaceView("Surface scan paused · thermal or CPU limit")
    }
}
