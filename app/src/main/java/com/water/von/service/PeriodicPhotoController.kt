package com.water.von.service

import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.LogManager
import com.water.von.utils.MqttTopics
import com.water.von.utils.PhotoDedupDecision
import com.water.von.utils.PhotoDeduplicator
import com.water.von.utils.SavedPhotoMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val photoMutex = Mutex()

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
                        put("target", "camera")
                        put("action", "capture")
                    }.toString()
                    onPublish(MqttTopics.getControlTopic(station), jsonPayload)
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

    fun handleIncomingPhoto(stationName: String, payloadBytes: ByteArray) {
        scope.launch {
            photoMutex.withLock {
                when (val decision = PhotoDeduplicator.evaluate(
                    station = stationName,
                    payloadBytes = payloadBytes,
                    lastMeta = prefs.getLastPhotoMeta(),
                    fileExists = { path -> logManager.getPhotoFile(path) != null }
                )) {
                    is PhotoDedupDecision.ReuseExisting -> {
                        AppStateRepository.setLatestPhotoPath(decision.relativePath)
                        onConsoleLog("收到重复 Retained 照片，跳过重复落盘与日志: ${decision.relativePath}")
                    }
                    is PhotoDedupDecision.SaveNew -> {
                        val relativePath = logManager.savePhoto(payloadBytes)
                        if (relativePath.isNotEmpty()) {
                            prefs.saveLastPhotoMeta(
                                SavedPhotoMeta(
                                    station = stationName,
                                    sha256 = decision.sha256,
                                    relativePath = relativePath
                                )
                            )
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
            }
        }
    }

    fun stop() {
        periodicPhotoJob?.cancel()
        periodicPhotoJob = null
    }
}
