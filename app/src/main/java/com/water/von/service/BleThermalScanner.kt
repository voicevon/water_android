package com.water.von.service

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.water.von.data.AppStateRepository
import com.water.von.data.ThermalDataStore
import com.water.von.utils.ThermalProtocolParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * BLE 热脉冲广播扫描器：
 * - 使用厂商 ID 0xFFFF 过滤（支持息屏后台扫描）
 * - 自动 seqNum 去重、15 分钟无数据超时保护、30 分钟 WakeLock 上限保护
 */
class BleThermalScanner(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val alarmController: AlarmController,
    private val dataStore: ThermalDataStore,
    private val onConsoleLog: (String) -> Unit
) {
    companion object {
        private const val TAG = "BleThermalScanner"
        private const val MANUFACTURER_ID = 0xFFFF
        private const val BLE_TIMEOUT_MS = 15 * 60 * 1000L
        private const val WAKELOCK_MAX_MS = 30 * 60 * 1000L
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var bleScanCallback: ScanCallback? = null
    private var bleLastSeqNum = -1
    private var bleTimeoutJob: Job? = null

    fun start() {
        if (AppStateRepository.isBleScanning.value) {
            onConsoleLog("BLE 后台扫描已在运行中")
            return
        }

        val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            onConsoleLog("启动 BLE 扫描失败: 蓝牙未开启或不支持")
            return
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            onConsoleLog("启动 BLE 扫描失败: 无法获取 BluetoothLeScanner")
            return
        }

        bleScanner = scanner
        AppStateRepository.setBleScanning(true)
        onConsoleLog("启动 BLE 后台扫描...")

        acquireWakeLock()
        bleLastSeqNum = -1
        alarmController.resetBleStates()
        resetTimeoutTimer()

        val filter = ScanFilter.Builder()
            .setManufacturerData(MANUFACTURER_ID, byteArrayOf(), byteArrayOf())
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        bleScanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val record = result?.scanRecord ?: return

                // 1. 解析 BLE Scan Response (0xFFFE) 中的固件结算周期特征点（与 seqNum 独立，按 cycleId 去重）
                record.getManufacturerSpecificData(ThermalProtocolParser.BLE_COMPANY_ID_SCAN_RSP)?.let { rspData ->
                    val cyclePt = ThermalProtocolParser.parseBleScanResponse(rspData)
                    if (cyclePt != null && AppStateRepository.appendBleCyclePoint(cyclePt)) {
                        dataStore.markBleDirty()
                    }
                }

                // 2. 解析主广播包 (0xFFFF) 的 1Hz 实时温度/加热/状态
                val data = record.getManufacturerSpecificData(MANUFACTURER_ID) ?: return
                val frame = ThermalProtocolParser.parseBleManufacturerData(data) ?: return
                if (frame.seqNum == bleLastSeqNum) return
                bleLastSeqNum = frame.seqNum

                resetTimeoutTimer()
                AppStateRepository.setLatestThermalFrame(frame)
                AppStateRepository.incrementBlePacketCount()

                for (i in 0 until 3) {
                    val pt = frame.channels[i]
                    AppStateRepository.appendBleThermalPoint(i, pt)
                    alarmController.processThermalChannel("BLE", i, pt)
                }
                dataStore.markBleDirty()
            }

            override fun onScanFailed(errorCode: Int) {
                onConsoleLog("BLE 后台扫描失败, 错误码: $errorCode")
            }
        }

        try {
            bleScanner?.startScan(listOf(filter), settings, bleScanCallback)
            onConsoleLog("已开始 BLE 后台过滤扫描 (ManufacturerData=0xFFFF)")
        } catch (e: SecurityException) {
            onConsoleLog("启动 BLE 扫描失败: 权限不足 SecurityException")
            stop()
        } catch (e: Exception) {
            onConsoleLog("启动 BLE 扫描失败: ${e.message}")
            stop()
        }
    }

    fun stop() {
        if (!AppStateRepository.isBleScanning.value) return
        AppStateRepository.setBleScanning(false)
        onConsoleLog("停止 BLE 后台扫描...")

        try {
            if (bleScanner != null && bleScanCallback != null) {
                bleScanner?.stopScan(bleScanCallback)
                onConsoleLog("已停止 BLE 扫描器")
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "停止扫描失败: 权限不足 SecurityException")
        } catch (e: Exception) {
            Log.e(TAG, "停止扫描失败: ${e.message}")
        }
        bleScanCallback = null
        bleScanner = null

        bleTimeoutJob?.cancel()
        bleTimeoutJob = null
        releaseWakeLock()
        dataStore.flushNow()
    }

    private fun acquireWakeLock() {
        try {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "von:BleScanWakeLock")
            }
            wakeLock?.acquire(WAKELOCK_MAX_MS)
            onConsoleLog("已获取 BLE PARTIAL_WAKE_LOCK 唤醒锁")
        } catch (e: Exception) {
            Log.e(TAG, "获取 BLE WakeLock 失败: ${e.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
                onConsoleLog("已释放 BLE WakeLock 唤醒锁")
            }
        } catch (e: Exception) {
            Log.e(TAG, "释放 BLE WakeLock 失败: ${e.message}")
        }
        wakeLock = null
    }

    private fun resetTimeoutTimer() {
        bleTimeoutJob?.cancel()
        bleTimeoutJob = scope.launch {
            delay(BLE_TIMEOUT_MS)
            onConsoleLog("触发 15 分钟无 BLE 数据超时保护，自动关闭扫描")
            stop()
        }
    }
}
