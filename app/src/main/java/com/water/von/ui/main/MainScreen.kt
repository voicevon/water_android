package com.water.von.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.water.von.MainActivity
import com.water.von.data.AppStateRepository
import com.water.von.ui.screens.CameraSettingsScreen
import com.water.von.ui.screens.ConfigScreen
import com.water.von.ui.screens.DeviceHubScreen
import com.water.von.ui.screens.LogsScreen
import com.water.von.ui.screens.NetworkLogsScreen
import com.water.von.ui.screens.RelaySettingsScreen
import com.water.von.ui.screens.SensorDebugScreen
import com.water.von.ui.screens.StationSettingsScreen

/**
 * 主容器页面 MainScreen
 * 整合底部导航栏与二级配置页返回栈（全局竖屏锁定）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    var currentRoute by rememberSaveable { mutableStateOf(AppRoute.DEVICE_HUB) }
    var lastPrimaryTab by rememberSaveable { mutableStateOf(AppRoute.DEVICE_HUB) }
    var showMenu by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSensorDebugWindow by rememberSaveable { mutableStateOf(MainActivity.showSensorDebugOnLaunch) }

    fun navigateTo(route: AppRoute) {
        if (route.isPrimaryTab) {
            lastPrimaryTab = route
        }
        currentRoute = route
    }

    BackHandler(enabled = !currentRoute.isPrimaryTab) {
        currentRoute = lastPrimaryTab
    }

    LaunchedEffect(MainActivity.showSensorDebugOnLaunch) {
        if (MainActivity.showSensorDebugOnLaunch) {
            showSensorDebugWindow = true
        }
    }

    val stationTitle by AppStateRepository.stationChineseName.collectAsState()

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("关于本系统", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("污水厂药液自动采样维护系统 V2.2 (Admin)")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("当前站点：$stationTitle")
                    Text("技术支持：冯工")
                    Text("电话：13306400990")
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text("确定")
                }
            }
        )
    }

    if (showSensorDebugWindow) {
        SensorDebugScreen(
            onDismissRequest = {
                showSensorDebugWindow = false
                MainActivity.showSensorDebugOnLaunch = false
            }
        )
    }

    val topBarTitle = currentRoute.title ?: stationTitle

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = topBarTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                },
                navigationIcon = {
                    if (!currentRoute.isPrimaryTab) {
                        IconButton(onClick = { currentRoute = lastPrimaryTab }) {
                            Text(
                                text = "❮",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                actions = {
                    IconButton(onClick = { showMenu = true }) {
                        Text(
                            text = "⋮",
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("🛠️ 硬件设备工作台") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.DEVICE_HUB)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("⏱️ 继电器采样参数") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.RELAY_SETTINGS)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📈 热脉冲温度波形监控") },
                            onClick = {
                                showMenu = false
                                showSensorDebugWindow = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📷 摄像头定时拍照") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.CAMERA_SETTINGS)
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("⚙️ 站点本地配置") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.STATION_SETTINGS)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("☁️ 云端网络配置") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.CONFIG)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🌐 网络诊断日志") },
                            onClick = {
                                showMenu = false
                                navigateTo(AppRoute.NETWORK_LOGS)
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("ℹ️ 关于本系统") },
                            onClick = {
                                showMenu = false
                                showAboutDialog = true
                            }
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentRoute == AppRoute.DEVICE_HUB,
                    onClick = { navigateTo(AppRoute.DEVICE_HUB) },
                    icon = { Text("🛠️", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("工作台", fontWeight = FontWeight.Bold) }
                )
                NavigationBarItem(
                    selected = currentRoute == AppRoute.LOGS,
                    onClick = { navigateTo(AppRoute.LOGS) },
                    icon = { Text("📂", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("日志", fontWeight = FontWeight.Bold) }
                )
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            when (currentRoute) {
                AppRoute.DEVICE_HUB -> DeviceHubScreen(
                    onOpenSensorDebug = { showSensorDebugWindow = true },
                    onOpenCameraSettings = { navigateTo(AppRoute.CAMERA_SETTINGS) },
                    onOpenRelaySettings = { navigateTo(AppRoute.RELAY_SETTINGS) }
                )
                AppRoute.LOGS -> LogsScreen()
                AppRoute.RELAY_SETTINGS -> RelaySettingsScreen()
                AppRoute.CONFIG -> ConfigScreen()
                AppRoute.NETWORK_LOGS -> NetworkLogsScreen()
                AppRoute.STATION_SETTINGS -> StationSettingsScreen()
                AppRoute.CAMERA_SETTINGS -> CameraSettingsScreen()
            }
        }
    }
}
