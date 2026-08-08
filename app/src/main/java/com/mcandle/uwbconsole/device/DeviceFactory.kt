package com.mcandle.uwbconsole.device

import android.content.Context
import android.hardware.usb.UsbManager

// P6: 시뮬레이터↔실물 전환은 빌드 플레이버(BuildConfig.USE_SIMULATOR)로 — 소스 수정 금지.
// UI 가 android.hardware.usb 를 import 하지 않도록 생성·포트 조회를 device/ 에서 감싼다 (P1).

/** 빌드 설정에 따라 RadarDevice 구현체를 만든다 (수신 워치독 데코레이터 포함 — 005 T101). */
fun createRadarDevice(context: Context, useSimulator: Boolean): RadarDevice {
    val inner = if (useSimulator) {
        SimulatorDevice()
    } else {
        UsbSerialDevice(context.getSystemService(Context.USB_SERVICE) as UsbManager)
    }
    return WatchdogRadarDevice(inner)
}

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

/** 빌드 설정에 따라 선택 가능한 포트 목록을 반환한다. */
fun listRadarPorts(context: Context, useSimulator: Boolean): List<String> =
    if (useSimulator) {
        SimulatorDevice.listPorts()
    } else {
        UsbSerialDevice.listPorts(context.getSystemService(Context.USB_SERVICE) as UsbManager)
    }
