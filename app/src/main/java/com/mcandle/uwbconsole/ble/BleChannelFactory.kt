package com.mcandle.uwbconsole.ble

import android.content.Context

// UI 가 android.bluetooth 를 import 하지 않도록 구현체 선택을 ble/ 안에서 감싼다 (P1).
// 선택 기준은 설정(AppSettings.simulateBle) — UWB 쪽 선택과 독립이다.

/** 설정에 따라 BleOobChannel 구현체를 만든다 (시뮬=폰 없이 OOB 흐름 재현). */
fun createBleOobChannel(context: Context, useSimulator: Boolean): BleOobChannel =
    if (useSimulator) SimulatorBleOobChannel() else AndroidBleOobChannel(context)
