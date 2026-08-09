package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// 005 T101 — 수신 워치독 (원본 README §4: 2초 무수신 → "수신없음" 상태).
// UI 표시 임계값(design.md §5 NO DATA 5s)과는 별개의 디바이스 계층 타이머다 (spec 005 명시).

const val WATCHDOG_TIMEOUT_MS = 2_000L
const val WATCHDOG_POLL_MS = 500L
private const val FLOW_BUFFER = 256

/**
 * RadarDevice 데코레이터 — 마지막 측정 수신 시각을 추적해 2초 무수신 시
 * `[LINK] 수신없음` 로그와 [stale] 상태를 올리고, 재개 시 알린다.
 *
 * measurements/events 는 그대로 통과, logs 만 워치독 로그와 병합된다.
 * UI 는 이 데코레이터를 RadarDevice 로만 본다 (P1 — 구현 교체 무영향).
 */
class WatchdogRadarDevice(
    private val delegate: RadarDevice,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) : RadarDevice {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val _logs =
        MutableSharedFlow<String>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** 2초 무수신 상태 여부 (UI 상태 칩 연동용). */
    private val _stale = MutableStateFlow(false)
    val stale: StateFlow<Boolean> = _stale

    override val measurements: SharedFlow<Measurement> = delegate.measurements
    override val events: SharedFlow<DeviceEvent> = delegate.events
    override val logs: SharedFlow<String> = _logs

    @Volatile
    private var lastDataAt: Long? = null

    /** 폴링 루프는 연결 구간에서만 산다 (P7 — 해제 후 좀비 코루틴 금지). */
    private var watchdogJob: Job? = null

    init {
        scope.launch { delegate.logs.collect { _logs.tryEmit(it) } } // 원본 로그 통과
        scope.launch { delegate.measurements.collect { lastDataAt = now() } }
    }

    override fun connect(port: String, baud: Int) {
        lastDataAt = null
        _stale.value = false
        if (watchdogJob?.isActive != true) {
            watchdogJob = scope.launch { watchdogLoop() }
        }
        delegate.connect(port, baud)
    }

    override suspend fun disconnect() {
        delegate.disconnect()
        // stop flag → cancel/join → close 순서 (P7). 미연결 상태에서 폴링을 계속 돌릴 이유가 없다.
        watchdogJob?.cancelAndJoin()
        watchdogJob = null
        lastDataAt = null
        _stale.value = false
    }

    override fun isConnected(): Boolean = delegate.isConnected()

    override fun startRanging() = delegate.startRanging()

    override fun stopRanging() = delegate.stopRanging()

    /** OOB 파라미터는 그대로 위임한다 — 워치독은 수신 감시만 한다 (007 T501). */
    override fun applyOobParams(destMac: String, sessionId: Long): Boolean =
        delegate.applyOobParams(destMac, sessionId)

    /** 500ms 폴링 — 연결 중 && 한 번이라도 수신한 뒤 2초 무수신이면 stale 전이 (재개 시 복귀). */
    private suspend fun watchdogLoop() {
        while (true) {
            delay(WATCHDOG_POLL_MS)
            val last = lastDataAt
            if (!delegate.isConnected() || last == null) continue
            val staleNow = now() - last > WATCHDOG_TIMEOUT_MS
            if (staleNow && !_stale.value) {
                _stale.value = true
                _logs.tryEmit("$LINK_LOG_PREFIX 수신없음 (${WATCHDOG_TIMEOUT_MS / 1000}s 무수신 — 워치독)")
            } else if (!staleNow && _stale.value) {
                _stale.value = false
                _logs.tryEmit("$LINK_LOG_PREFIX 수신 재개")
            }
        }
    }
}
