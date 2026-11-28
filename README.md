# water_android — 污水自动采样系统 Android 监控终端

本应用为污水自动采样系统的原生 Android 监控与运维终端，负责对接现场 **继电器智能网关 (`water_relay`)**、**热脉冲液位传感器 (`water_sensor_thermal`)** 与 **巡视抓拍摄像头 (`water_camera`)**。

## 核心能力
- **主监控大屏**：三通道药液管道（次氯酸钠 / 碳源 / 铁盐）水流状态、10 步采样流程波形进度条、三级倒计时（水泵/待命/总剩余）、污水快照预览与远程单次抓拍。
- **硬件设备工作台**：统一展示 Relay / Thermal Sensor / Camera 三节点健康状态，支持单节点及全站一键远程安全复位（统一控制平面 `water/{station}/control`）。
- **继电器采样参数下发**：独立双 Tab 页面调整三通道药液卸载时长（10~480 分钟）与水泵运行时长（5~120 秒），一键同步至 `water/{station}/config/duration/+` 与 `pump_time/+`。
- **热脉冲温度与衰减比监控**：支持 BLE 广播（14B 厂商包 `0xFFFF`）与 MQTT 网络（Thermal Pulse v2 JSON）双通道波形绘制（单通道双图 / 三通道对比）、状态边沿告警、TTS 语音循环播报与节流原子持久化。
- **摄像头定时巡视与突变检测**：8×8 网格全局光照归一化突变检测（与 ESP32 端算法等价），支持定时巡视抓拍与入侵告警。
- **本地沙盒归档与检索**：按日 JSONL 日志（`logs/log_yyyyMMdd.json`）与图片快照（`images/IMG_*.jpg`），自动清理 30 天前历史文件。
- **后台常驻与 Doze 保活**：Android 14+ `specialUse` 前台服务 + 指数退避重连 + AlarmManager Doze 心跳（自动适配 Android 12+ 精确闹钟权限）+ Retained 告警断线补发。

## 技术栈
- **语言与 UI**：Kotlin 2.3、Jetpack Compose（Material Design 3，支持横竖屏自适应与深浅色动态配色）
- **最低 / 目标平台**：Android 8.0 (API 26) / targetSdk 36
- **通信与存储**：Eclipse Paho MQTT v3、Android BLE Scanner、Coil、`EncryptedSharedPreferences`

## 代码结构
```text
app/src/main/java/com/water/von/
├── MainActivity.kt                  # 权限申请、电池优化引导、直达主界面
├── data/
│   ├── AppPreferences.kt            # 统一配置读写层（SecurePrefs + SP）
│   ├── AppStateRepository.kt        # 全局 StateFlow 状态仓库
│   ├── ThermalDataStore.kt          # 10s 节流 + 原子写盘波形持久化
│   ├── LogEntry.kt / LogManager.kt  # JSONL 日志与照片沙盒管理
│   └── ThermalData.kt               # Thermal Pulse v2 数据模型
├── service/
│   ├── MqttService.kt               # 前台服务生命周期、MQTT 链路与 Doze 心跳
│   ├── MqttBus.kt                   # 指令总线 SharedFlow
│   ├── AlarmController.kt           # 边沿告警判定、系统通知与 TTS 播报
│   ├── BleThermalScanner.kt         # BLE 0xFFFF 广播扫描与超时保护
│   └── PeriodicPhotoController.kt   # 定时巡视抓拍与突变检测调度
├── detection/
│   └── MutationDetector.kt          # 8×8 网格归一化图像突变检测算法
├── ui/
│   ├── main/                        # AppRoute 路由枚举、MainScreen 导航壳
│   ├── viewmodel/                   # 全页面 ViewModel 与倒计时计算器
│   ├── screens/                     # Monitor / DeviceHub / RelaySettings / Logs / SensorDebug / CameraSettings / StationSettings / Config / NetworkLogs
│   └── components/LineChart.kt      # 热脉冲双图与三通道对比 Canvas 组件
└── utils/                           # MqttTopics / ThermalProtocolParser / SecurePrefs / SensorDataPersistence
```

## 本地构建与测试
在 `water_android/` 目录下执行：
```powershell
# 编译 Kotlin 源码
.\gradlew.bat compileDebugKotlin

# 运行单元测试（协议解码、突变算法、倒计时、告警边沿、日志编解码）
.\gradlew.bat test

# 构建 Debug APK
.\gradlew.bat assembleDebug
```

## 文档导航
- **架构与通信协议总规范**：[docs/ARCHITECTURE_AND_PROTOCOL.md](docs/ARCHITECTURE_AND_PROTOCOL.md)
- **历史归档文档**：[docs/archive/](docs/archive/)（仅作历史版本留存，不再随代码更新）
