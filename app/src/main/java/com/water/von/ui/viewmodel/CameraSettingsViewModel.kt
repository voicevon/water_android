package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.CameraMutationConfig
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import com.water.von.service.MqttService
import com.water.von.utils.MqttTopics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * 摄像头巡视与图像突变检测配置页 ViewModel
 */
class CameraSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _config = MutableStateFlow(prefs.getCameraMutationConfig())
    val config: StateFlow<CameraMutationConfig> = _config.asStateFlow()

    fun reload() {
        _config.value = prefs.getCameraMutationConfig()
    }

    fun setEnabled(enabled: Boolean) {
        _config.update { it.copy(enabled = enabled) }
    }

    fun setIntervalSec(sec: Int) {
        _config.update { it.copy(intervalSec = sec.coerceIn(5, 300)) }
    }

    fun setBlockThreshPct(pct: Int) {
        _config.update { it.copy(blockThreshPct = pct.coerceIn(5, 50)) }
    }

    fun setMinBlocks(blocks: Int) {
        _config.update { it.copy(minBlocks = blocks.coerceIn(1, 32)) }
    }

    fun saveAndSync() {
        val current = _config.value
        prefs.saveCameraMutationConfig(current)

        val jsonPayload = JSONObject().apply {
            put("site_name", AppStateRepository.stationEnglishName.value)
            put("motion", if (current.enabled) "on" else "off")
        }.toString()
        MqttService.publish(MqttTopics.CONTROL_TAKE_PHOTO, jsonPayload)
        MqttBus.sendCommand(MqttCommand.UpdatePeriodicPhoto)
    }
}
