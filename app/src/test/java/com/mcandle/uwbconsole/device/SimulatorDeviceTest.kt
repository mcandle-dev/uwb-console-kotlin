package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.SessionState
import com.mcandle.uwbconsole.parser.parseLine
import com.mcandle.uwbconsole.parser.ParseKind
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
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

// 002 T202~T204 — SimulatorDevice 를 가상 시간으로 검증 (실기기·실시간 대기 불필요)

@OptIn(ExperimentalCoroutinesApi::class)
class SimulatorDeviceTest {

    private fun TestScope.newDevice(
        simulateOobTimeout: Boolean = false,
        numTargets: Int = SIM_NUM_TARGETS,
    ) = SimulatorDevice(
        simulateOobTimeout = simulateOobTimeout,
        numTargets = numTargets,
        dispatcher = StandardTestDispatcher(testScheduler),
        random = Random(42),
        now = { 0L },
    )

    private fun TestScope.collectAll(
        dev: SimulatorDevice,
    ): Pair<MutableList<DeviceEvent>, MutableList<Measurement>> {
        val events = mutableListOf<DeviceEvent>()
        val measurements = mutableListOf<Measurement>()
        backgroundScope.launch(StandardTestDispatcher(testScheduler)) {
            dev.events.collect { events += it }
        }
        backgroundScope.launch(StandardTestDispatcher(testScheduler)) {
            dev.measurements.collect { measurements += it }
        }
        runCurrent() // 수집 시작을 emit 보다 먼저 보장
        return events to measurements
    }

    @Nested
    inner class SessionFlow {

        /** T202: BLE_ADV→BLE_CONN→OOB_DONE→RANGING 이 0.5s 간격으로 순서대로 나온다. */
        @Test
        fun normal_session_flow_order() = runTest {
            val dev = newDevice()
            val (events, _) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)

            advanceTimeBy(SIM_SESSION_STEP_INTERVAL_MS * 4)
            runCurrent()

            events.map { it.state } shouldBe listOf(
                SessionState.BLE_ADV,
                SessionState.BLE_CONN,
                SessionState.OOB_DONE,
                SessionState.RANGING,
            )
            events.forEach { it.reason.shouldBeNull() }
            dev.disconnect()
        }

        /** T202: 각 단계 raw 는 데이터 계약 형식(STATE:<값>)이어서 001 파서로 되읽을 수 있다. */
        @Test
        fun session_raw_lines_are_contract_compatible() = runTest {
            val dev = newDevice()
            val (events, _) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)
            advanceTimeBy(SIM_SESSION_STEP_INTERVAL_MS * 4)
            runCurrent()

            events.forEach { e ->
                val reparsed = parseLine(e.raw, ts = 0L)
                reparsed.kind shouldBe ParseKind.STATE
                reparsed.event!!.state shouldBe e.state
            }
            dev.disconnect()
        }

        /** T202: simulateOobTimeout=true → OOB 단계에서 STATE:ERR,REASON:OOB_TIMEOUT, 측정 없음. */
        @Test
        fun oob_timeout_toggle_emits_err_and_stops() = runTest {
            val dev = newDevice(simulateOobTimeout = true)
            val (events, measurements) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)

            advanceTimeBy(SIM_SESSION_STEP_INTERVAL_MS * 10) // 충분히 진행
            runCurrent()

            events.map { it.state } shouldBe listOf(
                SessionState.BLE_ADV,
                SessionState.BLE_CONN,
                SessionState.ERR,
            )
            events.last().reason shouldBe SIM_OOB_TIMEOUT_REASON
            events.last().raw shouldBe "STATE:ERR,REASON:$SIM_OOB_TIMEOUT_REASON"
            measurements.shouldBeEmpty()
            dev.disconnect()
        }
    }

    @Nested
    inner class RangingLoop {

        private val sessionMs = SIM_SESSION_STEP_INTERVAL_MS * 4

        /** T203: RANGING 진입 후 10Hz 틱마다 타겟 3개 측정이 생성된다. */
        @Test
        fun multi_target_measurements_at_10hz() = runTest {
            val dev = newDevice()
            val (_, measurements) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)

            advanceTimeBy(sessionMs + SIM_MEASUREMENT_INTERVAL_MS * 10)
            runCurrent()

            measurements.size shouldBe 10 * SIM_NUM_TARGETS
            measurements.map { it.targetId }.toSet() shouldBe setOf("1", "2", "3")
            dev.disconnect()
        }

        /** T203: 랜덤워크 값이 원본과 동일한 클램프 범위를 지킨다. */
        @Test
        fun random_walk_stays_in_clamped_ranges() = runTest {
            val dev = newDevice()
            val (_, measurements) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)

            advanceTimeBy(sessionMs + SIM_MEASUREMENT_INTERVAL_MS * 200)
            runCurrent()

            measurements.shouldNotBeEmpty()
            measurements.forEach { m ->
                m.distCm!! shouldBeInRange SIM_DIST_MIN_CM..SIM_DIST_MAX_CM
                m.angleDeg!! shouldBeInRange SIM_ANGLE_MIN_DEG..SIM_ANGLE_MAX_DEG
                m.rssiDbm!!.toInt() shouldBeInRange SIM_RSSI_MIN_DBM..SIM_RSSI_MAX_DBM
            }
            dev.disconnect()
        }

        /** T203: 측정 raw 라인도 001 파서로 되읽으면 동일 측정이 된다 (데이터 계약 왕복). */
        @Test
        fun measurement_raw_lines_are_contract_compatible() = runTest {
            val dev = newDevice()
            val (_, measurements) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)
            advanceTimeBy(sessionMs + SIM_MEASUREMENT_INTERVAL_MS)
            runCurrent()

            measurements.shouldNotBeEmpty()
            measurements.forEach { m ->
                val reparsed = parseLine(m.raw, ts = 0L)
                reparsed.kind shouldBe ParseKind.MEASUREMENT
                reparsed.measurement!!.distCm shouldBe m.distCm
                reparsed.measurement!!.angleDeg shouldBe m.angleDeg
                reparsed.measurement!!.targetId shouldBe m.targetId
            }
            dev.disconnect()
        }

        /** stopRanging()은 측정만 멈추고(연결 유지), startRanging()으로 재개된다. */
        @Test
        fun stop_ranging_pauses_measurements_only() = runTest {
            val dev = newDevice()
            val (_, measurements) = collectAll(dev)
            dev.connect(SIM_PORT_NAME)
            advanceTimeBy(sessionMs + SIM_MEASUREMENT_INTERVAL_MS * 5)
            runCurrent()
            val countBefore = measurements.size

            dev.stopRanging()
            advanceTimeBy(SIM_MEASUREMENT_INTERVAL_MS * 20)
            runCurrent()
            measurements.size shouldBe countBefore // 정지 동안 증가 없음
            dev.isConnected().shouldBeTrue() // 연결은 유지

            dev.startRanging()
            advanceTimeBy(SIM_MEASUREMENT_INTERVAL_MS * 5)
            runCurrent()
            (measurements.size > countBefore).shouldBeTrue()
            dev.disconnect()
        }
    }

    @Nested
    inner class Lifecycle {

        /** T204: 연결→해제 10회 반복 후 좀비 코루틴 없음 (acceptance-map #5). */
        @Test
        fun ten_connect_disconnect_cycles_leave_no_zombie_jobs() = runTest {
            val dev = newDevice()
            val seenJobs = mutableListOf<kotlinx.coroutines.Job>()
            repeat(10) {
                dev.connect(SIM_PORT_NAME)
                dev.isConnected().shouldBeTrue()
                seenJobs += dev.job!!
                advanceTimeBy(SIM_SESSION_STEP_INTERVAL_MS * 4 + SIM_MEASUREMENT_INTERVAL_MS * 3)
                dev.disconnect()
                dev.isConnected().shouldBeFalse()
                dev.job.shouldBeNull()
            }
            // 이번 세션에서 만든 모든 Job 이 전수 비활성 (좀비 없음)
            seenJobs.size shouldBe 10
            seenJobs.forEach { it.isActive.shouldBeFalse() }
        }

        /** 이중 connect 는 무시된다 (원본 "이미 연결됨 — connect 무시"). */
        @Test
        fun second_connect_is_ignored() = runTest {
            val dev = newDevice()
            dev.connect(SIM_PORT_NAME)
            runCurrent()
            val firstJob = dev.job
            dev.connect(SIM_PORT_NAME)
            dev.job shouldBe firstJob
            dev.disconnect()
        }

        /** 미연결 상태 disconnect 는 안전한 no-op. */
        @Test
        fun disconnect_without_connect_is_safe() = runTest {
            val dev = newDevice()
            dev.disconnect()
            dev.isConnected().shouldBeFalse()
        }
    }

    @Nested
    inner class Constants {

        /** T201: 원본 radar_device.py 상수와 diff 없음 (초 단위는 ms 로 환산). */
        @Test
        fun constants_match_reference() {
            SIM_PORT_NAME shouldBe "SIM"
            SIM_SESSION_STEP_INTERVAL_MS shouldBe 500L
            SIM_MEASUREMENT_INTERVAL_MS shouldBe 100L
            SIM_DIST_INITIAL_CM shouldBe 200
            SIM_DIST_MIN_CM shouldBe 20
            SIM_DIST_MAX_CM shouldBe 300
            SIM_DIST_STEP_CM shouldBe 10
            SIM_ANGLE_INITIAL_DEG shouldBe 0
            SIM_ANGLE_MIN_DEG shouldBe -90
            SIM_ANGLE_MAX_DEG shouldBe 90
            SIM_ANGLE_STEP_DEG shouldBe 5
            SIM_OOB_TIMEOUT_REASON shouldBe "OOB_TIMEOUT"
            SIM_NUM_TARGETS shouldBe 3
            SIM_TARGET_DIST_SPACING_CM shouldBe 40
            SIM_TARGET_ANGLE_SPREAD_DEG shouldBe 35
            SIM_RSSI_INITIAL_DBM shouldBe -65
            SIM_RSSI_MIN_DBM shouldBe -95
            SIM_RSSI_MAX_DBM shouldBe -40
            SIM_RSSI_STEP_DBM shouldBe 2
        }

        @Test
        fun list_ports_returns_sim() {
            SimulatorDevice.listPorts() shouldBe listOf("SIM")
        }
    }
}
