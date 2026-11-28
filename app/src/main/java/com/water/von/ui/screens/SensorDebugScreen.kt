package com.water.von.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.von.data.AppStateRepository
import com.water.von.data.ProbeType
import com.water.von.data.ThermalChannelPoint
import com.water.von.data.ThermalCyclePoint
import com.water.von.data.ThermalState
import com.water.von.ui.components.ThermalCycleTripleChart
import com.water.von.ui.viewmodel.SensorDebugViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorDebugScreen(
    onDismissRequest: () -> Unit,
    viewModel: SensorDebugViewModel = viewModel()
) {
    val context = LocalContext.current

    var hasPermissions by remember { mutableStateOf(false) }
    var debugMode by remember { mutableStateOf("BLE") }
    var selectedChannel by remember { mutableStateOf(0) }
    var inspectedCycleIndex by remember { mutableStateOf<Int?>(null) }

    // 切换模式或通道时清除历史准星，回到最新轮
    LaunchedEffect(debugMode, selectedChannel) {
        inspectedCycleIndex = null
    }

    val isMqttStarted by viewModel.isMqttStarted.collectAsState()
    val activeInterval by viewModel.activeInterval.collectAsState()
    val selectedInterval by viewModel.selectedInterval.collectAsState()
    val latestThermalFrame by viewModel.latestThermalFrame.collectAsState()
    val activeAlarms by viewModel.activeAlarms.collectAsState()

    LaunchedEffect(isMqttStarted, activeInterval) {
        if (isMqttStarted) viewModel.syncIntervalFromActive(activeInterval)
    }

    val bleLive0 by viewModel.debugDataPointsBle[0].collectAsState()
    val bleLive1 by viewModel.debugDataPointsBle[1].collectAsState()
    val bleLive2 by viewModel.debugDataPointsBle[2].collectAsState()
    val bleLiveAll = remember(bleLive0, bleLive1, bleLive2) { arrayOf(bleLive0, bleLive1, bleLive2) }
    val packetCountBle by viewModel.packetCountBle.collectAsState()

    val mqttLive0 by viewModel.debugDataPoints[0].collectAsState()
    val mqttLive1 by viewModel.debugDataPoints[1].collectAsState()
    val mqttLive2 by viewModel.debugDataPoints[2].collectAsState()
    val mqttLiveAll = remember(mqttLive0, mqttLive1, mqttLive2) { arrayOf(mqttLive0, mqttLive1, mqttLive2) }
    val packetCountMqtt by viewModel.packetCountMqtt.collectAsState()

    val bleCycles0 by viewModel.cyclePointsBle[0].collectAsState()
    val bleCycles1 by viewModel.cyclePointsBle[1].collectAsState()
    val bleCycles2 by viewModel.cyclePointsBle[2].collectAsState()
    val bleCyclesAll = remember(bleCycles0, bleCycles1, bleCycles2) { arrayOf(bleCycles0, bleCycles1, bleCycles2) }

    val mqttCycles0 by viewModel.cyclePointsMqtt[0].collectAsState()
    val mqttCycles1 by viewModel.cyclePointsMqtt[1].collectAsState()
    val mqttCycles2 by viewModel.cyclePointsMqtt[2].collectAsState()
    val mqttCyclesAll = remember(mqttCycles0, mqttCycles1, mqttCycles2) { arrayOf(mqttCycles0, mqttCycles1, mqttCycles2) }

    var currentTimeString by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        while (true) {
            currentTimeString = sdf.format(Date())
            delay(5000L)
        }
    }

    val activeLiveAll = if (debugMode == "MQTT") mqttLiveAll else bleLiveAll
    val activeCyclesAll = if (debugMode == "MQTT") mqttCyclesAll else bleCyclesAll
    val currentLivePoint = activeLiveAll[selectedChannel].lastOrNull() ?: ThermalChannelPoint()
    val currentCycles = activeCyclesAll[selectedChannel]
    val rxCount = if (debugMode == "MQTT") packetCountMqtt else packetCountBle

    val displayCycle: ThermalCyclePoint? = remember(currentCycles, inspectedCycleIndex) {
        if (currentCycles.isEmpty()) null
        else inspectedCycleIndex?.let { currentCycles.getOrNull(it) } ?: currentCycles.last()
    }
    val displayCycleOrdinal: Int = remember(currentCycles, inspectedCycleIndex) {
        if (currentCycles.isEmpty()) 0
        else (inspectedCycleIndex?.coerceIn(0, currentCycles.lastIndex) ?: currentCycles.lastIndex) + 1
    }

    val useGps = remember { viewModel.useGpsPositioning }
    val requiredPermissions = remember(useGps) {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.BLUETOOTH)
                add(Manifest.permission.BLUETOOTH_ADMIN)
            }
            if (useGps) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasPermissions = permissions.entries.all { it.value }
    }

    LaunchedEffect(requiredPermissions) {
        val allGranted = requiredPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (!allGranted) permissionLauncher.launch(requiredPermissions) else hasPermissions = true
    }

    val activity = context as? Activity
    DisposableEffect(activity) {
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { activity?.requestedOrientation = originalOrientation }
    }
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(hasPermissions, debugMode) {
        val modeOnStart = debugMode
        if (hasPermissions && modeOnStart == "BLE") {
            viewModel.startBleScan()
        }
        onDispose {
            if (modeOnStart == "BLE") {
                viewModel.stopBleScan()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            text = "热脉冲周期特征监控",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismissRequest) {
                            Text("❮", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        }
                    },
                    actions = {
                        Text(
                            text = currentTimeString,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(end = 16.dp),
                            fontWeight = FontWeight.Medium
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                    )
                )

                PrimaryTabRow(
                    selectedTabIndex = if (debugMode == "BLE") 0 else 1,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Tab(
                        selected = debugMode == "BLE",
                        onClick = { debugMode = "BLE" },
                        text = { Text("BLE 广播", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
                    )
                    Tab(
                        selected = debugMode == "MQTT",
                        onClick = { debugMode = "MQTT" },
                        text = { Text("MQTT 网络", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
                    )
                }

                if (debugMode == "BLE" && !hasPermissions) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("等待蓝牙和定位权限授权...")
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 1. 通道选择器 + 实时状态
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("CH1", "CH2", "CH3").forEachIndexed { index, name ->
                                    val livePt = activeLiveAll[index].lastOrNull()
                                    val stateColor = thermalStateColor(livePt?.state ?: ThermalState.WAIT)
                                    val heatMark = if (livePt?.heating == true) "🔥" else ""
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { selectedChannel = index }
                                    ) {
                                        RadioButton(
                                            selected = selectedChannel == index,
                                            onClick = { selectedChannel = index },
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            text = "$name$heatMark",
                                            fontWeight = if (selectedChannel == index) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 12.sp,
                                            color = stateColor,
                                            modifier = Modifier.padding(start = 3.dp)
                                        )
                                    }
                                }
                            }
                            val liveTempStr = currentLivePoint.tempC?.let { String.format(Locale.US, "%.2f℃", it) } ?: "--"
                            Text(
                                text = "实时 $liveTempStr",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (currentLivePoint.heating) Color(0xFFDC2626) else MaterialTheme.colorScheme.primary
                            )
                        }

                        if (activeAlarms.isNotEmpty()) {
                            Button(
                                onClick = { viewModel.clearAlarms() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "消除警报 (${activeAlarms.sorted().joinToString("，") { "CH$it" }})",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // 2. 顶部衰减比计算公式卡片（支持显示准星选中的历史轮次）
                        CycleFormulaCard(
                            channelIndex = selectedChannel,
                            cycle = displayCycle,
                            cycleOrdinal = displayCycleOrdinal,
                            totalCycles = currentCycles.size,
                            isInspectingHistory = inspectedCycleIndex != null,
                            livePoint = currentLivePoint,
                            onResetToLatest = { inspectedCycleIndex = null }
                        )

                        // 3. 状态提示行
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(thermalStateColor(currentLivePoint.state), shape = CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (currentCycles.isNotEmpty()) "轻点或拖动曲线查任意周期" else "等待固件完成首个脉冲周期",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "周期 ${currentCycles.size}/${AppStateRepository.MAX_CYCLE_POINTS} · RX $rxCount",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        // 4. 三联对齐周期特征主图（温度 + 温降 + 衰减比）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(430.dp)
                                .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                        ) {
                            if (currentCycles.isEmpty()) {
                                Column(
                                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "等待 CH${selectedChannel + 1} 首轮脉冲周期结算...",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    val statusHint = when {
                                        currentLivePoint.tempC == null -> "尚未收到传感器温度帧"
                                        currentLivePoint.heating -> String.format(
                                            Locale.US,
                                            "当前实时温度 %.2f℃ · 🔥 正在加热脉冲中",
                                            currentLivePoint.tempC
                                        )
                                        else -> String.format(
                                            Locale.US,
                                            "当前实时温度 %.2f℃ · 冷却/轮巡等待中",
                                            currentLivePoint.tempC
                                        )
                                    }
                                    Text(text = statusHint, color = Color.LightGray, fontSize = 12.sp)
                                }
                            } else {
                                ThermalCycleTripleChart(
                                    cycles = currentCycles,
                                    selectedIndex = inspectedCycleIndex,
                                    onSelectIndex = { idx -> inspectedCycleIndex = idx },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // 5. MQTT 模式启停控制
                        if (debugMode == "MQTT") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("发布间隔：", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = selectedInterval == 1,
                                        onClick = { viewModel.setSelectedInterval(1) },
                                        enabled = !isMqttStarted
                                    )
                                    Text("1秒", fontSize = 12.sp)
                                    Spacer(modifier = Modifier.width(16.dp))
                                    RadioButton(
                                        selected = selectedInterval == 60,
                                        onClick = { viewModel.setSelectedInterval(60) },
                                        enabled = !isMqttStarted
                                    )
                                    Text("60秒", fontSize = 12.sp)
                                }
                            }

                            Button(
                                onClick = { viewModel.toggleMqttDebugging() },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isMqttStarted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Text(
                                    if (isMqttStarted) "停止 MQTT 上报" else "开始 MQTT 上报 (${selectedInterval}s)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Button(
                            onClick = {
                                inspectedCycleIndex = null
                                viewModel.clearHistory()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(130.dp)
                                .height(36.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("清空历史曲线", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CycleFormulaCard(
    channelIndex: Int,
    cycle: ThermalCyclePoint?,
    cycleOrdinal: Int,
    totalCycles: Int,
    isInspectingHistory: Boolean,
    livePoint: ThermalChannelPoint,
    onResetToLatest: () -> Unit
) {
    val state = cycle?.state ?: livePoint.state
    val stateColor = thermalStateColor(state)
    val probe = cycle?.probeType ?: livePoint.probeType
    val stageLabels = if (probe == ProbeType.CERAMIC) {
        Triple("T10", "T30", "T60")
    } else {
        Triple("Tpk", "T10", "T30")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, stateColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (cycle != null) "CH${channelIndex + 1} · 第 #$cycleOrdinal/$totalCycles 轮" else "CH${channelIndex + 1} · 暂无周期",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Surface(
                        color = stateColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "${state.chineseName} (${probe.chineseName})",
                            color = stateColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (isInspectingHistory) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable(onClick = onResetToLatest)
                    ) {
                        Text(
                            text = "回到最新",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (cycle != null) {
                val fT0 = cycle.t0?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTs = cycle.tStart?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTm = cycle.tMid?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTe = cycle.tEnd?.let { String.format(Locale.US, "%.2f", it) } ?: "--"

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TempChip("T0", "$fT0℃", Color(0xFF64748B))
                    TempChip(stageLabels.first, "$fTs℃", Color(0xFFDC2626))
                    TempChip(stageLabels.second, "$fTm℃", Color(0xFFEA580C))
                    TempChip(stageLabels.third, "$fTe℃", Color(0xFF0284C7))
                }

                val ratioStr = cycle.coolRatio?.let { String.format(Locale.US, "%.1f%%", it * 100f) } ?: "--"
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "ΔT1(%.2f℃) ÷ ΔT2(%.2f℃) = %s   [有液>%.0f%% / 空管<%.0f%%]",
                            cycle.dropMid,
                            cycle.dropEnd,
                            ratioStr,
                            cycle.ratioLiquid * 100f,
                            cycle.ratioEmpty * 100f
                        ),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            } else {
                Text(
                    text = String.format(
                        Locale.US,
                        "等待首轮加热冷却结束（阈值：有液 >%.0f%% / 空管 <%.0f%%）",
                        livePoint.ratioLiquid * 100f,
                        livePoint.ratioEmpty * 100f
                    ),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TempChip(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color)
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun thermalStateColor(state: ThermalState): Color = when (state) {
    ThermalState.LIQUID -> Color(0xFFDC2626)
    ThermalState.EMPTY -> Color(0xFF16A34A)
    ThermalState.WAIT -> Color(0xFFD97706)
    ThermalState.FAULT -> Color(0xFF9333EA)
}
