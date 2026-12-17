package org.eyephone.app

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import org.eyephone.core.perception.SceneDepth
import org.junit.Assert.*
import org.junit.Test

class SceneDepthTest {
    @Test fun uniformViewCannotShowFalseRange() {
        val depth = SceneDepth(InstrumentationRegistry.getInstrumentation().targetContext, 320)
        val rgb = ByteBuffer.allocateDirect(320 * 320 * 3)
        try {
            depth.start()
            val deadline = SystemClock.elapsedRealtime() + 5000
            depth.offer(rgb, true)
            while (depth.views.value == null && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(30)
            }
            val view = requireNotNull(depth.views.value)
            assertTrue(view.message.contains("too little surface detail"))
            assertNull(view.bitmap)
        } finally {
            depth.close()
        }
    }

    @Test fun packagedDepthRunsWithoutCameraOrYolo() {
        val depth = SceneDepth(InstrumentationRegistry.getInstrumentation().targetContext, 320)
        val rgb = ByteBuffer.allocateDirect(320 * 320 * 3)
        for (y in 0 until 320) for (x in 0 until 320) {
            val value = if (x in 100..220 && y in 80..270) 25 else 255 - y / 2
            repeat(3) { rgb.put(value.toByte()) }
        }
        rgb.rewind()
        try {
            depth.start()
            val deadline = SystemClock.elapsedRealtime() + 15000
            var last = 0L
            var count = 0
            while (count < 5 && SystemClock.elapsedRealtime() < deadline) {
                val view = depth.offer(rgb, true)
                assertEquals(0, rgb.position())
                if (view != null) {
                    assertTrue(view.message, view.capturedMs > 0)
                    if (view.capturedMs > last) {
                        last = view.capturedMs
                        Log.i("DepthSmoke", "sample $count ${view.runtimeMs} ms, ${view.message}")
                        assertEquals(128, view.bitmap?.width)
                        count++
                    }
                }
                SystemClock.sleep(40)
            }
            assertEquals(5, count)
            assertNull(depth.offer(rgb, false)?.bitmap)
            depth.reset()
            assertNull(depth.offer(rgb, true))
        } finally {
            depth.close()
        }
    }
}
