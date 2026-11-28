package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.CameraMutationConfig
import com.water.von.data.RelaySamplingParams
import com.water.von.service.MqttService
import com.water.von.utils.MqttTopics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 硬件设备工作台 ViewModel
 * 集中管理三节点健康摘要与全站唯一远程重启状态机
 */
class DeviceHubViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    val isConnected = AppStateRepository.isConnected
    val stationChineseName = AppStateRepository.stationChineseName
    val stationEnglishName = AppStateRepository.stationEnglishName
    val latestThermalFrame = AppStateRepository.latestThermalFrame

    private val _relayParams = MutableStateFlow(prefs.getRelaySamplingParams())
    val relayParams: StateFlow<RelaySamplingParams> = _relayParams.asStateFlow()

    private val _cameraConfig = MutableStateFlow(prefs.getCameraMutationConfig())
    val cameraConfig: StateFlow<CameraMutationConfig> = _cameraConfig.asStateFlow()

    private val _isRebooting = MutableStateFlow(false)
    val isRebooting: StateFlow<Boolean> = _isRebooting.asStateFlow()

    private val _rebootStatusText = MutableStateFlow<String?>(null)
    val rebootStatusText: StateFlow<String?> = _rebootStatusText.asStateFlow()

    private var activeCmdId: String? = null
    private var rebootTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            AppStateRepository.latestControlResponse.collect { resp ->
                if (resp == null || !_isRebooting.value) return@collect
                if (activeCmdId != null && resp.cmdId.isNotEmpty() && resp.cmdId != activeCmdId) return@collect

                val fromName = when (resp.from) {
                    "relay" -> "继电器网关"
                    "sensor" -> "热脉冲传感器"
                    "camera" -> "抓拍摄像头"
                    else -> resp.from
                }
                if (resp.status == "accept" && resp.event == "restarting") {
                    _rebootStatusText.value = "⏳ [$fromName] 已受理复位指令，正在重启（约 10 秒后就绪）..."
                } else if (resp.event == "online") {
                    _rebootStatusText.value = "✅ [$fromName] 重启成功，已重新上线并就绪！"
                    _isRebooting.value = false
                    activeCmdId = null
                    rebootTimeoutJob?.cancel()
                }
            }
        }
    }

    fun refreshLocalConfigs() {
        _relayParams.value = prefs.getRelaySamplingParams()
        _cameraConfig.value = prefs.getCameraMutationConfig()
    }

    fun triggerReboot(target: String): Boolean {
        if (!isConnected.value || _isRebooting.value) return false

        val station = stationEnglishName.value
        val cmdId = System.currentTimeMillis().toString()
        activeCmdId = cmdId
        _isRebooting.value = true
        _rebootStatusText.value = "📡 正在向 [$station] 下发 [$target] 复位指令..."

        val payload = JSONObject().apply {
            put("cmd_id", cmdId)
            put("target", target)
            put("action", "restart")
        }.toString()
        MqttService.publish(MqttTopics.getControlTopic(station), payload)

        rebootTimeoutJob?.cancel()
        rebootTimeoutJob = viewModelScope.launch {
            delay(3_000L)
            if (_isRebooting.value && _rebootStatusText.value?.startsWith("📡") == true) {
                _rebootStatusText.value = "⚠️ 指令已发布，正在等待节点 pre-ACK 回执..."
            }
            delay(12_000L)
            if (_isRebooting.value) {
                _isRebooting.value = false
                activeCmdId = null
                _rebootStatusText.value = "⚠️ 节点响应超时（15 秒未收到上线通知，请检查设备供电或网络）"
            }
        }
        return true
    }
}
