package com.mcandle.uwbconsole

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.mcandle.uwbconsole.ble.OobAdvertiseInfo
import com.mcandle.uwbconsole.ble.createBleOobChannel
import com.mcandle.uwbconsole.device.uci.UciParams
import com.mcandle.uwbconsole.device.LOG_DIR_NAME
import com.mcandle.uwbconsole.device.LogFileWriter
import com.mcandle.uwbconsole.device.UsbAutoReconnector
import com.mcandle.uwbconsole.device.createRadarDevice
import com.mcandle.uwbconsole.device.ensureUsbPermission
import com.mcandle.uwbconsole.device.listRadarPorts
import com.mcandle.uwbconsole.ui.ConsoleScreen
import com.mcandle.uwbconsole.ui.ConsoleViewModel
import java.io.File
import kotlinx.coroutines.launch

// 원본 main.py 대응 — 시뮬/실물 선택은 설정 화면(AppSettings)에서, 기본값만 빌드 플레이버에서 가져온다.

class MainActivity : ComponentActivity() {

    private val settingsStore by lazy { SettingsStore(applicationContext) }

    private val viewModel: ConsoleViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ConsoleViewModel(
                    initialSettings = settingsStore.load(),
                    deviceFactory = { s -> createRadarDevice(applicationContext, s) },
                    bleFactory = { s -> createBleOobChannel(applicationContext, s, boardAdvertiseInfo()) },
                    portProvider = { s ->
                        listRadarPorts(applicationContext, s.simulateUwb).firstOrNull()
                    },
                    usbPermissionRequester = { port -> ensureUsbPermission(applicationContext, port) },
                    settingsSaver = settingsStore::save,
                    logSaver = { lines ->
                        LogFileWriter(File(filesDir, LOG_DIR_NAME)).save(lines)?.absolutePath
                    },
                ) as T
        }
    }

    private var reconnector: UsbAutoReconnector? = null

    private val blePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* 거부해도 앱은 계속 동작 (P8) */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // 시스템 바 투명 + 인셋은 ConsoleScreen 의 safeDrawingPadding 이 처리
        super.onCreate(savedInstanceState)

        // 설정으로 디바이스가 교체될 때마다 자동 재연결기를 새 인스턴스에 다시 붙인다 (005 T102)
        lifecycleScope.launch {
            viewModel.deviceFlow.collect { device ->
                reconnector?.stop()
                reconnector = null
                if (viewModel.settings.value.simulateUwb) return@collect
                reconnector = UsbAutoReconnector(
                    context = applicationContext,
                    device = device,
                    scope = lifecycleScope,
                    portProvider = {
                        listRadarPorts(applicationContext, useSimulator = false).firstOrNull()
                    },
                    ensurePermission = { port -> ensureUsbPermission(applicationContext, port) },
                ).also { it.start() }
            }
        }
        // 실물 OOB 를 고른 순간 BLE 런타임 권한을 확보한다 (미보유 시 스캔이 조용히 실패 — P8)
        // ADVERTISE·GATT_SERVER 모드는 송출 권한이 추가로 필요하다 (008 T202, 009 T202)
        lifecycleScope.launch {
            viewModel.settings.collect { s ->
                if (!s.simulateBle) {
                    requestBlePermissionsIfNeeded(
                        advertise = s.bleMode == BleMode.ADVERTISE || s.bleMode == BleMode.GATT_SERVER,
                    )
                }
            }
        }

        setContent {
            ConsoleScreen(viewModel = viewModel)
        }
    }

    override fun onDestroy() {
        reconnector?.stop()
        super.onDestroy()
    }

    /**
     * ADVERTISE(콘솔 송출) payload 재료 — 보드 MAC + Session ID (008 D3, T202 에서 사용).
     * 표시 문자열 순서 = 와이어 LE 순서 (`destMacToUci` 의 역변환 — 반전 함정 주의).
     */
    private fun boardAdvertiseInfo() = OobAdvertiseInfo(
        address = "%02X:%02X".format(
            UciParams.DEVICE_MAC_ADDRESS and 0xFF,
            (UciParams.DEVICE_MAC_ADDRESS shr 8) and 0xFF,
        ),
        sessionId = UciParams.SESSION_ID,
    )

    private fun requestBlePermissionsIfNeeded(advertise: Boolean = false) {
        val wanted = buildList {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
            if (advertise) add(Manifest.permission.BLUETOOTH_ADVERTISE)
        }
        val needed = wanted
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) blePermissionLauncher.launch(needed.toTypedArray())
    }
}
