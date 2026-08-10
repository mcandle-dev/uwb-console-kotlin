package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci/qorvo_msg.py 의 RangingData(686~) + RangingTwrData(334~) (007 T303)
// 이번 범위는 TWR 만 디코딩한다. 다른 측정 타입은 상위에서 로그만 남기고 버린다.

/** RANGE_DATA 고정 헤더 크기 (아래 decode 주석의 필드 합). */
private const val RANGE_DATA_HEADER_LEN = 25

/**
 * TWR 측정 1건의 크기 = 31B.
 *
 * MAC 이 8B 면 주소가 6B 늘고 뒤쪽 RFU 가 6B 줄어 총합은 같다 (원본 `pop(11 if mac==2 else 5)`).
 */
private const val TWR_RECORD_LEN = 31

/** TWR 측정 1건. 거리는 **이미 cm**, 각도는 보드 안테나가 1개라 표시에 쓰지 않는다. */
data class TwrMeasurement(
    val macAddress: String, // "dd:5f" — 와이어 바이트를 뒤집어 hex(':') 로 (원본 pop_reverse)
    val status: UciStatus,
    val distanceCm: Int,
    val aoaAzimuthDeg: Double,
    val aoaElevationDeg: Double,
    val rssiDbm: Double, // 0 이면 미지원/측정 없음
)

/** SESSION_INFO_NTF(RANGE_DATA) 한 건. */
data class RangeData(
    val sequenceNumber: Long,
    val sessionHandle: Long,
    val rangingIntervalMs: Long,
    val measType: RangingMeasType,
    val macAddressSize: Int,
    val measurements: List<TwrMeasurement>,
)

/**
 * RANGE_DATA NTF 페이로드를 디코딩한다. 형식이 어긋나면 [IllegalArgumentException] 을 던진다
 * (호출부가 잡아서 로그만 남긴다 — P8).
 *
 * 헤더 배치(모두 LE):
 * `seq(4) | session handle(4) | RFU(1) | ranging interval(4) | meas type(1) | RFU(1)
 *  | mac mode(1) | primary session id(4) | RFU(4) | n meas(1)`
 */
fun parseRangeData(payload: ByteArray): RangeData {
    require(payload.size >= RANGE_DATA_HEADER_LEN) {
        "RANGE_DATA 헤더가 짧음: ${payload.size}B (최소 ${RANGE_DATA_HEADER_LEN}B)"
    }
    val b = ByteReader(payload)
    val seq = b.uint(4)
    val handle = b.uint(4)
    b.skip(1) // RFU
    val interval = b.uint(4)
    val measType = RangingMeasType.fromCode(b.uint(1).toInt())
    b.skip(1) // RFU
    val macSize = if (b.uint(1).toInt() == 0) 2 else 8
    b.skip(4) // primary session id
    b.skip(4) // RFU
    val count = b.uint(1).toInt()

    val list = ArrayList<TwrMeasurement>(count)
    if (measType == RangingMeasType.TWR) {
        repeat(count) {
            // 보드마다 TWR 레코드 뒤의 RFU 길이나 전체 배치가 미세하게 다를 수 있음
            // 한 건 읽기 실패해도 다음 패킷을 위해 현재 루프만 종료 (P8)
            try {
                if (b.remaining() < TWR_RECORD_LEN) return@repeat
                list.add(readTwr(b, macSize))
            } catch (e: Exception) {
                // 개별 측정치 파싱 에러는 무시하고 읽은 데까지만 반환
                return@repeat
            }
        }
    }
    return RangeData(seq, handle, interval, measType, macSize, list)
}

/** TWR 측정 1건 읽기 — 필드 순서·크기는 원본 `RangingTwrData.__init__` 그대로. */
private fun readTwr(b: ByteReader, macSize: Int): TwrMeasurement {
    val mac = b.reversedHex(macSize)
    val status = UciStatus.fromCode(b.uint(1).toInt())
    b.skip(1) // nlos
    val distance = b.uint(2).toInt()
    val azimuth = b.fixedPointSigned16(7) // Q8.7 signed
    b.skip(1) // azimuth FoM
    val elevation = b.fixedPointSigned16(7)
    b.skip(1) // elevation FoM
    b.skip(3) // dest azimuth(2) + FoM(1) — MRR=1 일 때만 유효
    b.skip(3) // dest elevation(2) + FoM(1)
    b.skip(1) // slot in error
    val rssi = -1.0 * (b.uint(1).toDouble() / 2.0) // Q7.1 unsigned → dBm (원본 -1 * pop_float)
    b.skip(if (macSize == 2) 11 else 5) // RFU
    return TwrMeasurement(mac, status, distance, azimuth, elevation, rssi)
}

/** 리틀엔디언 바이트 리더 (원본 `uci/utils.py` Buffer 중 이번에 쓰는 것만). */
internal class ByteReader(private val data: ByteArray) {
    private var index = 0

    fun remaining(): Int = data.size - index

    fun skip(n: Int) {
        require(remaining() >= n) { "버퍼 부족: ${n}B 필요, ${remaining()}B 남음" }
        index += n
    }

    fun uint(n: Int): Long {
        require(remaining() >= n) { "버퍼 부족: ${n}B 필요, ${remaining()}B 남음" }
        var v = 0L
        for (i in 0 until n) v = v or ((data[index + i].toLong() and 0xFF) shl (8 * i))
        index += n
        return v
    }

    /** 2바이트 부호 있는 고정소수점 (Q8.[fractionBits]). */
    fun fixedPointSigned16(fractionBits: Int): Double {
        val raw = uint(2).toInt()
        val signed = if (raw and 0x8000 != 0) raw - 0x10000 else raw
        return signed.toDouble() / (1 shl fractionBits)
    }

    /** n바이트를 **역순**으로 읽어 `xx:yy` hex 로 (원본 `pop_reverse().hex(":")`). */
    fun reversedHex(n: Int): String {
        require(remaining() >= n) { "버퍼 부족: ${n}B 필요, ${remaining()}B 남음" }
        val sb = StringBuilder(n * 3)
        for (i in n - 1 downTo 0) {
            sb.append("%02x".format(data[index + i]))
            if (i != 0) sb.append(':')
        }
        index += n
        return sb.toString()
    }
}

/**
 * UCI MAC 문자열을 화면용 식별자로 정규화한다 (원본 `_normalize_target_id`).
 *
 * 2옥텟이면 순서를 뒤집는다 — 폰 화면 표기(`5f:dd`)와 같아지도록.
 */
fun normalizeTargetId(value: String?): String? {
    val text = value?.trim()?.lowercase() ?: return null
    if (text.isEmpty() || text == "na") return null
    val parts = text.split(":").filter { it.isNotEmpty() }
    return if (parts.size == 2) parts.reversed().joinToString(":") else text
}

/** rssi 0 은 "미지원/측정 없음" 표식이라 null 로 (원본 `_normalize_rssi`). */
fun normalizeRssi(value: Double?): Double? {
    if (value == null || value == 0.0) return null
    return Math.round(value * 10.0) / 10.0
}
