package com.water.von.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.von.ui.viewmodel.ConfigViewModel

/**
 * MQTT 通信连接调试配置页 ConfigScreen
 * 提供 MQTT 连接参数表单
 */
@Composable
fun ConfigScreen(viewModel: ConfigViewModel = viewModel()) {
    val context = LocalContext.current
    val brokerIp by viewModel.brokerIp.collectAsState()
    val brokerPortText by viewModel.brokerPortText.collectAsState()
    val username by viewModel.username.collectAsState()
    val password by viewModel.password.collectAsState()
    val clientId by viewModel.clientId.collectAsState()
    val isConnected by viewModel.isConnected.collectAsState()

    val portInt = brokerPortText.toIntOrNull()
    val isPortError = brokerPortText.isNotEmpty() && (portInt == null || portInt !in 1..65535)

    var isPasswordVisible by remember { mutableStateOf(false) }
    val mainScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(mainScrollState),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "云端服务器参数",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        // 1. MQTT 参数表单
        OutlinedTextField(
            value = brokerIp,
            onValueChange = { viewModel.updateBrokerIp(it) },
            label = { Text("服务器域名或IP地址") },
            placeholder = { Text("例如 voicevon.vicp.io") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = brokerPortText,
            onValueChange = { viewModel.updateBrokerPortText(it) },
            label = { Text("端口号") },
            placeholder = { Text("1883") },
            isError = isPortError,
            supportingText = if (isPortError) {
                { Text("请输入 1~65535 之间的有效端口号") }
            } else null,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = clientId,
            onValueChange = { viewModel.updateClientId(it) },
            label = { Text("客户端 ID 前缀 (可选)") },
            placeholder = { Text("留空自动生成；填写时自动附加唯一后缀防冲突") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = username,
            onValueChange = { viewModel.updateUsername(it) },
            label = { Text("认证用户名") },
            placeholder = { Text("Username") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(8.dp)
        )

        OutlinedTextField(
            value = password,
            onValueChange = { viewModel.updatePassword(it) },
            label = { Text("密码") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                    Text(if (isPasswordVisible) "隐藏" else "显示")
                }
            },
            shape = RoundedCornerShape(8.dp)
        )

        // 2. 连接/保存控制大按钮
        Button(
            onClick = {
                if (!viewModel.saveAndConnect()) {
                    Toast.makeText(context, "请输入有效端口号 (1~65535)", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = if (isConnected) "应用并重启连接" else "保存并建立连接",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }

    }
}
