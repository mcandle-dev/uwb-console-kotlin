package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import kotlinx.coroutines.flow.SharedFlow

// 원본: _reference/radar_device.py 의 RadarDevice(ABC) — 콜백 3종을 Flow 로 대체 (P2)

const val DEFAULT_BAUD = 115200

/** 연결 계층 오류 로그 표식 (UI 가 색으로 구분). */
const val LINK_LOG_PREFIX = "[LINK]"

/**
 * Qorvo 단말 추상화. UI 는 오직 이 인터페이스에만 의존한다 (P1).
 *
 * 원본의 on_measurement/on_state/on_log 콜백 대신 Flow 를 노출한다 —
 * 구현체는 전용 CoroutineScope 에서 emit 만 하고, UI 가 collect 한다 (P2).
 * 포트 목록은 구현체별 정적 성격이라 인터페이스에 두지 않는다
 * (SimulatorDevice.listPorts() companion / UsbSerialDevice.listPorts(usbManager)).
 */
interface RadarDevice {
    val measurements: SharedFlow<Measurement>
    val events: SharedFlow<DeviceEvent>
    val logs: SharedFlow<String>

    /** 단말에 연결하고 백그라운드 수신을 시작한다. 실패해도 예외를 던지지 않는다 (P8). */
    fun connect(port: String, baud: Int = DEFAULT_BAUD)

    /** 수신 코루틴을 안전하게 종료하고 연결을 닫는다 — stop flag → cancel/join → close (P7). */
    suspend fun disconnect()

    /** 현재 연결 여부. */
    fun isConnected(): Boolean

    /** ranging 시작 명령 (펌웨어 미지원 가능 — 실패해도 앱이 죽지 않게). */
    fun startRanging()

    /** ranging 정지 명령 (펌웨어 미지원 가능 — 실패해도 앱이 죽지 않게). */
    fun stopRanging()

    /**
     * BLE OOB(004)로 받은 세션 파라미터를 반영한다 — 007 T501.
     *
     * 세션 파라미터가 필요한 구현(UciSerialDevice)만 재정의한다. 기본은 "지원 안 함"(false)이라
     * SimulatorDevice·UsbSerialDevice 는 수정 없이 그대로 동작한다 (P4).
     *
     * @param destMac 폰 UWB 주소 `"XX:XX"` (쉼표로 여러 개 = multicast, 007 범위 밖)
     * @param sessionId OOB 로 받은 Session ID
     * @return 반영했으면 true. 형식 오류·미지원이면 false (예외를 던지지 않는다 — P8)
     */
    fun applyOobParams(destMac: String, sessionId: Long): Boolean = false
}
