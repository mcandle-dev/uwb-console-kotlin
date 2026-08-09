package com.mcandle.uwbconsole

import android.content.Context

// P6 보완 — 빌드 플레이버(BuildConfig.USE_SIMULATOR)는 "기본값" 으로만 쓰고,
// 실제 시뮬/실물 선택은 설정 화면에서 런타임으로 바꾼다 (소스 수정 없이 전환한다는 원칙은 유지).
// UWB(레이더)와 BLE(OOB)를 따로 고를 수 있어야 한다: 예) UWB 만 시뮬 → OOB 는 실물 폰과 통신.

private const val PREFS_NAME = "uwb_console_settings"
private const val KEY_SIM_UWB = "simulate_uwb"
private const val KEY_SIM_BLE = "simulate_ble"
private const val KEY_UWB_TRANSPORT = "uwb_transport"

/**
 * 실물 UWB 보드와 말하는 방식 — 007 T505.
 *
 * DWM3001CDK 의 DW3_QM33 SDK 펌웨어는 [UCI] 다. 텍스트 CLI 는 `DIST:`/`ANGLE:` 라인을
 * 내보내는 펌웨어용 경로로 남긴다 (constitution P10-a 의 두 갈래).
 */
enum class UwbTransport {
    /** UCI 바이너리 — 세션을 직접 세운다 (실측 경로, 기본값). */
    UCI,

    /** 텍스트 라인 CLI — `START`/`STOP` 명령 + `DIST:` 라인 수신. */
    TEXT_CLI,
}

/** 시뮬/실물 조합. 둘 다 시뮬이면 전체 시뮬, 하나만 시뮬이면 혼합 모드다. */
data class AppSettings(
    val simulateUwb: Boolean,
    val simulateBle: Boolean,
    val uwbTransport: UwbTransport = UwbTransport.UCI,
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
        val transport = prefs.getString(KEY_UWB_TRANSPORT, null)
            ?.let { name -> UwbTransport.entries.firstOrNull { it.name == name } }
            ?: default.uwbTransport
        return AppSettings(
            simulateUwb = prefs.getBoolean(KEY_SIM_UWB, default.simulateUwb),
            simulateBle = prefs.getBoolean(KEY_SIM_BLE, default.simulateBle),
            uwbTransport = transport,
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_SIM_UWB, settings.simulateUwb)
            .putBoolean(KEY_SIM_BLE, settings.simulateBle)
            .putString(KEY_UWB_TRANSPORT, settings.uwbTransport.name)
            .apply()
    }
}
