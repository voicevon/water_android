package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.MqttBrokerConfig
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import com.water.von.service.MqttService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * MQTT 通信设置与网络诊断日志 ViewModel
 */
class ConfigViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences.getInstance(application)

    private val _brokerIp = MutableStateFlow("")
    val brokerIp: StateFlow<String> = _brokerIp.asStateFlow()

    private val _brokerPortText = MutableStateFlow(MqttBrokerConfig.DEFAULT_BROKER_PORT.toString())
    val brokerPortText: StateFlow<String> = _brokerPortText.asStateFlow()

    private val _username = MutableStateFlow("")
    val username: StateFlow<String> = _username.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _clientId = MutableStateFlow("")
    val clientId: StateFlow<String> = _clientId.asStateFlow()

    val isConnected: StateFlow<Boolean> = AppStateRepository.isConnected
    val consoleLogs: StateFlow<List<String>> = AppStateRepository.mqttLogs

    init {
        loadConfig()
    }

    fun updateBrokerIp(value: String) { _brokerIp.value = value }
    fun updateBrokerPortText(value: String) {
        _brokerPortText.value = value.filter { it.isDigit() }.take(5)
    }
    fun updateUsername(value: String) { _username.value = value }
    fun updatePassword(value: String) { _password.value = value }
    fun updateClientId(value: String) { _clientId.value = value }

    fun loadConfig() {
        val cfg = prefs.getMqttBrokerConfig()
        _brokerIp.value = cfg.brokerIp
        _brokerPortText.value = cfg.brokerPort.toString()
        _username.value = cfg.username
        _password.value = cfg.password
        _clientId.value = cfg.clientId
    }

    fun saveAndConnect(): Boolean {
        val parsedPort = _brokerPortText.value.toIntOrNull()
        if (parsedPort == null || parsedPort !in 1..65535) {
            return false
        }
        val safeIp = _brokerIp.value.trim().ifEmpty { MqttBrokerConfig.DEFAULT_BROKER_IP }
        _brokerIp.value = safeIp
        prefs.saveMqttBrokerConfig(
            MqttBrokerConfig(
                brokerIp = safeIp,
                brokerPort = parsedPort,
                username = _username.value,
                password = _password.value,
                clientId = _clientId.value
            )
        )
        MqttService.startService(getApplication())
        MqttBus.sendCommand(MqttCommand.Reconnect)
        return true
    }
}
