package com.water.von.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import com.water.von.MainActivity
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.LogManager
import com.water.von.data.ThermalChannelPoint
import com.water.von.data.ThermalState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

enum class ThermalEdgeEvent {
    NONE,
    LIQUID_DETECTED,
    RECOVERED_EMPTY,
    PROBE_FAULT
}

/**
 * 告警与 TTS 语音控制器：
 * - 热脉冲三通道状态边沿检测
 * - 高优先级告警通知发送
 * - TTS 5 秒循环播报与手动消除
 */
class AlarmController(
    private val appContext: Context,
    private val prefs: AppPreferences,
    private val logManager: LogManager,
    private val scope: CoroutineScope,
    private val onConsoleLog: (String) -> Unit
) {
    companion object {
        private const val TAG = "AlarmController"
        const val ALARM_CHANNEL_ID = "SewageAlarmChannel"

        /**
         * 纯无状态边沿判定，便于单元测试覆盖
         */
        fun evaluateThermalEdge(previous: ThermalState, current: ThermalState): ThermalEdgeEvent {
            return when {
                current == ThermalState.LIQUID && previous != ThermalState.LIQUID -> ThermalEdgeEvent.LIQUID_DETECTED
                current == ThermalState.EMPTY && previous == ThermalState.LIQUID -> ThermalEdgeEvent.RECOVERED_EMPTY
                current == ThermalState.FAULT && previous != ThermalState.FAULT -> ThermalEdgeEvent.PROBE_FAULT
                else -> ThermalEdgeEvent.NONE
            }
        }
    }

    private val notificationCounter = AtomicInteger(2000)
    private val alarmLock = Any()
    private val activeAlarms = mutableSetOf<Int>()
    private val mqttLastStates = Array(3) { ThermalState.WAIT }
    private val bleLastStates = Array(3) { ThermalState.WAIT }

    private val ttsLock = Any()
    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false
    private var pendingSpeech: String? = null
    private var alarmRepeatingJob: Job? = null

    fun initTts() {
        synchronized(ttsLock) {
            if (tts != null) return
            isTtsReady = false
            tts = TextToSpeech(appContext) { status ->
                val speechToPlay = synchronized(ttsLock) {
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = Locale.CHINESE
                        isTtsReady = true
                        val pending = pendingSpeech
                        pendingSpeech = null
                        pending
                    } else {
                        isTtsReady = false
                        null
                    }
                }
                if (speechToPlay != null && prefs.isNotificationSoundEnabled()) {
                    try {
                        tts?.speak(speechToPlay, TextToSpeech.QUEUE_FLUSH, null, "water_alarm_tts")
                    } catch (e: Exception) {
                        Log.e(TAG, "TTS 补播失败: ${e.message}")
                    }
                }
            }
        }
    }

    fun resetMqttStates() {
        synchronized(alarmLock) {
            for (i in 0 until 3) mqttLastStates[i] = ThermalState.WAIT
        }
    }

    fun resetBleStates() {
        synchronized(alarmLock) {
            for (i in 0 until 3) bleLastStates[i] = ThermalState.WAIT
        }
    }

    fun resetAllStates() {
        synchronized(alarmLock) {
            for (i in 0 until 3) {
                mqttLastStates[i] = ThermalState.WAIT
                bleLastStates[i] = ThermalState.WAIT
            }
        }
    }

    fun processThermalChannel(source: String, channelIndex: Int, pt: ThermalChannelPoint) {
        val uiCh = channelIndex + 1
        val edge = synchronized(alarmLock) {
            val stateArr = if (source == "BLE") bleLastStates else mqttLastStates
            val prev = stateArr[channelIndex]
            stateArr[channelIndex] = pt.state
            evaluateThermalEdge(prev, pt.state)
        }

        val prefix = if (source == "BLE") "BLE 热脉冲" else "热脉冲"
        when (edge) {
            ThermalEdgeEvent.LIQUID_DETECTED -> {
                val ratioText = pt.coolRatio?.let { String.format(Locale.US, "%.1f%%", it * 100f) } ?: "--"
                val msg = "$prefix CH$uiCh 检测到液体 (衰减比: $ratioText)"
                logManager.writeLog(channel = uiCh, level = "WARN", message = msg, imagePath = "")
                showAlarmNotification("热脉冲 CH$uiCh 报警", msg)
                triggerChannelAlarm(uiCh)
                onConsoleLog("${source}告警: $msg")
            }
            ThermalEdgeEvent.RECOVERED_EMPTY -> {
                val msg = "$prefix CH$uiCh 恢复空管"
                logManager.writeLog(channel = uiCh, level = "INFO", message = msg, imagePath = "")
                removeChannelAlarm(uiCh)
                onConsoleLog("${source}恢复: $msg")
            }
            ThermalEdgeEvent.PROBE_FAULT -> {
                val msg = "$prefix CH$uiCh 探头故障 (DS18B20 异常)"
                logManager.writeLog(channel = uiCh, level = "ERROR", message = msg, imagePath = "")
                onConsoleLog("${source}故障: $msg")
            }
            ThermalEdgeEvent.NONE -> Unit
        }
    }

    fun triggerChannelAlarm(channelNum: Int) {
        synchronized(alarmLock) {
            activeAlarms.add(channelNum)
            AppStateRepository.setActiveAlarms(activeAlarms.toSet())
        }
        startRepeatingAlarm()
    }

    private fun removeChannelAlarm(channelNum: Int) {
        val isEmpty = synchronized(alarmLock) {
            activeAlarms.remove(channelNum)
            AppStateRepository.setActiveAlarms(activeAlarms.toSet())
            activeAlarms.isEmpty()
        }
        if (isEmpty) {
            alarmRepeatingJob?.cancel()
            alarmRepeatingJob = null
            stopSpeech()
        }
    }

    private fun startRepeatingAlarm() {
        if (alarmRepeatingJob?.isActive == true) return
        alarmRepeatingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val snapshot = synchronized(alarmLock) { activeAlarms.sorted() }
                if (snapshot.isEmpty()) break
                val text = snapshot.joinToString("，") { ch -> "通道${ch}检测到液体" }
                speakAlert(text)
                delay(5000L)
            }
            alarmRepeatingJob = null
        }
    }

    fun clearAllAlarms(cancelNotifications: Boolean = false) {
        synchronized(alarmLock) {
            activeAlarms.clear()
            AppStateRepository.setActiveAlarms(emptySet())
        }
        alarmRepeatingJob?.cancel()
        alarmRepeatingJob = null
        stopSpeech()
        if (cancelNotifications) {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancelAll()
        }
    }

    fun speakAlert(text: String) {
        if (!prefs.isNotificationSoundEnabled()) return
        try {
            val readyNow = synchronized(ttsLock) {
                if (isTtsReady && tts != null) {
                    true
                } else {
                    pendingSpeech = text
                    false
                }
            }
            if (readyNow) {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "water_alarm_tts")
            } else {
                initTts()
            }
        } catch (e: Exception) {
            Log.e(TAG, "TTS 播报失败: ${e.message}")
        }
    }

    fun stopSpeech() {
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun showAlarmNotification(title: String, text: String) {
        if (!prefs.isNotificationPopupEnabled()) return
        val useSound = prefs.isNotificationSoundEnabled()

        val notificationIntent = Intent(appContext, MainActivity::class.java).apply {
            putExtra("open_sensor_debug", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(appContext, 0, notificationIntent, flags)

        val builder = NotificationCompat.Builder(appContext, ALARM_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        builder.setSilent(!useSound)
        if (useSound) {
            builder.setDefaults(NotificationCompat.DEFAULT_ALL)
        } else {
            builder.setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
        }

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(notificationCounter.getAndIncrement(), builder.build())
    }

    fun shutdown() {
        clearAllAlarms(cancelNotifications = false)
        synchronized(ttsLock) {
            isTtsReady = false
            pendingSpeech = null
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Exception) {}
            tts = null
        }
    }
}
