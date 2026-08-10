package com.mcandle.uwbconsole.device

import android.hardware.usb.UsbManager
import android.util.Log
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.mcandle.uwbconsole.device.uci.AppConfig
import com.mcandle.uwbconsole.device.uci.Gid
import com.mcandle.uwbconsole.device.uci.OidCore
import com.mcandle.uwbconsole.device.uci.OidRanging
import com.mcandle.uwbconsole.device.uci.OidSession
import com.mcandle.uwbconsole.device.uci.RangingMeasType
import com.mcandle.uwbconsole.device.uci.SessionStateChangeReason
import com.mcandle.uwbconsole.device.uci.SessionType
import com.mcandle.uwbconsole.device.uci.UCI_LOG_PREFIX
import com.mcandle.uwbconsole.device.uci.UciByteChannel
import com.mcandle.uwbconsole.device.uci.UciClient
import com.mcandle.uwbconsole.device.uci.UciComException
import com.mcandle.uwbconsole.device.uci.UciMessage
import com.mcandle.uwbconsole.device.uci.UciParams
import com.mcandle.uwbconsole.device.uci.UciSessionState
import com.mcandle.uwbconsole.device.uci.UciStatus
import com.mcandle.uwbconsole.device.uci.buildAppConfigs
import com.mcandle.uwbconsole.device.uci.buildSessionHandlePayload
import com.mcandle.uwbconsole.device.uci.buildSessionInitPayload
import com.mcandle.uwbconsole.device.uci.buildSetAppConfigPayload
import com.mcandle.uwbconsole.device.uci.normalizeRssi
import com.mcandle.uwbconsole.device.uci.normalizeTargetId
import com.mcandle.uwbconsole.device.uci.parseDestMacs
import com.mcandle.uwbconsole.device.uci.parseRangeData
import com.mcandle.uwbconsole.device.uci.parseSessionInitResponse
import com.mcandle.uwbconsole.device.uci.parseSetAppConfigResponse
import com.mcandle.uwbconsole.device.uci.parseStatusResponse
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.SessionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// 원본: _reference/radar_device.py 의 UciSerialDevice (007 T401~T405)
// 보드 = controller/initiator, 폰(uwb_controlee_app) = controlee/responder.
// **폰 앱을 먼저 Start 시킨 뒤** startRanging() 을 호출해야 한다 (원본 주석 승계).
// 세션 파라미터는 device/uci/UciParams.kt 한 곳에서만 정의한다 (P10-c).

private const val FLOW_BUFFER = 256

/** ERR 이벤트의 단계 표식 — 타임라인 REASON 에 그대로 노출된다. */
internal const val STEP_SESSION_INIT = "SESSION_INIT"
internal const val STEP_SET_APP_CONFIG = "SET_APP_CONFIG"
internal const val STEP_RANGE_START = "RANGE_START"
internal const val STEP_UCI_COM = "UCI_COM"
internal const val STEP_DEST_MAC = "DEST_MAC_INVALID"

/**
 * DWM3001CDK 의 UCI 펌웨어(DW3_QM33 SDK)를 UCI 호스트로 직접 구동하는 [RadarDevice].
 *
 * 텍스트 라인(`DIST:`)을 읽는 [UsbSerialDevice] 와 달리, 세션을 직접 세우고
 * `SESSION_INFO_NTF(RANGE_DATA)` 를 디코딩해 [Measurement] 로 바꾼다 (constitution P10-a/b).
 */
class UciSerialDevice(
    private val usbManager: UsbManager,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val channelFactory: ((UsbSerialPort) -> UciByteChannel)? = null, // 테스트 주입점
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

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val sessionMutex = Mutex() // 세션 시퀀스는 한 번에 하나 (원본 _cmd_lock)

    @Volatile
    private var client: UciClient? = null

    @Volatile
    private var port: UsbSerialPort? = null

    @Volatile
    private var sessionHandle: Long? = null

    @Volatile
    private var destMac: String = UciParams.DEFAULT_DEST_MAC

    @Volatile
    private var sessionId: Long = UciParams.SESSION_ID

    private var sessionJob: Job? = null

    override fun connect(port: String, baud: Int) {
        if (isConnected()) {
            _logs.tryEmit("$LINK_LOG_PREFIX 이미 연결됨 — connect 무시")
            return
        }
        val opened = openUsbSerialPort(usbManager, port, baud) { _logs.tryEmit(it) } ?: return
        this.port = opened
        val channel = channelFactory?.invoke(opened) ?: UsbSerialByteChannel(opened)
        client = UciClient(
            channel = channel,
            onNotification = ::onNotification,
            onLog = { line ->
                Log.d("UciSerialDevice", line)
                _logs.tryEmit(line)
            },
            dispatcher = dispatcher,
        ).also { it.start() }
        _logs.tryEmit("$UCI_LOG_PREFIX 트랜스포트 열림 (port=$port, baud=$baud)")
    }

    override suspend fun disconnect() {
        // 연결을 닫기 전에 세션을 반드시 정리한다 — 좀비 세션이 남으면 다음 SESSION_INIT 이 실패한다 (P7)
        if (sessionHandle != null && isConnected()) {
            runCatching { stopSequence() }
        }
        sessionJob?.cancel()
        sessionJob = null
        client?.close()
        client = null
        closePortQuietly()
        _logs.tryEmit("$UCI_LOG_PREFIX 연결 해제됨")
    }

    override fun isConnected(): Boolean = client?.isRunning() == true

    override fun startRanging() {
        spawnSession { startSequence() }
    }

    override fun stopRanging() {
        spawnSession { stopSequence() }
    }

    /**
     * OOB 로 받은 세션 파라미터를 반영한다 (원본 `set_dest_mac` + SessionID 갱신).
     *
     * 형식 오류면 기존 값을 유지하고 false 를 돌려준다 (앱 무중단 — P8).
     */
    override fun applyOobParams(destMac: String, sessionId: Long): Boolean {
        val macs = try {
            parseDestMacs(destMac)
        } catch (e: IllegalArgumentException) {
            _logs.tryEmit("$UCI_LOG_PREFIX 폰 주소 무시: ${e.message}")
            return false
        }
        this.destMac = destMac.trim()
        this.sessionId = sessionId
        val mode = if (macs.size == 1) "unicast" else "multicast(${macs.size})"
        _logs.tryEmit("$UCI_LOG_PREFIX 폰 주소(DST_MAC) = ${this.destMac} [$mode], SessionID = $sessionId")
        return true
    }

    // --- 세션 시퀀스 ---

    private fun spawnSession(block: suspend () -> Unit) {
        if (!isConnected()) {
            _logs.tryEmit("$LINK_LOG_PREFIX 미연결 상태 — UCI 명령 전송 안 함")
            return
        }
        if (sessionJob?.isActive == true) {
            _logs.tryEmit("$UCI_LOG_PREFIX 이전 명령 처리 중 — 무시")
            return
        }
        sessionJob = scope.launch {
            try {
                block()
            } catch (e: UciComException) {
                val detail = e.cause?.let { "${e.message} (cause: ${it.message})" } ?: e.message
                emitErr(STEP_UCI_COM, detail ?: "통신 오류")
            }
        }
    }

    /** `SESSION_INIT → SET_APP_CONFIG → RANGE_START` (원본 `_do_start`). */
    private suspend fun startSequence() = sessionMutex.withLock {
        val destMacsUci = try {
            parseDestMacs(destMac)
        } catch (e: IllegalArgumentException) {
            emitErr(STEP_DEST_MAC, e.message ?: "폰 주소 형식 오류")
            return@withLock
        }
        val c = client ?: return@withLock
        val handle = sessionInit(c) ?: return@withLock
        if (!sessionConfigure(c, handle, destMacsUci)) return@withLock
        rangingStart(c, handle)
    }

    private suspend fun sessionInit(c: UciClient): Long? {
        _logs.tryEmit("TX $UCI_LOG_PREFIX SESSION_INIT (id=$sessionId)")
        val payload = c.command(
            Gid.SESSION,
            OidSession.INIT,
            buildSessionInitPayload(sessionId, SessionType.RANGING),
        )
        val (status, handle) = parseSessionInitResponse(payload)
        if (status != UciStatus.OK) {
            emitErr(STEP_SESSION_INIT, status.display())
            return null
        }
        // Fira 1.3 미만 펌웨어는 핸들을 주지 않는다 — 그 경우 세션 ID 를 핸들로 쓴다 (원본 동일)
        return handle ?: sessionId
    }

    private suspend fun sessionConfigure(c: UciClient, handle: Long, destMacsUci: List<Long>): Boolean {
        val mode = if (destMacsUci.size == 1) "unicast" else "multicast(${destMacsUci.size})"
        _logs.tryEmit(
            "TX $UCI_LOG_PREFIX SET_APP_CONFIG (dest_mac=$destMac [$mode], " +
                "ch=${UciParams.CHANNEL_NUMBER}, interval=${UciParams.RANGING_DURATION_MS}ms)",
        )
        val configs: List<AppConfig> = buildAppConfigs(destMacsUci)
        val payload = c.command(
            Gid.SESSION,
            OidSession.SET_APP_CONFIG,
            buildSetAppConfigPayload(handle, configs),
        )
        val (status, rejected) = parseSetAppConfigResponse(payload)
        if (status != UciStatus.OK) {
            val detail = if (rejected.isEmpty()) status.display()
            else "${status.display()} 거부된 파라미터: ${rejected.joinToString(", ")}"
            emitErr(STEP_SET_APP_CONFIG, detail)
            sessionDeinit(c, handle)
            return false
        }
        return true
    }

    private suspend fun rangingStart(c: UciClient, handle: Long) {
        _logs.tryEmit("TX $UCI_LOG_PREFIX RANGE_START")
        val status = parseStatusResponse(
            c.command(Gid.RANGING, OidRanging.START, buildSessionHandlePayload(handle)),
        )
        if (status != UciStatus.OK) {
            emitErr(STEP_RANGE_START, status.display())
            sessionDeinit(c, handle)
            return
        }
        sessionHandle = handle
        emitState(SessionState.RANGING, null, "$UCI_LOG_PREFIX ranging 시작")
    }

    /** `RANGE_STOP → SESSION_DEINIT` (원본 `_do_stop`). 활성 세션이 없으면 no-op. */
    private suspend fun stopSequence() = sessionMutex.withLock {
        val handle = sessionHandle
        val c = client
        if (handle == null || c == null) {
            _logs.tryEmit("$UCI_LOG_PREFIX 활성 세션 없음 — STOP 무시")
            return@withLock
        }
        try {
            _logs.tryEmit("TX $UCI_LOG_PREFIX RANGE_STOP")
            val status = parseStatusResponse(
                c.command(Gid.RANGING, OidRanging.STOP, buildSessionHandlePayload(handle)),
            )
            if (status != UciStatus.OK) {
                _logs.tryEmit("$UCI_LOG_PREFIX RANGE_STOP 실패: ${status.display()}")
            }
            sessionDeinit(c, handle)
        } finally {
            sessionHandle = null
        }
    }

    /** 실패해도 로그만 남기고 진행한다 (좀비 세션 방지 최선 노력 — 원본 동일). */
    private suspend fun sessionDeinit(c: UciClient, handle: Long) {
        try {
            _logs.tryEmit("TX $UCI_LOG_PREFIX SESSION_DEINIT")
            val status = parseStatusResponse(
                c.command(Gid.SESSION, OidSession.DEINIT, buildSessionHandlePayload(handle)),
            )
            if (status != UciStatus.OK) {
                _logs.tryEmit("$UCI_LOG_PREFIX SESSION_DEINIT 실패: ${status.display()}")
            }
        } catch (e: UciComException) {
            _logs.tryEmit("$UCI_LOG_PREFIX SESSION_DEINIT 통신 오류: ${e.message}")
        }
        sessionHandle = null
    }

    // --- NTF 수신 (전용 스코프에서 호출 — Flow emit 만, P2) ---

    private fun onNotification(message: UciMessage) {
        when {
            message.gid == Gid.RANGING && message.oid == OidRanging.START -> onRangeData(message.payload)
            message.gid == Gid.SESSION && message.oid == OidSession.STATUS -> onSessionStatus(message.payload)
            message.gid == Gid.CORE && message.oid == OidCore.DEVICE_STATUS -> {
                val state = if (message.payload.isNotEmpty()) message.payload[0].toInt() and 0xFF else -1
                _logs.tryEmit("$UCI_LOG_PREFIX 디바이스 상태 NTF: 0x%02x".format(state))
            }
            // 알 수 없는 NTF 는 버리지 않고 원문 hex 로 남긴다 (전방 호환 — 원본 동일)
            else -> _logs.tryEmit(
                "$UCI_LOG_PREFIX NTF gid=${message.gid.name} oid=0x%02x: ${message.payloadHex()}"
                    .format(message.oid),
            )
        }
    }

    private fun onRangeData(payload: ByteArray) {
        val data = try {
            parseRangeData(payload)
        } catch (e: IllegalArgumentException) {
            _logs.tryEmit("$UCI_LOG_PREFIX RANGE_DATA 디코드 실패: ${e.message}")
            return
        }
        if (data.measType != RangingMeasType.TWR) {
            _logs.tryEmit("$UCI_LOG_PREFIX TWR 아닌 측정 무시: ${data.measType.name}")
            return
        }
        data.measurements.forEach { meas ->
            if (meas.status != UciStatus.OK) {
                _logs.tryEmit("$UCI_LOG_PREFIX 측정 실패: ${meas.status.display()}")
                return@forEach
            }
            // UCI 거리는 이미 cm. 각도는 보드 안테나가 1개라 항상 null → UI 는 N/A (spec 007)
            val raw = "DIST:${meas.distanceCm}" // 기존 데이터 계약 표기 → 로그 콘솔이 측정으로 분류
            _logs.tryEmit(raw)
            _measurements.tryEmit(
                Measurement(
                    distCm = meas.distanceCm,
                    angleDeg = null,
                    raw = raw,
                    ts = now(),
                    targetId = normalizeTargetId(meas.macAddress),
                    rssiDbm = normalizeRssi(meas.rssiDbm),
                ),
            )
        }
    }

    /** `SESSION_STATUS_NTF` — Active=RANGING, 명령에 의한 전이가 아닌 종료는 ERR. */
    private fun onSessionStatus(payload: ByteArray) {
        if (payload.size < 6) {
            _logs.tryEmit("$UCI_LOG_PREFIX 세션 상태 NTF 가 짧음: ${payload.size}B")
            return
        }
        val state = UciSessionState.fromCode(payload[4].toInt() and 0xFF)
        val reason = SessionStateChangeReason.fromCode(payload[5].toInt() and 0xFF)
        val raw = "$UCI_LOG_PREFIX 세션 상태: ${state.name} (사유: ${reason.name})"
        _logs.tryEmit(raw)
        when {
            state == UciSessionState.ACTIVE -> emitState(SessionState.RANGING, null, raw)
            reason != SessionStateChangeReason.STATE_CHANGE_WITH_SESSION_MANAGEMENT_COMMANDS ->
                // 명령에 의한 정상 전이가 아닌 Idle/DeInit = 펌웨어가 세션을 내린 것
                emitState(SessionState.ERR, reason.name, raw)
        }
    }

    // --- 공통 ---

    private fun emitState(state: SessionState, reason: String?, raw: String) {
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }

    private fun emitErr(step: String, detail: String) {
        val msg = "$UCI_LOG_PREFIX $step 실패: $detail"
        _logs.tryEmit(msg)
        emitState(SessionState.ERR, step, msg)
    }

    private fun closePortQuietly() {
        try {
            port?.close()
        } catch (e: Exception) {
            _logs.tryEmit("$LINK_LOG_PREFIX 포트 닫기 중 오류 (이미 분리됐을 수 있음): ${e.message}")
        }
        port = null
    }

    companion object {
        /** 텍스트 경로와 같은 포트 목록을 쓴다 (원본도 `QorvoSerialDevice.list_ports()` 재사용). */
        fun listPorts(usbManager: UsbManager): List<String> = UsbSerialDevice.listPorts(usbManager)
    }
}

/** [UsbSerialPort] 를 UCI 트랜스포트의 바이트 채널로 감싼다. */
private class UsbSerialByteChannel(private val port: UsbSerialPort) : UciByteChannel {
    override fun read(buf: ByteArray, timeoutMs: Int): Int = port.read(buf, timeoutMs)

    override fun write(data: ByteArray, timeoutMs: Int) {
        port.write(data, timeoutMs)
    }

    override fun close() {
        port.close()
    }
}
