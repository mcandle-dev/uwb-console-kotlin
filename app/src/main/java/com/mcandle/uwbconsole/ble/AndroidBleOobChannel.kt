package com.mcandle.uwbconsole.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.mcandle.uwbconsole.parser.DeviceEvent
import com.mcandle.uwbconsole.parser.SessionState
import java.util.UUID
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

// 원본: _reference/ble_oob.py 의 BleakOobClient(central) — Android BLE API 재설계.
// bleak 의 "전용 asyncio 루프" 대응 없음: Android BLE 콜백은 Binder 스레드에서 오므로
// 콜백에서는 Flow emit 만 하고 UI 스레드 접근 금지 (P2). 실기기 검증은 T501 [needs-device].

/** 표준 CCCD 디스크립터 UUID (Notify 활성화용). */
private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
private const val FLOW_BUFFER = 64

/**
 * 실물 BLE central — 폰(_reference_controlee, GATT peripheral)에서 OOB_INFO 를 읽는다.
 *
 * BLUETOOTH_SCAN/BLUETOOTH_CONNECT 런타임 권한은 UI 쪽 요청 플로우가 선행돼야 하며,
 * 미보유 시 SecurityException 을 삼키고 로그로 알린다 (P8 — OOB 는 부가 경로,
 * 실패해도 수동 입력 흐름이 그대로 동작해야 한다).
 */
@SuppressLint("MissingPermission") // 권한은 호출 전 확보 전제 — 미보유는 catch 로 방어
class AndroidBleOobChannel(
    context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : BleOobChannel {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)?.adapter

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
    private var scanTimeoutJob: Job? = null
    private var connectTimeoutJob: Job? = null

    @Volatile
    private var gatt: BluetoothGatt? = null

    @Volatile
    private var gattConnected = false

    @Volatile
    private var userDisconnect = false // 끊김 사유 구분 (사용자 요청 vs 상대 종료)

    private val found = LinkedHashMap<String, OobPeripheral>()

    // --- 스캔 (T301: Service UUID 필터) ---

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            // 첫 발견 즉시 종료 (원본 _scan_async 승계)
            val p = OobPeripheral(
                deviceId = result.device.address,
                name = result.scanRecord?.deviceName ?: ADV_LOCAL_NAME,
                rssi = result.rssi,
                ts = now(),
            )
            synchronized(found) { found[p.deviceId] = p }
            finishScan()
        }

        override fun onScanFailed(errorCode: Int) {
            _logs.tryEmit("$OOB_LOG_PREFIX 스캔 실패: code=$errorCode (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
        }
    }

    override fun scan() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 스캔 실패: BLE 어댑터 없음/꺼짐 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return
        }
        // startScan 의 실제 시작은 프레임워크 콜백(바인더 스레드)에서 일어난다 —
        // 거기서 나는 SecurityException 은 여기서 잡을 수 없으므로 사전 점검으로 사유를 남긴다.
        val blockers = scanBlockers()
        if (blockers.isNotEmpty()) {
            blockers.forEach { _logs.tryEmit("$OOB_LOG_PREFIX 스캔 불가: $it") }
            _scanResults.tryEmit(emptyList())
            return
        }
        synchronized(found) { found.clear() }
        _logs.tryEmit("$OOB_LOG_PREFIX 스캔 시작 (UUID 필터, 최대 ${SCAN_TIMEOUT_MS / 1000}s · 첫 발견 즉시 종료)")
        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(UUID.fromString(SERVICE_UUID)))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 스캔 실패: BLE 권한 없음 — ${e.message}")
            _scanResults.tryEmit(emptyList())
            return
        }
        scanTimeoutJob?.cancel()
        scanTimeoutJob = scope.launch {
            delay(SCAN_TIMEOUT_MS)
            finishScan()
        }
    }

    /**
     * 스캔을 막는 조건들 (있는 대로 모두 반환). 빈 리스트면 시작해도 되는 상태다.
     *
     * BLUETOOTH_PRIVILEGED SecurityException 은 대개 여기 항목 중 하나가 원인이며,
     * 프레임워크 콜백 안에서 던져져 앱 로그에는 아무것도 남지 않는다 (logcat 경고만).
     */
    private fun scanBlockers(): List<String> {
        val reasons = mutableListOf<String>()
        if (adapter?.isEnabled != true) reasons += "블루투스가 꺼져 있습니다"
        if (!hasPermission(android.Manifest.permission.BLUETOOTH_SCAN)) {
            reasons += "'근처 기기' 권한(BLUETOOTH_SCAN) 미허용 — 앱 정보 > 권한에서 허용"
        }
        if (!hasPermission(android.Manifest.permission.BLUETOOTH_CONNECT)) {
            reasons += "BLUETOOTH_CONNECT 권한 미허용 — GATT 연결 불가"
        }
        // neverForLocation 을 선언해도 일부 제조사 빌드는 위치 서비스가 켜져 있어야 스캔을 허용한다
        val locationManager =
            appContext.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
        if (locationManager?.isLocationEnabled == false) {
            reasons += "위치 서비스(GPS 토글)가 꺼져 있습니다 — 일부 기기는 BLE 스캔에 필요"
        }
        return reasons
    }

    private fun hasPermission(name: String): Boolean =
        appContext.checkSelfPermission(name) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun finishScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (e: Exception) {
            _logs.tryEmit("$OOB_LOG_PREFIX 스캔 중지 오류: ${e.message}")
        }
        val list = synchronized(found) { found.values.toList() }
        _logs.tryEmit("$OOB_LOG_PREFIX 스캔 완료: ${list.size}대 발견")
        list.forEach { p -> _logs.tryEmit("$OOB_LOG_PREFIX   ${p.name} · ${p.deviceId} · ${p.rssi}dBm") }
        if (list.isNotEmpty()) emitState(SessionState.BLE_ADV, null)
        _scanResults.tryEmit(list)
    }

    // --- 연결 + Notify 구독 (T302) ---

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectTimeoutJob?.cancel()
                    gattConnected = true
                    g.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    val wasConnected = gattConnected
                    gattConnected = false
                    gatt = null
                    g.close()
                    if (userDisconnect) return // 사용자 요청 경로에서 이미 알렸다
                    if (wasConnected) {
                        // 상대가 끊음. UWB 세션은 그대로 둔다 (사양서 §7-7)
                        _logs.tryEmit("$OOB_LOG_PREFIX BLE 끊김 — UWB 레인징에는 영향 없음")
                        _disconnects.tryEmit(DISCONNECT_PEER)
                    } else {
                        _logs.tryEmit("$OOB_LOG_PREFIX 연결 실패: status=$status")
                        emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
                    }
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _logs.tryEmit("$OOB_LOG_PREFIX 서비스 탐색 실패: status=$status")
                emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
                return
            }
            emitState(SessionState.BLE_CONN, null)
            subscribeNotify(g) // 실패해도 Read 경로는 살아 있으므로 경고만
        }

        @Deprecated("API 33 미만 콜백 시그니처 — minSdk 31 지원용")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            deliver(ch.value ?: ByteArray(0), notify = true)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            deliver(value, notify = true)
        }

        @Deprecated("API 33 미만 콜백 시그니처 — minSdk 31 지원용")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            onReadResult(ch.value ?: ByteArray(0), status)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            onReadResult(value, status)
        }
    }

    override fun connect(peripheral: OobPeripheral) {
        if (gatt != null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이미 연결됨 — connect 무시")
            return
        }
        val device = try {
            adapter?.getRemoteDevice(peripheral.deviceId)
        } catch (e: IllegalArgumentException) {
            null
        }
        if (device == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 연결 실패: 잘못된 주소 ${peripheral.deviceId}")
            emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
            return
        }
        _logs.tryEmit("$OOB_LOG_PREFIX 연결 시도: ${peripheral.deviceId}")
        userDisconnect = false
        try {
            gatt = device.connectGatt(appContext, false, gattCallback)
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 연결 실패: BLE 권한 없음 — ${e.message}")
            emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
            return
        }
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch { // 연결 타임아웃 10s (사양서 §7-3)
            delay(CONNECT_TIMEOUT_MS)
            if (!gattConnected) {
                _logs.tryEmit("$OOB_LOG_PREFIX 연결 타임아웃 (${CONNECT_TIMEOUT_MS / 1000}s)")
                closeGattQuietly()
                emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
            }
        }
    }

    /** 주소 재발급 Notify 구독 (FR-OOB-6). 실패해도 Read 경로는 살아 있으므로 경고만. */
    private fun subscribeNotify(g: BluetoothGatt) {
        val ch = oobCharacteristic(g)
        if (ch == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO characteristic 없음 — Notify 구독 불가")
            return
        }
        try {
            g.setCharacteristicNotification(ch, true)
            val cccd = ch.getDescriptor(CCCD_UUID) ?: return
            @Suppress("DEPRECATION")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(cccd)
            }
        } catch (e: Exception) {
            _logs.tryEmit("$OOB_LOG_PREFIX Notify 구독 실패 — 주소 변경 감지 불가: ${e.message}")
        }
    }

    // --- Read (T303: Read/Notify 공통 파싱 경로) ---

    override fun readOob() {
        val g = gatt
        val ch = g?.let { oobCharacteristic(it) }
        if (g == null || ch == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 미연결 상태 — readOob 무시")
            return
        }
        try {
            g.readCharacteristic(ch)
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO Read 실패: ${e.message}")
            emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
        }
    }

    private fun onReadResult(value: ByteArray, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            // GATT 오류는 링크 문제이므로 BLE_CONN_FAIL 로 구분 (원본 _read_async)
            _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO Read 실패: status=$status")
            emitState(SessionState.ERR, REASON_BLE_CONN_FAIL)
            return
        }
        deliver(value, notify = false)
    }

    /** Read·Notify 공통 처리: 파싱 → Flow. 실패해도 raw hex 를 남긴다 (사양서 §7-4). */
    private fun deliver(data: ByteArray, notify: Boolean) {
        val label = if (notify) "Notify" else "Read"
        val result = parseOobInfo(data)
        if (result.kind != OobParseKind.OK) {
            _logs.tryEmit("$OOB_LOG_PREFIX $label 파싱 실패: ${result.error} (raw: ${result.rawHex})")
            _oobInfo.tryEmit(result)
            emitState(SessionState.ERR, REASON_OOB_PARSE)
            return
        }
        _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO $label 수신: ${result.rawHex}")
        _oobInfo.tryEmit(result)
        if (!notify) emitState(SessionState.OOB_DONE, null) // OOB_DONE 은 최초 Read 성공에만
    }

    // --- 해제 (BLE 끊김은 UWB 세션과 무관 — 이 클래스는 RadarDevice 를 모른다) ---

    override suspend fun disconnect() {
        userDisconnect = true
        scanTimeoutJob?.cancelAndJoin()
        scanTimeoutJob = null
        connectTimeoutJob?.cancelAndJoin()
        connectTimeoutJob = null
        if (gatt != null) {
            closeGattQuietly()
            _logs.tryEmit("$OOB_LOG_PREFIX 연결 해제")
            _disconnects.tryEmit(DISCONNECT_USER)
        }
    }

    override fun isConnected(): Boolean = gattConnected

    private fun closeGattQuietly() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (e: Exception) {
            _logs.tryEmit("$OOB_LOG_PREFIX 연결 해제 중 오류: ${e.message}")
        }
        gatt = null
        gattConnected = false
    }

    private fun oobCharacteristic(g: BluetoothGatt): BluetoothGattCharacteristic? =
        g.getService(UUID.fromString(SERVICE_UUID))
            ?.getCharacteristic(UUID.fromString(OOB_INFO_CHAR_UUID))

    private fun emitState(state: SessionState, reason: String?) {
        val raw = "STATE:${state.name}" + if (reason != null) ",REASON:$reason" else ""
        _logs.tryEmit(raw)
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }
}
