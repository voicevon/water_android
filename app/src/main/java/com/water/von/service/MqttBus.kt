package com.water.von.service

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * MQTT 与后台服务内存单例指令总线
 * 负责 ViewModel 与 MqttService 之间的解耦指令传输
 */
sealed class MqttCommand {
    data class Publish(val topic: String, val payload: String, val qos: Int = 1, val retained: Boolean = false) : MqttCommand()
    data class Subscribe(val topic: String) : MqttCommand()
    data class Unsubscribe(val topic: String) : MqttCommand()
    data object Reconnect : MqttCommand()
    data object RefreshPhotoOnForeground : MqttCommand()
    data object StartBleScan : MqttCommand()
    data object StopBleScan : MqttCommand()
    data object UpdatePeriodicPhoto : MqttCommand()
    data object ClearAlarms : MqttCommand()
    data object ClearThermalHistory : MqttCommand()
}

object MqttBus {
    private val _commands = MutableSharedFlow<MqttCommand>(extraBufferCapacity = 128)
    val commands: SharedFlow<MqttCommand> = _commands.asSharedFlow()

    fun sendCommand(command: MqttCommand) {
        _commands.tryEmit(command)
    }
}
