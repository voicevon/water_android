package com.water.von.service

import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.LogManager
import com.water.von.detection.MutationDetector
import com.water.von.utils.MqttTopics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * 定时巡视拍照与图像突变检测控制器
 */
class PeriodicPhotoController(
    private val prefs: AppPreferences,
    private val logManager: LogManager,
    private val alarmController: AlarmController,
    private val scope: CoroutineScope,
    private val onPublish: (topic: String, payload: String) -> Unit,
    private val onConsoleLog: (String) -> Unit
) {
    private val mutationDetector = MutationDetector()
    private var periodicPhotoJob: Job? = null

    fun startIfEnabled() {
        val cfg = prefs.getCameraMutationConfig()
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
        mutationDetector.reset()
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

            val cfg = prefs.getCameraMutationConfig()
            if (cfg.enabled) {
                val alarm = mutationDetector.processFrame(
                    jpegBytes = payloadBytes,
                    blockThresh = cfg.blockThresh,
                    minBlocks = cfg.minBlocks
                )
                onConsoleLog(
                    String.format(
                        Locale.US,
                        "[突变检测] Y=%.1f C_changed=%d/%d thresh=%.2f alarm=%s",
                        mutationDetector.lastYGlobal,
                        mutationDetector.lastCChanged,
                        MutationDetector.MD_GRID_COUNT,
                        cfg.blockThresh,
                        if (alarm) "YES" else "NO"
                    )
                )
                if (alarm) {
                    val msg = "摄像头检测到有物体进入视野（变化网格 ${mutationDetector.lastCChanged}/${MutationDetector.MD_GRID_COUNT}）"
                    alarmController.showAlarmNotification("📷 摄像头入侵报警", msg)
                    alarmController.speakAlert("摄像头检测到有物体进入视野")
                    logManager.writeLog(channel = 1, level = "WARN", message = msg, imagePath = relativePath)
                }
            }
        }
    }

    fun stop() {
        periodicPhotoJob?.cancel()
        periodicPhotoJob = null
    }
}
