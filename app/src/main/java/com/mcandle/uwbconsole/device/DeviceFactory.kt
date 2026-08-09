package com.mcandle.uwbconsole.device

import android.content.Context
import android.hardware.usb.UsbManager
import com.mcandle.uwbconsole.AppSettings
import com.mcandle.uwbconsole.UwbTransport

// P6-a/P6-b: 시뮬↔실물 전환은 설정(AppSettings)으로 — 소스 수정 금지. 플레이버는 최초 기본값만 준다.
// UI 가 android.hardware.usb 를 import 하지 않도록 생성·포트 조회를 device/ 에서 감싼다 (P1).

/**
 * 설정에 따라 RadarDevice 구현체를 만든다 (수신 워치독 데코레이터 포함 — 005 T101).
 *
 * 실물은 전송 방식이 두 갈래다 (constitution P10-a):
 * - [UwbTransport.UCI] — DW3_QM33 SDK 펌웨어. 세션을 직접 세운다 (실측 경로)
 * - [UwbTransport.TEXT_CLI] — `DIST:`/`ANGLE:` 라인을 내보내는 펌웨어
 */
fun createRadarDevice(context: Context, settings: AppSettings): RadarDevice {
    val inner = if (settings.simulateUwb) {
        SimulatorDevice()
    } else {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        when (settings.uwbTransport) {
            UwbTransport.UCI -> UciSerialDevice(usbManager)
            UwbTransport.TEXT_CLI -> UsbSerialDevice(usbManager)
        }
    }
    return WatchdogRadarDevice(inner)
}

/** 시뮬 여부만으로 만드는 기존 진입점 (텍스트 CLI 경로 — 테스트·구버전 호출용). */
fun createRadarDevice(context: Context, useSimulator: Boolean): RadarDevice =
    createRadarDevice(
        context,
        AppSettings(simulateUwb = useSimulator, simulateBle = useSimulator, uwbTransport = UwbTransport.TEXT_CLI),
    )

/**
 * connect() 전에 해당 포트의 USB 런타임 권한을 확보한다 (사용자 응답까지 suspend).
 *
 * UsbSerialDevice 는 권한이 없으면 로그만 남기고 끝나므로, 연결을 시도하는 쪽이 먼저 불러야 한다.
 * UI 가 android.hardware.usb 를 모르도록 UsbDevice 조회까지 device/ 안에서 끝낸다 (P1).
 */
suspend fun ensureUsbPermission(context: Context, port: String): Boolean {
    val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    val device = usbManager.deviceList.values.firstOrNull { it.deviceName == port } ?: return false
    return UsbPermission.request(context, device)
}

/** 설정에 따라 선택 가능한 포트 목록을 반환한다 (UCI/텍스트 모두 같은 USB 포트 목록). */
fun listRadarPorts(context: Context, useSimulator: Boolean): List<String> =
    if (useSimulator) {
        SimulatorDevice.listPorts()
    } else {
        UsbSerialDevice.listPorts(context.getSystemService(Context.USB_SERVICE) as UsbManager)
    }
