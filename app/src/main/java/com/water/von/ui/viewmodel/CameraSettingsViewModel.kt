package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.PeriodicPhotoConfig
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 摄像头定时巡视拍照配置页 ViewModel
 */
class CameraSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _config = MutableStateFlow(prefs.getPeriodicPhotoConfig())
    val config: StateFlow<PeriodicPhotoConfig> = _config.asStateFlow()

    fun reload() {
        _config.value = prefs.getPeriodicPhotoConfig()
    }

    fun setEnabled(enabled: Boolean) {
        _config.update { it.copy(enabled = enabled) }
    }

    fun setIntervalSec(sec: Int) {
        _config.update { it.copy(intervalSec = sec.coerceIn(5, 300)) }
    }

    fun saveAndApply() {
        prefs.savePeriodicPhotoConfig(_config.value)
        MqttBus.sendCommand(MqttCommand.UpdatePeriodicPhoto)
    }
}
