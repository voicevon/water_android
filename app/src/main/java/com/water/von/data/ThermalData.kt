package com.water.von.data

/**
 * 热脉冲传感器通道 4 态枚举（与 ESP32 ThermalState 1:1 对齐）
 */
enum class ThermalState(val code: Int, val chineseName: String) {
    EMPTY(0, "空管"),
    LIQUID(1, "有液"),
    WAIT(2, "等待"),
    FAULT(3, "故障");

    companion object {
        fun fromCode(code: Int): ThermalState = entries.firstOrNull { it.code == code } ?: WAIT
    }
}

/**
 * 探头封装类型（与 ESP32 ProbeType 对齐）
 */
enum class ProbeType(val code: Int, val chineseName: String, val defaultRatioLiquid: Float, val defaultRatioEmpty: Float) {
    STEEL(0, "不锈钢", 0.52f, 0.46f),
    CERAMIC(1, "陶瓷", 0.75f, 0.70f);

    companion object {
        fun fromCode(code: Int): ProbeType = if (code == 1) CERAMIC else STEEL
    }
}

/**
 * 单通道完整脉冲周期特征点（由 ESP32 固件结算并通过 BLE Scan Response 0xFFFE 或 MQTT JSON 下发）
 * 横轴按脉冲周期 (#1, #2, #3...) 推进，不再在手机端重复计算。
 */
data class ThermalCyclePoint(
    val timestampMs: Long = System.currentTimeMillis(),
    val channelIndex: Int = 0,           // 0..2 (CH1..CH3)
    val cycleId: Int = 0,                // 固件递增周期序号 (1..255，用于去重)
    val t0: Float? = null,               // 加热前基准温度 (℃)
    val tPeak: Float? = null,            // 断电后峰值温度 (℃)
    val tStart: Float? = null,           // 冷却起点温度 (不锈钢=Tpk, 陶瓷=T10)
    val tMid: Float? = null,             // 冷却中点温度 (不锈钢=T10, 陶瓷=T30)
    val tEnd: Float? = null,             // 冷却终点温度 (不锈钢=T30, 陶瓷=T60)
    val dropMid: Float = 0f,             // ΔT1 = T_start - T_mid (℃)
    val dropEnd: Float = 0f,             // ΔT2 = T_start - T_end (℃)
    val coolRatio: Float? = null,        // 冷却衰减比 = ΔT1 / ΔT2 (0.0~1.0)
    val state: ThermalState = ThermalState.WAIT,
    val probeType: ProbeType = ProbeType.STEEL,
    val ratioLiquid: Float = probeType.defaultRatioLiquid,
    val ratioEmpty: Float = probeType.defaultRatioEmpty
)

/**
 * 单通道单秒热脉冲实时采样点（BLE 0xFFFF 主广播 / MQTT 实时状态）
 */
data class ThermalChannelPoint(
    val timestampMs: Long = System.currentTimeMillis(),
    val tempC: Float? = null,            // 1Hz 实时温度 (℃), null = 离线/无效
    val heating: Boolean = false,        // 当前秒是否正在加热
    val coolRatio: Float? = null,        // 冷却衰减比 (0.0~1.0), null = 首轮未出结果
    val state: ThermalState = ThermalState.WAIT,
    val probeType: ProbeType = ProbeType.STEEL,
    val ratioLiquid: Float = probeType.defaultRatioLiquid,
    val ratioEmpty: Float = probeType.defaultRatioEmpty,
    val deltaT: Float = 0f,              // 峰值温升 ΔT (℃)
    val busV5: Float = 0f,               // 5V 加热母线电压 (V)
    val cyclePoint: ThermalCyclePoint? = null // MQTT 模式下附带的最新周期结算点
) {
    val hasLiquid: Boolean get() = state == ThermalState.LIQUID
}

/**
 * 3 通道聚合热脉冲帧快照
 */
data class ThermalFrame(
    val source: String,                  // "BLE" or "MQTT"
    val deviceName: String = "",
    val busV5: Float = 0f,
    val busV5Ok: Boolean = true,
    val activeCh: Int = 0,
    val calibrating: Boolean = false,
    val seqNum: Int = -1,
    val channels: List<ThermalChannelPoint>
)
