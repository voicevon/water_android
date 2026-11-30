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
import com.water.von.ui.viewmodel.CameraSettingsViewModel

/**
 * 摄像头定时巡视拍照配置页面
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
            text = "摄像头定时巡视拍照配置",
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
                text = "📷 相机平时处于待命状态，收到拍照指令即拍摄上传。开启定时巡视拍照后，手机端将按设定间隔自动下发拍照指令并保存快照。",
                modifier = Modifier.padding(12.dp),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        HorizontalDivider()

        Text(
            text = "定时巡视开关",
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
                Text("启用定时巡视拍照", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "开启后按设定周期自动向摄像头下发拍照指令并归档快照。",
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
            text = "定时拍照间隔",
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

        Button(
            onClick = {
                viewModel.saveAndApply()
                Toast.makeText(context, "定时拍照配置已保存并生效", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("保存定时拍照配置", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

private fun formatInterval(sec: Int): String = when {
    sec < 60 -> "${sec} 秒"
    sec % 60 == 0 -> "${sec / 60} 分钟"
    else -> "${sec / 60} 分 ${sec % 60} 秒"
}
