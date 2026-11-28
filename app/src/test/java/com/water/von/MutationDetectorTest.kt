package com.water.von

import com.water.von.detection.MutationDetector
import org.junit.Assert.*
import org.junit.Test

class MutationDetectorTest {

    private fun uniformGrid(r: Float, g: Float, b: Float): Array<FloatArray> =
        Array(MutationDetector.MD_GRID_COUNT) { floatArrayOf(r, g, b) }

    @Test
    fun warmupPeriod_neverTriggersAlarm() {
        val detector = MutationDetector()
        repeat(MutationDetector.MD_WINDOW_SIZE) {
            val alarm = detector.processGrid(uniformGrid(100f, 100f, 100f))
            assertFalse("Warmup frame $it should not alarm", alarm)
        }
        assertEquals(0, detector.lastCChanged)
    }

    @Test
    fun globalIlluminationChange_isNormalizedAndDoesNotAlarm() {
        val detector = MutationDetector()
        repeat(MutationDetector.MD_WINDOW_SIZE) {
            detector.processGrid(uniformGrid(100f, 100f, 100f))
        }
        // Brightness doubles uniformly across all 64 cells -> normalized RGB remains identical
        val alarm = detector.processGrid(uniformGrid(200f, 200f, 200f), blockThresh = 0.15f, minBlocks = 3)
        assertFalse(alarm)
        assertEquals(0, detector.lastCChanged)
    }

    @Test
    fun localMutationExceedingMinBlocks_triggersAlarm() {
        val detector = MutationDetector()
        repeat(MutationDetector.MD_WINDOW_SIZE) {
            detector.processGrid(uniformGrid(100f, 100f, 100f))
        }
        val mutated = uniformGrid(100f, 100f, 100f)
        for (i in 0 until 4) {
            mutated[i] = floatArrayOf(220f, 20f, 20f)
        }
        val alarm = detector.processGrid(mutated, blockThresh = 0.15f, minBlocks = 3)
        assertTrue(alarm)
        assertTrue(detector.lastCChanged >= 4)
    }

    @Test
    fun darkScene_skipsAlarm() {
        val detector = MutationDetector()
        repeat(MutationDetector.MD_WINDOW_SIZE) {
            detector.processGrid(uniformGrid(100f, 100f, 100f))
        }
        val alarm = detector.processGrid(uniformGrid(0.2f, 0.2f, 0.2f))
        assertFalse(alarm)
        assertTrue(detector.lastYGlobal < 1.0f)
    }

    @Test
    fun reset_reentersWarmupPeriod() {
        val detector = MutationDetector()
        repeat(MutationDetector.MD_WINDOW_SIZE) {
            detector.processGrid(uniformGrid(100f, 100f, 100f))
        }
        detector.reset()
        val mutated = uniformGrid(100f, 100f, 100f)
        for (i in 0 until 10) mutated[i] = floatArrayOf(250f, 10f, 10f)
        assertFalse(detector.processGrid(mutated, blockThresh = 0.15f, minBlocks = 3))
    }
}
