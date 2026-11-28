# 污水自动采样系统 Android 端架构与通信协议规范

> 本文档为 `water_android` 的唯一现行权威技术规范，涵盖软件架构、全部 MQTT / BLE 通信协议、页面清单、后台保活策略与本地存储格式。历史版本 PRD 已归档至 `docs/archive/`。

---

## 1. 软件架构

系统采用 **轻量模块化 MVVM + Repository + Service 协作控制器** 架构（无额外 DI 框架）：

```mermaid
flowchart LR
    UI["Jetpack Compose UI<br/>(MainScreen + 9 Screens)"] --> VM["ViewModels<br/>(8 ViewModels)"]
    VM --> Repo["AppStateRepository<br/>(Global StateFlows)"]
    VM --> Prefs["AppPreferences<br/>(Cached SecurePrefs + SP)"]
    VM --> Bus["MqttBus<br/>(Command SharedFlow)"]
    Svc["MqttService<br/>(Foreground + Paho + Doze Alarm)"] --> Bus
    Svc --> Repo
    Svc --> Alarm["AlarmController<br/>(Edge + Notification + TTS)"]
    Svc --> Ble["BleThermalScanner<br/>(0xFFFF Scan)"]
    Svc --> Photo["PeriodicPhotoController<br/>(Timer + MutationDetector)"]
    Svc --> Store["ThermalDataStore<br/>(10s Throttled Atomic JSON)"]
    Ble --> Alarm
    Ble --> Store
    Photo --> Alarm
```

### 职责划分
| 模块 | 职责 |
| :--- | :--- |
| `AppStateRepository` | 集中持有全部全局 `StateFlow`（连接态、10 步流程状态、三通道日志、热脉冲波形缓存、控制响应、活跃告警等），彻底解耦 UI 与 `MqttService`。 |
| `AppPreferences` | 统一封装 `SecurePrefs`（按名缓存的 `EncryptedSharedPreferences`）与普通 `SharedPreferences`，集中管理所有配置键与合法边界。 |
| `MqttService` | 前台服务生命周期（`FOREGROUND_SERVICE_TYPE_SPECIAL_USE`）、Paho MQTT 连接与指数退避重连（2s~60s，KeepAlive 20s）、主题订阅、消息分发、WakeLock/WifiLock、AlarmManager Doze 心跳（Android 12+ 自动检查 `canScheduleExactAlarms()` 并降级）。 |
| `AlarmController` | 热脉冲三通道状态边沿判定（`WAIT/EMPTY → LIQUID` 触发、`LIQUID → EMPTY` 恢复、`→ FAULT` 故障）、高优先级系统通知与 5 秒周期 TTS 循环播报。 |
| `BleThermalScanner` | 厂商 ID `0xFFFF` 过滤扫描、seqNum 去重、15 分钟无数据自动停止与 30 分钟 WakeLock 上限保护。 |
| `ThermalDataStore` | 10 秒节流 + `Mutex` 串行化 + 临时文件原子替换（`tmp -> renameTo`），避免 1Hz 高频全量写盘与文件损坏；退出/停止时立即刷盘。 |
| `PeriodicPhotoController` | 按配置间隔周期下发远程抓拍指令，并对回传照片运行 `MutationDetector`（8×8 网格全局光照归一化 + 20 帧滑动窗口）。 |

---

## 2. MQTT 通信协议规范

> 约定：`{station}` 为站点英文名（默认 `home`，可在「站点本地配置」动态切换，切换后自动重连并重新订阅）。

### 2.1 订阅主题（Device → App）

| 主题 | QoS | 载荷格式 | 说明 |
| :--- | :---: | :--- | :--- |
| `water/{station}/system/status` | 1 | 纯文本 | 系统工作状态或采样阶段编号（`1`~`10`） |
| `water/{station}/system/info` | 1 | `\n` 分隔 3 行文本 | 设备当前时间 / 启动时间 / 累计运行时长 |
| `water/{station}/state` | 1 | JSON | 结构化 10 步采样状态：`sensorId`, `stage`, `remark`, `duration`(min), `pumpTime`(s), `uptime`, `stageStartSec` |
| `water/{station}/alarm` | 1 | 纯文本 (Retained) | 非空载荷触发「断线期间告警补发」高优先级通知；空载荷表示设备端已清除告警 |
| `water/photo/status/+` | 1 | JPG 原始字节流（≤5MB） | 末尾段为站点英文名，仅保留与当前 `{station}` 匹配的照片并归档 + 突变检测 |
| `water/sensor/status` | 1 | JSON (Thermal Pulse v2) | 见 2.3 节 |
| `water/{station}/control/response` 与 `water/+/control/response` | 1 | JSON | 统一控制平面回执：`cmd_id`, `from` (`relay`/`sensor`/`camera`), `action`, `status` (`accept`), `event` (`restarting`/`online`), `name`, `msg` |

### 2.2 发布主题（App → Device）

| 主题 | QoS | 载荷格式 | 说明 |
| :--- | :---: | :--- | :--- |
| `water/{station}/config/duration/{1\|2\|3}` | 1 | 浮点字符串（分钟） | 下发通道 1~3 药液卸载预期时长（范围 `10.0`~`480.0`） |
| `water/{station}/config/pump_time/{1\|2\|3}` | 1 | 浮点字符串（秒） | 下发通道 1~3 水泵单次运行时长（范围 `5.0`~`120.0`） |
| `water/{station}/control` | 1 | JSON | 统一控制平面复位指令：`{"cmd_id":"...","target":"relay\|sensor\|camera\|all","action":"restart"}` |
| `water/photo/take` | 1 | JSON | 即时抓拍：`{"site_name":"home","action":"capture"}`；突变守护开关：`{"site_name":"home","motion":"on\|off"}` |
| `water/sensor/start` | 2 | JSON | 启动上报：`{"name":"home","interval":1\|60}`；全局停止：`{"command":"stop"}` |

### 2.3 热脉冲传感器 Thermal Pulse v2 JSON (`water/sensor/status`)

```json
{
  "ver": 2,
  "name": "dongzhan",
  "bus_v5": 5.02,
  "bus_v5_ok": true,
  "active_ch": 2,
  "calibrating": false,
  "channels": [
    {
      "ch": 1, "t_now": 24.50, "heating": false, "cool_ratio": 0.412,
      "state": 0, "probe_type": 0, "delta_t": 9.5,
      "ratio_liquid": 0.52, "ratio_empty": 0.46
    }
  ]
}
```
- `state`：`0` = 空管 (`EMPTY`)，`1` = 有液 (`LIQUID`)，`2` = 等待 (`WAIT`)，`3` = 故障 (`FAULT`)
- `probe_type`：`0` = 不锈钢（默认阈值 >52% / <46%），`1` = 陶瓷（默认阈值 >75% / <70%）

---

## 3. BLE 广播协议规范 (Thermal Pulse v2)

App 使用 `ScanFilter` 过滤厂商自定义 ID **`0xFFFF`**（Android `getManufacturerSpecificData(0xFFFF)` 已剥离前 2 字节 Company ID，净荷固定 **14 字节**）：

| 字节偏移 | 字段 | 格式与说明 |
| :--- | :--- | :--- |
| `[0]` | `version` | 固定 `0x02` |
| `[1..6]` | `temp_ch0..2` | 3 路 `int16` 大端，单位 `0.01℃`（`0x8000` 表示 `null` / 探头离线） |
| `[7..9]` | `ratio_ch0..2` | 3 路 `uint8`，单位 `0.5%`（`0..200` 对应 `0%~100%`，`0xFF` 表示未出结果） |
| `[10]` | `states_byte` | `bit[1:0]=CH0`, `bit[3:2]=CH1`, `bit[5:4]=CH2`, `bit[7:6]=active_ch` |
| `[11]` | `flags_byte` | `bit[2:0]=heating`, `bit[5:3]=probe_type`, `bit[6]=bus_v5_ok`, `bit[7]=calibrating` |
| `[12]` | `bus_v5_x20` | `uint8`，单位 `0.05V`（如 `101` = `5.05V`） |
| `[13]` | `seq_num` | `uint8`，用于广播包去重 |

### 3.2 BLE 扫描响应协议（周期特征包 `0xFFFE`，19 字节净荷）

固件在保持主广播 `0xFFFF`（供 `water_relay` 兼容）完全不变的前提下，通过 BLE Scan Response 携带独立厂商 ID **`0xFFFE`**，以 1Hz 轮播 CH0 → CH1 → CH2 的固件结算周期特征（3 秒覆盖全通道）：

| 字节偏移 | 字段 | 格式与说明 |
| :--- | :--- | :--- |
| `[0]` | `version` | 固定 `0x02` |
| `[1]` | `ch_idx` | 通道索引 `0..2` |
| `[2]` | `cycle_id` | `uint8`，每完成一次有效冷却结算递增（`0` = 暂无有效周期，`1..255` 循环），手机端按此去重 |
| `[3..10]` | `t0 / t_start / t_mid / t_end` | 4 个 `int16` 大端（`0.01℃`，`0x8000` = `null`） |
| `[11..14]` | `drop_mid (ΔT1) / drop_end (ΔT2)` | 2 个 `int16` 大端（`0.01℃`） |
| `[15]` | `cool_ratio` | `uint8`（`0.5%`，`0..200`，`0xFF` = `null`） |
| `[16]` | `flags` | `bit[1:0]=state`, `bit[2]=probe_type`, `bit[3]=has_ratio` |
| `[17..18]` | `t_peak` | `int16` 大端（`0.01℃`） |

---

## 4. 页面清单与导航结构

- **底部主导航（3 Tab，横屏自动切换为 48dp 侧边栏）**：
  1. `MonitorScreen`（监控）：三路管道水流卡片、10 步起伏进度条、三级倒计时、污水照片预览（支持 1x~5x 缩放平移）与远程抓拍。
  2. `DeviceHubScreen`（工作台）：Relay / Thermal Sensor / Camera 三节点状态总览与**全站唯一远程复位入口**。
  3. `LogsScreen`（日志）：按日期查询本地 JSONL 日志、200ms 防抖内存关键字检索与关联照片大图预览。
- **二级配置页（均支持 TopAppBar 返回按钮与系统返回键）**：
  4. `RelaySettingsScreen`（继电器采样参数）：三通道药液卸载时长与水泵时长滑块配置及 MQTT 一键下发。
  5. `CameraSettingsScreen`（摄像头突变配置）：入侵检测开关、巡视间隔（5~300s）、网格偏差阈值（5%~50%）、最少变化网格数（1~32 格）。
  6. `StationSettingsScreen`（站点本地配置）：站点中英文名、通知横幅/声音开关、GPS 定位权限开关。
  7. `ConfigScreen`（云端网络配置）：MQTT Broker 地址/端口/ClientID/用户名/密码（加密存储）。
  8. `NetworkLogsScreen`（网络诊断日志）：深色终端控制台，保留最近 100 条通信与保活日志。
- **全屏弹窗**：
  9. `SensorDebugScreen`（热脉冲传感器监控）：BLE / MQTT 双模式切换、单通道温度+衰减比双图与三通道温度对比图、消除警报与清空历史。

---

## 5. 本地存储规范

- **沙盒目录**：`getExternalFilesDir(null)`（无需外部存储权限）
  - `logs/log_yyyyMMdd.json`：按日 JSON Lines 日志，每行包含 `time`, `channel`, `level`, `message`, `image_path`
  - `images/IMG_yyyyMMdd_HHmmss.jpg`：现场污水照片
  - 每次服务启动自动静默清理超过 **30 天** 的历史日志与照片
- **内部存储**：`context.filesDir`
  - `thermal_debug_mqtt.json` / `thermal_debug_ble.json`：3 通道 × 最多 1020 点历史波形（10 秒节流 + 原子写盘）
- **加密偏好**：`EncryptedSharedPreferences`（AES256-GCM，Keystore 异常自动降级）保存 MQTT 凭证。
