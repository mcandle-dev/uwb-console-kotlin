package com.mcandle.uwbconsole.device

import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

// 007 T204 — UsbSerialDevice(텍스트 라인)와 UciSerialDevice(UCI 바이너리)가 같은 포트 열기 경로를
// 쓰도록 추출했다. 두 구현의 차이는 "읽은 바이트를 라인으로 조립하느냐 / 패킷으로 조립하느냐" 뿐이다.
// 동작·로그 문구는 002 T305 그대로 유지한다 (회귀 금지).

/**
 * 포트를 연다. 실패 시 예외를 삼키고 `[LINK]` 로그를 [log] 로 남긴 뒤 null 을 반환한다 (P8).
 *
 * 실패 사유는 기기 없음 / 권한 없음 / 드라이버 없음 / open 예외로 구분한다.
 */
fun openUsbSerialPort(
    usbManager: UsbManager,
    portName: String,
    baud: Int,
    log: (String) -> Unit,
): UsbSerialPort? {
    val device = usbManager.deviceList.values.firstOrNull { it.deviceName == portName }
    if (device == null) {
        log("$LINK_LOG_PREFIX 연결 실패: $portName 기기를 찾을 수 없습니다 (케이블 연결 확인)")
        return null
    }
    if (!usbManager.hasPermission(device)) {
        log("$LINK_LOG_PREFIX 연결 실패: USB 권한 없음 — 권한 허용 후 다시 연결하세요")
        return null
    }
    val driver = UsbSerialProber.getDefaultProber().probeDevice(device)
    if (driver == null) {
        log("$LINK_LOG_PREFIX 연결 실패: $portName 에 맞는 시리얼 드라이버가 없습니다")
        return null
    }
    return try {
        val connection = usbManager.openDevice(device)
            ?: error("openDevice 가 null 반환 (권한 또는 기기 상태)")
        driver.ports.first().apply {
            open(connection)
            setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            // nRF52833 USB CDC (J20) 는 호스트가 DTR/RTS 신호를 주어야 통신을 시작하는 경우가 많음
            dtr = true
            rts = true
        }
    } catch (e: Exception) {
        log("$LINK_LOG_PREFIX 연결 실패: ${friendlyOpenError(portName, e)}")
        null
    }
}
