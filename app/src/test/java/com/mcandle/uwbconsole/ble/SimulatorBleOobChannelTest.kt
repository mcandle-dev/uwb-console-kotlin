package com.mcandle.uwbconsole.ble

import com.mcandle.uwbconsole.BleMode
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.SessionState
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

// 004 T202~T204 — SimulatorBleOobChannel 을 가상 시간으로 검증 (폰·보드 불필요)

private const val TEST_DELAY_MS = 10L

@OptIn(ExperimentalCoroutinesApi::class)
class SimulatorBleOobChannelTest {

    private class Collected(
        val scans: MutableList<List<OobPeripheral>> = mutableListOf(),
        val infos: MutableList<OobParseResult> = mutableListOf(),
        val events: MutableList<DeviceEvent> = mutableListOf(),
        val disconnects: MutableList<String> = mutableListOf(),
    )

    private fun TestScope.newChannel(
        addresses: List<String>? = null,
        failMode: String? = null,
        mode: BleMode = BleMode.SCANNER,
    ) = SimulatorBleOobChannel(
        addresses = addresses,
        failMode = failMode,
        mode = mode,
        delayMs = TEST_DELAY_MS,
        dispatcher = StandardTestDispatcher(testScheduler),
        random = Random(7),
        now = { 0L },
    )

    private fun TestScope.collectAll(ch: SimulatorBleOobChannel): Collected {
        val c = Collected()
        val d = StandardTestDispatcher(testScheduler)
        backgroundScope.launch(d) { ch.scanResults.collect { c.scans += it } }
        backgroundScope.launch(d) { ch.oobInfo.collect { c.infos += it } }
        backgroundScope.launch(d) { ch.events.collect { c.events += it } }
        backgroundScope.launch(d) { ch.disconnects.collect { c.disconnects += it } }
        runCurrent()
        return c
    }

    /** 스캔→연결→Read 전체 흐름: BLE_ADV → BLE_CONN → OOB_DONE + 올바른 페이로드 (T202). */
    @Test
    fun full_flow_scan_connect_read() = runTest {
        val ch = newChannel()
        val c = collectAll(ch)

        ch.scan()
        advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
        c.scans.single().size shouldBe 1
        val p = c.scans.single().single()
        p.name shouldBe ADV_LOCAL_NAME

        ch.connect(p)
        advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
        ch.isConnected().shouldBeTrue()

        ch.readOob()
        advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

        c.events.map { it.state } shouldBe listOf(
            SessionState.BLE_ADV,
            SessionState.BLE_CONN,
            SessionState.OOB_DONE,
        )
        val info = c.infos.single()
        info.kind shouldBe OobParseKind.OK
        info.info!!.uwbAddress shouldBe "5F:DD" // SIM_DEFAULT_ADDRESSES — 반전 금지
        info.info!!.sessionId shouldBe SIM_DEFAULT_SESSION_ID
        ch.disconnect()
    }

    /** 다중 폰: 주소 3개 → 스캔 목록 3대 (SIM-OOB-0..2). */
    @Test
    fun multiple_addresses_yield_multiple_peripherals() = runTest {
        val ch = newChannel(addresses = listOf("5F:DD", "A0:01", "B0:02"))
        val c = collectAll(ch)
        ch.scan()
        advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
        c.scans.single().map { it.deviceId } shouldBe listOf("SIM-OOB-0", "SIM-OOB-1", "SIM-OOB-2")
        ch.disconnect()
    }

    // 008 T104 — 커넥션리스 모드(BEACON/ADVERTISE)의 (A) 규칙 재현 검증
    @Nested
    inner class ConnectionlessModes {

        /** BEACON: 이벤트 순서는 v1 과 동일하되 connect/readOob 는 지연 없이 즉시다. */
        @Test
        fun beacon_flow_is_immediate_after_scan() = runTest {
            val ch = newChannel(mode = BleMode.BEACON)
            val c = collectAll(ch)

            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            val p = c.scans.single().single()

            // 시간 전진 없이 runCurrent 만 — 즉시 처리 증명 ((A): connect = BLE_CONN 재매핑)
            ch.connect(p)
            runCurrent()
            ch.isConnected().shouldBeTrue()

            ch.readOob()
            runCurrent()

            c.events.map { it.state } shouldBe listOf(
                SessionState.BLE_ADV,
                SessionState.BLE_CONN,
                SessionState.OOB_DONE,
            )
            val info = c.infos.single()
            info.kind shouldBe OobParseKind.OK
            info.info!!.uwbAddress shouldBe "5F:DD"
            info.info!!.sessionId shouldBe SIM_DEFAULT_SESSION_ID
            ch.disconnect()
        }

        /** ADVERTISE: 관찰 동작은 BEACON 과 동일 (송출은 병행 — 시뮬은 로그로 재현, §2-1). */
        @Test
        fun advertise_mode_observe_behaves_like_beacon() = runTest {
            val ch = newChannel(mode = BleMode.ADVERTISE)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            runCurrent()
            ch.readOob()
            runCurrent()
            c.events.map { it.state } shouldBe listOf(
                SessionState.BLE_ADV,
                SessionState.BLE_CONN,
                SessionState.OOB_DONE,
            )
            ch.disconnect()
        }

        /** 커넥션리스에서도 OOB_PARSE 실패 시나리오(§7-13)가 재현된다. */
        @Test
        fun beacon_parse_fail_emits_invalid_and_err() = runTest {
            val ch = newChannel(mode = BleMode.BEACON)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            runCurrent()

            ch.failMode = REASON_OOB_PARSE
            ch.readOob()
            runCurrent()

            c.infos.single().kind shouldBe OobParseKind.INVALID
            c.events.last().state shouldBe SessionState.ERR
            c.events.last().reason shouldBe REASON_OOB_PARSE
            ch.disconnect()
        }
    }

    // 009 T104 — 모드 4 (GATT_SERVER): 콘솔=서버, 폰이 걸어오는 흐름의 (A) 재매핑 검증
    @Nested
    inner class GattServerMode {

        /** 모드 4: BLE_ADV 는 광고 시작 즉시(§6-1), 폰의 연결→Write 후 발견 목록이 온다. */
        @Test
        fun gatt_server_flow_advertise_then_phone_connects_and_writes() = runTest {
            val ch = newChannel(mode = BleMode.GATT_SERVER)
            val c = collectAll(ch)

            ch.scan()
            runCurrent() // 광고 시작 = BLE_ADV — 시간 전진 없이 즉시 점등돼야 한다
            c.events.map { it.state } shouldBe listOf(SessionState.BLE_ADV)
            c.scans.shouldBeEmpty() // 폰이 아직 안 왔다

            advanceTimeBy(TEST_DELAY_MS * 3); runCurrent() // 폰 연결 → Write 체인
            val p = c.scans.single().single()

            ch.connect(p) // 확정 = BLE_CONN 재매핑, 지연 0
            runCurrent()
            ch.isConnected().shouldBeTrue()

            ch.readOob() // 마지막 Write 재방출, 지연 0
            runCurrent()

            c.events.map { it.state } shouldBe listOf(
                SessionState.BLE_ADV,
                SessionState.BLE_CONN,
                SessionState.OOB_DONE,
            )
            val info = c.infos.single()
            info.kind shouldBe OobParseKind.OK
            info.info!!.uwbAddress shouldBe "5F:DD" // PHONE_INFO — 폰 주소 의미 (§4 모드 4)
            info.info!!.sessionId shouldBe SIM_DEFAULT_SESSION_ID
            ch.disconnect()
        }

        /** §7-18: Write 파싱 실패 — INVALID + ERR(OOB_PARSE), 폰 통보는 없다 (WoR). */
        @Test
        fun gatt_server_parse_fail_emits_invalid_and_err() = runTest {
            val ch = newChannel(mode = BleMode.GATT_SERVER)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 3); runCurrent()
            ch.connect(c.scans.single().single())
            runCurrent()

            ch.failMode = REASON_OOB_PARSE
            ch.readOob()
            runCurrent()

            c.infos.single().kind shouldBe OobParseKind.INVALID
            c.events.last().state shouldBe SessionState.ERR
            c.events.last().reason shouldBe REASON_OOB_PARSE
            ch.disconnect()
        }

        /** §7-17: 폰 끊김 → DISCONNECT_PEER + 광고 재개 → 재연결로 재발견된다. */
        @Test
        fun peer_disconnect_resumes_advertising_and_rediscovers() = runTest {
            val ch = newChannel(mode = BleMode.GATT_SERVER)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 3); runCurrent()
            ch.connect(c.scans.single().single())
            runCurrent()
            ch.isConnected().shouldBeTrue()

            ch.simulatePeerDisconnect()
            runCurrent()
            ch.isConnected().shouldBeFalse()
            c.disconnects shouldBe listOf(DISCONNECT_PEER)

            advanceTimeBy(TEST_DELAY_MS * 3); runCurrent() // 재연결 체인
            c.scans.size shouldBe 2 // 재발견 — 목록이 다시 발행된다
            ch.disconnect()
        }

        /** 재발급(재Write) 대응물 — 확정 후 simulateAddressChange 로 새 주소가 재전달된다. */
        @Test
        fun rewrite_delivers_new_address_without_extra_done() = runTest {
            val ch = newChannel(mode = BleMode.GATT_SERVER)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 3); runCurrent()
            ch.connect(c.scans.single().single())
            runCurrent()
            ch.readOob()
            runCurrent()

            ch.simulateAddressChange("A1:B2")
            runCurrent()
            c.infos.last().info!!.uwbAddress shouldBe "A1:B2"
            c.events.count { it.state == SessionState.OOB_DONE } shouldBe 1 // OOB_DONE 재발행 없음
            ch.disconnect()
        }
    }

    @Nested
    inner class FailModes {

        /** T203: failMode=BLE_CONN_FAIL → ERR(BLE_CONN_FAIL), 연결 안 됨. */
        @Test
        fun ble_conn_fail_emits_err() = runTest {
            val ch = newChannel(failMode = REASON_BLE_CONN_FAIL)
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

            val err = c.events.last()
            err.state shouldBe SessionState.ERR
            err.reason shouldBe REASON_BLE_CONN_FAIL
            ch.isConnected().shouldBeFalse()
            ch.disconnect()
        }

        /** T203: failMode=OOB_PARSE → 짧은 페이로드 INVALID + ERR(OOB_PARSE). */
        @Test
        fun oob_parse_fail_emits_invalid_and_err() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

            ch.failMode = REASON_OOB_PARSE // 실행 중 토글 가능 (원본 공개 속성 승계)
            ch.readOob()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

            c.infos.single().kind shouldBe OobParseKind.INVALID
            val err = c.events.last()
            err.state shouldBe SessionState.ERR
            err.reason shouldBe REASON_OOB_PARSE
            ch.disconnect()
        }

        /** T203: simulateAddressChange() → 새 주소의 OOB_INFO 가 Notify 경로로 온다. */
        @Test
        fun address_change_delivers_new_payload() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

            ch.simulateAddressChange("A1:B2")
            runCurrent()
            c.infos.last().info!!.uwbAddress shouldBe "A1:B2"

            ch.simulateAddressChange() // 랜덤 재발급도 기존 주소와 달라야 한다
            runCurrent()
            c.infos.last().info!!.uwbAddress shouldNotBe "A1:B2"
            ch.disconnect()
        }

        /** 미연결 상태 simulateAddressChange 는 무시. */
        @Test
        fun address_change_without_connection_is_ignored() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            ch.simulateAddressChange("A1:B2")
            runCurrent()
            c.infos.shouldBeEmpty()
        }
    }

    @Nested
    inner class Lifecycle {

        /** T204: 연결→해제 반복 후 대기 작업 전수 취소 — 좀비 코루틴 없음. */
        @Test
        fun repeated_connect_disconnect_leaves_no_pending_jobs() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            repeat(10) {
                ch.scan()
                advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
                ch.connect(c.scans.last().single())
                advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
                ch.isConnected().shouldBeTrue()
                ch.disconnect()
                ch.isConnected().shouldBeFalse()
                ch.pendingJobs.forEach { it.isActive.shouldBeFalse() }
                ch.pendingJobs.shouldBeEmpty()
            }
            runCurrent() // 마지막 disconnect emit 수집 대기
            c.disconnects.size shouldBe 10
            c.disconnects.toSet() shouldBe setOf(DISCONNECT_USER)
        }

        /** 해제가 read 대기 작업을 끊는다 — 해제 후 늦은 OOB_INFO 가 오지 않는다. */
        @Test
        fun disconnect_cancels_pending_read() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            ch.scan()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            ch.connect(c.scans.single().single())
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()

            ch.readOob() // 지연 중 즉시 해제
            ch.disconnect()
            advanceTimeBy(TEST_DELAY_MS * 10); runCurrent()
            c.infos.shouldBeEmpty()
        }

        /** 미연결 readOob 는 무시 (로그만). */
        @Test
        fun read_without_connection_is_ignored() = runTest {
            val ch = newChannel()
            val c = collectAll(ch)
            ch.readOob()
            advanceTimeBy(TEST_DELAY_MS * 2); runCurrent()
            c.infos.shouldBeEmpty()
        }
    }
}
