package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.StationConfig
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import com.water.von.service.MqttService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 本地站点配置页 ViewModel
 */
class StationSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _config = MutableStateFlow(prefs.getStationConfig())
    val config: StateFlow<StationConfig> = _config.asStateFlow()

    val isMqttDebuggingActive = AppStateRepository.isMqttDebuggingActive

    fun reload() {
        _config.value = prefs.getStationConfig()
    }

    fun setEnglishName(name: String) = _config.update { it.copy(englishName = name) }
    fun setChineseName(name: String) = _config.update { it.copy(chineseName = name) }
    fun setShowNotificationPopup(show: Boolean) = _config.update { it.copy(showNotificationPopup = show) }
    fun setUseNotificationSound(use: Boolean) = _config.update { it.copy(useNotificationSound = use) }
    fun setUseGpsPositioning(use: Boolean) = _config.update { it.copy(useGpsPositioning = use) }

    fun save() {
        val app = getApplication<Application>()
        if (isMqttDebuggingActive.value) {
            MqttService.stopMqttDebugging(app)
        }

        val current = _config.value
        val sanitizedEng = current.englishName.trim().ifEmpty { "home" }
        val sanitizedCh = current.chineseName.trim().ifEmpty { "工厂之家" }
        val normalized = current.copy(englishName = sanitizedEng, chineseName = sanitizedCh)
        _config.value = normalized

        val oldEng = AppStateRepository.stationEnglishName.value
        prefs.saveStationConfig(normalized, clearMqttDebugging = true)
        AppStateRepository.setStationNames(sanitizedEng, sanitizedCh)
        if (oldEng != sanitizedEng) {
            AppStateRepository.setLatestPhotoPath(null)
            MqttBus.sendCommand(MqttCommand.Reconnect)
        }
    }
}
