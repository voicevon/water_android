package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.RelaySamplingParams
import com.water.von.service.MqttService
import com.water.von.utils.MqttTopics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * 继电器采样参数配置页 ViewModel
 * 支持 3 通道药液卸载预期时长 (duration) 与水泵运行时长 (pump_time) 的本地持久化及 MQTT 下发
 */
class RelaySettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _params = MutableStateFlow(prefs.getRelaySamplingParams())
    val params: StateFlow<RelaySamplingParams> = _params.asStateFlow()

    val isConnected = AppStateRepository.isConnected
    val stationEnglishName = AppStateRepository.stationEnglishName

    fun updateDuration(channelIndex: Int, minutes: Int) {
        val clamped = minutes.coerceIn(RelaySamplingParams.MIN_DURATION_MIN, RelaySamplingParams.MAX_DURATION_MIN)
        _params.update { cur ->
            val list = cur.durationMinutes.toMutableList()
            if (channelIndex in list.indices) list[channelIndex] = clamped
            cur.copy(durationMinutes = list)
        }
        prefs.saveRelaySamplingParams(_params.value)
    }

    fun updatePumpTime(channelIndex: Int, seconds: Int) {
        val clamped = seconds.coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC)
        _params.update { cur ->
            val list = cur.pumpTimeSeconds.toMutableList()
            if (channelIndex in list.indices) list[channelIndex] = clamped
            cur.copy(pumpTimeSeconds = list)
        }
        prefs.saveRelaySamplingParams(_params.value)
    }

    /**
     * 将三通道全部采样参数持久化并下发至 water/{station}/config/duration/1..3 与 pump_time/1..3
     * @return 是否已连接并成功加入发送队列
     */
    fun saveAndPublishAll(): Boolean {
        val current = _params.value
        prefs.saveRelaySamplingParams(current)
        if (!isConnected.value) return false

        for (i in 0 until 3) {
            val ch = i + 1
            val durStr = String.format(Locale.US, "%.1f", current.durationMinutes[i].toFloat())
            val pumpStr = String.format(Locale.US, "%.1f", current.pumpTimeSeconds[i].toFloat())
            MqttService.publish(MqttTopics.getDurationConfigTopic(ch), durStr, qos = 1)
            MqttService.publish(MqttTopics.getPumpTimeConfigTopic(ch), pumpStr, qos = 1)
        }
        return true
    }
}
