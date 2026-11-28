package com.water.von.data

import android.content.Context
import android.util.Log
import com.water.von.utils.SensorDataPersistence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * 热脉冲历史波形节流持久化管理器：
 * - 10 秒节流落盘（替代原先 1Hz 全量写盘），大幅降低磁盘 I/O 与耗电
 * - 内部 Mutex 串行化 + 原子临时文件替换，防止并发覆写撕裂 JSON
 * - 支持退出/停止/清空时立即 flush
 */
class ThermalDataStore(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val flushIntervalMs: Long = 10_000L
) {
    companion object {
        private const val TAG = "ThermalDataStore"
        const val MQTT_FILE_NAME = "thermal_debug_mqtt.json"
        const val BLE_FILE_NAME = "thermal_debug_ble.json"
        const val MQTT_CYCLES_FILE_NAME = "thermal_cycles_mqtt.json"
        const val BLE_CYCLES_FILE_NAME = "thermal_cycles_ble.json"
    }

    private val ioMutex = Mutex()
    @Volatile private var mqttDirty = false
    @Volatile private var bleDirty = false
    private var flushJob: Job? = null

    fun loadAllIntoRepository() {
        scope.launch(Dispatchers.IO) {
            ioMutex.withLock {
                val mqtt = SensorDataPersistence.loadDataPoints(appContext, MQTT_FILE_NAME)
                val ble = SensorDataPersistence.loadDataPoints(appContext, BLE_FILE_NAME)
                AppStateRepository.restoreThermalHistory(mqtt, ble)
                val mqttCycles = SensorDataPersistence.loadCyclePoints(appContext, MQTT_CYCLES_FILE_NAME)
                val bleCycles = SensorDataPersistence.loadCyclePoints(appContext, BLE_CYCLES_FILE_NAME)
                AppStateRepository.restoreCycleHistory(mqttCycles, bleCycles)
            }
        }
    }

    fun markMqttDirty() {
        mqttDirty = true
        scheduleFlush()
    }

    fun markBleDirty() {
        bleDirty = true
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch(Dispatchers.IO) {
            delay(flushIntervalMs)
            flushInternal()
        }
    }

    fun flushNow() {
        flushJob?.cancel()
        flushJob = null
        scope.launch(Dispatchers.IO) {
            flushInternal()
        }
    }

    suspend fun flushBlocking() {
        flushJob?.cancel()
        flushJob = null
        flushInternal()
    }

    private suspend fun flushInternal() {
        ioMutex.withLock {
            if (mqttDirty) {
                mqttDirty = false
                SensorDataPersistence.saveDataPoints(
                    appContext,
                    MQTT_FILE_NAME,
                    AppStateRepository.snapshotMqttPoints()
                )
                SensorDataPersistence.saveCyclePoints(
                    appContext,
                    MQTT_CYCLES_FILE_NAME,
                    AppStateRepository.snapshotMqttCycles()
                )
            }
            if (bleDirty) {
                bleDirty = false
                SensorDataPersistence.saveDataPoints(
                    appContext,
                    BLE_FILE_NAME,
                    AppStateRepository.snapshotBlePoints()
                )
                SensorDataPersistence.saveCyclePoints(
                    appContext,
                    BLE_CYCLES_FILE_NAME,
                    AppStateRepository.snapshotBleCycles()
                )
            }
        }
    }

    fun clearAll() {
        mqttDirty = false
        bleDirty = false
        flushJob?.cancel()
        flushJob = null
        AppStateRepository.clearThermalHistory()
        scope.launch(Dispatchers.IO) {
            ioMutex.withLock {
                try {
                    File(appContext.filesDir, MQTT_FILE_NAME).delete()
                    File(appContext.filesDir, BLE_FILE_NAME).delete()
                    File(appContext.filesDir, MQTT_CYCLES_FILE_NAME).delete()
                    File(appContext.filesDir, BLE_CYCLES_FILE_NAME).delete()
                } catch (e: Exception) {
                    Log.e(TAG, "删除热脉冲历史文件失败: ${e.message}", e)
                }
            }
        }
    }
}
