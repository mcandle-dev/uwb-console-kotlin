package com.mcandle.uwbconsole.parser

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

// _reference/tests/test_parser.py 32케이스의 1:1 이관 — 케이스명·검증 의도를 그대로 유지한다.

private const val FIXED_TS = 1_750_000_000_000L // 순수성 확보용 고정 타임스탬프 (epoch ms)

class ParserTest {

    /** 측정 라인 파싱. */
    @Nested
    inner class TestMeasurement {

        /** 정상 측정: DIST와 ANGLE 모두 추출. */
        @Test
        fun test_normal() {
            val r = parseLine("DIST:85,ANGLE:-12", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 85
            m.angleDeg shouldBe -12
            r.event.shouldBeNull()
            r.error.shouldBeNull()
            r.raw shouldBe "DIST:85,ANGLE:-12"
            r.ts shouldBe FIXED_TS
        }

        /** ANGLE 없으면 angleDeg=null (거리만 표시, UI는 'N/A'). */
        @Test
        fun test_dist_only() {
            val r = parseLine("DIST:120", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 120
            m.angleDeg.shouldBeNull()
        }

        /** 키 순서 무관: ANGLE이 먼저 와도 동일하게 파싱. */
        @Test
        fun test_key_order_swapped() {
            val r = parseLine("ANGLE:45,DIST:300", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 300
            m.angleDeg shouldBe 45
        }

        /** 대소문자 무관: 소문자 키도 파싱 성공. */
        @Test
        fun test_lowercase_keys() {
            val r = parseLine("dist:85,angle:-12", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 85
            m.angleDeg shouldBe -12
        }

        /** 미지 필드(Q 등)는 무시하고 파싱 성공 (전방 호환). */
        @Test
        fun test_unknown_fields_ignored() {
            val r = parseLine("DIST:85,ANGLE:-12,Q:99", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 85
            m.angleDeg shouldBe -12
        }

        /** TARGET/ID 필드가 있으면 타겟 식별 정보를 보존한다. */
        @Test
        fun test_target_id_field() {
            val r = parseLine("DIST:85,ANGLE:-12,TARGET:2", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.targetId shouldBe "2"
        }

        /** RSSI 필드가 있으면 신호 세기(dBm)를 보존한다. */
        @Test
        fun test_rssi_field() {
            val r = parseLine("DIST:85,ANGLE:-12,RSSI:-60", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.rssiDbm shouldBe -60.0
        }

        /** RSSI 필드가 없으면 rssiDbm=null (미지원 표시용). */
        @Test
        fun test_rssi_missing_defaults_to_none() {
            val r = parseLine("DIST:85,ANGLE:-12", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.rssiDbm.shouldBeNull()
        }

        /** RSSI가 숫자가 아니면 invalid로 분류한다. */
        @Test
        fun test_rssi_invalid_value() {
            val r = parseLine("DIST:85,ANGLE:-12,RSSI:abc", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.error.shouldNotBeNull()
        }
    }

    /** 깨진 라인 — 앱을 죽이지 말고 원문·사유를 보존 (NFR-5). */
    @Nested
    inner class TestInvalid {

        /** 알 수 없는 키만 있는 깨진 라인 → invalid + 원문 보존. */
        @Test
        fun test_broken_line() {
            val r = parseLine("DI?T:8x,ANGL", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.measurement.shouldBeNull()
            r.event.shouldBeNull()
            r.error.shouldNotBeNull()
            r.raw shouldBe "DI?T:8x,ANGL"
        }

        /** 빈 라인 → invalid. */
        @Test
        fun test_empty_line() {
            val r = parseLine("", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.error.shouldNotBeNull()
        }

        /** 공백뿐인 라인도 빈 라인으로 취급. */
        @Test
        fun test_whitespace_only_line() {
            val r = parseLine("   \t ", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
        }

        /** DIST 값이 숫자가 아니면 invalid (숫자 변환 실패). */
        @Test
        fun test_dist_not_a_number() {
            val r = parseLine("DIST:abc,ANGLE:-12", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.error.shouldNotBeNull()
            r.raw shouldBe "DIST:abc,ANGLE:-12"
        }
    }

    /** 세션/OOB 상태 라인 파싱 (요구사항정의서 5.4). */
    @Nested
    inner class TestState {

        /** 정상 상태 5종: STATE:<값> → DeviceEvent(reason=null). */
        @ParameterizedTest
        @ValueSource(strings = ["SLEEP", "BLE_ADV", "BLE_CONN", "OOB_DONE", "RANGING"])
        fun test_normal_states(name: String) {
            val r = parseLine("STATE:$name", ts = FIXED_TS)
            r.kind shouldBe ParseKind.STATE
            val e = r.event.shouldNotBeNull()
            e.state shouldBe SessionState.valueOf(name)
            e.reason.shouldBeNull()
            r.measurement.shouldBeNull()
        }

        /** STATE:ERR는 REASON 사유를 동반한다. */
        @Test
        fun test_err_with_reason() {
            val r = parseLine("STATE:ERR,REASON:OOB_TIMEOUT", ts = FIXED_TS)
            r.kind shouldBe ParseKind.STATE
            val e = r.event.shouldNotBeNull()
            e.state shouldBe SessionState.ERR
            e.reason shouldBe "OOB_TIMEOUT"
        }

        /** 모르는 STATE 값은 UNKNOWN으로 살려서 전달 (앱이 죽지 않음). */
        @Test
        fun test_unknown_state_value() {
            val r = parseLine("STATE:FUTURE_MODE", ts = FIXED_TS)
            r.kind shouldBe ParseKind.STATE
            val e = r.event.shouldNotBeNull()
            e.state shouldBe SessionState.UNKNOWN
        }
    }

    /** Qorvo CLI 펌웨어(DW3_QM33 SDK)의 JSON 블록 파싱. */
    @Nested
    inner class TestCliJson {

        private val fullLine =
            """{"Block":123,"results":[{"Addr":"0x0001","Status":"Ok","D_cm":85,""" +
                """"LPDoA_deg":0.00,"LAoA_deg":-12.60,"LFoM":85,"RAoA_deg":0.00,"CFO_100ppm":-166}]}"""

        /** 실제 CLI 출력 한 줄: D_cm→거리, LAoA_deg→각도(반올림 정수). */
        @Test
        fun test_full_cli_line() {
            val r = parseLine(fullLine, ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 85
            m.angleDeg shouldBe -13
            r.error.shouldBeNull()
            r.raw shouldBe fullLine
        }

        /** LAoA_deg 없으면 angleDeg=null (DWM3001CDK는 AoA 미지원 가능). */
        @Test
        fun test_no_angle_key() {
            val r = parseLine("""{"Block":5,"results":[{"Status":"Ok","D_cm":120}]}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 120
            m.angleDeg.shouldBeNull()
        }

        /** D_cm가 실수여도 반올림 정수로 수용. */
        @Test
        fun test_dist_float_rounded() {
            val r = parseLine("""{"results":[{"D_cm":85.6}]}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 86
        }

        /** results 배열 없이 최상위에 D_cm가 있어도 측정으로 인정. */
        @Test
        fun test_top_level_dist() {
            val r = parseLine("""{"D_cm":42,"LAoA_deg":7.2}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 42
            m.angleDeg shouldBe 7
        }

        /** 측정 없는 블록(Rx timeout 등) → invalid, Status를 사유에 보존. */
        @Test
        fun test_rx_timeout_block() {
            val r = parseLine(
                """{"Block":124,"results":[{"Addr":"0x0001","Status":"Rx timeout"}]}""",
                ts = FIXED_TS,
            )
            r.kind shouldBe ParseKind.INVALID
            val error = r.error.shouldNotBeNull()
            error shouldContain "Rx timeout"
        }

        /** 빈 results 배열 → invalid (앱은 죽지 않음). */
        @Test
        fun test_empty_results() {
            val r = parseLine("""{"Block":1,"results":[]}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.error.shouldNotBeNull()
        }

        /** 잘린/깨진 JSON → invalid + 원문 보존. */
        @Test
        fun test_broken_json() {
            val raw = """{"Block":123,"results":[{"D_cm":85"""
            val r = parseLine(raw, ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
            r.error.shouldNotBeNull()
            r.raw shouldBe raw
        }

        /** D_cm/results 없는 JSON 오브젝트 → invalid. */
        @Test
        fun test_json_root_not_object() {
            val r = parseLine("""{"oops": 1}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.INVALID
        }

        /** JSON 경로도 범위 초과 판별과 연동된다. */
        @Test
        fun test_out_of_range_json_dist() {
            val r = parseLine("""{"results":[{"D_cm":9999}]}""", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            isOutOfRange(m).shouldBeTrue()
        }
    }

    /** 범위 초과 — 파싱은 성공, UI 경고용 판별만 참. */
    @Nested
    inner class TestOutOfRange {

        /** 거리 5000cm 초과 → 성공 파싱 + outOfRange=true. */
        @Test
        fun test_dist_over_max() {
            val r = parseLine("DIST:9999,ANGLE:0", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            m.distCm shouldBe 9999
            isOutOfRange(m).shouldBeTrue()
        }

        /** 각도 ±90° 초과 → 성공 파싱 + outOfRange=true. */
        @Test
        fun test_angle_over_max() {
            val r = parseLine("DIST:100,ANGLE:135", ts = FIXED_TS)
            r.kind shouldBe ParseKind.MEASUREMENT
            val m = r.measurement.shouldNotBeNull()
            isOutOfRange(m).shouldBeTrue()
        }

        /** 정상 범위 값은 경고 대상이 아니다. */
        @Test
        fun test_in_range_is_not_flagged() {
            val r = parseLine("DIST:85,ANGLE:-12", ts = FIXED_TS)
            val m = r.measurement.shouldNotBeNull()
            isOutOfRange(m).shouldBeFalse()
        }
    }
}
