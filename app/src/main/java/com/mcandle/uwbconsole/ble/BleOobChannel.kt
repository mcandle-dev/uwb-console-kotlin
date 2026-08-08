package com.mcandle.uwbconsole.ble

import com.mcandle.uwbconsole.parser.DeviceEvent
import kotlinx.coroutines.flow.SharedFlow

// 원본: _reference/ble_oob.py 의 BleOobClient(ABC) — 콜백 5종을 Flow 로 대체 (P2)
// P5: 이 인터페이스 뒤에서 Phase 2(Beacon)/Phase 3(JNI SDK) 구현체만 교체된다 —
// 어느 경우에도 UI·UWB·Parser 코드는 한 줄도 수정되지 않아야 한다.

/** 스캔에서 발견된 OOB 광고 기기 1대 (UI 목록 표시용). */
data class OobPeripheral(
    val deviceId: String, // BLE 주소(실물) 또는 시뮬 식별자 — connect() 에 그대로 넘긴다
    val name: String, // 광고 Local Name (예: "UWB-OOB")
    val rssi: Int, // dBm — 스캔 캐시의 죽은 광고 구분 보조
    val ts: Long, // 발견 시각(epoch ms) — 위와 동일 목적
)

/**
 * BLE OOB central 추상화. UI 는 오직 이 인터페이스에만 의존한다 (P1).
 *
 * 사용 흐름: scan() → scanResults → connect(p) → events(BLE_CONN|ERR)
 *           → readOob() → oobInfo + events(OOB_DONE|ERR) → disconnect()
 * BLE 끊김은 UWB 세션과 무관해야 한다 — 이 계층은 RadarDevice(002)를 참조하지 않는다.
 */
interface BleOobChannel {
    val scanResults: SharedFlow<List<OobPeripheral>>
    val oobInfo: SharedFlow<OobParseResult> // Read·Notify 공통
    val events: SharedFlow<DeviceEvent> // 세션 타임라인 실연동용 (002 와 동일 타입)
    val disconnects: SharedFlow<String> // 해제 사유 (사용자 요청/상대 종료)
    val logs: SharedFlow<String>

    /** Service UUID 필터 스캔을 시작한다. 결과는 scanResults 로 온다 (비블로킹). */
    fun scan()

    /** 발견 기기에 GATT 연결한다. 성공=BLE_CONN, 실패=ERR(BLE_CONN_FAIL) 이벤트. */
    fun connect(peripheral: OobPeripheral)

    /** OOB_INFO 를 읽는다. 결과는 oobInfo + OOB_DONE(성공)/ERR(OOB_PARSE) 이벤트. */
    fun readOob()

    /** GATT 연결을 닫는다. UWB 세션에는 영향을 주지 않는다 (P7: cancel/join). */
    suspend fun disconnect()

    /** 현재 GATT 연결 여부. */
    fun isConnected(): Boolean

    /** 앱 종료·모드 이탈 시 자원 정리. 기본은 연결 해제와 동일. */
    suspend fun close() = disconnect()
}
