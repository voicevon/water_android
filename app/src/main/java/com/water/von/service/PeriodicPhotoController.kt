package com.water.von.service

import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.LogManager
import com.water.von.utils.MqttTopics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 定时巡视拍照与快照归档控制器
 */
class PeriodicPhotoController(
    private val prefs: AppPreferences,
    private val logManager: LogManager,
    private val scope: CoroutineScope,
    private val onPublish: (topic: String, payload: String) -> Unit,
    private val onConsoleLog: (String) -> Unit
) {
    private var periodicPhotoJob: Job? = null

    fun startIfEnabled() {
        val cfg = prefs.getPeriodicPhotoConfig()
        if (!cfg.enabled) {
            onConsoleLog("定时巡视拍照：未启用，跳过")
            return
        }
        val intervalSec = cfg.intervalSec.toLong()
        onConsoleLog("定时巡视拍照已启动（间隔 ${intervalSec}s）")

        periodicPhotoJob?.cancel()
        periodicPhotoJob = scope.launch {
            delay(intervalSec * 1000L)
            while (isActive) {
                if (AppStateRepository.isConnected.value) {
                    val station = AppStateRepository.stationEnglishName.value
                    val jsonPayload = JSONObject().apply {
                        put("site_name", station)
                        put("action", "capture")
                    }.toString()
                    onPublish(MqttTopics.CONTROL_TAKE_PHOTO, jsonPayload)
                    onConsoleLog("[定时巡视] 已下发拍照指令 → $station")
                } else {
                    onConsoleLog("[定时巡视] MQTT 未连接，跳过本次拍照")
                }
                delay(intervalSec * 1000L)
            }
        }
    }

    fun reloadSettings() {
        periodicPhotoJob?.cancel()
        periodicPhotoJob = null
        startIfEnabled()
    }

    fun handleIncomingPhoto(payloadBytes: ByteArray) {
        scope.launch {
            val relativePath = logManager.savePhoto(payloadBytes)
            if (relativePath.isNotEmpty()) {
                AppStateRepository.setLatestPhotoPath(relativePath)
                logManager.writeLog(
                    channel = 1,
                    level = "INFO",
                    message = "接收到污水图片快照",
                    imagePath = relativePath
                )
            }
        }
    }

    fun stop() {
        periodicPhotoJob?.cancel()
        periodicPhotoJob = null
    }
}
