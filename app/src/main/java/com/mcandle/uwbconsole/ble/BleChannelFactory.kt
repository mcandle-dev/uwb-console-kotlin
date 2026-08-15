package com.mcandle.uwbconsole.ble

import android.content.Context
import com.mcandle.uwbconsole.AppSettings
import com.mcandle.uwbconsole.BleMode

// UI 가 android.bluetooth 를 import 하지 않도록 구현체 선택을 ble/ 안에서 감싼다 (P1).
// 선택 기준은 설정(simulateBle + bleMode) — UWB 쪽 선택과 독립이다 (008 D3).

/**
 * ADVERTISE(콘솔 송출) payload 재료 — 보드 MAC 표시 문자열 + Session ID.
 * ble/ 는 device/(UciParams) 를 참조하지 않으므로 호출자(MainActivity)가 조립해 넘긴다 (008 D3).
 */
data class OobAdvertiseInfo(val address: String, val sessionId: Long)

/** 설정에 따라 BleOobChannel 구현체를 만든다 (시뮬 = 폰 없이 3모드 흐름 재현). */
fun createBleOobChannel(
    context: Context,
    settings: AppSettings,
    advertiseInfo: OobAdvertiseInfo? = null,
): BleOobChannel = when {
    settings.simulateBle -> SimulatorBleOobChannel(mode = settings.bleMode)
    settings.bleMode == BleMode.SCANNER -> AndroidBleOobChannel(context)
    settings.bleMode == BleMode.GATT_SERVER -> GattServerBleOobChannel(
        context = context,
        // BOARD_INFO(Read) 로 제공할 보드 정보 — ADVERTISE payload 와 동일 재료 (009 D3)
        boardInfoPayload = advertiseInfo?.let { buildOobInfo(it.address, it.sessionId) },
    )
    else -> BeaconBleOobChannel(
        context = context,
        mode = settings.bleMode,
        advertisePayload = advertiseInfo?.let { buildOobInfo(it.address, it.sessionId) },
    )
}
