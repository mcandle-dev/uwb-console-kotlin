package com.mcandle.uwbconsole.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.mcandle.uwbconsole.BleMode
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.SessionState
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

// spec 008 T201/T202 — 커넥션리스 구현체 (사양서 v0.4 모드 2·3의 콘솔 측).
// (A) 규칙: scan()=관찰 시작(ADVERTISE 는 송출도 함께), connect()=즉시 BLE_CONN(광고 수신
// 확정의 재매핑, §6-1), readOob()=마지막 수신 광고 재방출 — ViewModel·UI 는 v1 과 같은
// 3단계 API 만 본다 (P5). ADVERTISE = 송출+관찰 병행 (§2-1, 2026-08-12 확정).

private const val FLOW_BUFFER = 64

/**
 * 실물 BLE observer — 폰이 Service Data([SERVICE_UUID])에 실어 보내는 OOB_INFO 광고를 관찰한다.
 *
 * GATT 연결이 없다. 광고 수신 후에도 관찰을 유지해 payload 변화(주소 재발급 — 사양서 §7-15,
 * v1 Notify 의 대응물)를 감지한다. 무발견 [OBSERVE_TIMEOUT_MS] 후에는 "광고 없음 + 모드 짝 확인"
 * 안내로 종결한다 (§7-11 — 오류가 아니다). BLE 실패는 수동 입력 경로를 막지 않는다 (P8).
 */
@SuppressLint("MissingPermission") // 권한은 호출 전 확보 전제 — 미보유는 catch 로 방어 (AndroidBleOobChannel 동일)
class BeaconBleOobChannel(
    context: Context,
    private val mode: BleMode,
    private val advertisePayload: ByteArray? = null, // ADVERTISE 송출용 — 보드 MAC + SessionID 7B (§4 모드 3)
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : BleOobChannel {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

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
    private var observeTimeoutJob: Job? = null

    private val lock = Any()
    private val found = LinkedHashMap<String, OobPeripheral>() // deviceId → 최근 발견 (rssi/ts 갱신)
    private val payloads = HashMap<String, ByteArray>() // deviceId → 마지막 Service Data

    @Volatile
    private var observing = false

    @Volatile
    private var selected: OobPeripheral? = null // connect() 로 확정된 기기 — "연결" 의 재매핑

    @Volatile
    private var advertising = false

    private val serviceDataUuid = ParcelUuid(UUID.fromString(SERVICE_UUID))
    private val advInfoUuid = ParcelUuid(UUID.fromString(ADV_INFO_UUID))

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            // 광고에는 Service UUID 목록이 없다 (31B 예산 — 사양서 §5-1) → Service Data 존재로 판별.
            // HW 필터(setServiceData)는 데이터 값까지 매칭해 payload 가변(주소 재발급)과 안 맞아 SW 필터를 쓴다.
            val data = result.scanRecord?.getServiceData(serviceDataUuid) ?: return
            onAdvert(result, data)
        }

        override fun onScanFailed(errorCode: Int) {
            _logs.tryEmit("$OOB_LOG_PREFIX 관찰 실패: code=$errorCode (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
        }
    }

    override fun scan() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 관찰 실패: BLE 어댑터 없음/꺼짐 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return
        }
        if (mode == BleMode.ADVERTISE) startAdvertise() // §2-1 병행: 송출 + 관찰 동시
        synchronized(lock) {
            found.clear()
            payloads.clear()
        }
        _logs.tryEmit(
            "$OOB_LOG_PREFIX 광고 관찰 시작 (Service Data 필터" +
                ", 무발견 ${OBSERVE_TIMEOUT_MS / 1000}s 후 안내)",
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(null, settings, scanCallback) // SW 필터 — 위 onScanResult 주석 참조
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 관찰 실패: BLE 권한 없음 — ${e.message}")
            _scanResults.tryEmit(emptyList())
            return
        }
        observing = true
        observeTimeoutJob?.cancel()
        observeTimeoutJob = scope.launch {
            delay(OBSERVE_TIMEOUT_MS)
            if (synchronized(lock) { found.isEmpty() }) {
                _logs.tryEmit(
                    "$OOB_LOG_PREFIX 광고 없음 — 폰 앱이 Start 상태인지, " +
                        "양쪽 OOB 모드가 짝(콘솔 BEACON ↔ 폰 BEACON)인지 확인하세요 (수동 입력 경로는 유효)",
                )
                stopObserve()
                _scanResults.tryEmit(emptyList()) // 자동 진행(autoOob) 종료 신호
            }
        }
    }

    override fun connect(peripheral: OobPeripheral) {
        if (selected != null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이미 수신 확정됨 — connect 무시")
            return
        }
        selected = peripheral
        // (A) 규칙: 연결이 없다 — 광고 수신 확정을 BLE_CONN 으로 재매핑 (사양서 §6-1)
        _logs.tryEmit("$OOB_LOG_PREFIX 광고 수신 확정: ${peripheral.deviceId} (연결 없음)")
        emitState(SessionState.BLE_CONN, null)
    }

    override fun readOob() {
        val current = selected
        if (current == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 수신 확정 전 — readOob 무시")
            return
        }
        val data = synchronized(lock) { payloads[current.deviceId] }
        if (data == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 수신된 광고 payload 없음 — readOob 무시")
            return
        }
        val result = deliver(data)
        if (result.kind == OobParseKind.OK) emitState(SessionState.OOB_DONE, null)
    }

    override suspend fun disconnect() {
        observeTimeoutJob?.cancel()
        observeTimeoutJob = null
        stopObserve()
        stopAdvertise()
        if (selected != null) {
            selected = null
            _logs.tryEmit("$OOB_LOG_PREFIX 관찰 종료")
            _disconnects.tryEmit(DISCONNECT_USER)
        }
        synchronized(lock) {
            found.clear()
            payloads.clear()
        }
    }

    override fun isConnected(): Boolean = selected != null

    // --- 내부: 송출 (ADVERTISE — T202, §2-1 병행) ---

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            _logs.tryEmit("$OOB_LOG_PREFIX ADV_INFO 광고 송출 시작 (보드 정보 ${advertisePayload?.size ?: 0}B)")
        }

        override fun onStartFailure(errorCode: Int) {
            advertising = false
            // 일부 칩셋은 송출+관찰 동시 동작에 제약 (plan R2) — 관찰·수동 폴백은 계속 유효 (§7-14)
            _logs.tryEmit(
                "$OOB_LOG_PREFIX 광고 송출 실패 (code=$errorCode) — " +
                    "폰이 콘솔을 발견할 수 없습니다. 폰에서 보드 정보를 수동 입력하세요",
            )
        }
    }

    /** ADV_INFO(`5F1D0003`) 송출 시작 — 실패해도 관찰은 계속된다 (P8). */
    private fun startAdvertise() {
        val payload = advertisePayload
        if (payload == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 송출 payload 미지정 — 관찰만 동작합니다")
            return
        }
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이 기기는 BLE 광고 미지원 — 관찰만 동작합니다")
            return
        }
        // 사양서 §5-3: BALANCED(절전 스로틀 회피), connectable=false(커넥션리스 명시), 무제한
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setConnectable(false)
            .setTimeout(0)
            .build()
        // §5-1: Service UUID 목록 없이 Service Data 만 (Flags 3B + 25B = 28B ≤ 31B). 이름은 스캔 응답에.
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceData(advInfoUuid, payload)
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        try {
            advertiser.startAdvertising(settings, data, scanResponse, advertiseCallback)
            advertising = true
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 광고 송출 실패: BLUETOOTH_ADVERTISE 권한 없음 — ${e.message}")
        }
    }

    private fun stopAdvertise() {
        if (!advertising) return
        advertising = false
        try {
            adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (_: SecurityException) {
            // 권한 회수 등 — 이미 송출 불가 상태 (P8)
        }
    }

    // --- 내부 ---

    /** 광고 1건 반영 — 새 기기면 목록 발행, 확정 기기의 payload 가 바뀌면 재전달 (§7-15). */
    private fun onAdvert(result: ScanResult, data: ByteArray) {
        val p = OobPeripheral(
            deviceId = result.device.address,
            name = result.scanRecord?.deviceName ?: ADV_LOCAL_NAME,
            rssi = result.rssi, // 죽은 광고(캐시) 구분 보조 — 사양서 §7-12
            ts = now(),
        )
        val (isNewDevice, changedForSelected) = synchronized(lock) {
            val newDevice = p.deviceId !in found
            val changed = payloads[p.deviceId]?.contentEquals(data) == false
            found[p.deviceId] = p
            payloads[p.deviceId] = data
            newDevice to (changed && selected?.deviceId == p.deviceId)
        }
        if (isNewDevice) {
            if (synchronized(lock) { found.size } == 1) {
                emitState(SessionState.BLE_ADV, null) // 첫 발견 — 타임라인 점등
                observeTimeoutJob?.cancel()
            }
            // 매 광고마다가 아니라 기기 목록이 바뀔 때만 발행 — 자동 진행(connect) 중복 방지
            _scanResults.tryEmit(synchronized(lock) { found.values.toList() })
        }
        if (changedForSelected) {
            _logs.tryEmit("$OOB_LOG_PREFIX 광고 내용 변경 감지 (주소 재발급 등) — 재전달")
            deliver(data) // v1 Notify 대응물 — OOB_DONE 재발행은 없다 (sim simulateAddressChange 동일)
        }
    }

    /** payload 를 파싱해 흘린다. INVALID 면 ERR(OOB_PARSE) + raw hex 보존 (§7-13). */
    private fun deliver(data: ByteArray): OobParseResult {
        val result = parseOobInfo(data)
        if (result.kind == OobParseKind.OK) {
            _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO 수신(광고): ${result.rawHex}")
        } else {
            _logs.tryEmit("$OOB_LOG_PREFIX 파싱 실패: ${result.error} (raw: ${result.rawHex})")
        }
        _oobInfo.tryEmit(result)
        if (result.kind != OobParseKind.OK) emitState(SessionState.ERR, REASON_OOB_PARSE)
        return result
    }

    private fun stopObserve() {
        if (!observing) return
        observing = false
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
            // 권한 회수 등 — 이미 관찰 불가 상태이므로 조용히 종료 (P8)
        }
    }

    private fun emitState(state: SessionState, reason: String?) {
        val raw = "STATE:${state.name}" + if (reason != null) ",REASON:$reason" else ""
        _logs.tryEmit(raw)
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }
}
