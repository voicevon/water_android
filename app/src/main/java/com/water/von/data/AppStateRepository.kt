package com.water.von.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ControlResponse(
    val cmdId: String,
    val from: String,
    val action: String,
    val status: String,
    val event: String,
    val name: String,
    val msg: String = "",
    val receivedAtMs: Long = System.currentTimeMillis()
)

/**
 * 全局实时状态仓库（单进程内存单例），解耦 MqttService 与 UI / ViewModel 层。
 */
object AppStateRepository {
    const val MAX_DEBUG_POINTS = 1020
    const val MAX_CYCLE_POINTS = 200
    private const val MAX_CONSOLE_LOGS = 100

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _latestPhotoPath = MutableStateFlow<String?>(null)
    val latestPhotoPath: StateFlow<String?> = _latestPhotoPath.asStateFlow()

    private val _mqttLogs = MutableStateFlow<List<String>>(emptyList())
    val mqttLogs: StateFlow<List<String>> = _mqttLogs.asStateFlow()

    private val _latestThermalFrame = MutableStateFlow<ThermalFrame?>(null)
    val latestThermalFrame: StateFlow<ThermalFrame?> = _latestThermalFrame.asStateFlow()

    private val _latestControlResponse = MutableStateFlow<ControlResponse?>(null)
    val latestControlResponse: StateFlow<ControlResponse?> = _latestControlResponse.asStateFlow()

    private val _controlResponseEvents = MutableSharedFlow<ControlResponse>(extraBufferCapacity = 8)
    val controlResponseEvents: SharedFlow<ControlResponse> = _controlResponseEvents.asSharedFlow()

    private val _stationChineseName = MutableStateFlow("工厂之家")
    val stationChineseName: StateFlow<String> = _stationChineseName.asStateFlow()

    private val _stationEnglishName = MutableStateFlow("home")
    val stationEnglishName: StateFlow<String> = _stationEnglishName.asStateFlow()

    private val _activeAlarmsState = MutableStateFlow<Set<Int>>(emptySet())
    val activeAlarmsState: StateFlow<Set<Int>> = _activeAlarmsState.asStateFlow()

    private val _isMqttDebuggingActive = MutableStateFlow(false)
    val isMqttDebuggingActive: StateFlow<Boolean> = _isMqttDebuggingActive.asStateFlow()

    private val _mqttDebugInterval = MutableStateFlow(1)
    val mqttDebugInterval: StateFlow<Int> = _mqttDebugInterval.asStateFlow()

    private val _isBleScanning = MutableStateFlow(false)
    val isBleScanning: StateFlow<Boolean> = _isBleScanning.asStateFlow()

    private val _debugPacketCount = MutableStateFlow(0)
    val debugPacketCount: StateFlow<Int> = _debugPacketCount.asStateFlow()

    private val _debugPacketCountBle = MutableStateFlow(0)
    val debugPacketCountBle: StateFlow<Int> = _debugPacketCountBle.asStateFlow()

    private val _debugDataPoints = Array(3) { MutableStateFlow<List<ThermalChannelPoint>>(emptyList()) }
    val debugDataPoints: Array<StateFlow<List<ThermalChannelPoint>>> =
        Array(3) { _debugDataPoints[it].asStateFlow() }

    private val _debugDataPointsBle = Array(3) { MutableStateFlow<List<ThermalChannelPoint>>(emptyList()) }
    val debugDataPointsBle: Array<StateFlow<List<ThermalChannelPoint>>> =
        Array(3) { _debugDataPointsBle[it].asStateFlow() }

    private val _cyclePointsMqtt = Array(3) { MutableStateFlow<List<ThermalCyclePoint>>(emptyList()) }
    val cyclePointsMqtt: Array<StateFlow<List<ThermalCyclePoint>>> =
        Array(3) { _cyclePointsMqtt[it].asStateFlow() }

    @Volatile
    var activeSensorPrefix: String? = null

    fun setConnected(connected: Boolean) {
        _isConnected.value = connected
    }

    fun setLatestPhotoPath(path: String?) {
        _latestPhotoPath.value = path
    }

    fun appendConsoleLog(message: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _mqttLogs.update { current ->
            (listOf("[$timestamp] $message") + current).take(MAX_CONSOLE_LOGS)
        }
    }

    fun setLatestThermalFrame(frame: ThermalFrame) {
        _latestThermalFrame.value = frame
    }

    fun setLatestControlResponse(response: ControlResponse) {
        _latestControlResponse.value = response
        _controlResponseEvents.tryEmit(response)
    }

    fun setStationNames(englishName: String, chineseName: String) {
        _stationEnglishName.value = englishName
        _stationChineseName.value = chineseName
    }

    fun setActiveAlarms(alarms: Set<Int>) {
        _activeAlarmsState.value = alarms
    }

    fun setMqttDebugging(active: Boolean, intervalSec: Int? = null) {
        _isMqttDebuggingActive.value = active
        if (intervalSec != null) _mqttDebugInterval.value = intervalSec
    }

    fun setBleScanning(scanning: Boolean) {
        _isBleScanning.value = scanning
    }

    fun appendMqttThermalPoint(channelIdx: Int, pt: ThermalChannelPoint) {
        _debugDataPoints[channelIdx].update { current ->
            val trimmed = if (current.size >= MAX_DEBUG_POINTS) current.drop(1) else current
            trimmed + pt
        }
    }

    fun incrementMqttPacketCount() {
        _debugPacketCount.update { it + 1 }
    }

    fun appendBleThermalPoint(channelIdx: Int, pt: ThermalChannelPoint) {
        _debugDataPointsBle[channelIdx].update { current ->
            val trimmed = if (current.size >= MAX_DEBUG_POINTS) current.drop(1) else current
            trimmed + pt
        }
    }

    fun incrementBlePacketCount() {
        _debugPacketCountBle.update { it + 1 }
    }

    /**
     * 按 cycleId 去重追加周期特征点，返回 true 表示确为新周期已写入
     */
    fun appendMqttCyclePoint(pt: ThermalCyclePoint): Boolean {
        val idx = pt.channelIndex
        if (idx !in 0..2 || pt.cycleId == 0) return false
        var added = false
        _cyclePointsMqtt[idx].update { current ->
            if (current.lastOrNull()?.cycleId == pt.cycleId) {
                current
            } else {
                added = true
                val trimmed = if (current.size >= MAX_CYCLE_POINTS) current.drop(1) else current
                trimmed + pt
            }
        }
        return added
    }

    fun restoreCycleHistory(mqttCycles: List<List<ThermalCyclePoint>>) {
        for (i in 0 until 3) {
            val m = mqttCycles.getOrElse(i) { emptyList() }
            if (m.isNotEmpty()) _cyclePointsMqtt[i].value = m
        }
    }

    fun snapshotMqttCycles(): Array<List<ThermalCyclePoint>> =
        Array(3) { _cyclePointsMqtt[it].value }

    fun restoreThermalHistory(
        mqttHistory: List<List<ThermalChannelPoint>>,
        bleHistory: List<List<ThermalChannelPoint>>
    ) {
        var maxMqtt = 0
        var maxBle = 0
        for (i in 0 until 3) {
            val m = mqttHistory.getOrElse(i) { emptyList() }
            val b = bleHistory.getOrElse(i) { emptyList() }
            if (m.isNotEmpty()) {
                _debugDataPoints[i].value = m
                maxMqtt = maxMqtt.coerceAtLeast(m.size)
            }
            if (b.isNotEmpty()) {
                _debugDataPointsBle[i].value = b
                maxBle = maxBle.coerceAtLeast(b.size)
            }
        }
        _debugPacketCount.value = maxMqtt
        _debugPacketCountBle.value = maxBle
    }

    fun snapshotMqttPoints(): Array<List<ThermalChannelPoint>> =
        Array(3) { _debugDataPoints[it].value }

    fun snapshotBlePoints(): Array<List<ThermalChannelPoint>> =
        Array(3) { _debugDataPointsBle[it].value }

    fun clearThermalHistory() {
        _debugPacketCount.value = 0
        _debugPacketCountBle.value = 0
        for (i in 0 until 3) {
            _debugDataPoints[i].value = emptyList()
            _debugDataPointsBle[i].value = emptyList()
            _cyclePointsMqtt[i].value = emptyList()
        }
    }
}
