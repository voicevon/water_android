package com.water.von.utils

import android.content.Context
import android.util.Log
import com.water.von.data.ProbeType
import com.water.von.data.ThermalChannelPoint
import com.water.von.data.ThermalCyclePoint
import com.water.von.data.ThermalState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object SensorDataPersistence {
    private const val TAG = "SensorDataPersistence"

    fun loadDataPoints(context: Context, fileName: String): List<List<ThermalChannelPoint>> {
        val result = List(3) { mutableListOf<ThermalChannelPoint>() }
        try {
            val file = File(context.filesDir, fileName)
            if (!file.exists()) return result
            val jsonArray = JSONArray(file.readText(Charsets.UTF_8))
            for (i in 0 until jsonArray.length().coerceAtMost(3)) {
                val channelArray = jsonArray.getJSONArray(i)
                val channelList = result[i]
                for (j in 0 until channelArray.length()) {
                    val obj = channelArray.getJSONObject(j)
                    val probeType = ProbeType.fromCode(obj.optInt("probeType", 0))
                    channelList.add(
                        ThermalChannelPoint(
                            timestampMs = obj.optLong("ts", 0L),
                            tempC = if (obj.isNull("t")) null else obj.optDouble("t").toFloat(),
                            heating = obj.optBoolean("h", false),
                            coolRatio = if (obj.isNull("r")) null else obj.optDouble("r").toFloat(),
                            state = ThermalState.fromCode(obj.optInt("s", ThermalState.WAIT.code)),
                            probeType = probeType,
                            ratioLiquid = obj.optDouble("rl", probeType.defaultRatioLiquid.toDouble()).toFloat(),
                            ratioEmpty = obj.optDouble("re", probeType.defaultRatioEmpty.toDouble()).toFloat(),
                            deltaT = obj.optDouble("dt", 0.0).toFloat(),
                            busV5 = obj.optDouble("v5", 0.0).toFloat()
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "加载热脉冲历史调试数据失败: $fileName", e)
        }
        return result
    }

    fun saveDataPoints(context: Context, fileName: String, dataPoints: Array<List<ThermalChannelPoint>>) {
        try {
            val jsonArray = JSONArray()
            for (i in 0 until 3) {
                val channelArray = JSONArray()
                for (pt in dataPoints[i]) {
                    val obj = JSONObject().apply {
                        put("ts", pt.timestampMs)
                        if (pt.tempC != null) put("t", pt.tempC.toDouble()) else put("t", JSONObject.NULL)
                        put("h", pt.heating)
                        if (pt.coolRatio != null) put("r", pt.coolRatio.toDouble()) else put("r", JSONObject.NULL)
                        put("s", pt.state.code)
                        put("probeType", pt.probeType.code)
                        put("rl", pt.ratioLiquid.toDouble())
                        put("re", pt.ratioEmpty.toDouble())
                        put("dt", pt.deltaT.toDouble())
                        put("v5", pt.busV5.toDouble())
                    }
                    channelArray.put(obj)
                }
                jsonArray.put(channelArray)
            }
            val targetFile = File(context.filesDir, fileName)
            val tmpFile = File(context.filesDir, "$fileName.tmp")
            tmpFile.writeText(jsonArray.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.writeText(jsonArray.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "保存热脉冲历史调试数据失败: $fileName", e)
        }
    }

    fun loadCyclePoints(context: Context, fileName: String): List<List<ThermalCyclePoint>> {
        val result = List(3) { mutableListOf<ThermalCyclePoint>() }
        try {
            val file = File(context.filesDir, fileName)
            if (!file.exists()) return result
            val jsonArray = JSONArray(file.readText(Charsets.UTF_8))
            for (i in 0 until jsonArray.length().coerceAtMost(3)) {
                val chArr = jsonArray.getJSONArray(i)
                val list = result[i]
                for (j in 0 until chArr.length()) {
                    val o = chArr.getJSONObject(j)
                    val pt = ProbeType.fromCode(o.optInt("pt", 0))
                    list.add(
                        ThermalCyclePoint(
                            timestampMs = o.optLong("ts", 0L),
                            channelIndex = i,
                            cycleId = o.optInt("cid", 0),
                            t0 = if (o.isNull("t0")) null else o.optDouble("t0").toFloat(),
                            tPeak = if (o.isNull("tp")) null else o.optDouble("tp").toFloat(),
                            tStart = if (o.isNull("ts0")) null else o.optDouble("ts0").toFloat(),
                            tMid = if (o.isNull("tm")) null else o.optDouble("tm").toFloat(),
                            tEnd = if (o.isNull("te")) null else o.optDouble("te").toFloat(),
                            dropMid = o.optDouble("d1", 0.0).toFloat(),
                            dropEnd = o.optDouble("d2", 0.0).toFloat(),
                            coolRatio = if (o.isNull("r")) null else o.optDouble("r").toFloat(),
                            state = ThermalState.fromCode(o.optInt("s", ThermalState.WAIT.code)),
                            probeType = pt,
                            ratioLiquid = o.optDouble("rl", pt.defaultRatioLiquid.toDouble()).toFloat(),
                            ratioEmpty = o.optDouble("re", pt.defaultRatioEmpty.toDouble()).toFloat()
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "加载周期特征历史失败: $fileName", e)
        }
        return result
    }

    fun saveCyclePoints(context: Context, fileName: String, cycles: Array<List<ThermalCyclePoint>>) {
        try {
            val jsonArray = JSONArray()
            for (i in 0 until 3) {
                val chArr = JSONArray()
                for (c in cycles[i]) {
                    val o = JSONObject().apply {
                        put("ts", c.timestampMs)
                        put("cid", c.cycleId)
                        put("t0", c.t0?.toDouble() ?: JSONObject.NULL)
                        put("tp", c.tPeak?.toDouble() ?: JSONObject.NULL)
                        put("ts0", c.tStart?.toDouble() ?: JSONObject.NULL)
                        put("tm", c.tMid?.toDouble() ?: JSONObject.NULL)
                        put("te", c.tEnd?.toDouble() ?: JSONObject.NULL)
                        put("d1", c.dropMid.toDouble())
                        put("d2", c.dropEnd.toDouble())
                        put("r", c.coolRatio?.toDouble() ?: JSONObject.NULL)
                        put("s", c.state.code)
                        put("pt", c.probeType.code)
                        put("rl", c.ratioLiquid.toDouble())
                        put("re", c.ratioEmpty.toDouble())
                    }
                    chArr.put(o)
                }
                jsonArray.put(chArr)
            }
            val targetFile = File(context.filesDir, fileName)
            val tmpFile = File(context.filesDir, "$fileName.tmp")
            tmpFile.writeText(jsonArray.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.writeText(jsonArray.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "保存周期特征历史失败: $fileName", e)
        }
    }
}
