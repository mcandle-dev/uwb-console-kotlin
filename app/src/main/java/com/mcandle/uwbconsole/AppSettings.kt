package com.mcandle.uwbconsole

import android.content.Context

// P6 보완 — 빌드 플레이버(BuildConfig.USE_SIMULATOR)는 "기본값" 으로만 쓰고,
// 실제 시뮬/실물 선택은 설정 화면에서 런타임으로 바꾼다 (소스 수정 없이 전환한다는 원칙은 유지).
// UWB(레이더)와 BLE(OOB)를 따로 고를 수 있어야 한다: 예) UWB 만 시뮬 → OOB 는 실물 폰과 통신.

private const val PREFS_NAME = "uwb_console_settings"
private const val KEY_SIM_UWB = "simulate_uwb"
private const val KEY_SIM_BLE = "simulate_ble"

/** 시뮬/실물 조합. 둘 다 시뮬이면 전체 시뮬, 하나만 시뮬이면 혼합 모드다. */
data class AppSettings(
    val simulateUwb: Boolean,
    val simulateBle: Boolean,
) {
    /** 전체 시뮬 여부 (하네스 규칙의 "시뮬레이터로 먼저 확인" 상태). */
    val isFullSimulation: Boolean get() = simulateUwb && simulateBle

    /** 상태 칩에 쓰는 짧은 라벨. */
    val label: String get() = when {
        simulateUwb && simulateBle -> "SIM"
        simulateUwb -> "SIM UWB / 실물 OOB"
        simulateBle -> "실물 UWB / SIM OOB"
        else -> "REAL"
    }

    companion object {
        /** 빌드 플레이버 기본값 (sim 플레이버 = 전체 시뮬). */
        fun fromBuildConfig(): AppSettings =
            AppSettings(simulateUwb = BuildConfig.USE_SIMULATOR, simulateBle = BuildConfig.USE_SIMULATOR)
    }
}

/** 설정 영속화 (SharedPreferences) — 최초 실행 시 빌드 플레이버 기본값을 쓴다. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val default = AppSettings.fromBuildConfig()
        return AppSettings(
            simulateUwb = prefs.getBoolean(KEY_SIM_UWB, default.simulateUwb),
            simulateBle = prefs.getBoolean(KEY_SIM_BLE, default.simulateBle),
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_SIM_UWB, settings.simulateUwb)
            .putBoolean(KEY_SIM_BLE, settings.simulateBle)
            .apply()
    }
}
