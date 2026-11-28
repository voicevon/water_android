package com.water.von.ui.main

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.water.von.MainActivity
import com.water.von.data.AppStateRepository
import com.water.von.ui.screens.CameraSettingsScreen
import com.water.von.ui.screens.ConfigScreen
import com.water.von.ui.screens.DeviceHubScreen
import com.water.von.ui.screens.LogsScreen
import com.water.von.ui.screens.MonitorScreen
import com.water.von.ui.screens.NetworkLogsScreen
import com.water.von.ui.screens.RelaySettingsScreen
import com.water.von.ui.screens.SensorDebugScreen
import com.water.von.ui.screens.StationSettingsScreen

/**
 * 主容器页面 MainScreen
 * 整合底部/横屏侧边导航栏与二级配置页返回栈
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var currentRoute by remember { mutableStateOf(AppRoute.MONITOR) }
    var lastPrimaryTab by remember { mutableStateOf(AppRoute.MONITOR) }
    var showMenu by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSensorDebugWindow by remember { mutableStateOf(MainActivity.showSensorDebugOnLaunch) }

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
                    Text("污水厂药液自动采样监控系统 V2.2")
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
                modifier = if (isLandscape) Modifier.height(36.dp) else Modifier,
                title = {
                    Text(
                        text = topBarTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isLandscape) 14.sp else 20.sp
                    )
                },
                navigationIcon = {
                    if (!currentRoute.isPrimaryTab) {
                        IconButton(
                            onClick = { currentRoute = lastPrimaryTab },
                            modifier = if (isLandscape) Modifier.size(36.dp) else Modifier
                        ) {
                            Text(
                                text = "❮",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isLandscape) 16.sp else 22.sp
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                windowInsets = if (isLandscape) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets,
                actions = {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = if (isLandscape) Modifier.size(36.dp) else Modifier
                    ) {
                        Text(
                            text = "⋮",
                            fontSize = if (isLandscape) 18.sp else 24.sp,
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
                            text = { Text("📷 摄像头突变配置") },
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
            if (!isLandscape) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == AppRoute.MONITOR,
                        onClick = { navigateTo(AppRoute.MONITOR) },
                        icon = { Text("📊", style = MaterialTheme.typography.titleLarge) },
                        label = { Text("监控", fontWeight = FontWeight.Bold) }
                    )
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
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding()
                )
        ) {
            if (isLandscape) {
                LandscapeNavRail(
                    currentRoute = currentRoute,
                    onSelect = ::navigateTo
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .padding(
                        start = if (isLandscape) 0.dp else innerPadding.calculateStartPadding(LayoutDirection.Ltr),
                        end = innerPadding.calculateEndPadding(LayoutDirection.Ltr)
                    ),
                color = MaterialTheme.colorScheme.background
            ) {
                when (currentRoute) {
                    AppRoute.MONITOR -> MonitorScreen()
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
}

@Composable
private fun LandscapeNavRail(
    currentRoute: AppRoute,
    onSelect: (AppRoute) -> Unit
) {
    Surface(
        modifier = Modifier
            .width(48.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(1f))
            LandscapeRailItem("监控", "📊", currentRoute == AppRoute.MONITOR) { onSelect(AppRoute.MONITOR) }
            Spacer(modifier = Modifier.height(10.dp))
            LandscapeRailItem("硬件", "🛠️", currentRoute == AppRoute.DEVICE_HUB) { onSelect(AppRoute.DEVICE_HUB) }
            Spacer(modifier = Modifier.height(10.dp))
            LandscapeRailItem("日志", "📂", currentRoute == AppRoute.LOGS) { onSelect(AppRoute.LOGS) }
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun LandscapeRailItem(
    label: String,
    icon: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = icon, fontSize = 18.sp, color = color)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color)
    }
}
