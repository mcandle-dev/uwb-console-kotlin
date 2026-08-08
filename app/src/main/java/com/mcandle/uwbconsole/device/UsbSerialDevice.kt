package com.mcandle.uwbconsole.device

import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

// 원본: _reference/radar_device.py 의 QorvoSerialDevice(pyserial) — usb-serial-for-android 재설계
// 실기기 스트리밍 검증은 005 소관, 여기서는 로직 레벨(연결/해제/라우팅)까지 (spec 002).

private const val READ_TIMEOUT_MS = 1000 // 원본 SERIAL_READ_TIMEOUT_S=1.0 — 종료 확인 주기
private const val READ_BUF_BYTES = 1024
private const val CMD_START = "START"
private const val CMD_STOP = "STOP"
private const val WRITE_TIMEOUT_MS = 500
private const val FLOW_BUFFER = 256

/**
 * 실제 DWM3001CDK 와 USB-OTG 시리얼로 통신하는 구현 (usb-serial-for-android).
 *
 * port 파라미터는 [listPorts] 가 반환한 항목(디바이스명)이다.
 * USB 런타임 권한은 connect() 전에 확보되어야 한다 — 미보유 시 예외 없이
 * `[LINK]` 로그만 남기고 반환한다 (P8; 권한 요청 UI 플로우는 UsbPermission 참고).
 */
class UsbSerialDevice(
    private val usbManager: UsbManager,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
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

    private val router = LineRouter(_measurements, _events, _logs, now)
    private val assembler = LineAssembler()

    internal var job: Job? = null
        private set

    @Volatile
    private var port: UsbSerialPort? = null

    @Volatile
    private var running = false

    override fun connect(port: String, baud: Int) {
        if (isConnected()) {
            _logs.tryEmit("$LINK_LOG_PREFIX 이미 연결됨 — connect 무시")
            return
        }
        val opened = openPort(port, baud) ?: return // 실패 사유는 openPort 가 로그로 남김 (P8)
        this.port = opened
        assembler.reset()
        running = true
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        job = scope.launch { readLoop(opened) }
        _logs.tryEmit("$LINK_LOG_PREFIX 연결됨 (port=$port, baud=$baud)")
    }

    override suspend fun disconnect() {
        // P7: stop flag → cancel/join → close
        running = false
        job?.cancelAndJoin()
        job = null
        closePortQuietly()
    }

    override fun isConnected(): Boolean = running && job?.isActive == true

    override fun startRanging() = sendCommand(CMD_START)

    override fun stopRanging() = sendCommand(CMD_STOP)

    companion object {
        /** OTG 에 연결된 기기 중 시리얼 드라이버가 인식되는 것만 디바이스명으로 나열한다. */
        fun listPorts(usbManager: UsbManager): List<String> {
            val prober = UsbSerialProber.getDefaultProber()
            return usbManager.deviceList.values
                .filter { prober.probeDevice(it) != null }
                .map { it.deviceName }
                .sorted()
        }
    }

    // --- 내부: 전용 코루틴 (Flow emit 만 — P2) ---

    /** 포트를 연다. 실패 시 예외를 삼키고 [LINK] 로그 후 null (P8 — 친화 문구 세분화는 005). */
    private fun openPort(portName: String, baud: Int): UsbSerialPort? {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceName == portName }
        if (device == null) {
            _logs.tryEmit("$LINK_LOG_PREFIX 연결 실패: $portName 기기를 찾을 수 없습니다 (케이블 연결 확인)")
            return null
        }
        if (!usbManager.hasPermission(device)) {
            _logs.tryEmit("$LINK_LOG_PREFIX 연결 실패: USB 권한 없음 — 권한 허용 후 다시 연결하세요")
            return null
        }
        val driver = UsbSerialProber.getDefaultProber().probeDevice(device)
        if (driver == null) {
            _logs.tryEmit("$LINK_LOG_PREFIX 연결 실패: $portName 에 맞는 시리얼 드라이버가 없습니다")
            return null
        }
        return try {
            val connection = usbManager.openDevice(device)
                ?: error("openDevice 가 null 반환 (권한 또는 기기 상태)")
            driver.ports.first().apply {
                open(connection)
                setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            }
        } catch (e: Exception) {
            _logs.tryEmit("$LINK_LOG_PREFIX 연결 실패: ${friendlyOpenError(portName, e)}")
            null
        }
    }

    /** 청크 read → 라인 재조립 → 라우팅. I/O 오류(케이블 분리 등)는 루프 종료 + 로그 (P8). */
    private fun readLoop(serialPort: UsbSerialPort) {
        val buf = ByteArray(READ_BUF_BYTES)
        while (running) {
            val len = try {
                serialPort.read(buf, READ_TIMEOUT_MS)
            } catch (e: Exception) {
                _logs.tryEmit("$LINK_LOG_PREFIX 수신 오류 (케이블 분리?): ${e.message}")
                running = false
                return
            }
            if (len <= 0) continue // timeout 주기 도래 — 종료 플래그만 확인하고 계속
            assembler.feed(buf, len).forEach(router::route)
        }
    }

    /** 텍스트 명령 한 줄 전송. 실패는 로그만 (펌웨어 미지원 가능 — 앱 무중단). */
    private fun sendCommand(cmd: String) {
        val p = port
        if (!isConnected() || p == null) {
            _logs.tryEmit("$LINK_LOG_PREFIX 미연결 상태 — $cmd 전송 안 함")
            return
        }
        try {
            p.write("$cmd\n".toByteArray(Charsets.US_ASCII), WRITE_TIMEOUT_MS)
            _logs.tryEmit("TX $cmd")
        } catch (e: Exception) {
            _logs.tryEmit("$LINK_LOG_PREFIX $cmd 전송 실패: ${e.message}")
        }
    }

    private fun closePortQuietly() {
        try {
            port?.close()
        } catch (e: Exception) {
            _logs.tryEmit("$LINK_LOG_PREFIX 포트 닫기 중 오류 (이미 분리됐을 수 있음): ${e.message}")
        }
        port = null
    }
}
