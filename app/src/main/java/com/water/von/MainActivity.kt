package com.water.von

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.water.von.service.MqttBus
import com.water.von.service.MqttCommand
import com.water.von.service.MqttService
import com.water.von.theme.Theme
import com.water.von.ui.main.MainScreen

/**
 * 应用主 Activity
 * 负责运行时通知权限申请、电池优化白名单引导、启动 MQTT 前台常驻服务以及直达主界面
 */
class MainActivity : ComponentActivity() {

    companion object {
        var showSensorDebugOnLaunch by mutableStateOf(false)
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Toast.makeText(this, "通知权限已启用，服务运行状态正常", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "警告：未开启通知权限，异常日志报警将无法即时提示！", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        enableEdgeToEdge()

        checkAndRequestNotificationPermission()
        checkAndRequestBatteryOptimizationExemption()
        MqttService.startService(this)

        setContent {
            Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        MqttBus.sendCommand(MqttCommand.RefreshPhotoOnForeground)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("open_sensor_debug", false) == true) {
            showSensorDebugOnLaunch = true
        }
    }

    private fun checkAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(permission)
            }
        }
    }

    private fun checkAndRequestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            AlertDialog.Builder(this)
                .setTitle("需要关闭电池优化")
                .setMessage(
                    "为确保手机休眠期间实时收到污水告警，\n" +
                        "请在下一页面中将本应用设置为【不限制后台活动】。\n\n" +
                        "（如拒绝，手机休眠超过 5 分钟后可能漏报告警）"
                )
                .setPositiveButton("去设置") { _, _ ->
                    startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                .setNegativeButton("暂时跳过", null)
                .show()
        }
    }
}
