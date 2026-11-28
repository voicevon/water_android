package com.water.von.utils

import com.water.von.data.AppStateRepository

/**
 * MQTT 主题集中管理 (Thermal Pulse v2)
 * PREFIX 动态读取 AppStateRepository.stationEnglishName，支持多站点切换
 */
object MqttTopics {
    /** 动态前缀：water/{stationName}，默认 water/home */
    val PREFIX: String
        get() = "water/${AppStateRepository.stationEnglishName.value}"

    // Subscribed Topics（动态，随站点名变化）
    val SYSTEM_STATUS: String get() = "$PREFIX/system/status"
    val SYSTEM_INFO: String get() = "$PREFIX/system/info"
    val SYSTEM_STATE: String get() = "$PREFIX/state"
    val ALARM_TOPIC: String get() = "$PREFIX/alarm"

    // Subscribed Topics（全局固定，不随站点变化）
    const val PHOTO_WILDCARD = "water/photo/status/+"
    const val SENSOR_STATUS_TOPIC = "water/sensor/status"
    const val CONTROL_RESPONSE_WILDCARD = "water/+/control/response"

    // 控制平面主题（随站点名/设备名动态变化）
    val CONTROL_TOPIC: String get() = "$PREFIX/control"
    val CONTROL_RESPONSE_TOPIC: String get() = "$PREFIX/control/response"

    fun getControlTopic(targetStation: String): String = "water/$targetStation/control"
    fun getControlResponseTopic(targetStation: String): String = "water/$targetStation/control/response"

    // 继电器采样参数配置主题（channel = 1..3）
    fun getDurationConfigTopic(channel: Int): String = "$PREFIX/config/duration/$channel"
    fun getPumpTimeConfigTopic(channel: Int): String = "$PREFIX/config/pump_time/$channel"

    // Published Topics（全局固定）
    const val CONTROL_TAKE_PHOTO = "water/photo/take"
    const val SENSOR_CONTROL_TOPIC = "water/sensor/start"
}
