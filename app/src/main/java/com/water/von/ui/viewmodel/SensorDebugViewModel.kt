package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import com.water.von.service.MqttService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 热脉冲传感器波形监控 ViewModel
 */
class SensorDebugViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    val isMqttStarted = AppStateRepository.isMqttDebuggingActive
    val activeInterval = AppStateRepository.mqttDebugInterval
    val latestThermalFrame = AppStateRepository.latestThermalFrame
    val activeAlarms = AppStateRepository.activeAlarmsState
    val packetCountMqtt = AppStateRepository.debugPacketCount
    val packetCountBle = AppStateRepository.debugPacketCountBle
    val debugDataPoints = AppStateRepository.debugDataPoints
    val debugDataPointsBle = AppStateRepository.debugDataPointsBle
    val cyclePointsMqtt = AppStateRepository.cyclePointsMqtt
    val cyclePointsBle = AppStateRepository.cyclePointsBle

    private val _selectedInterval = MutableStateFlow(prefs.getMqttDebugInterval())
    val selectedInterval: StateFlow<Int> = _selectedInterval.asStateFlow()

    val useGpsPositioning: Boolean
        get() = prefs.isGpsPositioningEnabled()

    fun setSelectedInterval(intervalSec: Int) {
        if (!isMqttStarted.value) {
            _selectedInterval.value = intervalSec
            prefs.setMqttDebugInterval(intervalSec)
        }
    }

    fun syncIntervalFromActive(active: Int) {
        _selectedInterval.value = active
    }

    fun toggleMqttDebugging() {
        val app = getApplication<Application>()
        if (!isMqttStarted.value) {
            val prefix = prefs.getStationConfig().englishName
            MqttService.startMqttDebugging(app, prefix, _selectedInterval.value)
        } else {
            MqttService.stopMqttDebugging(app)
        }
    }

    fun startBleScan() {
        MqttService.startService(getApplication())
        MqttBus.sendCommand(MqttCommand.StartBleScan)
    }

    fun stopBleScan() {
        MqttBus.sendCommand(MqttCommand.StopBleScan)
    }

    fun clearAlarms() {
        MqttBus.sendCommand(MqttCommand.ClearAlarms)
    }

    fun clearHistory() {
        MqttBus.sendCommand(MqttCommand.ClearThermalHistory)
    }
}
