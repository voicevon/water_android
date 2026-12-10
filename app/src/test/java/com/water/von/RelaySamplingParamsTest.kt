package com.water.von

import com.water.von.data.RelaySamplingParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelaySamplingParamsTest {

    @Test
    fun durationRanges_matchPerChannelRequirements() {
        assertEquals(10..40, RelaySamplingParams.durationRangeFor(0))   // 次氯酸钠
        assertEquals(30..180, RelaySamplingParams.durationRangeFor(1))  // 碳源
        assertEquals(20..100, RelaySamplingParams.durationRangeFor(2))  // 铁盐
    }

    @Test
    fun defaultDurations_areWithinEachChannelRange() {
        val defaults = RelaySamplingParams().durationMinutes
        assertEquals(3, defaults.size)
        defaults.forEachIndexed { idx, value ->
            val range = RelaySamplingParams.durationRangeFor(idx)
            assertTrue("Default $value for channel $idx out of $range", value in range)
            assertEquals(RelaySamplingParams.defaultDurationFor(idx), value)
        }
        assertEquals(listOf(30, 120, 40), defaults)
    }

    @Test
    fun clampDuration_clampsOutOfBoundsAndLegacyValues() {
        // C1 次氯酸钠: 10..40
        assertEquals(10, RelaySamplingParams.clampDuration(0, 5))
        assertEquals(10, RelaySamplingParams.clampDuration(0, 10))
        assertEquals(25, RelaySamplingParams.clampDuration(0, 25))
        assertEquals(40, RelaySamplingParams.clampDuration(0, 40))
        assertEquals(40, RelaySamplingParams.clampDuration(0, 90)) // legacy default 90 -> 40

        // C2 碳源: 30..180
        assertEquals(30, RelaySamplingParams.clampDuration(1, 10))
        assertEquals(30, RelaySamplingParams.clampDuration(1, 30))
        assertEquals(120, RelaySamplingParams.clampDuration(1, 120))
        assertEquals(180, RelaySamplingParams.clampDuration(1, 180))
        assertEquals(180, RelaySamplingParams.clampDuration(1, 480))

        // C3 铁盐: 20..100
        assertEquals(20, RelaySamplingParams.clampDuration(2, 10))
        assertEquals(20, RelaySamplingParams.clampDuration(2, 20))
        assertEquals(60, RelaySamplingParams.clampDuration(2, 60))
        assertEquals(100, RelaySamplingParams.clampDuration(2, 100))
        assertEquals(100, RelaySamplingParams.clampDuration(2, 480))
    }

    @Test
    fun toConfigParamsJson_formatsSingleJsonPayloadWithClampedValues() {
        val defaultJson = RelaySamplingParams().toConfigParamsJson()
        assertEquals("""{"duration_min":[30,120,40],"pump_sec":[10,10,10]}""", defaultJson)

        val outOfBounds = RelaySamplingParams(
            durationMinutes = listOf(90, 10, 480),
            pumpTimeSeconds = listOf(1, 35, 300)
        )
        assertEquals(
            """{"duration_min":[40,30,100],"pump_sec":[5,35,120]}""",
            outOfBounds.toConfigParamsJson()
        )
    }
}
