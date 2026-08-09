package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

// 005 T101 — 수신 워치독: 2초 무수신 감지 + 재개 알림 (가상 시간 + 가짜 디바이스)

@OptIn(ExperimentalCoroutinesApi::class)
class WatchdogRadarDeviceTest {

    /** 테스트가 직접 emit 을 조종하는 가짜 디바이스. */
    private class FakeDevice : RadarDevice {
        val meas = MutableSharedFlow<Measurement>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        val logsFlow = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        var connected = false
        override val measurements: SharedFlow<Measurement> = meas
        override val events: SharedFlow<DeviceEvent> = MutableSharedFlow()
        override val logs: SharedFlow<String> = logsFlow
        override fun connect(port: String, baud: Int) { connected = true }
        override suspend fun disconnect() { connected = false }
        override fun isConnected(): Boolean = connected
        override fun startRanging() {}
        override fun stopRanging() {}
    }

    private fun measurement(ts: Long) =
        Measurement(distCm = 100, angleDeg = 0, raw = "DIST:100,ANGLE:0", ts = ts)

    @Test
    fun stale_after_2s_silence_then_recovers() = runTest {
        var clock = 0L
        val fake = FakeDevice()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dog = WatchdogRadarDevice(fake, dispatcher = dispatcher, now = { clock })
        val logs = mutableListOf<String>()
        backgroundScope.launch(dispatcher) { dog.logs.collect { logs += it } }
        runCurrent()

        dog.connect("PORT")
        // 데이터 수신 → 정상
        fake.meas.tryEmit(measurement(0L))
        clock = 100L
        advanceTimeBy(WATCHDOG_POLL_MS + 1); runCurrent()
        dog.stale.value.shouldBeFalse()

        // 2초 넘게 무수신 → stale + 로그
        clock = 2_500L
        advanceTimeBy(WATCHDOG_POLL_MS + 1); runCurrent()
        dog.stale.value.shouldBeTrue()
        logs.count { "수신없음" in it } shouldBe 1

        // 수신 재개 → 복귀 로그
        fake.meas.tryEmit(measurement(2_600L))
        clock = 2_600L
        advanceTimeBy(WATCHDOG_POLL_MS + 1); runCurrent()
        dog.stale.value.shouldBeFalse()
        logs shouldContain "$LINK_LOG_PREFIX 수신 재개"
        dog.disconnect()
    }

    /** 수신 이력이 없으면(연결 직후) stale 로 오판하지 않는다. */
    @Test
    fun no_data_yet_is_not_stale() = runTest {
        var clock = 0L
        val fake = FakeDevice()
        val dog = WatchdogRadarDevice(fake, dispatcher = StandardTestDispatcher(testScheduler), now = { clock })
        dog.connect("PORT")
        clock = 10_000L
        advanceTimeBy(WATCHDOG_POLL_MS * 4); runCurrent()
        dog.stale.value.shouldBeFalse()
        dog.disconnect()
    }

    /** 미연결 상태에서는 워치독이 동작하지 않는다. */
    @Test
    fun disconnected_device_is_not_watched() = runTest {
        var clock = 0L
        val fake = FakeDevice()
        val dog = WatchdogRadarDevice(fake, dispatcher = StandardTestDispatcher(testScheduler), now = { clock })
        fake.meas.tryEmit(measurement(0L)) // 연결 없이 흘러든 데이터
        runCurrent()
        clock = 10_000L
        advanceTimeBy(WATCHDOG_POLL_MS * 4); runCurrent()
        dog.stale.value.shouldBeFalse()

        dog.disconnect() // P7: 해제 시 폴링 루프가 정리된다 (미정리 시 가상시간 스케줄러가 무한히 돈다)
    }

    /** 원본 디바이스 로그는 그대로 통과한다 (데코레이터 투명성). */
    @Test
    fun delegate_logs_pass_through() = runTest {
        val fake = FakeDevice()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dog = WatchdogRadarDevice(fake, dispatcher = dispatcher, now = { 0L })
        val logs = mutableListOf<String>()
        backgroundScope.launch(dispatcher) { dog.logs.collect { logs += it } }
        runCurrent()
        fake.logsFlow.tryEmit("DIST:85,ANGLE:-12")
        runCurrent()
        logs shouldContain "DIST:85,ANGLE:-12"
    }
}
