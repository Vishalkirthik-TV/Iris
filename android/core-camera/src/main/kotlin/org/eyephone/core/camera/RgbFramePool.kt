package org.eyephone.core.camera

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pre-allocated 2-buffer RGB ring pool that resizes CameraX RGBA_8888 frames into packed
 * `RGB` bytes without per-frame heap allocations.
 */
class RgbFramePool(initialSizePx: Int = 320) {
    private var currentSizePx = initialSizePx
    private var buffers = createBuffers(initialSizePx)
    private var activeIndex = 0
    private var rgbaRowScratch = ByteArray(0)

    /** Ensures backing buffers match [sizePx] x [sizePx] x 3 bytes. */
    fun ensureSize(sizePx: Int): Int {
        if (sizePx != currentSizePx) {
            currentSizePx = sizePx
            buffers = createBuffers(sizePx)
        }
        return currentSizePx
    }

    /**
     * Resizes [rgbaBuffer] (`srcWidth` x `srcHeight`, [rowStride] bytes/row) into a pooled RGB
     * direct [ByteBuffer] of dimension `dstSize x dstSize x 3`.
     */
    fun packRgbaToRgb(
        rgbaBuffer: ByteBuffer,
        srcWidth: Int,
        srcHeight: Int,
        rowStride: Int,
        dstSize: Int = currentSizePx,
    ): ByteBuffer {
        ensureSize(dstSize)
        val out = buffers[activeIndex]
        activeIndex = (activeIndex + 1) % buffers.size
        out.clear()

        val requiredSrcBytes = rowStride * srcHeight
        if (rgbaRowScratch.size < requiredSrcBytes) {
            rgbaRowScratch = ByteArray(requiredSrcBytes)
        }
        rgbaBuffer.rewind()
        val copyLen = minOf(rgbaBuffer.remaining(), requiredSrcBytes)
        rgbaBuffer.get(rgbaRowScratch, 0, copyLen)

        val scaleX = srcWidth.toFloat() / dstSize
        val scaleY = srcHeight.toFloat() / dstSize

        for (y in 0 until dstSize) {
            val srcY = ((y + 0.5f) * scaleY).toInt().coerceIn(0, srcHeight - 1)
            val rowOffset = srcY * rowStride
            for (x in 0 until dstSize) {
                val srcX = ((x + 0.5f) * scaleX).toInt().coerceIn(0, srcWidth - 1)
                val px = rowOffset + srcX * 4
                if (px + 2 < copyLen) {
                    out.put(rgbaRowScratch[px])
                    out.put(rgbaRowScratch[px + 1])
                    out.put(rgbaRowScratch[px + 2])
                } else {
                    out.put(0)
                    out.put(0)
                    out.put(0)
                }
            }
        }
        out.rewind()
        return out
    }

    private fun createBuffers(sizePx: Int): Array<ByteBuffer> {
        val byteCount = sizePx * sizePx * 3
        return Array(2) {
            ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        }
    }
}
