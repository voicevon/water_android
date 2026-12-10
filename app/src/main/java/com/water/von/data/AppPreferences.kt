package com.water.von.data

import android.content.Context
import android.content.SharedPreferences
import com.water.von.utils.SavedPhotoMeta
import com.water.von.utils.SecurePrefs

data class MqttBrokerConfig(
    val brokerIp: String = DEFAULT_BROKER_IP,
    val brokerPort: Int = DEFAULT_BROKER_PORT,
    val username: String = DEFAULT_USERNAME,
    val password: String = DEFAULT_PASSWORD,
    val clientId: String = ""
) {
    val brokerUrlDisplay: String
        get() = if (brokerIp.isBlank()) "未配置 Broker" else "$brokerIp:$brokerPort"

    companion object {
        const val DEFAULT_BROKER_IP = "voicevon.vicp.io"
        const val DEFAULT_BROKER_PORT = 1883
        const val DEFAULT_USERNAME = "von"
        const val DEFAULT_PASSWORD = "von123456"
    }
}

data class StationConfig(
    val englishName: String = "home",
    val chineseName: String = "工厂之家",
    val showNotificationPopup: Boolean = true,
    val useNotificationSound: Boolean = true,
    val useGpsPositioning: Boolean = true
)

data class PeriodicPhotoConfig(
    val enabled: Boolean = false,
    val intervalSec: Int = 10
)

data class RelaySamplingParams(
    val durationMinutes: List<Int> = DEFAULT_DURATION_MINUTES,
    val pumpTimeSeconds: List<Int> = listOf(10, 10, 10)
) {
    fun toConfigParamsJson(): String {
        val d = (0 until 3).joinToString(",") { idx ->
            clampDuration(idx, durationMinutes.getOrElse(idx) { defaultDurationFor(idx) }).toString()
        }
        val p = (0 until 3).joinToString(",") { idx ->
            pumpTimeSeconds.getOrElse(idx) { 10 }.coerceIn(MIN_PUMP_SEC, MAX_PUMP_SEC).toString()
        }
        return """{"duration_min":[$d],"pump_sec":[$p]}"""
    }

    companion object {
        val CHANNEL_DURATION_RANGES: List<IntRange> = listOf(
            10..40,   // C1 次氯酸钠
            30..180,  // C2 碳源
            20..100   // C3 铁盐
        )
        val DEFAULT_DURATION_MINUTES: List<Int> = listOf(30, 120, 40)

        const val MIN_PUMP_SEC = 5
        const val MAX_PUMP_SEC = 120

        fun durationRangeFor(channelIndex: Int): IntRange =
            CHANNEL_DURATION_RANGES.getOrElse(channelIndex) { 10..180 }

        fun defaultDurationFor(channelIndex: Int): Int =
            DEFAULT_DURATION_MINUTES.getOrElse(channelIndex) { 30 }

        fun clampDuration(channelIndex: Int, minutes: Int): Int {
            val range = durationRangeFor(channelIndex)
            return minutes.coerceIn(range.first, range.last)
        }
    }
}

/**
 * 全局统一配置访问层，集中管理所有 SharedPreferences / SecurePrefs 键名与默认值
 */
class AppPreferences private constructor(private val appContext: Context) {

    companion object {
        private const val DEBUG_PREFS = "mqtt_debug_config"
        private const val STATION_PREFS = "station_settings"

        @Volatile
        private var instance: AppPreferences? = null

        fun getInstance(context: Context): AppPreferences {
            return instance ?: synchronized(this) {
                instance ?: AppPreferences(context.applicationContext).also { instance = it }
            }
        }
    }

    private val securePrefs: SharedPreferences by lazy { SecurePrefs.get(appContext) }
    private val debugPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(DEBUG_PREFS, Context.MODE_PRIVATE)
    }
    private val stationPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(STATION_PREFS, Context.MODE_PRIVATE)
    }

    // ── MQTT Broker 配置 ──────────────────────────────────────────

    fun getMqttBrokerConfig(): MqttBrokerConfig = MqttBrokerConfig(
        brokerIp = securePrefs.getString("broker_ip", MqttBrokerConfig.DEFAULT_BROKER_IP)
            ?: MqttBrokerConfig.DEFAULT_BROKER_IP,
        brokerPort = securePrefs.getInt("broker_port", MqttBrokerConfig.DEFAULT_BROKER_PORT),
        username = securePrefs.getString("username", MqttBrokerConfig.DEFAULT_USERNAME)
            ?: MqttBrokerConfig.DEFAULT_USERNAME,
        password = securePrefs.getString("password", MqttBrokerConfig.DEFAULT_PASSWORD)
            ?: MqttBrokerConfig.DEFAULT_PASSWORD,
        clientId = securePrefs.getString("client_id", "") ?: ""
    )

    fun saveMqttBrokerConfig(config: MqttBrokerConfig) {
        securePrefs.edit().apply {
            putString("broker_ip", config.brokerIp.trim())
            putInt("broker_port", config.brokerPort.coerceIn(1, 65535))
            putString("username", config.username)
            putString("password", config.password)
            putString("client_id", config.clientId.trim())
            apply()
        }
    }

    // ── 站点与通知配置 ────────────────────────────────────────────

    fun getStationConfig(): StationConfig = StationConfig(
        englishName = debugPrefs.getString("prefix_name", "home") ?: "home",
        chineseName = debugPrefs.getString("station_chinese_name", "工厂之家") ?: "工厂之家",
        showNotificationPopup = debugPrefs.getBoolean("show_notification_popup", true),
        useNotificationSound = debugPrefs.getBoolean("use_notification_sound", true),
        useGpsPositioning = debugPrefs.getBoolean("use_gps_positioning", true)
    )

    fun saveStationConfig(config: StationConfig, clearMqttDebugging: Boolean = false) {
        debugPrefs.edit().apply {
            putString("prefix_name", config.englishName.trim().ifEmpty { "home" })
            putString("station_chinese_name", config.chineseName.trim().ifEmpty { "工厂之家" })
            putBoolean("show_notification_popup", config.showNotificationPopup)
            putBoolean("use_notification_sound", config.useNotificationSound)
            putBoolean("use_gps_positioning", config.useGpsPositioning)
            if (clearMqttDebugging) {
                putBoolean("mqtt_debugging_active", false)
            }
            apply()
        }
    }

    fun isNotificationPopupEnabled(): Boolean =
        debugPrefs.getBoolean("show_notification_popup", true)

    fun isNotificationSoundEnabled(): Boolean =
        debugPrefs.getBoolean("use_notification_sound", true)

    fun isGpsPositioningEnabled(): Boolean =
        debugPrefs.getBoolean("use_gps_positioning", true)

    // ── 热脉冲 MQTT 调试状态 ──────────────────────────────────────

    fun isMqttDebuggingActive(): Boolean =
        debugPrefs.getBoolean("mqtt_debugging_active", false)

    fun getActiveSensorPrefix(defaultPrefix: String): String =
        debugPrefs.getString("active_sensor_prefix", defaultPrefix) ?: defaultPrefix

    fun getMqttDebugInterval(): Int =
        debugPrefs.getInt("mqtt_debug_interval", 1)

    fun setMqttDebugInterval(intervalSec: Int) {
        debugPrefs.edit().putInt("mqtt_debug_interval", intervalSec).apply()
    }

    fun saveMqttDebuggingState(active: Boolean, prefix: String?, intervalSec: Int? = null) {
        debugPrefs.edit().apply {
            putBoolean("mqtt_debugging_active", active)
            putString("active_sensor_prefix", prefix)
            if (intervalSec != null) putInt("mqtt_debug_interval", intervalSec)
            apply()
        }
    }

    // ── 摄像头定时巡视拍照配置 ────────────────────────────────────

    fun getPeriodicPhotoConfig(): PeriodicPhotoConfig = PeriodicPhotoConfig(
        enabled = debugPrefs.getBoolean("periodic_photo_enable", false),
        intervalSec = debugPrefs.getInt("periodic_photo_interval_sec", 10).coerceIn(5, 300)
    )

    fun savePeriodicPhotoConfig(config: PeriodicPhotoConfig) {
        debugPrefs.edit().apply {
            putBoolean("periodic_photo_enable", config.enabled)
            putInt("periodic_photo_interval_sec", config.intervalSec.coerceIn(5, 300))
            apply()
        }
    }

    // ── 继电器采样参数（卸载时长 + 水泵时长）────────────────────────

    fun getRelaySamplingParams(): RelaySamplingParams {
        val d1 = RelaySamplingParams.clampDuration(
            0,
            stationPrefs.getInt("duration_ch1", RelaySamplingParams.defaultDurationFor(0))
        )
        val d2 = RelaySamplingParams.clampDuration(
            1,
            stationPrefs.getInt("duration_ch2", RelaySamplingParams.defaultDurationFor(1))
        )
        val d3 = RelaySamplingParams.clampDuration(
            2,
            stationPrefs.getInt("duration_ch3", RelaySamplingParams.defaultDurationFor(2))
        )
        val p1 = stationPrefs.getInt("pump_time_ch1", 10)
            .coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC)
        val p2 = stationPrefs.getInt("pump_time_ch2", 10)
            .coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC)
        val p3 = stationPrefs.getInt("pump_time_ch3", 10)
            .coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC)
        return RelaySamplingParams(
            durationMinutes = listOf(d1, d2, d3),
            pumpTimeSeconds = listOf(p1, p2, p3)
        )
    }

    fun saveRelaySamplingParams(params: RelaySamplingParams) {
        val d = params.durationMinutes
        val p = params.pumpTimeSeconds
        stationPrefs.edit().apply {
            putInt(
                "duration_ch1",
                RelaySamplingParams.clampDuration(0, d.getOrElse(0) { RelaySamplingParams.defaultDurationFor(0) })
            )
            putInt(
                "duration_ch2",
                RelaySamplingParams.clampDuration(1, d.getOrElse(1) { RelaySamplingParams.defaultDurationFor(1) })
            )
            putInt(
                "duration_ch3",
                RelaySamplingParams.clampDuration(2, d.getOrElse(2) { RelaySamplingParams.defaultDurationFor(2) })
            )
            putInt("pump_time_ch1", p.getOrElse(0) { 10 }.coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC))
            putInt("pump_time_ch2", p.getOrElse(1) { 10 }.coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC))
            putInt("pump_time_ch3", p.getOrElse(2) { 10 }.coerceIn(RelaySamplingParams.MIN_PUMP_SEC, RelaySamplingParams.MAX_PUMP_SEC))
            apply()
        }
    }

    // ── 最新照片去重元数据（跨重启保留）────────────────────────────

    fun getLastPhotoMeta(): SavedPhotoMeta? {
        val station = stationPrefs.getString("last_photo_station", null) ?: return null
        val sha256 = stationPrefs.getString("last_photo_sha256", null) ?: return null
        val path = stationPrefs.getString("last_photo_path", null) ?: return null
        if (station.isEmpty() || sha256.isEmpty() || path.isEmpty()) return null
        return SavedPhotoMeta(station = station, sha256 = sha256, relativePath = path)
    }

    fun saveLastPhotoMeta(meta: SavedPhotoMeta) {
        stationPrefs.edit().apply {
            putString("last_photo_station", meta.station)
            putString("last_photo_sha256", meta.sha256)
            putString("last_photo_path", meta.relativePath)
            apply()
        }
    }
}
