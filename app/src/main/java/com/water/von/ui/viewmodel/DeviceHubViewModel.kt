package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.PeriodicPhotoConfig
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

    private val _cameraConfig = MutableStateFlow(prefs.getPeriodicPhotoConfig())
    val cameraConfig: StateFlow<PeriodicPhotoConfig> = _cameraConfig.asStateFlow()

    private val _isRebooting = MutableStateFlow(false)
    val isRebooting: StateFlow<Boolean> = _isRebooting.asStateFlow()

    private val _rebootStatusText = MutableStateFlow<String?>(null)
    val rebootStatusText: StateFlow<String?> = _rebootStatusText.asStateFlow()

    private var activeCmdId: String? = null
    private var rebootTimeoutJob: Job? = null
    private val pendingOnlineNodes = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            AppStateRepository.controlResponseEvents.collect { resp ->
                if (!_isRebooting.value) return@collect
                if (activeCmdId != null && resp.cmdId.isNotEmpty() && resp.cmdId != activeCmdId) return@collect

                val fromName = when (resp.from) {
                    "relay" -> "继电器网关"
                    "sensor" -> "热脉冲传感器"
                    else -> resp.from
                }
                if (resp.status == "accept" && resp.event == "restarting") {
                    _rebootStatusText.value = "⏳ [$fromName] 已受理复位指令，正在重启（约 10 秒后就绪）..."
                } else if (resp.event == "online") {
                    if (resp.from.isNotEmpty()) {
                        pendingOnlineNodes.remove(resp.from)
                    } else {
                        pendingOnlineNodes.clear()
                    }
                    if (pendingOnlineNodes.isEmpty()) {
                        _rebootStatusText.value = if (activeTarget == "all") {
                            "✅ 全站节点 (继电器网关 + 热脉冲传感器) 重启成功，均已上线就绪！"
                        } else {
                            "✅ [$fromName] 重启成功，已重新上线并就绪！"
                        }
                        _isRebooting.value = false
                        activeCmdId = null
                        activeTarget = null
                        rebootTimeoutJob?.cancel()
                    } else {
                        val remainNames = pendingOnlineNodes.joinToString("、") {
                            when (it) {
                                "relay" -> "继电器网关"
                                "sensor" -> "热脉冲传感器"
                                else -> it
                            }
                        }
                        _rebootStatusText.value = "⏳ [$fromName] 已重新上线，等待 [$remainNames] 上线..."
                    }
                }
            }
        }
    }

    private var activeTarget: String? = null

    fun refreshLocalConfigs() {
        _relayParams.value = prefs.getRelaySamplingParams()
        _cameraConfig.value = prefs.getPeriodicPhotoConfig()
    }

    fun triggerReboot(target: String): Boolean {
        if (target == "camera" || !isConnected.value || _isRebooting.value) return false

        val station = stationEnglishName.value
        val cmdId = System.currentTimeMillis().toString()
        activeCmdId = cmdId
        activeTarget = target
        pendingOnlineNodes.clear()
        if (target == "all") {
            pendingOnlineNodes.addAll(listOf("relay", "sensor"))
        } else {
            pendingOnlineNodes.add(target)
        }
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
