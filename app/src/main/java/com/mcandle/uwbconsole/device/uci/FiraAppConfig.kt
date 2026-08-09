package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci/core.py 의 tvs_to_bytes() + fira.py 의 session_set_app_config() (007 T105)
// 이 파일의 바이트 배치가 틀리면 세션은 붙는데 측정이 0건인 무증상 실패가 난다 (P10-c).

/** 리틀엔디언 n바이트로 인코딩한다 (UCI 는 전 필드 LE). */
internal fun Long.toLeBytes(length: Int): ByteArray {
    require(length in 1..8) { "지원 길이 1..8 (요청: $length)" }
    val out = ByteArray(length)
    for (i in 0 until length) {
        out[i] = ((this ushr (8 * i)) and 0xFF).toByte()
    }
    return out
}

/**
 * APP_CONFIG 목록을 TLV 페이로드로 인코딩한다.
 *
 * 배치: `파라미터 개수(1B)` + `[ tag(1B) | length(1B) | value(LE, length B) ] × N`
 * 리스트 값(DST_MAC_ADDRESS)은 `length = 개수 × 원소길이`, 원소별로 LE 인코딩한다.
 */
fun encodeAppConfigs(configs: List<AppConfig>): ByteArray {
    val out = ArrayList<Byte>(configs.size * 4)
    out.add(configs.size.toByte()) // 개수 — 빠뜨리기 쉬운 첫 바이트
    for (c in configs) {
        val unit = APP_CONFIG_LENGTHS[c.id]
            ?: error("APP_CONFIG 길이 정의 없음: id=0x%02X".format(c.id))
        out.add(c.id.toByte())
        val values = c.list
        if (values != null) {
            out.add((values.size * unit).toByte())
            values.forEach { v -> v.toLeBytes(unit).forEach(out::add) }
        } else {
            out.add(unit.toByte())
            c.value.toLeBytes(unit).forEach(out::add)
        }
    }
    return out.toByteArray()
}

/** SESSION_SET_APP_CONFIG 페이로드 = `session id(4B LE)` + TLV 블록. */
fun buildSetAppConfigPayload(sessionId: Long, configs: List<AppConfig>): ByteArray =
    sessionId.toLeBytes(4) + encodeAppConfigs(configs)

/** SESSION_INIT 페이로드 = `session id(4B LE)` + `session type(1B)`. */
fun buildSessionInitPayload(sessionId: Long, sessionType: Int): ByteArray =
    sessionId.toLeBytes(4) + byteArrayOf(sessionType.toByte())

/** SESSION_DEINIT / RANGE_START / RANGE_STOP 페이로드 = `session handle(4B LE)`. */
fun buildSessionHandlePayload(handle: Long): ByteArray = handle.toLeBytes(4)

/** SET_APP_CONFIG 실패 응답의 "어느 파라미터가 왜 거부됐는지" 목록. */
data class RejectedAppConfig(val id: Int, val status: UciStatus) {
    override fun toString(): String = "0x%02X=%s".format(id, status.display())
}

/** SET_APP_CONFIG 응답 파싱 — `status(1B)` + `개수(1B)` + `[id(1B) status(1B)] × N`. */
fun parseSetAppConfigResponse(payload: ByteArray): Pair<UciStatus, List<RejectedAppConfig>> {
    if (payload.isEmpty()) return UciStatus.UNKNOWN to emptyList()
    val status = UciStatus.fromCode(payload[0].toInt() and 0xFF)
    if (status == UciStatus.OK || payload.size < 2) return status to emptyList()
    val count = payload[1].toInt() and 0xFF
    val rejected = ArrayList<RejectedAppConfig>(count)
    var i = 2
    repeat(count) {
        if (i + 1 >= payload.size) return@repeat // 잘린 응답도 죽지 않는다 (P8)
        rejected.add(
            RejectedAppConfig(
                id = payload[i].toInt() and 0xFF,
                status = UciStatus.fromCode(payload[i + 1].toInt() and 0xFF),
            ),
        )
        i += 2
    }
    return status to rejected
}

/** SESSION_INIT 응답 = `status(1B)` + `session handle(4B LE)`. 핸들이 없으면 null. */
fun parseSessionInitResponse(payload: ByteArray): Pair<UciStatus, Long?> {
    if (payload.isEmpty()) return UciStatus.UNKNOWN to null
    val status = UciStatus.fromCode(payload[0].toInt() and 0xFF)
    if (payload.size < 5) return status to null // Fira 1.3 미만 = 핸들 없음 → 세션 ID 를 쓴다
    var handle = 0L
    for (i in 0 until 4) {
        handle = handle or ((payload[1 + i].toLong() and 0xFF) shl (8 * i))
    }
    return status to handle
}

/** 첫 바이트만 status 인 단순 응답 (DEINIT / RANGE_START / RANGE_STOP). */
fun parseStatusResponse(payload: ByteArray): UciStatus =
    if (payload.isEmpty()) UciStatus.UNKNOWN else UciStatus.fromCode(payload[0].toInt() and 0xFF)
