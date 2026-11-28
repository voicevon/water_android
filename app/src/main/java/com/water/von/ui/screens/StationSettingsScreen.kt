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
import com.water.von.ui.viewmodel.StationSettingsViewModel

/**
 * 站点本地配置页面（纯粹配置页，远程重启已收口至工作台）
 */
@Composable
fun StationSettingsScreen(viewModel: StationSettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsState()
    val isMqttDebuggingActive by viewModel.isMqttDebuggingActive.collectAsState()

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
            text = "站点本地配置",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        if (isMqttDebuggingActive) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Text(
                    text = "ℹ️ 传感器调试正在运行。点击【停止调试并保存配置】将自动停止调试并立即生效。",
                    modifier = Modifier.padding(12.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Text(
                    text = "📝 站点英文名用于 MQTT 主题前缀与节点过滤，站点中文名用于顶部标题栏显示。",
                    modifier = Modifier.padding(12.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        OutlinedTextField(
            value = config.englishName,
            onValueChange = { viewModel.setEnglishName(it) },
            label = { Text("站点英文名 (设备标识)") },
            placeholder = { Text("例如: home") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = config.chineseName,
            onValueChange = { viewModel.setChineseName(it) },
            label = { Text("站点中文名 (系统标题)") },
            placeholder = { Text("例如: 工厂之家") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(8.dp)
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        SettingSwitchRow(
            title = "弹出通知消息框",
            subtitle = "有异常报警时，系统是否通过通知横幅进行强提醒",
            checked = config.showNotificationPopup,
            onCheckedChange = { viewModel.setShowNotificationPopup(it) }
        )

        SettingSwitchRow(
            title = "使用声音通知",
            subtitle = "收到报警通知时，是否伴随铃声与 TTS 语音播报",
            checked = config.useNotificationSound,
            onCheckedChange = { viewModel.setUseNotificationSound(it) }
        )

        SettingSwitchRow(
            title = "使用 GPS 定位",
            subtitle = "BLE 扫描调试时是否同时申请定位权限（Android 11 及以下必需）",
            checked = config.useGpsPositioning,
            onCheckedChange = { viewModel.setUseGpsPositioning(it) }
        )

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                viewModel.save()
                Toast.makeText(context, "本地配置已保存，立即生效", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = if (isMqttDebuggingActive) "停止调试并保存配置" else "保存配置",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
