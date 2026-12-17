package org.eyephone.app

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import org.eyephone.core.perception.SceneDepth
import org.eyephone.core.perception.SurfaceDetector
import org.junit.Assert.*
import org.junit.Test

class SurfaceTest {
    @Test fun runsAlongsideDepthAndClearsWhenPaused() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val surfaces = SurfaceDetector(app, 320)
        val depth = SceneDepth(app, 320)
        val rgb = ByteBuffer.allocateDirect(320 * 320 * 3)
        for (y in 0 until 320) for (x in 0 until 320) {
            val value = if (x in 100..220 && y in 80..270) 25 else 255 - y / 2
            repeat(3) { rgb.put(value.toByte()) }
        }
        rgb.rewind()
        try {
            depth.start()
            surfaces.start()
            val end = SystemClock.elapsedRealtime() + 25000
            var last = 0L
            var count = 0
            val timings = ArrayList<Long>()
            val gaps = ArrayList<Long>()
            val depthTimes = ArrayList<Long>()
            var depthCount = 0
            var lastDepth = 0L
            while (count < 10 && SystemClock.elapsedRealtime() < end) {
                val d = depth.offer(rgb, true)
                if (d != null && d.capturedMs > lastDepth) {
                    lastDepth = d.capturedMs
                    depthCount++
                    if (depthCount > 1) depthTimes.add(d.runtimeMs)
                }
                surfaces.offer(rgb, true)
                assertEquals(0, rgb.position())
                val view = surfaces.views.value
                if (view != null && view.captured > last) {
                    assertTrue(view.runtimeMs > 0)
                    if (count > 0) {
                        timings.add(view.runtimeMs)
                        gaps.add(view.captured - last)
                    }
                    if (count == 1) Log.i("SurfaceSmoke", "Synthetic regions ${view.regions}")

                    last = view.captured
                    count++
                }
                SystemClock.sleep(40)
            }
            Log.i("SurfaceSmoke", "Scan ms $timings")
            Log.i("SurfaceSmoke", "Start intervals ms $gaps")
            Log.i("SurfaceSmoke", "Depth ms $depthTimes")
            assertEquals(10, count)
            assertTrue(depthCount > 0)
            surfaces.offer(rgb, false)
            assertEquals(0L, surfaces.views.value?.captured)
            surfaces.reset()
            assertNull(surfaces.views.value)
        } finally {
            surfaces.close()
            depth.close()
        }
    }
}
