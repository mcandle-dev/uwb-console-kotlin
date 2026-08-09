package com.mcandle.uwbconsole.device.uci

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 007 T304 — RANGE_DATA 디코딩. 픽스처는 원본 구조(qorvo_msg.py)로 합성한 것이며,
// 실기기 캡처를 확보하면 실측 hex 로 교체한다 (tasks T608).

class RangeDataTest {

    /** RANGE_DATA 고정 헤더 25B 를 만든다. */
    private fun header(measType: Int, count: Int, macMode: Int = 0): ByteArray =
        byteArrayOf(
            0x01, 0x00, 0x00, 0x00, // sequence
            0x2A, 0x00, 0x00, 0x00, // session handle = 42
            0x00, // RFU
            0x78, 0x00, 0x00, 0x00, // ranging interval = 120
            measType.toByte(),
            0x00, // RFU
            macMode.toByte(),
            0x00, 0x00, 0x00, 0x00, // primary session id
            0x00, 0x00, 0x00, 0x00, // RFU
            count.toByte(),
        )

    /** TWR 측정 1건 31B — 와이어 MAC 은 `5F DD`(=0xDD5F). */
    private fun twrRecord(
        status: Int = 0x00,
        distanceCm: Int = 146,
        azimuthRaw: Int = 0,
        rssiRaw: Int = 0,
    ): ByteArray = byteArrayOf(0x5F, 0xDD.toByte()) + // mac (LE 와이어)
        byteArrayOf(status.toByte(), 0x00) + // status, nlos
        byteArrayOf((distanceCm and 0xFF).toByte(), ((distanceCm shr 8) and 0xFF).toByte()) +
        byteArrayOf((azimuthRaw and 0xFF).toByte(), ((azimuthRaw shr 8) and 0xFF).toByte(), 0x00) + // azimuth + FoM
        ByteArray(3) + // elevation + FoM
        ByteArray(3) + // dest azimuth + FoM
        ByteArray(3) + // dest elevation + FoM
        byteArrayOf(0x00) + // slot in error
        byteArrayOf(rssiRaw.toByte()) + // rssi (Q7.1)
        ByteArray(11) // RFU

    @Test
    @DisplayName("TWR 측정을 디코딩한다 — 거리는 이미 cm, MAC 은 역순 hex")
    fun decodesTwrMeasurement() {
        val data = parseRangeData(header(RangingMeasType.TWR.code, 1) + twrRecord(distanceCm = 146))
        data.sessionHandle shouldBe 42L
        data.rangingIntervalMs shouldBe 120L
        data.measType shouldBe RangingMeasType.TWR
        data.macAddressSize shouldBe 2
        data.measurements shouldHaveSize 1
        val m = data.measurements.first()
        m.distanceCm shouldBe 146
        m.status shouldBe UciStatus.OK
        m.macAddress shouldBe "dd:5f" // pop_reverse().hex(":")
        normalizeTargetId(m.macAddress) shouldBe "5f:dd" // 화면 표기 = 폰 화면과 동일
    }

    @Test
    @DisplayName("측정이 여러 건이면 모두 디코딩한다")
    fun decodesMultipleMeasurements() {
        val payload = header(RangingMeasType.TWR.code, 2) +
            twrRecord(distanceCm = 100) + twrRecord(distanceCm = 250)
        val data = parseRangeData(payload)
        data.measurements.map { it.distanceCm } shouldBe listOf(100, 250)
    }

    @Test
    @DisplayName("실패한 측정도 status 를 그대로 보존한다 (거르는 것은 상위 몫)")
    fun keepsFailedMeasurementStatus() {
        val data = parseRangeData(
            header(RangingMeasType.TWR.code, 1) + twrRecord(status = UciStatus.RANGING_RX_TIMEOUT.code),
        )
        data.measurements.first().status shouldBe UciStatus.RANGING_RX_TIMEOUT
    }

    @Test
    @DisplayName("AoA 는 Q8.7 부호 있는 고정소수점 — 음수 각도도 복원된다")
    fun decodesSignedAoa() {
        val positive = parseRangeData(header(RangingMeasType.TWR.code, 1) + twrRecord(azimuthRaw = 30 * 128))
        positive.measurements.first().aoaAzimuthDeg shouldBe (30.0 plusOrMinus 0.01)

        val negativeRaw = (0x10000 - 28 * 128) and 0xFFFF
        val negative = parseRangeData(header(RangingMeasType.TWR.code, 1) + twrRecord(azimuthRaw = negativeRaw))
        negative.measurements.first().aoaAzimuthDeg shouldBe (-28.0 plusOrMinus 0.01)
    }

    @Test
    @DisplayName("rssi 는 Q7.1 을 음수 dBm 으로, 0 은 미지원이라 null 로 정규화된다")
    fun decodesRssi() {
        val data = parseRangeData(header(RangingMeasType.TWR.code, 1) + twrRecord(rssiRaw = 130))
        data.measurements.first().rssiDbm shouldBe (-65.0 plusOrMinus 0.01)
        normalizeRssi(data.measurements.first().rssiDbm) shouldBe -65.0
        normalizeRssi(0.0) shouldBe null
    }

    @Test
    @DisplayName("TWR 이 아닌 측정 타입은 측정을 만들지 않는다 (상위가 로그만 남긴다)")
    fun ignoresNonTwrTypes() {
        val data = parseRangeData(header(RangingMeasType.OWR_AOA.code, 1) + ByteArray(31))
        data.measType shouldBe RangingMeasType.OWR_AOA
        data.measurements shouldHaveSize 0
    }

    @Test
    @DisplayName("헤더가 짧으면 예외 — 호출부가 잡아 로그만 남긴다 (P8)")
    fun shortPayloadThrows() {
        shouldThrow<IllegalArgumentException> { parseRangeData(ByteArray(10)) }
    }

    @Test
    @DisplayName("측정 개수가 실제 데이터보다 많아도 읽은 만큼만 돌려준다")
    fun truncatedMeasurementsAreDropped() {
        val data = parseRangeData(header(RangingMeasType.TWR.code, 3) + twrRecord())
        data.measurements shouldHaveSize 1
    }

    @Test
    @DisplayName("target id 정규화 — na/빈값은 null, 2옥텟은 순서를 뒤집는다")
    fun normalizesTargetId() {
        normalizeTargetId(null) shouldBe null
        normalizeTargetId("na") shouldBe null
        normalizeTargetId("  ") shouldBe null
        normalizeTargetId("DD:5F") shouldBe "5f:dd"
        normalizeTargetId("01:02:03") shouldBe "01:02:03" // 2옥텟이 아니면 그대로
    }
}
