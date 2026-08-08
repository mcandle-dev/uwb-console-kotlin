package com.mcandle.uwbconsole.parser

// 원본: _reference/models.py — 필드·의미 1:1, ts 만 epoch 밀리초(Long)로 변경 (spec 001 매핑 표)

/** BLE OOB ~ UWB 세션 단계 (STATE 라인 값). 모르는 값은 UNKNOWN 으로 살려서 전달한다. */
enum class SessionState {
    SLEEP,
    BLE_ADV,
    BLE_CONN,
    OOB_DONE,
    RANGING,
    ERR,
    UNKNOWN,
}

/** 한 번의 거리/각도 측정값. */
data class Measurement(
    val distCm: Int?,
    val angleDeg: Int?,
    val raw: String,
    val ts: Long,
    val targetId: String? = null,
    val rssiDbm: Double? = null,
)

/** 세션 상태/에러 이벤트. reason 은 ERR 일 때의 사유 (예: "OOB_TIMEOUT"). */
data class DeviceEvent(
    val state: SessionState,
    val reason: String?,
    val raw: String,
    val ts: Long,
)

enum class ParseKind { MEASUREMENT, STATE, INVALID }

/** parseLine() 의 반환값 — 라인 종류에 따라 measurement/event 중 하나만 채워진다. */
data class ParseResult(
    val kind: ParseKind,
    val measurement: Measurement?,
    val event: DeviceEvent?,
    val raw: String,
    val error: String?,
    val ts: Long,
)
