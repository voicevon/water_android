package com.water.von.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.von.data.RelaySamplingParams
import com.water.von.ui.viewmodel.RelaySettingsViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 继电器采样参数配置页 RelaySettingsScreen
 * 双 Tab 配置三通道的药液卸载预期时长（分钟）与水泵单次运行时长（秒），一键同步至 water_relay 网关
 */
@Composable
fun RelaySettingsScreen(viewModel: RelaySettingsViewModel = viewModel()) {
    val params by viewModel.params.collectAsState()
    val isConnected by viewModel.isConnected.collectAsState()
    val stationName by viewModel.stationEnglishName.collectAsState()

    var selectedTab by remember { mutableStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val channelMeta = remember {
        listOf(
            Triple("C1", "次氯酸钠", Color(0xFF2196F3)),
            Triple("C2", "碳源", Color(0xFF4CAF50)),
            Triple("C3", "铁盐", Color(0xFFFF9800))
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("药液卸载时长", fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("水泵运行时长", fontWeight = FontWeight.Bold) }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    val c1Range = RelaySamplingParams.durationRangeFor(0)
                    val c2Range = RelaySamplingParams.durationRangeFor(1)
                    val c3Range = RelaySamplingParams.durationRangeFor(2)
                    Text(
                        text = if (selectedTab == 0) {
                            "目标主题：water/$stationName/config/duration/1..3（次氯酸钠 ${c1Range.first}~${c1Range.last} 分，碳源 ${c2Range.first}~${c2Range.last} 分，铁盐 ${c3Range.first}~${c3Range.last} 分）"
                        } else {
                            "目标主题：water/$stationName/config/pump_time/1..3（单位：秒，范围 ${RelaySamplingParams.MIN_PUMP_SEC}~${RelaySamplingParams.MAX_PUMP_SEC} 秒）"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                channelMeta.forEachIndexed { idx, (badge, name, color) ->
                    if (selectedTab == 0) {
                        val range = RelaySamplingParams.durationRangeFor(idx)
                        ChannelParamCard(
                            badge = badge,
                            name = name,
                            badgeColor = color,
                            value = params.durationMinutes[idx],
                            unit = "分钟",
                            minVal = range.first,
                            maxVal = range.last,
                            onValueChange = { viewModel.updateDuration(idx, it) }
                        )
                    } else {
                        ChannelParamCard(
                            badge = badge,
                            name = name,
                            badgeColor = color,
                            value = params.pumpTimeSeconds[idx],
                            unit = "秒",
                            minVal = RelaySamplingParams.MIN_PUMP_SEC,
                            maxVal = RelaySamplingParams.MAX_PUMP_SEC,
                            onValueChange = { viewModel.updatePumpTime(idx, it) }
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val sent = viewModel.saveAndPublishAll()
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (sent) "已保存并下发 3 通道采样参数至继电器网关"
                            else "已保存至本地，但 MQTT 未连接，暂未下发至设备"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = if (isConnected) "保存并下发至继电器网关" else "保存至本地（MQTT 未连接）",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun ChannelParamCard(
    badge: String,
    name: String,
    badgeColor: Color,
    value: Int,
    unit: String,
    minVal: Int,
    maxVal: Int,
    onValueChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(badge, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "$value $unit",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Slider(
                value = value.coerceIn(minVal, maxVal).toFloat(),
                onValueChange = { onValueChange(it.roundToInt()) },
                valueRange = minVal.toFloat()..maxVal.toFloat(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("$minVal $unit", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$maxVal $unit", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
