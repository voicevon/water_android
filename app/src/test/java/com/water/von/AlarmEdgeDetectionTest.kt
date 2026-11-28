package com.water.von

import com.water.von.data.ThermalState
import com.water.von.service.AlarmController
import com.water.von.service.ThermalEdgeEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmEdgeDetectionTest {

    @Test
    fun evaluateThermalEdge_handlesAllTransitions() {
        assertEquals(
            ThermalEdgeEvent.LIQUID_DETECTED,
            AlarmController.evaluateThermalEdge(ThermalState.WAIT, ThermalState.LIQUID)
        )
        assertEquals(
            ThermalEdgeEvent.LIQUID_DETECTED,
            AlarmController.evaluateThermalEdge(ThermalState.EMPTY, ThermalState.LIQUID)
        )
        assertEquals(
            ThermalEdgeEvent.NONE,
            AlarmController.evaluateThermalEdge(ThermalState.LIQUID, ThermalState.LIQUID)
        )
        assertEquals(
            ThermalEdgeEvent.RECOVERED_EMPTY,
            AlarmController.evaluateThermalEdge(ThermalState.LIQUID, ThermalState.EMPTY)
        )
        assertEquals(
            ThermalEdgeEvent.NONE,
            AlarmController.evaluateThermalEdge(ThermalState.WAIT, ThermalState.EMPTY)
        )
        assertEquals(
            ThermalEdgeEvent.PROBE_FAULT,
            AlarmController.evaluateThermalEdge(ThermalState.EMPTY, ThermalState.FAULT)
        )
        assertEquals(
            ThermalEdgeEvent.NONE,
            AlarmController.evaluateThermalEdge(ThermalState.FAULT, ThermalState.FAULT)
        )
    }
}
