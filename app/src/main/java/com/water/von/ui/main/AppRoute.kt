package com.water.von.ui.main

/**
 * 强类型应用路由定义，区分主底部 Tab 页与二级配置页
 */
enum class AppRoute(val isPrimaryTab: Boolean, val title: String? = null) {
    MONITOR(isPrimaryTab = true),
    DEVICE_HUB(isPrimaryTab = true),
    LOGS(isPrimaryTab = true),
    RELAY_SETTINGS(isPrimaryTab = false, title = "继电器采样参数"),
    CAMERA_SETTINGS(isPrimaryTab = false, title = "摄像头突变配置"),
    STATION_SETTINGS(isPrimaryTab = false, title = "站点本地配置"),
    CONFIG(isPrimaryTab = false, title = "云端网络配置"),
    NETWORK_LOGS(isPrimaryTab = false, title = "网络诊断日志")
}
