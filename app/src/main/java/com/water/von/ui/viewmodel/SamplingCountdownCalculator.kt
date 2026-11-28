package com.water.von.ui.viewmodel

data class CountdownSpec(
    val pumpMax: Int = 0,
    val pumpRemaining: Int = 0,
    val restMax: Int = 0,
    val restRemaining: Int = 0,
    val allowNegativeRest: Boolean = false,
    val totalMax: Int = 0,
    val totalRemaining: Int = 0
)

/**
 * 10 步采样流程三级倒计时纯计算器（与 water_relay SamplingController 算法对齐）
 */
object SamplingCountdownCalculator {

    fun calculate(stage: Int, durationMinutes: Float, pumpTimeSec: Int, elapsedSec: Int): CountdownSpec {
        val safeElapsed = elapsedSec.coerceAtLeast(0)
        val safePump = pumpTimeSec.coerceAtLeast(0)

        var pumpMax = 0
        var pumpRemaining = 0
        if (stage == 3 || stage == 5 || stage == 7 || stage == 9) {
            pumpMax = safePump
            pumpRemaining = (safePump - safeElapsed).coerceAtLeast(0)
        }

        val midRestSec = (((durationMinutes * 60f * 0.75f - 180f) - safePump * 3f) / 2f)
            .toInt()
            .coerceAtLeast(0)

        var restMax = 0
        var restRemaining = 0
        var allowNegativeRest = false
        if (stage == 2 || stage == 4 || stage == 6 || stage == 8 || stage == 10) {
            restMax = when (stage) {
                2 -> 180
                8 -> 180
                10 -> 600
                else -> midRestSec
            }
            restRemaining = restMax - safeElapsed
            allowNegativeRest = (stage == 8 || stage == 10)
        }

        var totalMax = 0
        var totalRemaining = 0
        if (stage in 2..9) {
            totalMax = 180 + safePump * 4 + midRestSec * 2 + 180
            totalRemaining = when (stage) {
                2 -> (180 - safeElapsed) + safePump * 4 + midRestSec * 2 + 180
                3 -> (safePump - safeElapsed) + safePump * 3 + midRestSec * 2 + 180
                4 -> (midRestSec - safeElapsed) + safePump * 3 + midRestSec + 180
                5 -> (safePump - safeElapsed) + safePump * 2 + midRestSec + 180
                6 -> (midRestSec - safeElapsed) + safePump * 2 + 180
                7 -> (safePump - safeElapsed) + safePump + 180
                8 -> (180 - safeElapsed) + safePump
                9 -> (safePump - safeElapsed)
                else -> 0
            }.coerceAtLeast(0)
        }

        return CountdownSpec(
            pumpMax = pumpMax,
            pumpRemaining = pumpRemaining,
            restMax = restMax,
            restRemaining = restRemaining,
            allowNegativeRest = allowNegativeRest,
            totalMax = totalMax,
            totalRemaining = totalRemaining
        )
    }
}
