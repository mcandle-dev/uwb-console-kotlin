package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci_params.py — 폰(_reference_controlee)과 **바이트 단위로 일치**해야 하는 값의 단일 출처.
// constitution P10-c: 값 하나만 달라도 오류 없이 "세션은 붙는데 측정 0건" 인 무증상 실패가 난다.
// 임의 변경 금지. 변경하려면 spec 007 을 먼저 고치고 폰 쪽 문서와 대조한다. (007 T101)
//
// 기준: sasodoma/uwb-ranging 의 run_fira_twr.py 기본 실행 (`--mac 00:00 --dest-mac <폰주소>`)
// 대조 상대: uwb_controlee_app 의 UwbDefaults.kt (CONFIG_UNICAST_DS_TWR + FREQUENT)

/** APP_CONFIG 파라미터 ID (원본 `uci/fira_app.py` 의 App enum — 이번 범위에서 쓰는 것만). */
object AppConfigId {
    const val DEVICE_TYPE = 0x00
    const val RANGING_ROUND_USAGE = 0x01
    const val STS_CONFIG = 0x02
    const val MULTI_NODE_MODE = 0x03
    const val CHANNEL_NUMBER = 0x04
    const val NUMBER_OF_CONTROLEES = 0x05
    const val DEVICE_MAC_ADDRESS = 0x06
    const val DST_MAC_ADDRESS = 0x07
    const val SLOT_DURATION = 0x08
    const val RANGING_INTERVAL = 0x09 // = RANGING_DURATION
    const val AOA_RESULT_REQ = 0x0D
    const val DEVICE_ROLE = 0x11
    const val RFRAME_CONFIG = 0x12
    const val RSSI_REPORTING = 0x13
    const val PREAMBLE_CODE_INDEX = 0x14
    const val SFD_ID = 0x15
    const val SLOTS_PER_RR = 0x1B
    const val SCHEDULE_MODE = 0x22
    const val VENDOR_ID = 0x27
    const val STATIC_STS_IV = 0x28
    const val UWB_INITIATION_TIME = 0x2B
    const val HOPPING_MODE = 0x2C
    const val BLOCK_STRIDE_LENGTH = 0x2D
    const val RESULT_REPORT_CONFIG = 0x2E
    const val MAX_NUMBER_OF_MEASUREMENTS = 0x32
    const val STS_LENGTH = 0x35
}

/**
 * 파라미터별 **값 길이(byte)** — 원본 `uci/fira_app.py` 의 `App.defs` 표.
 *
 * TLV 의 length 필드가 여기서 나온다. 전부 1바이트로 가정하면 세션은 붙고 측정만 안 나온다.
 */
val APP_CONFIG_LENGTHS: Map<Int, Int> = mapOf(
    AppConfigId.DEVICE_TYPE to 1,
    AppConfigId.RANGING_ROUND_USAGE to 1,
    AppConfigId.STS_CONFIG to 1,
    AppConfigId.MULTI_NODE_MODE to 1,
    AppConfigId.CHANNEL_NUMBER to 1,
    AppConfigId.NUMBER_OF_CONTROLEES to 1,
    AppConfigId.DEVICE_MAC_ADDRESS to 2,
    AppConfigId.DST_MAC_ADDRESS to 2, // 리스트 — length = 개수 × 2
    AppConfigId.SLOT_DURATION to 2,
    AppConfigId.RANGING_INTERVAL to 4,
    AppConfigId.AOA_RESULT_REQ to 1,
    AppConfigId.DEVICE_ROLE to 1,
    AppConfigId.RFRAME_CONFIG to 1,
    AppConfigId.RSSI_REPORTING to 1,
    AppConfigId.PREAMBLE_CODE_INDEX to 1,
    AppConfigId.SFD_ID to 1,
    AppConfigId.SLOTS_PER_RR to 1,
    AppConfigId.SCHEDULE_MODE to 1,
    AppConfigId.VENDOR_ID to 2,
    AppConfigId.STATIC_STS_IV to 6,
    AppConfigId.UWB_INITIATION_TIME to 8,
    AppConfigId.HOPPING_MODE to 1,
    AppConfigId.BLOCK_STRIDE_LENGTH to 1,
    AppConfigId.RESULT_REPORT_CONFIG to 1,
    AppConfigId.MAX_NUMBER_OF_MEASUREMENTS to 1,
    AppConfigId.STS_LENGTH to 1,
)

/** 세션 파라미터 값 — `uci_params.py` 와 1:1. */
object UciParams {
    // --- 가변 (UI/OOB 로 바뀔 수 있는 값) ---
    const val SESSION_ID = 42L // 폰 앱 기본 Session ID 와 쌍
    const val DEFAULT_DEST_MAC = "00:00" // placeholder — 실제 값은 OOB 수신 또는 폰 화면
    const val MAX_CONTROLEES = 5 // unicast 범위에서는 1만 쓰지만 검증 상한은 승계

    // --- 역할/토폴로지 (폰=controlee/responder 와 상보) ---
    const val DEVICE_TYPE = 1 // controller
    const val DEVICE_ROLE = 1 // initiator
    const val DEVICE_MAC_ADDRESS = 0x0000 // 폰 앱의 '보드 MAC' 기본값 "00:00" 과 쌍
    const val MULTI_NODE_MODE_UNICAST = 0
    const val MULTI_NODE_MODE_ONE_TO_MANY = 1 // 007 범위 밖 (multicast 는 후속 spec)
    const val RANGING_ROUND_USAGE = 2 // DS-TWR deferred
    const val SCHEDULE_MODE = 1 // time-based
    const val RFRAME_CONFIG = 3 // SP3

    // --- RF ---
    const val CHANNEL_NUMBER = 9
    const val PREAMBLE_CODE_INDEX = 9
    const val SFD_ID = 2

    // --- Static STS (와이어 = 08 07 / 01 02 03 04 05 06 — 폰 sessionKeyInfo 와 일치) ---
    const val STS_CONFIG = 0 // static
    const val VENDOR_ID = 0x0708 // LE 인코딩 → 와이어 08 07
    const val STATIC_STS_IV = 0x060504030201L // LE 인코딩 → 와이어 01 02 03 04 05 06

    // --- 타이밍/리포트 ---
    const val RANGING_DURATION_MS = 120 // = 폰 RANGING_UPDATE_RATE_FREQUENT
    const val SLOT_DURATION_RSTU = 2400 // 2ms
    const val SLOTS_PER_RR = 6
    const val HOPPING_MODE = 1
    const val RSSI_REPORTING = 1
    const val AOA_RESULT_REQ = 1 // all-enabled (보드는 안테나 1개 — 각도는 폰 쪽만 유효)
    const val STS_LENGTH = 1 // 64 심볼
    const val UWB_INITIATION_TIME = 0L
    const val MAX_NUMBER_OF_MEASUREMENTS = 0 // 무제한
    const val BLOCK_STRIDE_LENGTH = 0
    const val RESULT_REPORT_CONFIG = 0x0B // tof(1) | azimuth(2) | fom(8)

    const val DEFAULT_BAUD = 115200
}

/** APP_CONFIG 항목 — 값은 단일 정수 또는 정수 리스트(DST_MAC_ADDRESS). */
data class AppConfig(val id: Int, val value: Long, val list: List<Long>? = null) {
    constructor(id: Int, value: Int) : this(id, value.toLong(), null)

    companion object {
        fun ofList(id: Int, values: List<Long>) = AppConfig(id, 0L, values)
    }
}

private val DEST_MAC_RE = Regex("^[0-9A-Fa-f]{2}:[0-9A-Fa-f]{2}$")

/**
 * `"5F:DD"` 표기 폰 주소를 UCI 리틀엔디언 정수로 바꾼다 (원본 `dest_mac_to_uci` 그대로).
 *
 * `"5F:DD"` → `int("DD5F", 16)` = `0xDD5F` → 와이어 2바이트(LE) = `5F DD`.
 * 즉 **양쪽 화면에 보이는 문자열이 같으면 무선 구간 바이트도 같다** — 여기서 한 번 더 뒤집지 말 것.
 */
fun destMacToUci(mac: String): Long {
    val text = mac.trim()
    require(DEST_MAC_RE.matches(text)) { "폰 주소는 'XX:XX' hex 2바이트 형식이어야 함 (입력: '$mac')" }
    return (text.substring(3, 5) + text.substring(0, 2)).toLong(16)
}

/**
 * 쉼표/공백으로 구분한 폰 주소 목록을 UCI 정수 리스트로 바꾼다 (원본 `parse_dest_macs`).
 *
 * 007 범위는 unicast(1개)지만, multicast 확장 지점을 남기기 위해 목록 형태를 유지한다.
 */
fun parseDestMacs(text: String): List<Long> {
    val parts = text.trim().split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
    require(parts.isNotEmpty()) { "폰 주소가 비어 있음 — 'XX:XX' hex 형식으로 입력" }
    require(parts.size <= UciParams.MAX_CONTROLEES) {
        "폰 주소는 최대 ${UciParams.MAX_CONTROLEES}개까지 (입력 ${parts.size}개)"
    }
    val macs = parts.map { destMacToUci(it) }
    require(macs.toSet().size == macs.size) { "폰 주소에 중복이 있음: '$text'" }
    return macs
}

/** 화면/`targetId` 표기용 소문자 `xx:xx` 목록 (RANGE_DATA 의 target_id 표기와 같은 형식). */
fun splitDestMacs(text: String): List<String> {
    parseDestMacs(text) // 형식/중복/개수 검증 재사용
    return text.trim().split(Regex("[,\\s]+")).filter { it.isNotEmpty() }.map { it.lowercase() }
}

/**
 * SESSION_SET_APP_CONFIG 파라미터 목록 (원본 `build_app_configs()` — **순서까지 동일**).
 *
 * 2026-08-10 수정: 특정 펌웨어에서 0x32(MAX_MEASUREMENTS) 에러 및 페이로드 크기 제한(100B) 이슈가 있어
 * 필수 파라미터 위주로 축소함.
 */
fun buildAppConfigs(destMacsUci: List<Long>): List<AppConfig> {
    val multiNodeMode =
        if (destMacsUci.size == 1) UciParams.MULTI_NODE_MODE_UNICAST
        else UciParams.MULTI_NODE_MODE_ONE_TO_MANY
    return listOf(
        // Fira 필수 최소 구성
        AppConfig(AppConfigId.DEVICE_TYPE, UciParams.DEVICE_TYPE),
        AppConfig(AppConfigId.DEVICE_ROLE, UciParams.DEVICE_ROLE),
        AppConfig(AppConfigId.MULTI_NODE_MODE, multiNodeMode),
        AppConfig(AppConfigId.RANGING_ROUND_USAGE, UciParams.RANGING_ROUND_USAGE),
        AppConfig(AppConfigId.DEVICE_MAC_ADDRESS, UciParams.DEVICE_MAC_ADDRESS),
        // 추가 구성
        AppConfig(AppConfigId.CHANNEL_NUMBER, UciParams.CHANNEL_NUMBER),
        AppConfig(AppConfigId.SCHEDULE_MODE, UciParams.SCHEDULE_MODE),
        AppConfig(AppConfigId.STS_CONFIG, UciParams.STS_CONFIG),
        AppConfig(AppConfigId.RFRAME_CONFIG, UciParams.RFRAME_CONFIG),
        AppConfig(AppConfigId.RESULT_REPORT_CONFIG, UciParams.RESULT_REPORT_CONFIG),
        AppConfig(AppConfigId.VENDOR_ID, UciParams.VENDOR_ID),
        AppConfig(AppConfigId.STATIC_STS_IV, UciParams.STATIC_STS_IV, null),
        AppConfig(AppConfigId.AOA_RESULT_REQ, UciParams.AOA_RESULT_REQ),
        // AppConfig(AppConfigId.UWB_INITIATION_TIME, UciParams.UWB_INITIATION_TIME, null),
        AppConfig(AppConfigId.PREAMBLE_CODE_INDEX, UciParams.PREAMBLE_CODE_INDEX),
        AppConfig(AppConfigId.SFD_ID, UciParams.SFD_ID),
        AppConfig(AppConfigId.SLOT_DURATION, UciParams.SLOT_DURATION_RSTU),
        AppConfig(AppConfigId.RANGING_INTERVAL, UciParams.RANGING_DURATION_MS),
        AppConfig(AppConfigId.SLOTS_PER_RR, UciParams.SLOTS_PER_RR),
        // AppConfig(AppConfigId.MAX_NUMBER_OF_MEASUREMENTS, UciParams.MAX_NUMBER_OF_MEASUREMENTS),
        // AppConfig(AppConfigId.HOPPING_MODE, UciParams.HOPPING_MODE),
        AppConfig(AppConfigId.RSSI_REPORTING, UciParams.RSSI_REPORTING),
        // AppConfig(AppConfigId.BLOCK_STRIDE_LENGTH, UciParams.BLOCK_STRIDE_LENGTH),
        AppConfig(AppConfigId.NUMBER_OF_CONTROLEES, destMacsUci.size),
        AppConfig.ofList(AppConfigId.DST_MAC_ADDRESS, destMacsUci),
        AppConfig(AppConfigId.STS_LENGTH, UciParams.STS_LENGTH),
    )
}
