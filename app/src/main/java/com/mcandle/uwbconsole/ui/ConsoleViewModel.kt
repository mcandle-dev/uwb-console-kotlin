package com.mcandle.uwbconsole.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mcandle.uwbconsole.AppSettings
import com.mcandle.uwbconsole.ble.BleOobChannel
import com.mcandle.uwbconsole.ble.OOB_LOG_PREFIX
import com.mcandle.uwbconsole.ble.OobParseResult
import com.mcandle.uwbconsole.ble.OobPeripheral
import com.mcandle.uwbconsole.device.LINK_LOG_PREFIX
import com.mcandle.uwbconsole.device.RadarDevice
import com.mcandle.uwbconsole.device.uci.UciParams
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.ParseKind
import com.mcandle.uwbconsole.parser.SessionState
import com.mcandle.uwbconsole.parser.parseLine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

// 003 T401 — 002 Flow 를 conflate + 50ms 펌프로 StateFlow 화 (P9: 원본 50ms 타이머 승계)
// 설정(AppSettings)이 바뀌면 디바이스·BLE 채널을 통째로 새로 만들고 재구독한다 (flatMapLatest).

const val UI_PUMP_INTERVAL_MS = 50L
const val NO_DATA_TIMEOUT_MS = 5_000L // design.md §5 "데이터 없음 5s"
const val LOG_MAX_LINES = 200
const val TRAIL_LENGTH = 10 // design.md §4 페이드 트레일
const val RECENT_AVG_WINDOW = 20 // "최근 N 평균" 의 N
private const val RATE_WINDOW_MS = 1_000L

/** 측정/세션/로그를 합친 화면 상태 스냅샷 — 50ms 펌프가 통째로 갱신한다. */
data class ConsoleUiState(
    val settings: AppSettings = AppSettings(simulateUwb = true, simulateBle = true),
    val connected: Boolean = false,
    val oobConnected: Boolean = false,
    val latestByTarget: Map<String, Measurement> = emptyMap(),
    val trail: List<Measurement> = emptyList(),
    val noData: Boolean = false,
    val reachedStage: SessionState? = null,
    val errorReason: String? = null,
    val hasError: Boolean = false,
    val logs: List<String> = emptyList(),
    val rateHz: Double = 0.0,
    val parseFailCount: Int = 0,
    val avgDistCm: Int? = null,
    val avgAngleDeg: Int? = null,
)

/**
 * RadarDevice(002)·BleOobChannel(004)와 화면 사이의 상태 홀더. UI 는 [uiState] 만 collect 한다 (P1/P2).
 *
 * 수집 코루틴은 내부 버퍼에만 쓰고, 50ms 펌프가 스냅샷을 StateFlow 로 발행한다 —
 * 원본의 콜백→queue→50ms 타이머 구조 승계 (P9).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConsoleViewModel(
    initialSettings: AppSettings,
    private val deviceFactory: (AppSettings) -> RadarDevice,
    private val bleFactory: (AppSettings) -> BleOobChannel,
    private val portProvider: (AppSettings) -> String?,
    // 실물 USB 는 연결 전에 런타임 권한 확보가 필요하다 (사용자 응답까지 suspend) — device/ensureUsbPermission
    private val usbPermissionRequester: suspend (String) -> Boolean = { true },
    private val settingsSaver: ((AppSettings) -> Unit)? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val logSaver: ((List<String>) -> String?)? = null, // 005 T202 — 저장 경로 반환, 실패 null
) : ViewModel() {

    private val _settings = MutableStateFlow(initialSettings)
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _device = MutableStateFlow(deviceFactory(initialSettings))

    /** 현재 디바이스 — 설정 변경마다 새 인스턴스로 바뀐다 (USB 자동재연결기가 따라붙는다). */
    val deviceFlow: StateFlow<RadarDevice> = _device.asStateFlow()
    val device: RadarDevice get() = _device.value

    private val _ble = MutableStateFlow(bleFactory(initialSettings))
    val ble: BleOobChannel get() = _ble.value

    private val _uiState = MutableStateFlow(ConsoleUiState(settings = initialSettings))
    val uiState: StateFlow<ConsoleUiState> = _uiState.asStateFlow()

    // 수집 코루틴만 쓰는 내부 버퍼 (펌프가 읽어 스냅샷 발행)
    private val lock = Any()
    private val latestByTarget = LinkedHashMap<String, Measurement>()
    private val trail = ArrayDeque<Measurement>()
    private val recentForAvg = ArrayDeque<Measurement>()
    private val recentTimestamps = ArrayDeque<Long>() // 수신율 계산용 (벽시계)
    private val logLines = ArrayDeque<String>()
    private var lastDataAt: Long? = null
    private var reachedStage: SessionState? = null
    private var errorReason: String? = null
    private var hasError = false
    private var parseFailCount = 0

    @Volatile
    private var autoOob = false // scan→connect→read 자동 진행 중 여부

    // OOB → ranging 자동 시작 (007 T503). ranging 여부는 타임라인 도달 단계로 판정한다.
    private val autoStartGate = OobAutoStartGate()

    @Volatile
    private var sessionIdMismatch = false

    @Volatile
    private var lastOobAddress: String? = null

    @Volatile
    private var lastLoggedBlocker: AutoStartBlocker? = null // 같은 대기 사유를 반복해 찍지 않기 위해

    private val ranging: Boolean get() = reachedStage == SessionState.RANGING && !hasError

    init {
        viewModelScope.launch {
            _device.flatMapLatest { it.measurements }.conflate()
                .collect { m -> synchronized(lock) { onMeasurement(m) } }
        }
        viewModelScope.launch {
            _device.flatMapLatest { it.events }.collect { e ->
                synchronized(lock) { onEvent(e) }
                tryOobAutoStart() // 연결/레인징 상태가 바뀌는 지점 — 보류된 자동 시작을 재확인
            }
        }
        viewModelScope.launch {
            _device.flatMapLatest { it.logs }.collect { line -> synchronized(lock) { onLog(line) } }
        }
        viewModelScope.launch { // OOB 이벤트도 같은 타임라인에 반영 (BLE_ADV/BLE_CONN/OOB_DONE)
            _ble.flatMapLatest { it.events }.collect { e ->
                synchronized(lock) { onEvent(e) }
                onOobEvent(e)
            }
        }
        viewModelScope.launch {
            _ble.flatMapLatest { it.logs }.collect { line -> synchronized(lock) { onLog(line) } }
        }
        viewModelScope.launch {
            _ble.flatMapLatest { it.scanResults }.collect { found -> onScanResults(found) }
        }
        viewModelScope.launch { // 007 T502 — OOB 로 받은 주소·SessionID 를 UWB 장치에 반영
            _ble.flatMapLatest { it.oobInfo }.collect { result -> onOobInfo(result) }
        }
        viewModelScope.launch { // 50ms 펌프 — 스냅샷 발행 + NO DATA 판정
            while (true) {
                delay(UI_PUMP_INTERVAL_MS)
                publish()
            }
        }
    }

    /** 설정 화면에서 저장 — 연결을 정리하고 디바이스·BLE 채널을 새 조합으로 교체한다. */
    fun applySettings(newSettings: AppSettings) {
        if (newSettings == _settings.value) return
        viewModelScope.launch {
            autoOob = false
            autoStartGate.cancel()
            runCatching { _device.value.disconnect() }
            runCatching { _ble.value.close() }
            synchronized(lock) {
                resetSession()
                onLog("$LINK_LOG_PREFIX 모드 변경: ${newSettings.label}")
            }
            _settings.value = newSettings
            _device.value = deviceFactory(newSettings)
            _ble.value = bleFactory(newSettings)
            settingsSaver?.invoke(newSettings)
            publish()
        }
    }

    /** 현재 설정에 맞는 포트로 연결한다 (포트가 없거나 권한 거부 시 로그만 남긴다 — P8). */
    fun connect() {
        val settings = _settings.value
        val port = portProvider(settings)
        if (port == null) {
            synchronized(lock) {
                onLog(
                    if (settings.simulateUwb) "$LINK_LOG_PREFIX 연결 가능한 포트가 없습니다"
                    else "$LINK_LOG_PREFIX USB 기기를 찾을 수 없습니다 (OTG 케이블·보드 전원 확인)",
                )
            }
            return
        }
        viewModelScope.launch {
            // 실물이면 권한 다이얼로그를 먼저 띄우고 허용된 뒤에 연결한다 (거부해도 앱은 계속 동작)
            if (!settings.simulateUwb && !usbPermissionRequester(port)) {
                synchronized(lock) {
                    onLog("$LINK_LOG_PREFIX USB 권한이 거부되었습니다 — [연결] 을 다시 눌러 허용해 주세요")
                }
                return@launch
            }
            device.connect(port)
            tryOobAutoStart() // "UWB 연결 대기" 로 보류됐던 자동 시작을 이어간다
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            autoOob = false
            autoStartGate.cancel()
            device.disconnect()
            runCatching { ble.disconnect() }
            synchronized(lock) { resetSession() } // 해제 = 세션 없음 → 타임라인 전부 대기색
            publish()
        }
    }

    fun startRanging() = device.startRanging()

    fun stopRanging() = device.stopRanging()

    /** OOB 흐름 한 번 실행: scan → 첫 기기 connect → readOob (BleOobChannel 문서의 표준 순서). */
    fun startOob() {
        if (ble.isConnected()) {
            ble.readOob()
            return
        }
        autoOob = true
        ble.scan()
    }

    /** 현재 로그를 파일로 저장하고 결과를 로그 패널에 알린다 (005 T202). */
    fun saveLogs() {
        val saver = logSaver ?: return
        synchronized(lock) {
            val path = saver(logLines.toList())
            onLog(if (path != null) "$LINK_LOG_PREFIX 로그 저장: $path" else "$LINK_LOG_PREFIX 로그 저장 실패")
        }
    }

    override fun onCleared() {
        val d = _device.value
        val b = _ble.value
        viewModelScope.launch {
            runCatching { d.disconnect() }
            runCatching { b.close() }
        }
        super.onCleared()
    }

    // --- 내부 ---

    private fun onScanResults(found: List<OobPeripheral>) {
        if (!autoOob) return
        if (found.isEmpty()) { // 스캔 종료(타임아웃/불가) — 자동 진행을 끝낸다
            autoOob = false
            return
        }
        ble.connect(found.first())
    }

    /**
     * OOB_INFO 수신 처리 (원본 FR-OOB-3/4/5/6 승계 — 007 T502~T504).
     *
     * SessionID 교차 검증 → 주소 반영 → (조건이 맞으면) 자동 시작.
     * 불일치면 경고만 남기고 자동 시작을 보류한다 — 임의로 값을 바꾸지 않는다.
     */
    private fun onOobInfo(result: OobParseResult) {
        val info = result.info ?: return // 파싱 실패는 ble 계층이 이미 로그로 남긴다
        synchronized(lock) {
            if (info.versionMismatch) {
                onLog("$OOB_LOG_PREFIX 스펙 버전 불일치(v${info.protocolVersion}) — v1 규칙으로 해석함")
            }
            sessionIdMismatch = info.sessionId != UciParams.SESSION_ID
            if (sessionIdMismatch) {
                onLog(
                    "$OOB_LOG_PREFIX SessionID 불일치: 콘솔 ${UciParams.SESSION_ID} ≠ 수신 ${info.sessionId}" +
                        " — 자동 시작 보류",
                )
            }
            val applied = device.applyOobParams(info.uwbAddress, info.sessionId)
            if (applied) {
                onLog("$OOB_LOG_PREFIX 폰 주소 자동 반영: ${info.uwbAddress}")
                // FR-OOB-6: 주소가 바뀌어서 다시 온 경우
                val prev = lastOobAddress
                if (prev != null && prev != info.uwbAddress) {
                    onLog(
                        if (ranging) "$OOB_LOG_PREFIX 주소 변경됨($prev→${info.uwbAddress}) — 레인징 재시작 필요"
                        else "$OOB_LOG_PREFIX 주소 변경됨: $prev → ${info.uwbAddress}",
                    )
                }
            } else {
                onLog("$OOB_LOG_PREFIX 현재 UWB 장치는 OOB 파라미터를 쓰지 않습니다 (주소는 표시용)")
            }
            lastOobAddress = info.uwbAddress
            if (applied && !ranging) autoStartGate.request()
        }
        tryOobAutoStart()
    }

    /** 준비 조건이 갖춰졌으면 정확히 한 번 startRanging 한다 (원본 `_try_oob_autostart`). */
    private fun tryOobAutoStart() {
        val started = autoStartGate.consumeIfReady(
            connected = device.isConnected(),
            sessionReady = !sessionIdMismatch,
            ranging = ranging,
        )
        if (started) {
            lastLoggedBlocker = null
            synchronized(lock) { onLog("$OOB_LOG_PREFIX 자동 시작: 준비 완료 → ranging 시작") }
            startRanging()
            return
        }
        val blocker = autoStartGate.lastBlocker
        if (autoStartGate.pending && blocker != null && blocker != lastLoggedBlocker) {
            lastLoggedBlocker = blocker
            synchronized(lock) { onLog("$OOB_LOG_PREFIX 자동 시작 대기: ${autoStartWaitReason(blocker)}") }
        }
    }

    private fun onOobEvent(e: DeviceEvent) {
        if (!autoOob) return
        when (e.state) {
            SessionState.BLE_CONN -> ble.readOob()
            SessionState.OOB_DONE, SessionState.ERR -> autoOob = false
            else -> Unit
        }
    }

    /** 디바이스·BLE 공통 상태 이벤트 반영 (lock 안에서 호출). */
    private fun onEvent(e: DeviceEvent) {
        if (e.state == SessionState.ERR) {
            hasError = true
            errorReason = e.reason
        } else if (e.state != SessionState.UNKNOWN) {
            reachedStage = e.state
            hasError = false
            errorReason = null
        }
    }

    private fun onMeasurement(m: Measurement) {
        val key = m.targetId ?: "-"
        latestByTarget[key] = m
        trail.addLast(m)
        while (trail.size > TRAIL_LENGTH) trail.removeFirst()
        recentForAvg.addLast(m)
        while (recentForAvg.size > RECENT_AVG_WINDOW) recentForAvg.removeFirst()
        val t = now()
        lastDataAt = t
        recentTimestamps.addLast(t)
        while (recentTimestamps.isNotEmpty() && t - recentTimestamps.first() > RATE_WINDOW_MS) {
            recentTimestamps.removeFirst()
        }
    }

    private fun onLog(line: String) {
        logLines.addLast(line)
        while (logLines.size > LOG_MAX_LINES) logLines.removeFirst()
        // 데이터 라인만 파싱 실패로 계수 ([LINK]/TX 등 자체 로그는 제외)
        if (!line.startsWith("[") && !line.startsWith("TX ")) {
            if (parseLine(line, ts = 0L).kind == ParseKind.INVALID) parseFailCount++
        }
    }

    /** 세션 표시값 초기화 — 해제/모드 변경 시 (로그·파싱실패 카운터는 유지). */
    private fun resetSession() {
        latestByTarget.clear()
        trail.clear()
        recentForAvg.clear()
        recentTimestamps.clear()
        lastDataAt = null
        reachedStage = null
        errorReason = null
        hasError = false
    }

    private fun publish() {
        val snapshot = synchronized(lock) {
            val t = now()
            ConsoleUiState(
                settings = _settings.value,
                connected = _device.value.isConnected(),
                oobConnected = _ble.value.isConnected(),
                latestByTarget = LinkedHashMap(latestByTarget),
                trail = trail.toList(),
                noData = lastDataAt.let { it == null || t - it > NO_DATA_TIMEOUT_MS },
                reachedStage = reachedStage,
                errorReason = errorReason,
                hasError = hasError,
                logs = logLines.toList(),
                rateHz = recentTimestamps.size * 1000.0 / RATE_WINDOW_MS,
                parseFailCount = parseFailCount,
                avgDistCm = recentForAvg.mapNotNull { it.distCm }.ifEmpty { null }?.average()?.toInt(),
                avgAngleDeg = recentForAvg.mapNotNull { it.angleDeg }.ifEmpty { null }?.average()?.toInt(),
            )
        }
        _uiState.value = snapshot
    }
}
