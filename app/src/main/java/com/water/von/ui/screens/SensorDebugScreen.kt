package com.water.von.ui.screens

import android.Manifest
import android.app.Activity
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.water.von.ui.components.BleLiveDualChart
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
    val currentLivePoints = activeLiveAll[selectedChannel]
    val currentLivePoint = currentLivePoints.lastOrNull() ?: ThermalChannelPoint()
    val currentCycles = if (debugMode == "MQTT") mqttCyclesAll[selectedChannel] else emptyList()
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
                        // 1. 通道选择器（三通道等宽卡片，显示实时温度/状态/加热标识）
                        ChannelSelectorBar(
                            activeLiveAll = activeLiveAll,
                            selectedChannel = selectedChannel,
                            onSelectChannel = { selectedChannel = it }
                        )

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

                        // 2. 顶部信息卡片（MQTT 模式显示周期公式卡；BLE 模式显示 1Hz 实时状态摘要卡）
                        if (debugMode == "MQTT") {
                            CycleFormulaCard(
                                channelIndex = selectedChannel,
                                cycle = displayCycle,
                                cycleOrdinal = displayCycleOrdinal,
                                totalCycles = currentCycles.size,
                                isInspectingHistory = inspectedCycleIndex != null,
                                livePoint = currentLivePoint,
                                onResetToLatest = { inspectedCycleIndex = null }
                            )
                        } else {
                            val bleBusV5Ok = latestThermalFrame?.takeIf { it.source == "BLE" }?.busV5Ok ?: true
                            val bleCalibrating = latestThermalFrame?.takeIf { it.source == "BLE" }?.calibrating ?: false
                            BleLiveSummaryCard(
                                channelIndex = selectedChannel,
                                livePoint = currentLivePoint,
                                busV5Ok = bleBusV5Ok,
                                calibrating = bleCalibrating
                            )
                        }

                        // 3. 图表元数据提示行
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (debugMode == "MQTT") {
                                    if (currentCycles.isNotEmpty()) "周期特征（轻点/拖动查历史）" else "等待首个脉冲周期"
                                } else {
                                    if (currentLivePoints.isNotEmpty()) "1Hz 实时趋势" else "等待 BLE 0xFFFF 主广播"
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (debugMode == "MQTT") {
                                    "周期 ${currentCycles.size}/${AppStateRepository.MAX_CYCLE_POINTS} · RX $rxCount"
                                } else {
                                    "采样 ${currentLivePoints.size}/${AppStateRepository.MAX_DEBUG_POINTS} · RX $rxCount"
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        // 4. 波形主图（MQTT：三联周期特征图；BLE：1Hz 实时双联波形图）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(430.dp)
                                .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                        ) {
                            if (debugMode == "BLE") {
                                if (currentLivePoints.isEmpty()) {
                                    Column(
                                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "等待 CH${selectedChannel + 1} BLE 实时温度帧...",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "正在监听 FengBLE 0xFFFF 1Hz 主广播",
                                            color = Color.LightGray,
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    BleLiveDualChart(
                                        points = currentLivePoints,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else if (currentCycles.isEmpty()) {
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

                        OutlinedButton(
                            onClick = {
                                inspectedCycleIndex = null
                                viewModel.clearHistory()
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .height(36.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp)
                        ) {
                            Text("清空历史曲线", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelSelectorBar(
    activeLiveAll: Array<List<ThermalChannelPoint>>,
    selectedChannel: Int,
    onSelectChannel: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (index in 0..2) {
            val livePt = activeLiveAll[index].lastOrNull()
            val isSelected = selectedChannel == index
            val stateColor = thermalStateColor(livePt?.state ?: ThermalState.WAIT)

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectChannel(index) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(
                                    color = if (livePt != null) stateColor else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = "CH${index + 1}",
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        if (livePt?.heating == true) {
                            Text(text = "🔥", fontSize = 11.sp, maxLines = 1)
                        }
                    }

                    val tempCompact = livePt?.tempC?.let { String.format(Locale.US, "%.1f℃", it) } ?: "--"
                    val subLabel = if (livePt != null) "$tempCompact ${livePt.state.chineseName}" else "未接入"
                    Text(
                        text = subLabel,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (livePt != null) FontWeight.Medium else FontWeight.Normal,
                        color = if (livePt != null) stateColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BleLiveSummaryCard(
    channelIndex: Int,
    livePoint: ThermalChannelPoint,
    busV5Ok: Boolean,
    calibrating: Boolean
) {
    val stateColor = thermalStateColor(livePoint.state)
    val tempNumStr = livePoint.tempC?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
    val ratioNumStr = livePoint.coolRatio?.let { String.format(Locale.US, "%.1f", it * 100f) } ?: "--"
    val busStr = if (livePoint.busV5 > 0f) String.format(Locale.US, "%.2fV", livePoint.busV5) else "--"
    val busWarn = livePoint.busV5 > 0f && !busV5Ok

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, stateColor.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 第一层：状态标签栏（通道 + 探头材质 | 加热态 + 液位判定态）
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
                        text = "CH${channelIndex + 1}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    ProbeTypeBadge(livePoint.probeType)
                    if (calibrating) {
                        Surface(
                            color = Color(0xFFD97706).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "校准中",
                                color = Color(0xFFD97706),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HeatingStatusBadge(heating = livePoint.heating)
                    ThermalStateBadge(state = livePoint.state)
                }
            }

            // 第二层：核心遥测双主指标（实时温度 / 冷却衰减比）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryMetricTile(
                    label = "实时温度",
                    valueText = tempNumStr,
                    unitText = if (livePoint.tempC != null) "℃" else null,
                    accentColor = if (livePoint.heating) Color(0xFFEA580C) else Color(0xFF0284C7),
                    modifier = Modifier.weight(1f)
                )
                PrimaryMetricTile(
                    label = "冷却衰减比",
                    valueText = ratioNumStr,
                    unitText = if (livePoint.coolRatio != null) "%" else null,
                    accentColor = Color(0xFFD97706),
                    modifier = Modifier.weight(1f)
                )
            }

            // 第三层：诊断底栏（判定阈值 + 5V 母线电压）
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "判定阈值",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = String.format(Locale.US, "有液>%.0f%%", livePoint.ratioLiquid * 100f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFDC2626),
                        maxLines = 1
                    )
                    Text(
                        text = "·",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = String.format(Locale.US, "空管<%.0f%%", livePoint.ratioEmpty * 100f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF16A34A),
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "5V母线",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = busStr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (busWarn) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryMetricTile(
    label: String,
    valueText: String,
    unitText: String?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = valueText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = accentColor,
                    maxLines = 1
                )
                if (unitText != null) {
                    Text(
                        text = unitText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor.copy(alpha = 0.85f),
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeTypeBadge(probeType: ProbeType) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = probeType.chineseName,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun HeatingStatusBadge(heating: Boolean) {
    val bgColor = if (heating) Color(0xFFF97316).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val dotColor = if (heating) Color(0xFFEA580C) else MaterialTheme.colorScheme.outline
    val textColor = if (heating) Color(0xFFEA580C) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor, shape = CircleShape)
            )
            Text(
                text = if (heating) "加热中" else "未加热",
                color = textColor,
                fontSize = 11.sp,
                fontWeight = if (heating) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ThermalStateBadge(state: ThermalState) {
    Surface(
        color = thermalStateColor(state),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = state.chineseName,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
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
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, stateColor.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        text = if (cycle != null) "CH${channelIndex + 1} · #$cycleOrdinal/$totalCycles" else "CH${channelIndex + 1} · 暂无周期",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                    ProbeTypeBadge(probe)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    ThermalStateBadge(state)
                }
            }

            if (cycle != null) {
                val fT0 = cycle.t0?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTs = cycle.tStart?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTm = cycle.tMid?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                val fTe = cycle.tEnd?.let { String.format(Locale.US, "%.2f", it) } ?: "--"

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp, horizontal = 4.dp)
                    ) {
                        TempChip("T0", "$fT0℃", Color(0xFF64748B), modifier = Modifier.weight(1f))
                        TempChip(stageLabels.first, "$fTs℃", Color(0xFFDC2626), modifier = Modifier.weight(1f))
                        TempChip(stageLabels.second, "$fTm℃", Color(0xFFEA580C), modifier = Modifier.weight(1f))
                        TempChip(stageLabels.third, "$fTe℃", Color(0xFF0284C7), modifier = Modifier.weight(1f))
                    }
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
private fun TempChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

private fun thermalStateColor(state: ThermalState): Color = when (state) {
    ThermalState.LIQUID -> Color(0xFFDC2626)
    ThermalState.EMPTY -> Color(0xFF16A34A)
    ThermalState.WAIT -> Color(0xFFD97706)
    ThermalState.FAULT -> Color(0xFF9333EA)
}
