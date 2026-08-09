package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci/core.py:195~230 (헤더 인코딩/디코딩) +
//       addin_transport_uart.py:33~60 (수신 조립 — MT 별 길이 필드 폭) (007 T201/T202)

/** UCI 헤더 크기 (모든 패킷 공통). */
const val UCI_HEADER_LEN = 4

/** 페이로드 1개 분할 상한 (헤더 길이 필드가 1바이트라 Control 패킷은 255). */
const val UCI_MAX_CONTROL_PAYLOAD = 255

/** 조립이 끝난 UCI 메시지 한 건. */
data class UciMessage(
    val messageType: MessageType,
    val gid: Gid,
    val oid: Int,
    val payload: ByteArray,
) {
    /** 알 수 없는 NTF 를 로그로 남길 때 쓰는 원문 표기 (원본과 같은 '.' 구분 hex). */
    fun payloadHex(): String = payload.joinToString(".") { "%02x".format(it) }

    // ByteArray 를 담고 있어 equals/hashCode 를 직접 정의한다 (테스트 비교용)
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UciMessage) return false
        return messageType == other.messageType && gid == other.gid && oid == other.oid &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = messageType.hashCode()
        result = 31 * result + gid.hashCode()
        result = 31 * result + oid
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * 명령 1개를 와이어 패킷들로 인코딩한다 (페이로드가 길면 PBF 로 분할).
 *
 * 헤더: `byte0 = MT<<5 | PBF<<4 | GID`, `byte1 = OID`, `byte2 = 0`, `byte3 = payload length`.
 */
fun encodeCommand(gid: Gid, oid: Int, payload: ByteArray): List<ByteArray> {
    if (payload.size <= UCI_MAX_CONTROL_PAYLOAD) {
        return listOf(encodePacket(MessageType.COMMAND, gid, oid, payload, lastFragment = true))
    }
    val packets = ArrayList<ByteArray>()
    var offset = 0
    while (offset < payload.size) {
        val end = minOf(offset + UCI_MAX_CONTROL_PAYLOAD, payload.size)
        val chunk = payload.copyOfRange(offset, end)
        packets.add(encodePacket(MessageType.COMMAND, gid, oid, chunk, lastFragment = end == payload.size))
        offset = end
    }
    return packets
}

/** 패킷 1개 인코딩 (분할 중간 조각이면 [lastFragment] = false → PBF 1). */
fun encodePacket(
    messageType: MessageType,
    gid: Gid,
    oid: Int,
    payload: ByteArray,
    lastFragment: Boolean = true,
): ByteArray {
    require(payload.size <= UCI_MAX_CONTROL_PAYLOAD) { "Control 패킷 페이로드는 255B 이하 (요청: ${payload.size})" }
    val pbf = if (lastFragment) 0 else 1
    val header = byteArrayOf(
        ((messageType.code shl 5) or (pbf shl 4) or gid.code).toByte(),
        oid.toByte(),
        0,
        payload.size.toByte(),
    )
    return header + payload
}

/**
 * 시리얼 청크를 UCI 메시지로 조립한다 — `LineAssembler`(002)의 UCI 판.
 *
 * 길이 필드 폭이 MT 마다 다르다: Control(1/2/3)은 `byte3` 1B, Data(0)·Test(4/5)는 `byte2..3` LE 2B.
 * 알 수 없는 MT 는 원본과 동일하게 버퍼를 비운다(동기 복구).
 * PBF=1 인 조각은 같은 (MT,GID,OID) 로 이어 붙인다.
 */
class UciPacketAssembler {

    private val buffer = ArrayList<Byte>()
    private var pending: PendingFragment? = null

    private data class PendingFragment(
        val messageType: MessageType,
        val gid: Gid,
        val oid: Int,
        val payload: ArrayList<Byte>,
    )

    /** 조립 실패(알 수 없는 MT 로 버퍼를 버린 횟수) — 진단용. */
    var desyncCount: Int = 0
        private set

    /** 청크를 넣고 완성된 메시지들을 순서대로 돌려준다. */
    fun feed(chunk: ByteArray, length: Int = chunk.size): List<UciMessage> {
        for (i in 0 until length) buffer.add(chunk[i])
        val out = ArrayList<UciMessage>()
        while (true) {
            if (buffer.size < UCI_HEADER_LEN) break
            val b0 = buffer[0].toInt() and 0xFF
            val mt = MessageType.fromCode((b0 and 0xE0) ushr 5)
            val size = when (mt) {
                MessageType.COMMAND, MessageType.RESPONSE, MessageType.NOTIFICATION ->
                    buffer[3].toInt() and 0xFF
                MessageType.DATA_PACKET ->
                    (buffer[2].toInt() and 0xFF) or ((buffer[3].toInt() and 0xFF) shl 8)
                else -> {
                    // 동기 상실 — 원본과 동일하게 버퍼를 비우고 다음 청크를 기다린다
                    desyncCount++
                    buffer.clear()
                    pending = null
                    return out
                }
            }
            if (buffer.size < UCI_HEADER_LEN + size) break

            val pbf = (b0 and 0x10) ushr 4
            val gid = Gid.fromCode(b0 and 0x0F)
            val oid = buffer[1].toInt() and 0xFF
            val payload = ByteArray(size) { buffer[UCI_HEADER_LEN + it] }
            repeat(UCI_HEADER_LEN + size) { buffer.removeAt(0) }

            val current = pending
            if (current != null && current.messageType == mt && current.gid == gid && current.oid == oid) {
                payload.forEach(current.payload::add)
                if (pbf == 0) {
                    out.add(UciMessage(mt, gid, oid, current.payload.toByteArray()))
                    pending = null
                }
            } else if (pbf == 1) {
                pending = PendingFragment(mt, gid, oid, ArrayList(payload.toList()))
            } else {
                pending = null
                out.add(UciMessage(mt, gid, oid, payload))
            }
        }
        return out
    }

    /** 연결 해제 시 상태 초기화. */
    fun reset() {
        buffer.clear()
        pending = null
    }
}
