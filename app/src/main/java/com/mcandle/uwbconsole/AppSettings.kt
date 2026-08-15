package com.mcandle.uwbconsole

import android.content.Context

// P6 보완 — 빌드 플레이버(BuildConfig.USE_SIMULATOR)는 "기본값" 으로만 쓰고,
// 실제 시뮬/실물 선택은 설정 화면에서 런타임으로 바꾼다 (소스 수정 없이 전환한다는 원칙은 유지).
// UWB(레이더)와 BLE(OOB)를 따로 고를 수 있어야 한다: 예) UWB 만 시뮬 → OOB 는 실물 폰과 통신.

private const val PREFS_NAME = "uwb_console_settings"
private const val KEY_SIM_UWB = "simulate_uwb"
private const val KEY_SIM_BLE = "simulate_ble"
private const val KEY_UWB_TRANSPORT = "uwb_transport"
private const val KEY_BLE_MODE = "ble_mode"

/**
 * 실물 UWB 보드와 말하는 방식 — 007 T505.
 *
 * DWM3001CDK 의 DW3_QM33 SDK 펌웨어는 [UCI] 다. 텍스트 CLI 는 `DIST:`/`ANGLE:` 라인을
 * 내보내는 펌웨어용 경로로 남긴다 (constitution P10-a 의 두 갈래).
 */
/**
 * BLE OOB 교환 모드 — 사양서 v0.5 §2 (spec 008·009). 폰 앱의 모드와 **짝으로만** 성립한다:
 * SCANNER↔폰 ADVERTISE-GATT / BEACON↔폰 BEACON / ADVERTISE↔폰 SCANNER /
 * GATT_SERVER↔폰 GATT-CLIENT. 짝이 어긋나면 오류가 아니라 "광고 없음" 으로 끝난다 (§7-11).
 */
enum class BleMode {
    /** GATT central — 스캔→연결→OOB_INFO Read (v1 방식, 기본값 = 검증된 회귀 기준). */
    SCANNER,

    /** 커넥션리스 관찰 — 폰 광고의 Service Data 에서 OOB_INFO 수신. 연결 없음. */
    BEACON,

    /** 커넥션리스 송출+관찰 병행 — 보드 MAC·Session ID 를 광고하고 폰 비컨을 관찰 (§2-1). */
    ADVERTISE,

    /** GATT 역방향 — 콘솔이 connectable 광고 + GATT 서버, 폰이 연결해 Read/Write (v0.5 모드 4, iOS 대응 — spec 009). */
    GATT_SERVER,
}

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
    val bleMode: BleMode = BleMode.SCANNER, // spec 008 — simulateBle 과 직교 (시뮬도 3모드 재현)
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
        val bleMode = prefs.getString(KEY_BLE_MODE, null)
            ?.let { name -> BleMode.entries.firstOrNull { it.name == name } }
            ?: default.bleMode
        return AppSettings(
            simulateUwb = prefs.getBoolean(KEY_SIM_UWB, default.simulateUwb),
            simulateBle = prefs.getBoolean(KEY_SIM_BLE, default.simulateBle),
            uwbTransport = transport,
            bleMode = bleMode,
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_SIM_UWB, settings.simulateUwb)
            .putBoolean(KEY_SIM_BLE, settings.simulateBle)
            .putString(KEY_UWB_TRANSPORT, settings.uwbTransport.name)
            .putString(KEY_BLE_MODE, settings.bleMode.name)
            .apply()
    }
}
