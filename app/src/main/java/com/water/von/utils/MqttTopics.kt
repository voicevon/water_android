package com.water.von.utils

import com.water.von.data.AppStateRepository

/**
 * MQTT 主题集中管理（统一 6 主题四段式：w/{station}/up|down/{noun}）
 * PREFIX 动态读取 AppStateRepository.stationEnglishName，支持多站点切换
 */
object MqttTopics {
    /** 动态前缀：w/{stationName}，默认 w/home */
    val PREFIX: String
        get() = "w/${AppStateRepository.stationEnglishName.value}"

    // 上行主题（Uplink）
    val SYSTEM_STATUS: String get() = "$PREFIX/up/status"
    val PHOTO_TOPIC: String get() = "$PREFIX/up/photo"
    val SENSOR_STATUS_TOPIC: String get() = "$PREFIX/up/sensor"
    val CONTROL_RESPONSE_TOPIC: String get() = "$PREFIX/up/ack"

    // 下行主题（Downlink）
    val CONTROL_TOPIC: String get() = "$PREFIX/down/cmd"
    val CONFIG_PARAMS_TOPIC: String get() = "$PREFIX/down/config"

    fun getControlTopic(targetStation: String): String = "w/$targetStation/down/cmd"
    fun getControlResponseTopic(targetStation: String): String = "w/$targetStation/up/ack"
    fun getSensorTopic(targetStation: String): String = "w/$targetStation/up/sensor"
}
