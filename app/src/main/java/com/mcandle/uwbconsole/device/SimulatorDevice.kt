package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.SessionState
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

// 원본: _reference/radar_device.py 의 SimulatorDevice — 상수·세션 흐름·랜덤워크 1:1 이관

const val SIM_PORT_NAME = "SIM"
const val SIM_SESSION_STEP_INTERVAL_MS = 500L // 원본 0.5s
const val SIM_MEASUREMENT_INTERVAL_MS = 100L // 원본 0.1s = 10Hz
const val SIM_DIST_INITIAL_CM = 200
const val SIM_DIST_MIN_CM = 20
const val SIM_DIST_MAX_CM = 300
const val SIM_DIST_STEP_CM = 10 // 랜덤 워크 1회 최대 변화량
const val SIM_ANGLE_INITIAL_DEG = 0
const val SIM_ANGLE_MIN_DEG = -90
const val SIM_ANGLE_MAX_DEG = 90
const val SIM_ANGLE_STEP_DEG = 5
const val SIM_OOB_TIMEOUT_REASON = "OOB_TIMEOUT"
const val SIM_NUM_TARGETS = 3 // 다중 타겟 UI 검증용 기본 생성 수
const val SIM_TARGET_DIST_SPACING_CM = 40 // 타겟별 초기 거리 간격
const val SIM_TARGET_ANGLE_SPREAD_DEG = 35 // 타겟별 초기 각도 간격
const val SIM_RSSI_INITIAL_DBM = -65
const val SIM_RSSI_MIN_DBM = -95
const val SIM_RSSI_MAX_DBM = -40
const val SIM_RSSI_STEP_DBM = 2

/** Flow 버퍼 크기 — emit 이 수집자를 기다리지 않도록 여유를 두고, 넘치면 오래된 것부터 버린다 (P9 는 UI 측 conflate 로 보강). */
private const val FLOW_BUFFER = 256

/**
 * 보드 없이 가짜 거리/각도와 세션 상태를 만들어 내는 하네스 (P6 최우선 구현체).
 *
 * simulateOobTimeout=true 면 OOB 단계에서 STATE:ERR,REASON:OOB_TIMEOUT 을 재현해
 * UI 의 에러 표시를 보드 없이 테스트할 수 있다.
 * numTargets 개의 타겟("1".."N")을 동시에 흘려 다중 타겟 UI 를 검증한다.
 * dispatcher/random/now 는 테스트 주입용 (기본값이 실동작).
 */
class SimulatorDevice(
    private val simulateOobTimeout: Boolean = false,
    private val numTargets: Int = SIM_NUM_TARGETS,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) : RadarDevice {

    private val _measurements =
        MutableSharedFlow<Measurement>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _events =
        MutableSharedFlow<DeviceEvent>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _logs =
        MutableSharedFlow<String>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val measurements: SharedFlow<Measurement> = _measurements
    override val events: SharedFlow<DeviceEvent> = _events
    override val logs: SharedFlow<String> = _logs

    // 테스트가 좀비 코루틴을 검사할 수 있도록 internal (T204 — acceptance-map #5)
    internal var job: Job? = null
        private set

    @Volatile
    private var rangingEnabled = true // stopRanging() 으로 측정만 일시정지

    override fun connect(port: String, baud: Int) {
        if (isConnected()) {
            _logs.tryEmit("$LINK_LOG_PREFIX 이미 연결됨 — connect 무시")
            return
        }
        rangingEnabled = true
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        job = scope.launch {
            if (emitSessionFlow()) runRangingLoop()
        }
    }

    override suspend fun disconnect() {
        // P7: cancel(=stop 신호) → join → 참조 해제. delay 가 취소 지점이라 즉시 깨어난다.
        job?.cancelAndJoin()
        job = null
    }

    override fun isConnected(): Boolean = job?.isActive == true

    override fun startRanging() {
        rangingEnabled = true
        _logs.tryEmit("TX START (simulated)")
    }

    override fun stopRanging() {
        rangingEnabled = false
        _logs.tryEmit("TX STOP (simulated)")
    }

    companion object {
        /** 시뮬레이터는 가상 포트 하나만 노출한다. */
        fun listPorts(): List<String> = listOf(SIM_PORT_NAME)
    }

    // --- 내부: 전용 코루틴 (UI 직접 접근 금지, Flow emit 만 — P2) ---

    /** BLE_ADV→BLE_CONN→OOB_DONE→RANGING 을 0.5초 간격으로 흘린다. 실패 토글이 켜져 있으면 OOB 단계에서 ERR 후 false. */
    private suspend fun emitSessionFlow(): Boolean {
        for (state in listOf(
            SessionState.BLE_ADV,
            SessionState.BLE_CONN,
            SessionState.OOB_DONE,
            SessionState.RANGING,
        )) {
            delay(SIM_SESSION_STEP_INTERVAL_MS)
            if (simulateOobTimeout && state == SessionState.OOB_DONE) {
                emitState(SessionState.ERR, SIM_OOB_TIMEOUT_REASON)
                return false
            }
            emitState(state, null)
        }
        return true
    }

    /** 타겟별 거리/각도/RSSI 랜덤 워크를 10Hz 로 생성해 Flow 로 내보낸다. */
    private suspend fun runRangingLoop() {
        val targets = initialTargets()
        while (true) { // delay 가 취소 지점 — cancel 시 CancellationException 으로 즉시 종료 (P7)
            delay(SIM_MEASUREMENT_INTERVAL_MS)
            if (!rangingEnabled) continue
            for (t in targets) {
                t.dist = clampedWalk(t.dist, SIM_DIST_STEP_CM, SIM_DIST_MIN_CM, SIM_DIST_MAX_CM)
                t.angle = clampedWalk(t.angle, SIM_ANGLE_STEP_DEG, SIM_ANGLE_MIN_DEG, SIM_ANGLE_MAX_DEG)
                t.rssi = clampedWalk(t.rssi, SIM_RSSI_STEP_DBM, SIM_RSSI_MIN_DBM, SIM_RSSI_MAX_DBM)
                emitMeasurement(t)
            }
        }
    }

    private class Target(val id: String, var dist: Int, var angle: Int, var rssi: Int)

    /** 타겟 ID("1"..N)별 초기 거리/각도/RSSI 를 서로 겹치지 않게 배치한다. */
    private fun initialTargets(): List<Target> {
        val count = maxOf(1, numTargets)
        val center = (count - 1) / 2.0
        return (0 until count).map { i ->
            Target(
                id = (i + 1).toString(),
                dist = SIM_DIST_INITIAL_CM + i * SIM_TARGET_DIST_SPACING_CM,
                angle = (SIM_ANGLE_INITIAL_DEG + (i - center) * SIM_TARGET_ANGLE_SPREAD_DEG).toInt(),
                rssi = SIM_RSSI_INITIAL_DBM,
            )
        }
    }

    private fun emitMeasurement(t: Target) {
        val raw = "DIST:${t.dist},ANGLE:${t.angle},TARGET:${t.id},RSSI:${t.rssi}"
        _logs.tryEmit(raw)
        _measurements.tryEmit(
            Measurement(
                distCm = t.dist,
                angleDeg = t.angle,
                raw = raw,
                ts = now(),
                targetId = t.id,
                rssiDbm = t.rssi.toDouble(),
            ),
        )
    }

    private fun emitState(state: SessionState, reason: String?) {
        val raw = "STATE:${state.name}" + if (reason != null) ",REASON:$reason" else ""
        _logs.tryEmit(raw)
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }

    /** 랜덤 워크 한 스텝: ±step 내에서 움직이되 [lo, hi]로 클램프. */
    private fun clampedWalk(value: Int, step: Int, lo: Int, hi: Int): Int =
        (value + random.nextInt(-step, step + 1)).coerceIn(lo, hi)
}
