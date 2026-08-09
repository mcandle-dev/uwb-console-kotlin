package com.mcandle.uwbconsole.device.uci

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 007 T205 — 헤더 인코딩 벡터 + 수신 조립 (청크 분할 / 연속 패킷 / 잘린 헤더 / PBF 재조립).
// LineAssemblerTest(002)와 같은 패턴.

class UciPacketTest {

    @Test
    @DisplayName("헤더는 MT<<5 | PBF<<4 | GID / OID / 0 / length")
    fun headerEncoding() {
        val packet = encodePacket(MessageType.COMMAND, Gid.SESSION, OidSession.INIT, byteArrayOf(1, 2, 3))
        packet.toHex() shouldBe "21" + "00" + "00" + "03" + "010203"
    }

    @Test
    @DisplayName("분할 조각은 PBF=1 로 표시된다")
    fun fragmentSetsPbf() {
        val fragment = encodePacket(MessageType.COMMAND, Gid.RANGING, OidRanging.START, byteArrayOf(9), lastFragment = false)
        (fragment[0].toInt() and 0x10) shouldBe 0x10
        (fragment[0].toInt() and 0x0F) shouldBe Gid.RANGING.code
    }

    @Test
    @DisplayName("255B 를 넘는 명령은 여러 패킷으로 쪼개지고 마지막만 PBF=0")
    fun longCommandIsSplit() {
        val payload = ByteArray(600) { it.toByte() }
        val packets = encodeCommand(Gid.SESSION, OidSession.SET_APP_CONFIG, payload)
        packets shouldHaveSize 3
        (packets[0][0].toInt() and 0x10) shouldBe 0x10
        (packets[1][0].toInt() and 0x10) shouldBe 0x10
        (packets[2][0].toInt() and 0x10) shouldBe 0x00
        packets.sumOf { it.size - UCI_HEADER_LEN } shouldBe 600
    }

    @Test
    @DisplayName("한 번에 들어온 연속 패킷을 모두 조립한다")
    fun assemblesBackToBackPackets() {
        val a = encodePacket(MessageType.RESPONSE, Gid.SESSION, OidSession.INIT, byteArrayOf(0, 42, 0, 0, 0))
        val b = encodePacket(MessageType.NOTIFICATION, Gid.RANGING, OidRanging.START, byteArrayOf(7))
        val out = UciPacketAssembler().feed(a + b)
        out shouldHaveSize 2
        out[0].messageType shouldBe MessageType.RESPONSE
        out[1].messageType shouldBe MessageType.NOTIFICATION
        out[1].payload.toHex() shouldBe "07"
    }

    @Test
    @DisplayName("청크가 헤더 중간에서 잘려도 다음 청크에서 이어 조립한다")
    fun assemblesAcrossChunkBoundary() {
        val packet = encodePacket(MessageType.RESPONSE, Gid.RANGING, OidRanging.STOP, byteArrayOf(0))
        val assembler = UciPacketAssembler()
        assembler.feed(packet.copyOfRange(0, 2)) shouldHaveSize 0 // 헤더도 안 찼다
        assembler.feed(packet.copyOfRange(2, 4)) shouldHaveSize 0 // 페이로드 대기
        val out = assembler.feed(packet.copyOfRange(4, packet.size))
        out shouldHaveSize 1
        out[0].oid shouldBe OidRanging.STOP
    }

    @Test
    @DisplayName("PBF 조각들은 같은 GID/OID 로 이어 붙여 한 메시지가 된다")
    fun reassemblesFragments() {
        val first = encodePacket(MessageType.RESPONSE, Gid.SESSION, OidSession.SET_APP_CONFIG, byteArrayOf(1, 2), lastFragment = false)
        val last = encodePacket(MessageType.RESPONSE, Gid.SESSION, OidSession.SET_APP_CONFIG, byteArrayOf(3, 4))
        val assembler = UciPacketAssembler()
        assembler.feed(first) shouldHaveSize 0
        val out = assembler.feed(last)
        out shouldHaveSize 1
        out[0].payload.toHex() shouldBe "01020304"
    }

    @Test
    @DisplayName("Data 패킷은 길이 필드가 2바이트 LE 다")
    fun dataPacketUsesTwoByteLength() {
        val payload = ByteArray(300) { 0x5A }
        val header = byteArrayOf(
            (MessageType.DATA_PACKET.code shl 5).toByte(),
            0x01,
            (300 and 0xFF).toByte(),
            ((300 shr 8) and 0xFF).toByte(),
        )
        val out = UciPacketAssembler().feed(header + payload)
        out shouldHaveSize 1
        out[0].payload.size shouldBe 300
    }

    @Test
    @DisplayName("알 수 없는 MT 는 버퍼를 비우고 동기를 회복한다")
    fun unknownMessageTypeResyncs() {
        val assembler = UciPacketAssembler()
        val garbage = byteArrayOf(0xE0.toByte(), 0x00, 0x00, 0x00) // MT=7
        assembler.feed(garbage) shouldHaveSize 0
        assembler.desyncCount shouldBe 1
        val good = encodePacket(MessageType.NOTIFICATION, Gid.CORE, 0x01, byteArrayOf(2))
        assembler.feed(good) shouldHaveSize 1
    }

    @Test
    @DisplayName("응답 파서 — SESSION_INIT 핸들, 핸들 없는 펌웨어, SET_APP_CONFIG 거부 목록")
    fun responseParsers() {
        val (okStatus, handle) = parseSessionInitResponse(byteArrayOf(0x00, 0x2A, 0, 0, 0))
        okStatus shouldBe UciStatus.OK
        handle shouldBe 42L

        val (statusNoHandle, none) = parseSessionInitResponse(byteArrayOf(0x00))
        statusNoHandle shouldBe UciStatus.OK
        none shouldBe null // 호출부가 세션 ID 를 핸들로 대체한다

        val (cfgStatus, rejected) = parseSetAppConfigResponse(
            byteArrayOf(0x04, 0x02, 0x09, 0x04, 0x07, 0x05),
        )
        cfgStatus shouldBe UciStatus.INVALID_PARAM
        rejected shouldHaveSize 2
        rejected[0].id shouldBe AppConfigId.RANGING_INTERVAL
        rejected[0].status shouldBe UciStatus.INVALID_PARAM
        rejected[1].id shouldBe AppConfigId.DST_MAC_ADDRESS

        parseStatusResponse(byteArrayOf(0x00)) shouldBe UciStatus.OK
        parseStatusResponse(byteArrayOf()) shouldBe UciStatus.UNKNOWN
    }
}
