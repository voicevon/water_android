package com.water.von

import com.water.von.data.ProbeType
import com.water.von.data.ThermalState
import com.water.von.utils.ThermalProtocolParser
import org.junit.Assert.*
import org.junit.Test

class ThermalProtocolParserTest {

    @Test
    fun parseBleManufacturerData_decodesValidThermalV2Frame() {
        // 14B payload (without 2B Company ID 0xFFFF):
        // ver=0x02, T0=25.34°C (2534=0x09E6), T1=31.50°C (3150=0x0C4E), T2=NaN (0x8000)
        // ratio0=60.0% (120), ratio1=78.5% (157), ratio2=unmeasured (0xFF)
        // states: CH0=LIQUID(1), CH1=EMPTY(0), CH2=FAULT(3), active_ch=1 -> (1<<6)|(3<<4)|(0<<2)|1 = 0x71
        // flags:  heat0=1, heat1=0, heat2=0, probe0=0(S), probe1=0(S), probe2=1(C), busOk=1, cal=0
        //         -> 0x01 | (1<<5) | (1<<6) = 0x61
        // busV5 = 5.05V -> 101 (0x65), seq = 42
        val payload = byteArrayOf(
            0x02,
            0x09, 0xE6.toByte(),
            0x0C, 0x4E,
            0x80.toByte(), 0x00,
            120, 157.toByte(), 0xFF.toByte(),
            0x71,
            0x61,
            101,
            42
        )

        val frame = ThermalProtocolParser.parseBleManufacturerData(payload, nowMs = 1000L)
        assertNotNull(frame)
        frame!!

        assertEquals("BLE", frame.source)
        assertEquals(1, frame.activeCh)
        assertEquals(5.05f, frame.busV5, 0.001f)
        assertTrue(frame.busV5Ok)
        assertFalse(frame.calibrating)
        assertEquals(42, frame.seqNum)

        assertEquals(25.34f, frame.channels[0].tempC!!, 0.001f)
        assertEquals(0.60f, frame.channels[0].coolRatio!!, 0.001f)
        assertEquals(ThermalState.LIQUID, frame.channels[0].state)
        assertTrue(frame.channels[0].heating)
        assertEquals(ProbeType.STEEL, frame.channels[0].probeType)

        assertEquals(31.50f, frame.channels[1].tempC!!, 0.001f)
        assertEquals(0.785f, frame.channels[1].coolRatio!!, 0.001f)
        assertEquals(ThermalState.EMPTY, frame.channels[1].state)
        assertFalse(frame.channels[1].heating)

        assertNull(frame.channels[2].tempC)
        assertNull(frame.channels[2].coolRatio)
        assertEquals(ThermalState.FAULT, frame.channels[2].state)
        assertEquals(ProbeType.CERAMIC, frame.channels[2].probeType)
    }

    @Test
    fun parseBleManufacturerData_rejectsWrongVersionOrLength() {
        val shortData = ByteArray(11) { 0x02 }
        assertNull(ThermalProtocolParser.parseBleManufacturerData(shortData))

        val wrongVer = ByteArray(14) { 0x01 }
        assertNull(ThermalProtocolParser.parseBleManufacturerData(wrongVer))
    }

    @Test
    fun parseMqttJson_decodesValidThermalV2Json() {
        val json = """
            {
              "ver": 2,
              "name": "dongzhan",
              "bus_v5": 5.02,
              "bus_v5_ok": true,
              "active_ch": 2,
              "calibrating": false,
              "channels": [
                {"ch":1,"t_now":24.50,"heating":false,"cool_ratio":0.412,"state":0,"probe_type":0,"delta_t":9.5,"ratio_liquid":0.52,"ratio_empty":0.46},
                {"ch":2,"t_now":26.10,"heating":true,"cool_ratio":0.615,"state":1,"probe_type":0,"delta_t":8.2,"ratio_liquid":0.52,"ratio_empty":0.46},
                {"ch":3,"t_now":null,"heating":false,"cool_ratio":null,"state":3,"probe_type":1,"delta_t":0.0,"ratio_liquid":0.75,"ratio_empty":0.70}
              ]
            }
        """.trimIndent()

        val frame = ThermalProtocolParser.parseMqttJson(json, nowMs = 2000L)
        assertNotNull(frame)
        frame!!

        assertEquals("MQTT", frame.source)
        assertEquals("dongzhan", frame.deviceName)
        assertEquals(5.02f, frame.busV5, 0.001f)
        assertEquals(2, frame.activeCh)

        assertEquals(ThermalState.EMPTY, frame.channels[0].state)
        assertEquals(0.412f, frame.channels[0].coolRatio!!, 0.001f)

        assertEquals(ThermalState.LIQUID, frame.channels[1].state)
        assertTrue(frame.channels[1].heating)
        assertEquals(8.2f, frame.channels[1].deltaT, 0.001f)

        assertNull(frame.channels[2].tempC)
        assertNull(frame.channels[2].coolRatio)
        assertEquals(ThermalState.FAULT, frame.channels[2].state)
        assertEquals(ProbeType.CERAMIC, frame.channels[2].probeType)
    }

    @Test
    fun parseBleManufacturerData_decodesNegativeTemp() {
        // -12.34°C = -1234 = 0xFB2E (two's complement int16 BE)
        val payload = byteArrayOf(
            0x02,
            0xFB.toByte(), 0x2E,
            0x00, 0x00,
            0x00, 0x00,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x00,
            0x40,
            100,
            7
        )
        val frame = ThermalProtocolParser.parseBleManufacturerData(payload, nowMs = 3000L)
        assertNotNull(frame)
        assertEquals(-12.34f, frame!!.channels[0].tempC!!, 0.001f)
        assertEquals(0.0f, frame.channels[1].tempC!!, 0.001f)
    }

    @Test
    fun parseMqttJson_rejectsMalformedOrWrongVersion() {
        assertNull(ThermalProtocolParser.parseMqttJson("not json"))
        assertNull(ThermalProtocolParser.parseMqttJson("""{"ver":1,"channels":[]}"""))
        assertNull(ThermalProtocolParser.parseMqttJson("""{"ver":2}"""))
    }

    @Test
    fun parseMqttJson_extractsCyclePointWhenCycleIdPositive() {
        val json = """
            {
              "ver": 2,
              "name": "home",
              "bus_v5": 5.0,
              "bus_v5_ok": true,
              "active_ch": 0,
              "calibrating": false,
              "channels": [
                {"ch":1,"t_now":24.0,"heating":false,"cool_ratio":0.625,"state":1,"probe_type":0,"cycle_id":3,"t0":22.0,"t_peak":32.0,"t_start":32.0,"t_mid":27.0,"t_end":24.0,"drop_mid":5.0,"drop_end":8.0,"delta_t":10.0,"ratio_liquid":0.52,"ratio_empty":0.46},
                {"ch":2,"t_now":23.0,"heating":false,"cool_ratio":null,"state":2,"probe_type":0,"cycle_id":0},
                {"ch":3,"t_now":23.0,"heating":false,"cool_ratio":null,"state":2,"probe_type":1,"cycle_id":0}
              ]
            }
        """.trimIndent()
        val frame = ThermalProtocolParser.parseMqttJson(json, nowMs = 9000L)
        assertNotNull(frame)
        val cp = frame!!.channels[0].cyclePoint
        assertNotNull(cp)
        assertEquals(3, cp!!.cycleId)
        assertEquals(22.0f, cp.t0!!, 0.01f)
        assertEquals(32.0f, cp.tStart!!, 0.01f)
        assertEquals(27.0f, cp.tMid!!, 0.01f)
        assertEquals(24.0f, cp.tEnd!!, 0.01f)
        assertEquals(5.0f, cp.dropMid, 0.01f)
        assertEquals(8.0f, cp.dropEnd, 0.01f)
        assertNull(frame.channels[1].cyclePoint)
    }
}
