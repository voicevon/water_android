package com.water.von.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.water.von.MainActivity
import com.water.von.data.AppPreferences
import com.water.von.data.AppStateRepository
import com.water.von.data.ControlResponse
import com.water.von.data.LogManager
import com.water.von.data.ThermalDataStore
import com.water.von.receiver.MqttHeartbeatReceiver
import com.water.von.utils.MqttClientIdGenerator
import com.water.von.utils.MqttTopics
import com.water.von.utils.ThermalProtocolParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 污水采样监控前台常驻网络连接服务（精简版）
 * 仅负责前台服务生命周期、MQTT 链路维护、Doze 心跳调度与消息路由；
 * 状态仓库、告警/TTS、BLE 扫描、节流持久化与定时拍照均由独立协作类承担。
 */
class MqttService : Service() {

    companion object {
        private const val TAG = "MqttService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "MqttServiceChannel"
        private const val HEARTBEAT_INTERVAL_MS = 8 * 60 * 1000L
        private const val MAX_PHOTO_BYTES = 5 * 1024 * 1024
        private const val PHOTO_REFRESH_DEBOUNCE_MS = 3_000L

        const val ACTION_HEARTBEAT_CHECK = "com.water.von.admin.ACTION_HEARTBEAT_CHECK"

        fun startService(context: Context) {
            val intent = Intent(context, MqttService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun publish(topic: String, payload: String, qos: Int = 1, retained: Boolean = false) {
            MqttBus.sendCommand(MqttCommand.Publish(topic, payload, qos, retained))
        }

        fun startMqttDebugging(context: Context, prefix: String, intervalSeconds: Int) {
            val prefs = AppPreferences.getInstance(context)
            AppStateRepository.activeSensorPrefix = prefix
            AppStateRepository.setMqttDebugging(active = true, intervalSec = intervalSeconds)
            prefs.saveMqttDebuggingState(active = true, prefix = prefix, intervalSec = intervalSeconds)

            MqttBus.sendCommand(MqttCommand.Subscribe(MqttTopics.getSensorTopic(prefix)))
            val json = JSONObject().apply {
                put("target", "sensor")
                put("action", "start")
                put("interval", intervalSeconds)
            }
            publish(MqttTopics.getControlTopic(prefix), json.toString(), qos = 2)
        }

        fun stopMqttDebugging(context: Context) {
            if (!AppStateRepository.isMqttDebuggingActive.value) return
            val prefs = AppPreferences.getInstance(context)
            val targetStation = AppStateRepository.activeSensorPrefix
                ?: AppStateRepository.stationEnglishName.value
            AppStateRepository.setMqttDebugging(active = false)
            AppStateRepository.activeSensorPrefix = null
            prefs.saveMqttDebuggingState(active = false, prefix = null)

            val json = JSONObject().apply {
                put("target", "sensor")
                put("action", "stop")
            }
            publish(MqttTopics.getControlTopic(targetStation), json.toString(), qos = 2)
        }
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private val mqttConnectMutex = Mutex()

    private lateinit var prefs: AppPreferences
    private lateinit var logManager: LogManager
    private lateinit var dataStore: ThermalDataStore
    private lateinit var alarmController: AlarmController
    private lateinit var bleScanner: BleThermalScanner
    private lateinit var photoController: PeriodicPhotoController

    @Volatile
    private var mqttClient: MqttClient? = null
    @Volatile
    private var isServiceRunning = false
    private val lastChannelStages = ConcurrentHashMap<Int, Int>()

    @Volatile
    private var shouldReconnect = true
    @Volatile
    private var isConnecting = false
    private var lastPhotoRefreshMs = 0L
    private var reconnectDelay = 2000L
    private var reconnectJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences.getInstance(applicationContext)
        logManager = LogManager.getInstance(applicationContext)

        val station = prefs.getStationConfig()
        AppStateRepository.setStationNames(station.englishName, station.chineseName)
        val debugActive = prefs.isMqttDebuggingActive()
        AppStateRepository.setMqttDebugging(debugActive, prefs.getMqttDebugInterval())
        if (debugActive) {
            AppStateRepository.activeSensorPrefix = prefs.getActiveSensorPrefix(station.englishName)
        }

        dataStore = ThermalDataStore(applicationContext, serviceScope)
        alarmController = AlarmController(applicationContext, prefs, logManager, serviceScope, ::addConsoleLog)
        bleScanner = BleThermalScanner(applicationContext, serviceScope, alarmController, dataStore, ::addConsoleLog)
        photoController = PeriodicPhotoController(
            prefs = prefs,
            logManager = logManager,
            scope = serviceScope,
            onPublish = { topic, payload -> publishInternal(topic, payload) },
            onConsoleLog = ::addConsoleLog
        )

        createNotificationChannels()
        alarmController.initTts()
        serviceScope.launch { logManager.cleanOldLogs(30) }
        dataStore.loadAllIntoRepository()
        observeBusCommands()
        observeDebugState()
        photoController.startIfEnabled()

        addConsoleLog("MqttService 已创建")
    }

    private fun observeBusCommands() {
        serviceScope.launch {
            MqttBus.commands.collect { cmd ->
                when (cmd) {
                    is MqttCommand.Publish -> publishInternal(cmd.topic, cmd.payload, cmd.qos, cmd.retained)
                    is MqttCommand.Subscribe -> subscribeInternal(cmd.topic)
                    is MqttCommand.Unsubscribe -> unsubscribeInternal(cmd.topic)
                    is MqttCommand.Reconnect -> {
                        lastChannelStages.clear()
                        shouldReconnect = true
                        reconnectDelay = 2000L
                        connectMqtt()
                    }
                    is MqttCommand.RefreshPhotoOnForeground -> handleForegroundRefresh()
                    is MqttCommand.StartBleScan -> bleScanner.start()
                    is MqttCommand.StopBleScan -> bleScanner.stop()
                    is MqttCommand.UpdatePeriodicPhoto -> photoController.reloadSettings()
                    is MqttCommand.ClearAlarms -> alarmController.clearAllAlarms(cancelNotifications = true)
                    is MqttCommand.ClearThermalHistory -> {
                        alarmController.resetAllStates()
                        dataStore.clearAll()
                    }
                }
            }
        }
    }

    private fun observeDebugState() {
        serviceScope.launch {
            AppStateRepository.isMqttDebuggingActive.collect { active ->
                if (active) {
                    alarmController.resetMqttStates()
                } else {
                    dataStore.flushNow()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isServiceRunning || intent?.action == ACTION_HEARTBEAT_CHECK) {
            try {
                startForegroundNotification()
            } catch (e: Exception) {
                Log.e(TAG, "启动前台通知失败: ${e.message}")
            }
        }
        if (!isServiceRunning) {
            isServiceRunning = true
            shouldReconnect = true
            connectMqtt()
        }

        if (intent?.action == ACTION_HEARTBEAT_CHECK) {
            serviceScope.launch {
                withShortWakeLock("von_admin:MqttHeartbeatWakeLock") {
                    if (mqttClient?.isConnected == true) {
                        addConsoleLog("[Doze心跳] MQTT 连接正常，继续保持")
                    } else {
                        addConsoleLog("[Doze心跳] MQTT 已断开，触发重连")
                        if (shouldReconnect) connectMqtt()
                    }
                }
            }
            scheduleNextHeartbeat()
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun addConsoleLog(message: String) {
        Log.i(TAG, message)
        AppStateRepository.appendConsoleLog(message)
    }

    private fun startForegroundNotification() {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, pendingFlags)

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("污水采样维护服务运行中")
            .setContentText("已启用后台长连接服务")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "MQTT后台服务通知",
                NotificationManager.IMPORTANCE_LOW
            )
            val alarmChannel = NotificationChannel(
                AlarmController.ALARM_CHANNEL_ID,
                "污水采集警告警报",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "接收来自现场污水采样机的警报和关键动作事件通知"
                enableLights(true)
                enableVibration(true)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
            manager?.createNotificationChannel(alarmChannel)
        }
    }

    private fun connectMqtt() {
        reconnectJob?.cancel()
        serviceScope.launch {
            mqttConnectMutex.withLock {
                if (!shouldReconnect) return@withLock
                withShortWakeLock("von_admin:MqttConnectWakeLock") {
                    val cfg = prefs.getMqttBrokerConfig()
                    val brokerUrl = "tcp://${cfg.brokerIp}:${cfg.brokerPort}"
                    val clientId = MqttClientIdGenerator.generate("wst_adm", cfg.clientId)

                    addConsoleLog("尝试连接至 MQTT Broker: $brokerUrl (clientId=$clientId)...")
                    isConnecting = true
                    try {
                        try {
                            if (mqttClient?.isConnected == true) mqttClient?.disconnectForcibly(500, 500)
                            mqttClient?.close()
                        } catch (_: Exception) {}
                        mqttClient = null

                        val newClient = MqttClient(brokerUrl, clientId, MemoryPersistence())
                        val options = MqttConnectOptions().apply {
                            userName = cfg.username
                            password = cfg.password.toCharArray()
                            isCleanSession = true
                            connectionTimeout = 10
                            keepAliveInterval = 20
                        }

                        newClient.setCallback(object : MqttCallbackExtended {
                            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                                if (!shouldReconnect) return
                                AppStateRepository.setConnected(true)
                                reconnectDelay = 2000L
                                lastPhotoRefreshMs = System.currentTimeMillis()
                                addConsoleLog("MQTT 连接成功: $serverURI")
                                serviceScope.launch(Dispatchers.IO) {
                                    subscribeToTopics()
                                }
                                scheduleNextHeartbeat()
                            }

                            override fun connectionLost(cause: Throwable?) {
                                AppStateRepository.setConnected(false)
                                addConsoleLog("MQTT 连接丢失: ${cause?.message}")
                                if (shouldReconnect) triggerReconnection()
                            }

                            override fun messageArrived(topic: String?, message: MqttMessage?) {
                                if (topic != null && message != null) {
                                    handleIncomingMessage(topic, message)
                                }
                            }

                            override fun deliveryComplete(token: IMqttDeliveryToken?) {
                                val payload = try {
                                    token?.message?.let { String(it.payload, Charsets.UTF_8) } ?: "<unknown>"
                                } catch (_: Exception) { "<unknown>" }
                                addConsoleLog("Broker 已确认收到消息 ✓ payload=$payload")
                            }
                        })

                        mqttClient = newClient
                        newClient.connect(options)
                    } catch (e: Exception) {
                        addConsoleLog("MQTT 连接失败异常: ${e.message}")
                        AppStateRepository.setConnected(false)
                        if (shouldReconnect) triggerReconnection()
                    } finally {
                        isConnecting = false
                    }
                }
            }
        }
    }

    private fun subscribeToTopics() {
        val client = mqttClient ?: return
        try {
            client.subscribe(MqttTopics.SYSTEM_STATUS, 1)
            client.subscribe(MqttTopics.PHOTO_TOPIC, 1)
            client.subscribe(MqttTopics.SENSOR_STATUS_TOPIC, 1)
            client.subscribe(MqttTopics.CONTROL_RESPONSE_TOPIC, 1)
            addConsoleLog("已成功订阅监控与控制主题队列")
        } catch (e: Exception) {
            addConsoleLog("订阅主题失败: ${e.message}")
        }
    }

    private fun triggerReconnection() {
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            addConsoleLog("计划在 ${reconnectDelay / 1000} 秒后重新连接...")
            delay(reconnectDelay)
            reconnectDelay = (reconnectDelay * 2).coerceAtMost(60_000L)
            if (shouldReconnect) connectMqtt()
        }
    }

    private fun publishInternal(topic: String, payload: String, qos: Int = 1, retained: Boolean = false) {
        if (mqttClient?.isConnected != true) {
            addConsoleLog("发布消息失败: MQTT 未连接 ($topic)")
            return
        }
        try {
            val message = MqttMessage(payload.toByteArray(Charsets.UTF_8)).apply {
                this.qos = qos
                isRetained = retained
            }
            mqttClient?.publish(topic, message)
            addConsoleLog("消息已加入发送队列 -> 主题: $topic, QoS: $qos, 内容: $payload")
        } catch (e: MqttException) {
            addConsoleLog("发布消息失败 [MqttException rc=${e.reasonCode}]: ${e.message}")
        } catch (e: Exception) {
            addConsoleLog("发布消息失败 [${e.javaClass.simpleName}]: ${e.message}")
        }
    }

    private fun subscribeInternal(topic: String) {
        if (mqttClient?.isConnected != true) {
            addConsoleLog("订阅主题失败: MQTT 未连接 ($topic)")
            return
        }
        try {
            mqttClient?.subscribe(topic, 1)
            addConsoleLog("成功订阅主题: $topic")
        } catch (e: Exception) {
            addConsoleLog("订阅主题失败 [$topic]: ${e.message}")
        }
    }

    private fun unsubscribeInternal(topic: String) {
        if (mqttClient?.isConnected != true) {
            addConsoleLog("取消订阅主题失败: MQTT 未连接 ($topic)")
            return
        }
        try {
            mqttClient?.unsubscribe(topic)
            addConsoleLog("成功取消订阅主题: $topic")
        } catch (e: Exception) {
            addConsoleLog("取消订阅主题失败 [$topic]: ${e.message}")
        }
    }

    private fun handleIncomingMessage(topic: String, message: MqttMessage) {
        val payloadBytes = message.payload
        when {
            topic == MqttTopics.SENSOR_STATUS_TOPIC -> handleThermalSensorMessage(payloadBytes)
            topic == MqttTopics.SYSTEM_STATUS -> handleSystemStatusMessage(payloadBytes)
            topic == MqttTopics.PHOTO_TOPIC -> handlePhotoMessage(payloadBytes)
            topic == MqttTopics.CONTROL_RESPONSE_TOPIC -> handleControlResponseMessage(payloadBytes)
        }
    }

    private fun handleThermalSensorMessage(payloadBytes: ByteArray) {
        try {
            val jsonStr = String(payloadBytes, Charsets.UTF_8)
            val frame = ThermalProtocolParser.parseMqttJson(jsonStr) ?: return
            if (frame.deviceName.isNotEmpty() && frame.deviceName != AppStateRepository.stationEnglishName.value) {
                return
            }
            AppStateRepository.setLatestThermalFrame(frame)

            if (AppStateRepository.isMqttDebuggingActive.value) {
                AppStateRepository.incrementMqttPacketCount()
                for (i in 0 until 3) {
                    val pt = frame.channels[i]
                    AppStateRepository.appendMqttThermalPoint(i, pt)
                    pt.cyclePoint?.let { AppStateRepository.appendMqttCyclePoint(it) }
                    alarmController.processThermalChannel("MQTT", i, pt)
                }
                dataStore.markMqttDirty()
            }
        } catch (e: Exception) {
            Log.e(TAG, "解析 thermal v2 MQTT 报文失败: ${e.message}", e)
        }
    }

    private fun handleForegroundRefresh() {
        val now = System.currentTimeMillis()
        if (now - lastPhotoRefreshMs < PHOTO_REFRESH_DEBOUNCE_MS) return
        lastPhotoRefreshMs = now

        if (isConnecting) {
            addConsoleLog("[前台刷新] MQTT 正在连接中，等待连接完成后自动拉取 Retained 照片")
            return
        }

        val client = mqttClient
        if (client?.isConnected == true) {
            try {
                client.subscribe(MqttTopics.PHOTO_TOPIC, 1)
                addConsoleLog("[前台刷新] 已重新订阅照片主题，等待 Broker 下发最新 Retained 照片")
            } catch (e: Exception) {
                addConsoleLog("[前台刷新] 重新订阅失败（可能半开假在线），立即触发重连: ${e.message}")
                shouldReconnect = true
                reconnectDelay = 2000L
                connectMqtt()
            }
        } else {
            addConsoleLog("[前台刷新] MQTT 未连接，立即取消退避并重连")
            shouldReconnect = true
            reconnectDelay = 2000L
            connectMqtt()
        }
    }

    private fun handlePhotoMessage(payloadBytes: ByteArray) {
        val stationName = AppStateRepository.stationEnglishName.value
        if (payloadBytes.isEmpty()) {
            addConsoleLog("收到空图片载荷（Retained 已清除），已忽略")
            return
        }
        if (payloadBytes.size > MAX_PHOTO_BYTES) {
            addConsoleLog("图片过大，已忽略: ${payloadBytes.size} bytes")
            return
        }
        photoController.handleIncomingPhoto(stationName, payloadBytes)
    }

    private fun handleSystemStatusMessage(payloadBytes: ByteArray) {
        val raw = String(payloadBytes, Charsets.UTF_8)
        try {
            val root = JSONObject(raw)
            val sensorsArr = root.optJSONArray("sensors") ?: return
            for (i in 0 until sensorsArr.length()) {
                val obj = sensorsArr.optJSONObject(i) ?: continue
                val sensorId = obj.optInt("id", i + 1)
                if (sensorId !in 1..3) continue
                val stage = obj.optInt("stage", -1)
                if (stage == -1) continue
                val detected = obj.optBoolean("detected", false)
                val remark = obj.optString("remark", "")

                if (lastChannelStages[sensorId] != stage) {
                    lastChannelStages[sensorId] = stage
                    val waterStateText = if (detected) "有水" else "无水"
                    val msgText = "通道${sensorId}（${waterStateText}）状态跳转：${remark}"
                    logManager.writeLog(channel = sensorId, level = "INFO", message = msgText)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "解析 SYSTEM_STATUS JSON 失败: ${e.message}")
        }
    }

    private fun handleControlResponseMessage(payloadBytes: ByteArray) {
        try {
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val resp = ControlResponse(
                cmdId = json.optString("cmd_id", ""),
                from = json.optString("from", ""),
                action = json.optString("action", ""),
                status = json.optString("status", ""),
                event = json.optString("event", ""),
                name = json.optString("name", ""),
                msg = json.optString("msg", "")
            )
            if (resp.name.isNotEmpty() && resp.name != AppStateRepository.stationEnglishName.value) {
                return
            }
            AppStateRepository.setLatestControlResponse(resp)
            addConsoleLog("收到控制响应: from=${resp.from}, action=${resp.action}, status=${resp.status}, event=${resp.event}")
        } catch (e: Exception) {
            Log.e(TAG, "解析控制响应失败: ${e.message}", e)
        }
    }

    private inline fun <T> withShortWakeLock(tag: String, timeoutMs: Long = 15_000L, block: () -> T): T {
        val wakeLock = try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply {
                acquire(timeoutMs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "获取短时 WakeLock 失败: ${e.message}")
            null
        }
        return try {
            block()
        } finally {
            try {
                if (wakeLock?.isHeld == true) wakeLock.release()
            } catch (_: Exception) {}
        }
    }

    private fun scheduleNextHeartbeat() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pi = PendingIntent.getBroadcast(
                this,
                1001,
                Intent(this, MqttHeartbeatReceiver::class.java).apply {
                    action = MqttHeartbeatReceiver.ACTION_MQTT_HEARTBEAT
                },
                flags
            )
            val triggerAt = System.currentTimeMillis() + HEARTBEAT_INTERVAL_MS
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
            addConsoleLog("[Doze心跳] 已调度下一次心跳（${HEARTBEAT_INTERVAL_MS / 60000} 分钟后，exact=$canExact）")
        } catch (e: Exception) {
            Log.e(TAG, "调度 AlarmManager 心跳失败: ${e.message}")
        }
    }

    private fun cancelHeartbeat() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val flags = PendingIntent.FLAG_NO_CREATE or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pi = PendingIntent.getBroadcast(
                this,
                1001,
                Intent(this, MqttHeartbeatReceiver::class.java).apply {
                    action = MqttHeartbeatReceiver.ACTION_MQTT_HEARTBEAT
                },
                flags
            )
            pi?.let { am.cancel(it) }
            addConsoleLog("[Doze心跳] 已取消心跳 Alarm")
        } catch (e: Exception) {
            Log.e(TAG, "取消 AlarmManager 心跳失败: ${e.message}")
        }
    }

    override fun onDestroy() {
        bleScanner.stop()
        photoController.stop()
        cancelHeartbeat()
        alarmController.shutdown()

        AppStateRepository.setMqttDebugging(false)
        AppStateRepository.activeSensorPrefix = null
        shouldReconnect = false
        isServiceRunning = false
        reconnectJob?.cancel()
        val clientToClose = mqttClient
        mqttClient = null
        val store = dataStore
        serviceJob.cancel()
        Thread {
            try {
                runBlocking { store.flushBlocking() }
            } catch (_: Exception) {}
            try {
                if (clientToClose?.isConnected == true) {
                    clientToClose.disconnectForcibly(500, 500)
                }
                clientToClose?.close()
            } catch (_: Exception) {}
        }.apply {
            isDaemon = true
            start()
        }
        AppStateRepository.setConnected(false)
        addConsoleLog("MqttService 已销毁")
        super.onDestroy()
    }
}
