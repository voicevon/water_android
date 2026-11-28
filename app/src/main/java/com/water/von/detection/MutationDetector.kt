package com.water.von.detection

import android.graphics.BitmapFactory
import android.util.Log
import kotlin.math.abs

/**
 * MutationDetector - Android 端图像突变检测器
 *
 * 算法与 ESP32 端 [water_camera/src/mutation_detector.cpp] 完全等价：
 *   - MD_GRID_W / MD_GRID_H : 8×8 网格
 *   - MD_WINDOW_SIZE         : 20 帧滑动窗口
 *   - blockThresh            : 默认 0.15f
 *   - minBlocks              : 默认 3
 */
class MutationDetector {

    companion object {
        private const val TAG = "MutationDetector"

        const val MD_GRID_W = 8
        const val MD_GRID_H = 8
        const val MD_GRID_COUNT = 64
        const val MD_WINDOW_SIZE = 20

        const val DEFAULT_BLOCK_THRESH = 0.15f
        const val DEFAULT_MIN_BLOCKS = 3
    }

    private val window = Array(MD_WINDOW_SIZE) { Array(MD_GRID_COUNT) { FloatArray(3) } }
    private var writeIdx = 0
    private var frameCount = 0
    private val mu = Array(MD_GRID_COUNT) { FloatArray(3) }

    var lastYGlobal: Float = 0f; private set
    var lastCChanged: Int = 0; private set
    var lastAlarm: Boolean = false; private set

    private fun decodeGrid(jpegBytes: ByteArray, gridRgb: Array<FloatArray>): Boolean {
        return try {
            val options = BitmapFactory.Options().apply { inSampleSize = 8 }
            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, options)
                ?: return false

            val imgW = bitmap.width
            val imgH = bitmap.height
            if (imgW <= 0 || imgH <= 0) {
                bitmap.recycle()
                return false
            }

            // 批量读取像素数组，避免逐像素 JNI getPixel() 开销
            val pixels = IntArray(imgW * imgH)
            bitmap.getPixels(pixels, 0, imgW, 0, 0, imgW, imgH)
            bitmap.recycle()

            val gridR = FloatArray(MD_GRID_COUNT)
            val gridG = FloatArray(MD_GRID_COUNT)
            val gridB = FloatArray(MD_GRID_COUNT)
            val pixCnt = IntArray(MD_GRID_COUNT)

            for (py in 0 until imgH) {
                val gy = (py.toLong() * MD_GRID_H / imgH).toInt().coerceIn(0, MD_GRID_H - 1)
                val rowOffset = py * imgW
                val gyOffset = gy * MD_GRID_W
                for (px in 0 until imgW) {
                    val gx = (px.toLong() * MD_GRID_W / imgW).toInt().coerceIn(0, MD_GRID_W - 1)
                    val idx = gyOffset + gx
                    val pixel = pixels[rowOffset + px]
                    gridR[idx] += ((pixel shr 16) and 0xFF).toFloat()
                    gridG[idx] += ((pixel shr 8) and 0xFF).toFloat()
                    gridB[idx] += (pixel and 0xFF).toFloat()
                    pixCnt[idx]++
                }
            }

            for (i in 0 until MD_GRID_COUNT) {
                if (pixCnt[i] > 0) {
                    gridRgb[i][0] = gridR[i] / pixCnt[i]
                    gridRgb[i][1] = gridG[i] / pixCnt[i]
                    gridRgb[i][2] = gridB[i] / pixCnt[i]
                } else {
                    gridRgb[i][0] = 0f; gridRgb[i][1] = 0f; gridRgb[i][2] = 0f
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "decodeGrid failed: ${e.message}")
            false
        }
    }

    private fun updateWindow(normRgb: Array<FloatArray>) {
        for (i in 0 until MD_GRID_COUNT) {
            window[writeIdx][i][0] = normRgb[i][0]
            window[writeIdx][i][1] = normRgb[i][1]
            window[writeIdx][i][2] = normRgb[i][2]
        }
        writeIdx = (writeIdx + 1) % MD_WINDOW_SIZE
        if (frameCount < MD_WINDOW_SIZE) frameCount++

        for (i in 0 until MD_GRID_COUNT) {
            mu[i][0] = 0f; mu[i][1] = 0f; mu[i][2] = 0f
        }
        for (f in 0 until frameCount) {
            for (i in 0 until MD_GRID_COUNT) {
                mu[i][0] += window[f][i][0]
                mu[i][1] += window[f][i][1]
                mu[i][2] += window[f][i][2]
            }
        }
        val n = frameCount.toFloat()
        for (i in 0 until MD_GRID_COUNT) {
            mu[i][0] /= n; mu[i][1] /= n; mu[i][2] /= n
        }
    }

    /**
     * 主接口：处理一帧 JPEG 字节
     */
    fun processFrame(
        jpegBytes: ByteArray,
        blockThresh: Float = DEFAULT_BLOCK_THRESH,
        minBlocks: Int = DEFAULT_MIN_BLOCKS
    ): Boolean {
        val gridRgb = Array(MD_GRID_COUNT) { FloatArray(3) }
        if (!decodeGrid(jpegBytes, gridRgb)) return false
        return processGrid(gridRgb, blockThresh, minBlocks)
    }

    /**
     * 纯算法计算入口（接受 64×3 RGB 网格均值），便于不依赖 Android BitmapFactory 的单元测试
     */
    fun processGrid(
        gridRgb: Array<FloatArray>,
        blockThresh: Float = DEFAULT_BLOCK_THRESH,
        minBlocks: Int = DEFAULT_MIN_BLOCKS
    ): Boolean {
        var yGlobal = 0f
        for (i in 0 until MD_GRID_COUNT) {
            yGlobal += gridRgb[i][0] + gridRgb[i][1] + gridRgb[i][2]
        }
        yGlobal /= (MD_GRID_COUNT * 3).toFloat()

        val normRgb = Array(MD_GRID_COUNT) { FloatArray(3) }
        if (yGlobal < 1.0f) {
            val zeroed = Array(MD_GRID_COUNT) { FloatArray(3) }
            updateWindow(zeroed)
            lastYGlobal = yGlobal; lastCChanged = 0; lastAlarm = false
            return false
        }

        for (i in 0 until MD_GRID_COUNT) {
            normRgb[i][0] = gridRgb[i][0] / yGlobal
            normRgb[i][1] = gridRgb[i][1] / yGlobal
            normRgb[i][2] = gridRgb[i][2] / yGlobal
        }

        if (frameCount < MD_WINDOW_SIZE) {
            updateWindow(normRgb)
            lastYGlobal = yGlobal; lastCChanged = 0; lastAlarm = false
            return false
        }

        var cChanged = 0
        for (i in 0 until MD_GRID_COUNT) {
            var delta = 0f
            for (ch in 0..2) {
                if (mu[i][ch] > 1e-6f) {
                    delta += abs(normRgb[i][ch] - mu[i][ch]) / mu[i][ch]
                }
            }
            delta /= 3f
            if (delta > blockThresh) cChanged++
        }

        updateWindow(normRgb)
        val alarm = cChanged >= minBlocks
        lastYGlobal = yGlobal
        lastCChanged = cChanged
        lastAlarm = alarm
        return alarm
    }

    fun reset() {
        for (f in window) for (g in f) { g[0] = 0f; g[1] = 0f; g[2] = 0f }
        for (m in mu) { m[0] = 0f; m[1] = 0f; m[2] = 0f }
        writeIdx = 0; frameCount = 0
        lastYGlobal = 0f; lastCChanged = 0; lastAlarm = false
    }
}
