package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci/fira_enums.py + core.py 의 enum 들 — 이번 범위(unicast TWR)에 쓰는 것만 이관 (007 T103)
// DynIntEnum 의 "모르는 값도 살려서 전달" 성질은 fromCode(code) 의 Unknown 폴백으로 승계한다.

/** UCI 프로토콜 정보 로그 표식 (UI 가 색으로 구분 — 원본 radar_device.py:46 승계). */
const val UCI_LOG_PREFIX = "[UCI]"

/** 메시지 타입 (헤더 byte0 상위 3비트). */
enum class MessageType(val code: Int) {
    DATA_PACKET(0),
    COMMAND(1),
    RESPONSE(2),
    NOTIFICATION(3),
    UNKNOWN(255),
    ;

    companion object {
        fun fromCode(code: Int): MessageType = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** 그룹 ID (헤더 byte0 하위 4비트). */
enum class Gid(val code: Int) {
    CORE(0x00),
    SESSION(0x01),
    RANGING(0x02),
    TEST(0x0D),
    UNKNOWN(0xFF),
    ;

    companion object {
        fun fromCode(code: Int): Gid = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

// OID 는 GID 마다 번호 공간이 다르다 — 원본과 동일하게 GID 별로 분리해 둔다.

object OidCore {
    const val RESET = 0x00
    const val DEVICE_STATUS = 0x01
    const val GET_DEVICE_INFO = 0x02
    const val GENERIC_ERROR = 0x07
}

object OidSession {
    const val INIT = 0x00
    const val DEINIT = 0x01
    const val STATUS = 0x02
    const val SET_APP_CONFIG = 0x03
}

object OidRanging {
    const val START = 0x00 // RANGE_START + SESSION_INFO_NTF(RANGE_DATA) 공용
    const val STOP = 0x01
}

/** UCI Status — 로그에 이름을 남기기 위해 이번 흐름에서 나올 수 있는 값 위주로 이관. */
enum class UciStatus(val code: Int) {
    OK(0x00),
    REJECTED(0x01),
    FAILED(0x02),
    SYNTAX_ERR(0x03),
    INVALID_PARAM(0x04),
    INVALID_RANGE(0x05),
    INVALID_MESSAGE_SIZE(0x06),
    UNKNOWN_GID(0x07),
    UNKNOWN_OID(0x08),
    READ_ONLY(0x09),
    COMMAND_RETRY(0x0A),
    ERROR_SESSION_NOT_EXIST(0x11),
    ERROR_SESSION_DUPLICATE(0x12),
    ERROR_SESSION_ACTIVE(0x13),
    ERROR_MAX_SESSIONS_EXCEEDED(0x14),
    ERROR_SESSION_NOT_CONFIGURED(0x15),
    ERROR_ACTIVE_SESSIONS_ONGOING(0x16),
    ERROR_MULTICAST_LIST_FULL(0x17),
    ERROR_UWB_INITIATION_TIME_TOO_OLD(0x1A),
    RANGING_NEGATIVE_DISTANCE(0x1B),
    RANGING_TX_FAILED(0x20),
    RANGING_RX_TIMEOUT(0x21),
    RANGING_RX_PHY_DEC_FAILED(0x22),
    RANGING_RX_PHY_TOA_FAILED(0x23),
    RANGING_RX_PHY_STS_FAILED(0x24),
    RANGING_RX_MAC_DEC_FAILED(0x25),
    RANGING_RX_MAC_IE_DEC_FAILED(0x26),
    RANGING_RX_MAC_IE_MISSING(0x27),
    UNKNOWN(0xFF),
    ;

    /** 로그 표기 — 원본 `_uci_status_name()` 의 "Name(0x..)" 형식 승계. */
    fun display(): String = "$name(0x%02X)".format(code)

    companion object {
        fun fromCode(code: Int): UciStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** 세션 타입 — 이번 범위는 Ranging 만 쓴다. */
object SessionType {
    const val RANGING = 0x00
}

/** SESSION_STATUS_NTF 의 세션 상태. */
enum class UciSessionState(val code: Int) {
    INIT(0x00),
    DEINIT(0x01),
    ACTIVE(0x02),
    IDLE(0x03),
    UNKNOWN(-1),
    ;

    companion object {
        fun fromCode(code: Int): UciSessionState = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/**
 * 세션 상태 전이 사유. [STATE_CHANGE_WITH_SESSION_MANAGEMENT_COMMANDS] 는
 * "우리가 명령으로 바꾼 정상 전이" 라서 ERR 로 올리면 안 된다 (원본 판정 로직 승계).
 */
enum class SessionStateChangeReason(val code: Int) {
    STATE_CHANGE_WITH_SESSION_MANAGEMENT_COMMANDS(0x00),
    MAX_RANGING_ROUND_RETRY_COUNT_REACHED(0x01),
    MAX_NUMBER_OF_MEASUREMENT_REACHED(0x02),
    SESSION_SUSPENDED_DUE_TO_INBAND_SIGNAL(0x03),
    SESSION_RESUMED_DUE_TO_INBAND_SIGNAL(0x04),
    SESSION_STOPPED_DUE_TO_INBAND_SIGNAL(0x05),
    ERROR_INVALID_RANGING_DURATION(0x23),
    ERROR_INVALID_STS_CONFIG(0x24),
    ERROR_INVALID_RFRAME_CONFIG(0x25),
    ERROR_SESSION_KEY_NOT_FOUND(0x2A),
    ERROR_INVALID_PREAMBLE_CODE_INDEX(0x2C),
    ERROR_INVALID_SFD_ID(0x2D),
    ERROR_INVALID_STS_LENGTH(0x31),
    ERROR_INVALID_NUM_OF_CONTROLEES(0x33),
    ERROR_INVALID_DST_ADDRESS_LIST(0x35),
    ERROR_INVALID_RESULT_REPORT_CONFIG(0x37),
    ERROR_INVALID_RANGING_ROUND_USAGE(0x39),
    ERROR_INVALID_MULTI_NODE_MODE(0x3A),
    ERROR_UWB_INITIATION_TIME_EXPIRED(0x42),
    UNKNOWN(0xFF),
    ;

    companion object {
        fun fromCode(code: Int): SessionStateChangeReason =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** RANGE_DATA 의 측정 타입. 이번 범위는 TWR 만 처리한다. */
enum class RangingMeasType(val code: Int) {
    OWR_UL_TDOA(0),
    TWR(1),
    OWR_DL_TDOA(2),
    OWR_AOA(3),
    UNKNOWN(0xFF),
    ;

    companion object {
        fun fromCode(code: Int): RangingMeasType = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}
