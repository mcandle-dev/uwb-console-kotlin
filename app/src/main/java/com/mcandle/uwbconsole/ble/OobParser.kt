package com.mcandle.uwbconsole.ble

// 원본: _reference/oob_parser.py — 순수 함수, android.* 의존 0 (001 parser 와 동일 원칙).
// 바이트 순서 주의 (이 도메인 최대 함정 — STS IV 반전 전례):
//   uwb_address = 표시 순서 그대로 2B (반전 금지), session_id = uint32 LE.

enum class OobParseKind { OK, INVALID }

/** OOB_INFO 페이로드 v1 의 파싱 결과 값. */
data class OobInfo(
    val protocolVersion: Int,
    val uwbAddress: String, // 폰 화면 표시와 동일한 "XX:XX" (대문자)
    val sessionId: Long, // uint32 → 부호 함정 방지로 Long
    val versionMismatch: Boolean, // version != 0x01 — UI 가 "스펙 버전 확인" 경고 표시
    val rawHex: String, // 수신 원문 (진단 원칙: 원문 보존)
)

/** parseOobInfo() 의 반환값 — 실패해도 예외 대신 INVALID + raw hex 를 보존한다. */
data class OobParseResult(
    val kind: OobParseKind,
    val info: OobInfo?,
    val error: String?,
    val rawHex: String,
)

/** OOB_INFO 바이트열을 파싱한다. 길이 ≥7B 만 검사, 추가 바이트는 무시 (전방 호환). */
fun parseOobInfo(data: ByteArray): OobParseResult {
    val rawHex = data.toSpacedHex()
    if (data.size < PAYLOAD_MIN_LEN) {
        return OobParseResult(
            OobParseKind.INVALID,
            null,
            "payload too short: ${data.size}B < ${PAYLOAD_MIN_LEN}B",
            rawHex,
        )
    }

    val version = data[OFFSET_VERSION].toInt() and 0xFF
    val address = formatAddress(data, OFFSET_ADDRESS)
    var sessionId = 0L
    for (i in 0 until SESSION_ID_LEN) { // uint32 little-endian
        sessionId = sessionId or ((data[OFFSET_SESSION_ID + i].toLong() and 0xFF) shl (8 * i))
    }
    val info = OobInfo(
        protocolVersion = version,
        uwbAddress = address,
        sessionId = sessionId,
        // 상위 버전도 앞 7B 는 v1 규칙으로 파싱 시도 + 경고 (하드 실패 금지 — 사양서 §4)
        versionMismatch = version != PROTOCOL_VERSION,
        rawHex = rawHex,
    )
    return OobParseResult(OobParseKind.OK, info, null, rawHex)
}

/** parseOobInfo 의 역함수 — 시뮬레이터·테스트용 7B 페이로드를 만든다 (사양서 §4). */
fun buildOobInfo(address: String, sessionId: Long, version: Int = PROTOCOL_VERSION): ByteArray {
    val hex = address.replace(":", "")
    require(hex.length == ADDRESS_LEN * 2 && hex.all { it.isHexDigit() }) {
        "주소는 'XX:XX' hex 2바이트 형식이어야 함 (입력: '$address')"
    }
    val out = ByteArray(PAYLOAD_MIN_LEN)
    out[OFFSET_VERSION] = version.toByte()
    for (i in 0 until ADDRESS_LEN) { // 표시 순서 그대로 — 반전 금지
        out[OFFSET_ADDRESS + i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    for (i in 0 until SESSION_ID_LEN) { // uint32 little-endian
        out[OFFSET_SESSION_ID + i] = ((sessionId shr (8 * i)) and 0xFF).toByte()
    }
    return out
}

/** 주소 2B 를 폰 화면 표기 "XX:XX" 로 만든다 — 전송 순서 = 표시 순서 (반전 금지). */
private fun formatAddress(data: ByteArray, offset: Int): String =
    (0 until ADDRESS_LEN).joinToString(":") { i ->
        "%02X".format(data[offset + i].toInt() and 0xFF)
    }

/** 원본 data.hex(" ").upper() 대응 — "01 5F DD ..." 표기. */
private fun ByteArray.toSpacedHex(): String =
    joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
