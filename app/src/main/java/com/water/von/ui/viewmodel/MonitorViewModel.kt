package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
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
 * 主监控页面 ViewModel
 * 绑定 AppStateRepository 的实时数据流并管理 10 步流程三级倒计时
 */
class MonitorViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _brokerUrlFlow = MutableStateFlow(prefs.getMqttBrokerConfig().brokerUrlDisplay)
    val brokerUrlFlow: StateFlow<String> = _brokerUrlFlow.asStateFlow()

    fun refreshBrokerUrl() {
        _brokerUrlFlow.value = prefs.getMqttBrokerConfig().brokerUrlDisplay
    }

    val isConnected: StateFlow<Boolean> = AppStateRepository.isConnected
    val systemStatus: StateFlow<String> = AppStateRepository.systemStatus
    val systemInfo: StateFlow<String> = AppStateRepository.systemInfo
    val latestLogChannel1 = AppStateRepository.latestLogChannel1
    val latestLogChannel2 = AppStateRepository.latestLogChannel2
    val latestLogChannel3 = AppStateRepository.latestLogChannel3
    val latestPhotoPath = AppStateRepository.latestPhotoPath

    val isTakingPhoto = MutableStateFlow(false)
    private var timeoutJob: Job? = null

    val pipe1HasWater = MutableStateFlow(false)
    val pipe2HasWater = MutableStateFlow(false)
    val pipe3HasWater = MutableStateFlow(false)

    val currentStatusIndex = MutableStateFlow(-1)

    val currentSensorId = MutableStateFlow(-1)
    val samplingDuration = MutableStateFlow(0f)
    val pumpTimePreset = MutableStateFlow(0)
    val pumpWorkTimeMax = MutableStateFlow(0)
    val pumpWorkTimeRemaining = MutableStateFlow(0)
    val restTimeMax = MutableStateFlow(0)
    val restTimeRemaining = MutableStateFlow(0)
    val totalSamplingTimeMax = MutableStateFlow(0)
    val totalSamplingTimeRemaining = MutableStateFlow(0)

    private var pumpCountdownJob: Job? = null
    private var restCountdownJob: Job? = null
    private var totalCountdownJob: Job? = null

    init {
        viewModelScope.launch {
            AppStateRepository.latestPhotoPath.collect { path ->
                if (path != null) {
                    isTakingPhoto.value = false
                    timeoutJob?.cancel()
                }
            }
        }
        viewModelScope.launch {
            AppStateRepository.latestLogChannel1.collect { entry ->
                entry?.message?.let { msg ->
                    hasWater(msg)?.let { pipe1HasWater.value = it }
                    updateStatusFromMessage(msg)
                }
            }
        }
        viewModelScope.launch {
            AppStateRepository.latestLogChannel2.collect { entry ->
                entry?.message?.let { msg ->
                    hasWater(msg)?.let { pipe2HasWater.value = it }
                    updateStatusFromMessage(msg)
                }
            }
        }
        viewModelScope.launch {
            AppStateRepository.latestLogChannel3.collect { entry ->
                entry?.message?.let { msg ->
                    hasWater(msg)?.let { pipe3HasWater.value = it }
                    updateStatusFromMessage(msg)
                }
            }
        }
        viewModelScope.launch {
            AppStateRepository.systemStatus.collect { status ->
                val index = matchStatusIndex(status)
                if (index != -1) currentStatusIndex.value = index
            }
        }
        viewModelScope.launch {
            AppStateRepository.stateUpdateFlow.collect { event ->
                if (event != null) {
                    currentSensorId.value = event.sensorId
                    samplingDuration.value = event.duration
                    pumpTimePreset.value = event.pumpTime
                    startCountdown(event.stage, event.duration, event.pumpTime, event.elapsed)
                }
            }
        }
    }

    private fun hasWater(msg: String): Boolean? {
        val noWaterKeywords = listOf("泵停", "停止", "关闭", "无水", "排空", "结束", "失败", "未检测")
        if (noWaterKeywords.any { msg.contains(it) }) return false
        val hasWaterKeywords = listOf("泵启", "水泵启动", "启动", "有水", "抽水")
        if (hasWaterKeywords.any { msg.contains(it) }) return true
        return null
    }

    private fun updateStatusFromMessage(msg: String) {
        val index = matchStatusIndex(msg)
        if (index != -1) currentStatusIndex.value = index
    }

    private fun matchStatusIndex(status: String): Int = when {
        status.contains("等待") || status.contains("waiting_1") || status.contains("idle") || status == "1" -> 0
        status.contains("准备") || status.contains("prepare") || status.contains("sampling_prepare") || status == "2" -> 1
        status.contains("头样") || status.contains("head_sampling") || status.contains("sampling_head") || status == "3" -> 2
        status.contains("waiting_2") || status == "4" -> 3
        status.contains("中样") || status.contains("mid_sampling") || status.contains("sampling_mid") || status == "5" -> 4
        status.contains("waiting_3") || status == "6" -> 5
        status.contains("尾样") || status.contains("tail_sampling") || status.contains("sampling_tail") || status == "7" -> 6
        status.contains("waiting_4") || status == "8" -> 7
        status.contains("排空") || status.contains("drain") || status.contains("draining") || status == "9" -> 8
        status.contains("结束") || status.contains("finish") || status.contains("finished") || status == "10" -> 9
        else -> -1
    }

    fun takePhoto() {
        if (isTakingPhoto.value) return
        isTakingPhoto.value = true

        val jsonPayload = JSONObject().apply {
            put("site_name", AppStateRepository.stationEnglishName.value)
            put("action", "capture")
        }.toString()
        MqttService.publish(MqttTopics.CONTROL_TAKE_PHOTO, jsonPayload)

        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            delay(15_000L)
            if (isTakingPhoto.value) isTakingPhoto.value = false
        }
    }

    private fun startCountdown(stage: Int, duration: Float, pumpTime: Int, elapsed: Int) {
        pumpCountdownJob?.cancel()
        restCountdownJob?.cancel()
        totalCountdownJob?.cancel()

        val spec = SamplingCountdownCalculator.calculate(stage, duration, pumpTime, elapsed)
        pumpWorkTimeMax.value = spec.pumpMax
        pumpWorkTimeRemaining.value = spec.pumpRemaining
        restTimeMax.value = spec.restMax
        restTimeRemaining.value = spec.restRemaining
        totalSamplingTimeMax.value = spec.totalMax
        totalSamplingTimeRemaining.value = spec.totalRemaining

        if (spec.pumpMax > 0 && spec.pumpRemaining > 0) {
            pumpCountdownJob = viewModelScope.launch {
                var rem = spec.pumpRemaining
                while (rem >= 0) {
                    pumpWorkTimeRemaining.value = rem
                    delay(1000L)
                    rem--
                }
            }
        }

        if (spec.restMax > 0) {
            restCountdownJob = viewModelScope.launch {
                var rem = spec.restRemaining
                while (true) {
                    restTimeRemaining.value = rem
                    delay(1000L)
                    rem--
                    if (!spec.allowNegativeRest && rem < 0) break
                }
            }
        }

        if (spec.totalMax > 0) {
            totalCountdownJob = viewModelScope.launch {
                var rem = spec.totalRemaining
                while (rem >= 0) {
                    totalSamplingTimeRemaining.value = rem
                    delay(1000L)
                    rem--
                }
            }
        }
    }
}
