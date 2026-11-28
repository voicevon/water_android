package com.water.von.utils

import com.water.von.data.ProbeType
import com.water.von.data.ThermalChannelPoint
import com.water.von.data.ThermalCyclePoint
import com.water.von.data.ThermalFrame
import com.water.von.data.ThermalState
import org.json.JSONObject

/**
 * Thermal Pulse v2 协议统一解码器：
 * - BLE 主广播 0xFFFF (14B 净荷)：1Hz 实时温度/加热/衰减比/状态
 * - BLE 扫描响应 0xFFFE (19B 净荷)：轮播单通道固件结算周期特征 (T0/T_start/T_mid/T_end/ΔT1/ΔT2/衰减比)
 * - MQTT water/sensor/status JSON：同时包含实时状态与周期特征
 */
object ThermalProtocolParser {
    const val PROTOCOL_VERSION = 2
    const val BLE_COMPANY_ID_PRIMARY = 0xFFFF
    const val BLE_COMPANY_ID_SCAN_RSP = 0xFFFE
    const val BLE_PAYLOAD_LEN = 14
    const val BLE_SCAN_RSP_LEN = 19

    private fun parseTempBE(hi: Byte, lo: Byte): Float? {
        val raw = ((hi.toInt() and 0xFF) shl 8) or (lo.toInt() and 0xFF)
        val signed = raw.toShort().toInt()
        return if (signed == -32768) null else signed / 100.0f
    }

    /**
     * 解码 Android BLE 主广播 ManufacturerData (0xFFFF, 14 字节净荷)
     */
    fun parseBleManufacturerData(data: ByteArray, nowMs: Long = System.currentTimeMillis()): ThermalFrame? {
        if (data.size < BLE_PAYLOAD_LEN) return null
        val version = data[0].toInt() and 0xFF
        if (version != PROTOCOL_VERSION) return null

        val statesByte = data[10].toInt() and 0xFF
        val flagsByte = data[11].toInt() and 0xFF
        val activeCh = (statesByte ushr 6) and 0x03
        val busV5Ok = ((flagsByte ushr 6) and 0x01) != 0
        val calibrating = ((flagsByte ushr 7) and 0x01) != 0
        val busV5 = (data[12].toInt() and 0xFF) / 20.0f
        val seqNum = data[13].toInt() and 0xFF

        val channels = (0 until 3).map { i ->
            val tempC = parseTempBE(data[1 + i * 2], data[2 + i * 2])
            val ratioRaw = data[7 + i].toInt() and 0xFF
            val coolRatio = if (ratioRaw == 0xFF) null else ratioRaw / 200.0f
            val state = ThermalState.fromCode((statesByte ushr (i * 2)) and 0x03)
            val heating = ((flagsByte ushr i) and 0x01) != 0
            val probeType = ProbeType.fromCode((flagsByte ushr (i + 3)) and 0x01)
            ThermalChannelPoint(
                timestampMs = nowMs,
                tempC = tempC,
                heating = heating,
                coolRatio = coolRatio,
                state = state,
                probeType = probeType,
                ratioLiquid = probeType.defaultRatioLiquid,
                ratioEmpty = probeType.defaultRatioEmpty,
                deltaT = 0f,
                busV5 = busV5
            )
        }

        return ThermalFrame(
            source = "BLE",
            busV5 = busV5,
            busV5Ok = busV5Ok,
            activeCh = activeCh,
            calibrating = calibrating,
            seqNum = seqNum,
            channels = channels
        )
    }

    /**
     * 解码 Android BLE 扫描响应 ManufacturerData (0xFFFE, 19 字节净荷):
     *   [0]      version (0x02)
     *   [1]      ch_idx (0..2)
     *   [2]      cycle_id (uint8, 0=暂无有效周期, 1..255 递增)
     *   [3..4]   t0:       int16 BE (0.01°C, 0x8000=null)
     *   [5..6]   t_start:  int16 BE (0.01°C)
     *   [7..8]   t_mid:    int16 BE (0.01°C)
     *   [9..10]  t_end:    int16 BE (0.01°C)
     *   [11..12] drop_mid: int16 BE (0.01°C, ΔT1)
     *   [13..14] drop_end: int16 BE (0.01°C, ΔT2)
     *   [15]     cool_ratio: uint8 (0.5%, 0..200, 0xFF=null)
     *   [16]     flags: bit[1:0]=state, bit[2]=probe_type, bit[3]=has_ratio
     *   [17..18] t_peak:   int16 BE (0.01°C)
     */
    fun parseBleScanResponse(data: ByteArray, nowMs: Long = System.currentTimeMillis()): ThermalCyclePoint? {
        if (data.size < BLE_SCAN_RSP_LEN) return null
        if ((data[0].toInt() and 0xFF) != PROTOCOL_VERSION) return null

        val chIdx = data[1].toInt() and 0xFF
        if (chIdx !in 0..2) return null

        val cycleId = data[2].toInt() and 0xFF
        val flags = data[16].toInt() and 0xFF
        val hasRatio = ((flags ushr 3) and 0x01) != 0
        if (cycleId == 0 || !hasRatio) return null

        val t0 = parseTempBE(data[3], data[4])
        val tStart = parseTempBE(data[5], data[6])
        val tMid = parseTempBE(data[7], data[8])
        val tEnd = parseTempBE(data[9], data[10])
        val dropMid = parseTempBE(data[11], data[12]) ?: 0f
        val dropEnd = parseTempBE(data[13], data[14]) ?: 0f
        val ratioRaw = data[15].toInt() and 0xFF
        val coolRatio = if (ratioRaw == 0xFF) null else ratioRaw / 200.0f
        val state = ThermalState.fromCode(flags and 0x03)
        val probeType = ProbeType.fromCode((flags ushr 2) and 0x01)
        val tPeak = parseTempBE(data[17], data[18])

        return ThermalCyclePoint(
            timestampMs = nowMs,
            channelIndex = chIdx,
            cycleId = cycleId,
            t0 = t0,
            tPeak = tPeak,
            tStart = tStart,
            tMid = tMid,
            tEnd = tEnd,
            dropMid = dropMid,
            dropEnd = dropEnd,
            coolRatio = coolRatio,
            state = state,
            probeType = probeType,
            ratioLiquid = probeType.defaultRatioLiquid,
            ratioEmpty = probeType.defaultRatioEmpty
        )
    }

    /**
     * 解码 MQTT water/sensor/status Thermal v2 JSON 报文
     */
    fun parseMqttJson(jsonStr: String, nowMs: Long = System.currentTimeMillis()): ThermalFrame? {
        return try {
            val root = JSONObject(jsonStr)
            if (root.optInt("ver", 0) != PROTOCOL_VERSION) return null

            val name = root.optString("name", "")
            val busV5 = root.optDouble("bus_v5", 0.0).toFloat()
            val busV5Ok = root.optBoolean("bus_v5_ok", true)
            val activeCh = root.optInt("active_ch", 0)
            val calibrating = root.optBoolean("calibrating", false)
            val arr = root.optJSONArray("channels") ?: return null

            val channels = (0 until 3).map { i ->
                val obj = if (i < arr.length()) arr.optJSONObject(i) else null
                if (obj == null) {
                    ThermalChannelPoint(timestampMs = nowMs, busV5 = busV5)
                } else {
                    val probeType = ProbeType.fromCode(obj.optInt("probe_type", 0))
                    val tempC = if (obj.isNull("t_now")) null else obj.optDouble("t_now").toFloat()
                    val coolRatio = if (obj.isNull("cool_ratio")) null else obj.optDouble("cool_ratio").toFloat()
                    val state = ThermalState.fromCode(obj.optInt("state", ThermalState.WAIT.code))
                    val ratioLiq = obj.optDouble("ratio_liquid", probeType.defaultRatioLiquid.toDouble()).toFloat()
                    val ratioEmp = obj.optDouble("ratio_empty", probeType.defaultRatioEmpty.toDouble()).toFloat()
                    val cycleId = obj.optInt("cycle_id", 0)

                    val cyclePoint = if (cycleId > 0 && coolRatio != null) {
                        ThermalCyclePoint(
                            timestampMs = nowMs,
                            channelIndex = i,
                            cycleId = cycleId,
                            t0 = if (obj.isNull("t0") || !obj.has("t0")) null else obj.optDouble("t0").toFloat(),
                            tPeak = if (obj.isNull("t_peak") || !obj.has("t_peak")) null else obj.optDouble("t_peak").toFloat(),
                            tStart = if (obj.isNull("t_start") || !obj.has("t_start")) null else obj.optDouble("t_start").toFloat(),
                            tMid = if (obj.isNull("t_mid") || !obj.has("t_mid")) null else obj.optDouble("t_mid").toFloat(),
                            tEnd = if (obj.isNull("t_end") || !obj.has("t_end")) null else obj.optDouble("t_end").toFloat(),
                            dropMid = obj.optDouble("drop_mid", 0.0).toFloat(),
                            dropEnd = obj.optDouble("drop_end", 0.0).toFloat(),
                            coolRatio = coolRatio,
                            state = state,
                            probeType = probeType,
                            ratioLiquid = ratioLiq,
                            ratioEmpty = ratioEmp
                        )
                    } else null

                    ThermalChannelPoint(
                        timestampMs = nowMs,
                        tempC = tempC,
                        heating = obj.optBoolean("heating", false),
                        coolRatio = coolRatio,
                        state = state,
                        probeType = probeType,
                        ratioLiquid = ratioLiq,
                        ratioEmpty = ratioEmp,
                        deltaT = obj.optDouble("delta_t", 0.0).toFloat(),
                        busV5 = busV5,
                        cyclePoint = cyclePoint
                    )
                }
            }

            ThermalFrame(
                source = "MQTT",
                deviceName = name,
                busV5 = busV5,
                busV5Ok = busV5Ok,
                activeCh = activeCh,
                calibrating = calibrating,
                channels = channels
            )
        } catch (_: Exception) {
            null
        }
    }
}
