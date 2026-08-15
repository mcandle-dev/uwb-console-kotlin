package com.mcandle.uwbconsole.ble

import com.mcandle.uwbconsole.BleMode
import com.mcandle.uwbconsole.parser.DeviceEvent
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

// 원본: _reference/ble_oob.py 의 SimulatorOobClient — threading.Timer 를 코루틴 delay 로 대체

// 시뮬레이터 동작 파라미터 (실물 BLE 의 체감 지연을 흉내 — 테스트는 delayMs 로 단축)
const val SIM_SCAN_DELAY_MS = 500L
const val SIM_CONNECT_DELAY_MS = 300L
const val SIM_READ_DELAY_MS = 200L
val SIM_DEFAULT_ADDRESSES = listOf("5F:DD") // 사양서 §4 예시 주소
const val SIM_DEFAULT_SESSION_ID = 42L // 폰 앱 기본 Session ID
const val SIM_OOB_RSSI_DBM = -55
const val SIM_DEVICE_ID_PREFIX = "SIM-OOB-"

private const val FLOW_BUFFER = 64

/**
 * 폰 없이 OOB 전 흐름을 재현하는 하네스 (P6 최우선 구현체).
 *
 * addresses 로 여러 대(다중 폰 스캔 목록), failMode 로 실패 시나리오
 * (BLE_CONN_FAIL/OOB_PARSE), simulateAddressChange() 로 주소 재발급 Notify 를 재현한다.
 * delayMs 를 주면 모든 단계 지연을 그 값으로 통일(테스트용).
 */
class SimulatorBleOobChannel(
    addresses: List<String>? = null,
    var sessionId: Long = SIM_DEFAULT_SESSION_ID,
    var failMode: String? = null, // REASON_BLE_CONN_FAIL | REASON_OOB_PARSE
    // 커넥션리스 모드(BEACON/ADVERTISE)는 connect/readOob 가 지연 없이 즉시 처리된다 (008 D4 — (A) 규칙 재현)
    private val mode: BleMode = BleMode.SCANNER,
    delayMs: Long? = null,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) : BleOobChannel {

    private val connectionless = mode == BleMode.BEACON || mode == BleMode.ADVERTISE
    private val gattServer = mode == BleMode.GATT_SERVER // 모드 4 — 폰이 걸어오는 연결을 재현 (009 D4)

    private val addresses = (addresses ?: SIM_DEFAULT_ADDRESSES).toMutableList()
    private val scanDelay = delayMs ?: SIM_SCAN_DELAY_MS
    private val connectDelay = delayMs ?: SIM_CONNECT_DELAY_MS
    private val readDelay = delayMs ?: SIM_READ_DELAY_MS

    private val _scanResults =
        MutableSharedFlow<List<OobPeripheral>>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _oobInfo =
        MutableSharedFlow<OobParseResult>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _events =
        MutableSharedFlow<DeviceEvent>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _disconnects =
        MutableSharedFlow<String>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _logs =
        MutableSharedFlow<String>(extraBufferCapacity = FLOW_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val scanResults: SharedFlow<List<OobPeripheral>> = _scanResults
    override val oobInfo: SharedFlow<OobParseResult> = _oobInfo
    override val events: SharedFlow<DeviceEvent> = _events
    override val disconnects: SharedFlow<String> = _disconnects
    override val logs: SharedFlow<String> = _logs

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    // 대기 중 지연 작업 — disconnect 시 일괄 취소 대상 (원본 _timers 대응, T204)
    internal val pendingJobs = mutableListOf<Job>()

    @Volatile
    private var connected: OobPeripheral? = null

    override fun scan() {
        if (gattServer) {
            // 모드 4 (사양서 v0.5 §6): 서버 기동 + 광고 시작 = BLE_ADV (§6-1 — 송출자 관점).
            // 이후 가짜 폰이 연결 → BOARD_INFO Read → PHONE_INFO Write 순으로 걸어온다.
            _logs.tryEmit("$OOB_LOG_PREFIX GATT 서버 기동 + connectable 광고 시작 (시뮬레이터)")
            emitState(SessionState.BLE_ADV, null)
            schedule(scanDelay) { simPhoneConnects() }
            return
        }
        if (connectionless) {
            _logs.tryEmit("$OOB_LOG_PREFIX 광고 관찰 시작 (시뮬레이터, ${mode.name})")
            if (mode == BleMode.ADVERTISE) {
                // §2-1 병행: 실물은 송출+관찰 동시 — 시뮬은 송출을 로그로 재현, 관찰 동작은 BEACON 과 동일
                _logs.tryEmit("$OOB_LOG_PREFIX ADV_INFO 광고 송출 시작 (시뮬레이터)")
            }
        } else {
            _logs.tryEmit("$OOB_LOG_PREFIX 스캔 시작 (시뮬레이터)")
        }
        schedule(scanDelay) { finishScan() }
    }

    override fun connect(peripheral: OobPeripheral) {
        if (connected != null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이미 연결됨 — connect 무시")
            return
        }
        if (gattServer) {
            // (A) 규칙: 연결은 폰이 이미 걸어왔다 — 확정만 하고 BLE_CONN 재매핑, 지연 0 (§6-1 모드 4)
            _logs.tryEmit("$OOB_LOG_PREFIX 폰 연결 확정: ${peripheral.deviceId} (GATT 서버)")
            finishConnect(peripheral)
            return
        }
        if (connectionless) {
            // (A) 규칙: 연결이 없다 — 광고 수신 확정을 BLE_CONN 으로 재매핑, 지연 0 (사양서 §6-1)
            _logs.tryEmit("$OOB_LOG_PREFIX 광고 수신 확정: ${peripheral.deviceId} (연결 없음)")
            finishConnect(peripheral)
            return
        }
        _logs.tryEmit("$OOB_LOG_PREFIX 연결 시도: ${peripheral.deviceId}")
        schedule(connectDelay) { finishConnect(peripheral) }
    }

    override fun readOob() {
        if (connected == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 미연결 상태 — readOob 무시")
            return
        }
        if (connectionless || gattServer) {
            // (A) 규칙: 마지막 수신 payload 재방출 — 콘솔 주도 왕복이 없다, 지연 0
            // (모드 4 는 폰이 이미 Write 한 PHONE_INFO 를 재방출하는 의미 — §6-1)
            finishRead()
            return
        }
        schedule(readDelay) { finishRead() }
    }

    override suspend fun disconnect() {
        // 대기 중 지연 작업을 모두 취소·join 하고 연결을 닫는다 (좀비 코루틴 금지 — P7)
        val jobs = synchronized(pendingJobs) { pendingJobs.toList().also { pendingJobs.clear() } }
        jobs.forEach { it.cancelAndJoin() }
        if (connected != null) {
            connected = null
            _logs.tryEmit("$OOB_LOG_PREFIX 연결 해제")
            _disconnects.tryEmit(DISCONNECT_USER)
        }
    }

    override fun isConnected(): Boolean = connected != null

    // --- 시뮬레이터 전용 (실패·주소 재발급 재현) ---

    /** 주소 재발급 Notify 재현 (사양서 §5-4) — 연결 중일 때만 유효. */
    fun simulateAddressChange(newAddress: String? = null) {
        val current = connected
        if (current == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 미연결 상태 — 주소 변경 재현 무시")
            return
        }
        val index = peripheralIndex(current)
        addresses[index] = newAddress ?: randomAddress(addresses)
        _logs.tryEmit("$OOB_LOG_PREFIX Notify: 주소 재발급 → ${addresses[index]}")
        deliverPayload(addresses[index])
    }

    /** 모드 4: 폰 쪽 연결 끊김 재현 (§7-17) — 광고 재개 후 폰이 다시 걸어온다. */
    fun simulatePeerDisconnect() {
        if (!gattServer) {
            _logs.tryEmit("$OOB_LOG_PREFIX GATT_SERVER 모드 아님 — 끊김 재현 무시")
            return
        }
        if (connected == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 미연결 상태 — 끊김 재현 무시")
            return
        }
        connected = null
        _logs.tryEmit("$OOB_LOG_PREFIX 폰 연결 끊김 — 광고 재개 (시뮬레이터, §7-17)")
        _disconnects.tryEmit(DISCONNECT_PEER)
        schedule(scanDelay) { simPhoneConnects() } // 재발견·재연결 재현
    }

    // --- 내부: 지연 코루틴 (Flow emit 만 — P2) ---

    // 모드 4 체인: 폰 연결 수신 → BOARD_INFO Read 제공 → PHONE_INFO Write 수신(=발견 목록 발행)
    private fun simPhoneConnects() {
        _logs.tryEmit("$OOB_LOG_PREFIX 폰 GATT 연결 수신 (시뮬레이터)")
        schedule(connectDelay) { simPhoneWrites() }
    }

    private fun simPhoneWrites() {
        _logs.tryEmit("$OOB_LOG_PREFIX BOARD_INFO Read 제공 → PHONE_INFO Write 수신 (시뮬레이터)")
        finishScan() // 수신된 폰을 목록으로 발행 — 이후 connect/readOob 는 즉시 처리 ((A) 규칙)
    }

    private fun finishScan() {
        val t = now()
        val found = addresses.indices.map { i ->
            OobPeripheral(
                deviceId = "$SIM_DEVICE_ID_PREFIX$i",
                name = ADV_LOCAL_NAME,
                rssi = SIM_OOB_RSSI_DBM,
                ts = t,
            )
        }
        _logs.tryEmit("$OOB_LOG_PREFIX 스캔 완료: ${found.size}대 발견")
        // 모드 4 는 BLE_ADV 를 광고 시작 시점에 이미 점등했다 (§6-1 — 중복 발행 금지)
        if (found.isNotEmpty() && !gattServer) emitState(SessionState.BLE_ADV, null)
        _scanResults.tryEmit(found)
    }

    private fun finishConnect(peripheral: OobPeripheral) {
        if (failMode == REASON_BLE_CONN_FAIL) {
            emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
            return
        }
        connected = peripheral
        emitState(SessionState.BLE_CONN, null)
    }

    private fun finishRead() {
        if (failMode == REASON_OOB_PARSE) {
            // 7B 미만 페이로드 재현 (§7-4)
            val broken = buildOobInfo("5F:DD", sessionId).copyOfRange(0, PAYLOAD_MIN_LEN - 3)
            val result = parseOobInfo(broken)
            _logs.tryEmit("$OOB_LOG_PREFIX 파싱 실패: ${result.error} (raw: ${result.rawHex})")
            _oobInfo.tryEmit(result)
            emitState(SessionState.ERR, REASON_OOB_PARSE)
            return
        }
        val current = connected ?: return // read 대기 중 disconnect 된 경우
        deliverPayload(addresses[peripheralIndex(current)])
        emitState(SessionState.OOB_DONE, null)
    }

    /** 주소로 7B 페이로드를 만들어 파싱 결과를 흘린다 (Read·Notify 공통). */
    private fun deliverPayload(address: String) {
        val result = parseOobInfo(buildOobInfo(address, sessionId))
        _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO 수신: ${result.rawHex}")
        _oobInfo.tryEmit(result)
    }

    private fun peripheralIndex(peripheral: OobPeripheral): Int =
        peripheral.deviceId.removePrefix(SIM_DEVICE_ID_PREFIX).toInt()

    private fun emitState(state: SessionState, reason: String?) {
        val raw = "STATE:${state.name}" + if (reason != null) ",REASON:$reason" else ""
        _logs.tryEmit(raw)
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }

    private fun schedule(delayMs: Long, block: () -> Unit) {
        synchronized(pendingJobs) { pendingJobs.removeAll { it.isCompleted } } // 끝난 작업 정리
        val job = scope.launch {
            delay(delayMs)
            block()
        }
        synchronized(pendingJobs) { pendingJobs.add(job) }
    }

    private fun randomAddress(exclude: List<String>): String {
        while (true) {
            val address = "%02X:%02X".format(random.nextInt(256), random.nextInt(256))
            if (address !in exclude) return address
        }
    }
}
