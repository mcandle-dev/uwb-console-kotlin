package com.mcandle.uwbconsole.device

import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.ParseKind
import com.mcandle.uwbconsole.parser.parseLine
import kotlinx.coroutines.flow.MutableSharedFlow

// 원본: _reference/radar_device.py 의 QorvoSerialDevice._route_line() 대응 (T303)

/**
 * 수신 라인을 parseLine(001)으로 분류해 종류별 Flow 로 흘린다.
 *
 * 원문은 항상 logs 로 먼저 나간다. invalid 는 logs 만으로 충분 —
 * UI 가 원문+사유를 색으로 표시한다 (원본 주석 승계, P8).
 */
class LineRouter(
    private val measurements: MutableSharedFlow<Measurement>,
    private val events: MutableSharedFlow<DeviceEvent>,
    private val logs: MutableSharedFlow<String>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun route(line: String) {
        logs.tryEmit(line)
        val result = parseLine(line, ts = now())
        when {
            result.kind == ParseKind.MEASUREMENT && result.measurement != null ->
                measurements.tryEmit(result.measurement)
            result.kind == ParseKind.STATE && result.event != null ->
                events.tryEmit(result.event)
            else -> Unit // invalid — logs 로 이미 원문이 나갔다
        }
    }
}
