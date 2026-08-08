package com.mcandle.uwbconsole.ble

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

// 004 T103 — OOB_INFO 페이로드 파서 (사양서 §4, _reference/tests/test_oob_parser.py 의 계약 재현)
// 핵심 함정: 주소는 표시 순서 그대로(반전 금지), session_id 는 uint32 LE.

class OobParserTest {

    @Nested
    inner class Parse {

        /** 정상 7B: 사양서 예시 — "5F:DD"/42 → 01 5F DD 2A 00 00 00. */
        @Test
        fun parse_normal_7b() {
            val data = byteArrayOf(0x01, 0x5F, 0xDD.toByte(), 0x2A, 0x00, 0x00, 0x00)
            val r = parseOobInfo(data)
            r.kind shouldBe OobParseKind.OK
            val info = r.info.shouldNotBeNull()
            info.protocolVersion shouldBe 0x01
            info.uwbAddress shouldBe "5F:DD" // 반전 금지 — "DD:5F" 가 되면 안 됨
            info.sessionId shouldBe 42L
            info.versionMismatch.shouldBeFalse()
            r.error.shouldBeNull()
            r.rawHex shouldBe "01 5F DD 2A 00 00 00"
        }

        /** session_id little-endian: 2A 00 00 00 = 42 (BE 로 읽으면 704643072 — 함정 검증). */
        @Test
        fun session_id_is_little_endian() {
            val data = buildOobInfo("5F:DD", 0x01020304L)
            val r = parseOobInfo(data)
            r.info!!.sessionId shouldBe 0x01020304L
            // 바이트 배치 직접 확인: LSB 먼저
            data[OFFSET_SESSION_ID] shouldBe 0x04.toByte()
            data[OFFSET_SESSION_ID + 3] shouldBe 0x01.toByte()
        }

        /** 8B 이상: 추가 바이트는 무시하고 성공 (전방 호환). */
        @Test
        fun longer_payload_is_forward_compatible() {
            val data = buildOobInfo("5F:DD", 42L) + byteArrayOf(0x77, 0x66)
            val r = parseOobInfo(data)
            r.kind shouldBe OobParseKind.OK
            r.info!!.uwbAddress shouldBe "5F:DD"
        }

        /** 7B 미만 → INVALID + raw hex 보존, 예외 없음. */
        @Test
        fun short_payload_is_invalid() {
            val r = parseOobInfo(byteArrayOf(0x01, 0x5F, 0xDD.toByte(), 0x2A))
            r.kind shouldBe OobParseKind.INVALID
            r.info.shouldBeNull()
            r.error.shouldNotBeNull() shouldContain "too short"
            r.rawHex shouldBe "01 5F DD 2A"
        }

        /** 빈 페이로드도 예외 없이 INVALID. */
        @Test
        fun empty_payload_is_invalid() {
            parseOobInfo(ByteArray(0)).kind shouldBe OobParseKind.INVALID
        }

        /** 버전 > 0x01: v1 규칙으로 파싱은 성공 + versionMismatch 경고 (하드 실패 금지). */
        @Test
        fun higher_version_parses_with_warning() {
            val data = buildOobInfo("5F:DD", 42L, version = 0x02)
            val r = parseOobInfo(data)
            r.kind shouldBe OobParseKind.OK
            r.info!!.versionMismatch.shouldBeTrue()
            r.info!!.uwbAddress shouldBe "5F:DD"
        }

        /** session_id 상위 비트(uint32 최대값)도 부호 없이 보존된다. */
        @Test
        fun max_uint32_session_id() {
            val r = parseOobInfo(buildOobInfo("00:01", 0xFFFFFFFFL))
            r.info!!.sessionId shouldBe 0xFFFFFFFFL
        }
    }

    @Nested
    inner class Build {

        /** build → parse 왕복이 항등이다. */
        @Test
        fun roundtrip_is_identity() {
            val r = parseOobInfo(buildOobInfo("A3:07", 123456L))
            r.info!!.uwbAddress shouldBe "A3:07"
            r.info!!.sessionId shouldBe 123456L
        }

        /** 주소 바이트가 표시 순서 그대로 실린다 ("5F:DD" → 5F DD — 반전 금지 검증). */
        @Test
        fun address_bytes_are_not_reversed() {
            val data = buildOobInfo("5F:DD", 42L)
            data[OFFSET_ADDRESS] shouldBe 0x5F.toByte()
            data[OFFSET_ADDRESS + 1] shouldBe 0xDD.toByte()
        }

        /** 잘못된 주소 형식은 명시적 예외 (시뮬레이터·테스트 전용 헬퍼라 하드 실패 허용). */
        @Test
        fun invalid_address_throws() {
            shouldThrow<IllegalArgumentException> { buildOobInfo("5FDD00", 42L) }
            shouldThrow<IllegalArgumentException> { buildOobInfo("ZZ:XX", 42L) }
        }
    }
}
