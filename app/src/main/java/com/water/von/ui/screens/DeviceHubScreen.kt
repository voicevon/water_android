package com.water.von.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.von.ui.viewmodel.DeviceHubViewModel
import com.water.von.utils.MqttTopics
import java.util.Locale

/**
 * 硬件设备工作台 (DeviceHubScreen)
 * 物理三节点（Relay / Thermal Sensor / Camera）健康总览与全站唯一远程复位入口
 */
@Composable
fun DeviceHubScreen(
    onOpenSensorDebug: () -> Unit,
    onOpenCameraSettings: () -> Unit,
    onOpenRelaySettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DeviceHubViewModel = viewModel()
) {
    val context = LocalContext.current

    val isConnected by viewModel.isConnected.collectAsState()
    val stationChineseName by viewModel.stationChineseName.collectAsState()
    val englishName by viewModel.stationEnglishName.collectAsState()
    val latestThermalFrame by viewModel.latestThermalFrame.collectAsState()
    val relayParams by viewModel.relayParams.collectAsState()
    val cameraConfig by viewModel.cameraConfig.collectAsState()
    val isRebooting by viewModel.isRebooting.collectAsState()
    val rebootStatusText by viewModel.rebootStatusText.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshLocalConfigs()
    }

    var rebootTarget by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── 1. 全局控制与站点健康卡片 ─────────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "目标站点: $stationChineseName ($englishName)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isConnected) "● MQTT 通信就绪" else "○ Broker 未连接",
                            fontSize = 12.sp,
                            color = if (isConnected) Color(0xFF2E7D32) else Color(0xFFD32F2F),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = { rebootTarget = "all" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        enabled = !isRebooting
                    ) {
                        Text("⚡ 全站节点复位", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                rebootStatusText?.let { status ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = status,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(8.dp),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // ── 2. 节点 1：继电器智能网关 (Relay) ────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🎛️ 继电器采样网关 (Relay)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = if (isConnected) Color(0xFFE8F5E9) else Color(0xFFFFEBEE),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = if (isConnected) "在线运行" else "离线",
                            fontSize = 11.sp,
                            color = if (isConnected) Color(0xFF2E7D32) else Color(0xFFC62828),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                val d = relayParams.durationMinutes
                val p = relayParams.pumpTimeSeconds
                Text(
                    text = "卸载时长：C1 ${d[0]}分 | C2 ${d[1]}分 | C3 ${d[2]}分\n" +
                        "水泵时长：C1 ${p[0]}秒 | C2 ${p[1]}秒 | C3 ${p[2]}秒",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenRelaySettings,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(36.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("⏱️ 调整抽水参数", fontSize = 12.sp)
                    }

                    Button(
                        onClick = { rebootTarget = "relay" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFED6C02)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(36.dp),
                        enabled = !isRebooting,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("🔄 重启网关", fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }

        // ── 3. 节点 2：热脉冲液位传感器 (Thermal Pulse v2) ────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🌡️ 热脉冲液位传感器 (DS18B20)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = Color(0xFFE0F2FE),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "Thermal Pulse v2",
                            fontSize = 11.sp,
                            color = Color(0xFF0284C7),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                val thermalSummary = latestThermalFrame?.let { frame ->
                    frame.channels.mapIndexed { idx, ch ->
                        val tStr = ch.tempC?.let { String.format(Locale.US, "%.1f℃", it) } ?: "--"
                        val rStr = ch.coolRatio?.let { String.format(Locale.US, "%.0f%%", it * 100f) } ?: "--"
                        "CH${idx + 1}: $tStr/$rStr(${ch.state.chineseName})"
                    }.joinToString(" | ") + String.format(Locale.US, "\n5V 母线: %.2fV · 来源: %s", frame.busV5, frame.source)
                } ?: "CH1: -- | CH2: -- | CH3: --\n工作机制：1Hz 实时测温 + 分时加热脉冲 + 冷却衰减比判定"

                Text(
                    text = thermalSummary,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenSensorDebug,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1.2f).height(36.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("📈 温度与衰减比曲线", fontSize = 12.sp)
                    }

                    Button(
                        onClick = { rebootTarget = "sensor" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFED6C02)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(0.8f).height(36.dp),
                        enabled = !isRebooting,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("🔄 重启传感器", fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }

        // ── 4. 节点 3：抓拍摄像头 (Camera) ──────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📷 巡视抓拍摄像头 (Camera)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = if (cameraConfig.enabled) Color(0xFFE8F5E9) else Color(0xFFF1F5F9),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = if (cameraConfig.enabled) "8x8突变已启用" else "突变已停用",
                            fontSize = 11.sp,
                            color = if (cameraConfig.enabled) Color(0xFF2E7D32) else Color(0xFF64748B),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = "巡视周期：每 ${cameraConfig.intervalSec} 秒 / 帧\n算法规格：8×8 网格归一化偏差比对（阈值 ${cameraConfig.blockThreshPct}%，≥${cameraConfig.minBlocks} 格）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenCameraSettings,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1.2f).height(36.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("⚙️ 突变检测配置", fontSize = 12.sp)
                    }

                    Button(
                        onClick = { rebootTarget = "camera" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFED6C02)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(0.8f).height(36.dp),
                        enabled = !isRebooting,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("🔄 重启摄像头", fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }
    }

    // ── 确认复位模态对话框 ──────────────────────────────────
    rebootTarget?.let { target ->
        val targetName = when (target) {
            "relay" -> "继电器网关"
            "sensor" -> "热脉冲传感器"
            "camera" -> "抓拍摄像头"
            "all" -> "全站所有节点 (Relay + Sensor + Camera)"
            else -> target
        }

        AlertDialog(
            onDismissRequest = { rebootTarget = null },
            title = {
                Text("⚠️ 确认远程重启设备？", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("即将向【$targetName】下发远程复位控制指令：", fontSize = 14.sp)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Topic: ${MqttTopics.getControlTopic(englishName)}\nPayload: {\"target\":\"$target\",\"action\":\"restart\"}",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                    Text(
                        text = "⚠️ 设备将短暂离线并在约 10 秒后自动重新上线。期间相关传感器或通道将暂时无法采集。",
                        fontSize = 12.sp,
                        color = Color(0xFFD32F2F)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        rebootTarget = null
                        val started = viewModel.triggerReboot(target)
                        if (!started) {
                            Toast.makeText(context, "MQTT 未连接或正在复位中", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text("确认立即重启", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { rebootTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}
