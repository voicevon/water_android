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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.von.detection.MutationDetector
import com.water.von.ui.viewmodel.CameraSettingsViewModel
import java.util.Locale

/**
 * 摄像头巡视与图像突变检测配置页面（纯粹配置页，远程重启已收口至工作台）
 */
@Composable
fun CameraSettingsScreen(viewModel: CameraSettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.reload()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "摄像头巡视与突变检测配置",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        ) {
            Text(
                text = "📷 相机平时处于待命状态，收到拍照指令即拍摄上传。开启异物突变检测后，手机端将按设定周期下发巡视拍照并同步开启相机守护开关。",
                modifier = Modifier.padding(12.dp),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        HorizontalDivider()

        Text(
            text = "突变检测总开关",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.secondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                Text("启用摄像头入侵检测", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "开启后定时拍照并分析图像变化，检测到物体进入视野时报警。\n对应 ESP32 参数：mut_enable",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = config.enabled,
                onCheckedChange = { viewModel.setEnabled(it) }
            )
        }

        HorizontalDivider()

        Text(
            text = "检测/定时拍照间隔",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.secondary
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("拍照间隔 (Interval)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "每隔多少秒下发一次巡视拍照（范围 5~300 秒）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = formatInterval(config.intervalSec),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Slider(
                value = config.intervalSec.toFloat(),
                onValueChange = { viewModel.setIntervalSec(it.toInt()) },
                valueRange = 5f..300f,
                steps = 58,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("5 秒", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("5 分钟", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalDivider()

        Text(
            text = "检测灵敏度参数",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.secondary
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("网格偏差阈值", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "单个 8×8 网格三通道归一化偏差率超过此值计入变化网格（0.05~0.50）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = String.format(Locale.US, "%d%%  (%.2f)", config.blockThreshPct, config.blockThresh),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Slider(
                value = config.blockThreshPct.toFloat(),
                onValueChange = { viewModel.setBlockThreshPct(it.toInt()) },
                valueRange = 5f..50f,
                steps = 44,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("5%  极灵敏", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("50%  低灵敏", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("最少变化网格数", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "超阈值网格数 ≥ 此值时触发报警（共 64 格，范围 1~32）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${config.minBlocks} / ${MutationDetector.MD_GRID_COUNT} 格",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Slider(
                value = config.minBlocks.toFloat(),
                onValueChange = { viewModel.setMinBlocks(it.toInt()) },
                valueRange = 1f..32f,
                steps = 30,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("1 格  极灵敏", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("32 格  低灵敏", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalDivider()

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("🧠 算法说明", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    "• 8×8 网格：图像均分为 64 个区域逐区计算颜色变化\n" +
                        "• 全局光照归一化：自动适应白天/黑夜光线变化\n" +
                        "• 20 帧滑动窗口：前 20 帧为预热期，仅积累基线不报警\n" +
                        "• 持续自适应：每帧更新移动均值，适应缓慢环境漂移",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = {
                viewModel.saveAndSync()
                Toast.makeText(context, "相机配置已保存并同步下发至 ESP32", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("保存配置并同步下发至相机", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

private fun formatInterval(sec: Int): String = when {
    sec < 60 -> "${sec} 秒"
    sec % 60 == 0 -> "${sec / 60} 分钟"
    else -> "${sec / 60} 分 ${sec % 60} 秒"
}
