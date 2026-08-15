package com.mcandle.uwbconsole.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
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
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

// spec 009 T201 — 모드 4 (GATT 역방향, 사양서 v0.5 §3-1·§5-4·§6) 콘솔 측 구현체.
// 콘솔 = peripheral: connectable 광고(128-bit UUID 목록) + GATT 서버. 폰(Android/iOS)이
// central 로 연결해 BOARD_INFO 를 Read 하고 PHONE_INFO 를 Write(Without Response)한다.
// (A) 규칙 (009 D1): scan()=서버 기동+광고 시작(BLE_ADV), 폰의 Write 수신이 "발견" 이 되어
// scanResults 로 흐른다 → connect()=확정(BLE_CONN 재매핑), readOob()=마지막 Write 재방출.
// ViewModel·UI 는 v1 과 같은 3단계 API 만 본다 (P5).

private const val FLOW_BUFFER = 64

/**
 * 실물 GATT 서버 — 폰이 걸어오는 연결을 받아 PHONE_INFO Write 로 폰 주소를 확보한다.
 *
 * Write Without Response 라 검증 실패를 폰에 알릴 수 없다 — 로그 + ERR 이벤트만 (§7-18).
 * 연결 후 [WRITE_TIMEOUT_MS] 내 Write 미수신이면 수동 폴백 안내 (§7-16 — 오류가 아니다).
 * 폰 연결이 끊기면 광고를 재개해 재발견 가능 상태로 복귀한다 (§7-17).
 * BLE 실패는 수동 입력 경로를 막지 않는다 (P8).
 */
@SuppressLint("MissingPermission") // 권한은 호출 전 확보 전제 — 미보유는 catch 로 방어 (기존 채널 동일)
class GattServerBleOobChannel(
    context: Context,
    private val boardInfoPayload: ByteArray?, // buildOobInfo(보드 MAC, sessionId) — 팩토리 주입 (009 D3)
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : BleOobChannel {

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = manager?.adapter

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
    private var writeTimeoutJob: Job? = null

    private val lock = Any()
    private var gattServer: BluetoothGattServer? = null
    private var phonePayload: ByteArray? = null // 마지막 유효 PHONE_INFO — readOob 재방출용
    private var phone: OobPeripheral? = null // Write 를 보낸 폰 (발견 목록의 유일 항목)

    @Volatile
    private var serverActive = false // 사용자가 Stop 하기 전까지 true — 끊김 시 광고 재개 판단 (§7-17)

    @Volatile
    private var advertising = false

    @Volatile
    private var selected: OobPeripheral? = null // connect() 로 확정 — "연결" 의 재매핑

    private val serviceUuid = UUID.fromString(ADV_INFO_UUID) // 콘솔 방향 식별자 승계 (§3-1)
    private val boardInfoUuid = UUID.fromString(BOARD_INFO_CHAR_UUID)
    private val phoneInfoUuid = UUID.fromString(PHONE_INFO_CHAR_UUID)

    // --- GATT 서버 콜백 (바인더 스레드 — Flow emit 만, UI 조작 금지 P2) ---

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> onPhoneConnected(device)
                BluetoothProfile.STATE_DISCONNECTED -> onPhoneDisconnected(device)
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val payload = boardInfoPayload
            if (characteristic.uuid != boardInfoUuid || payload == null) {
                respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, ByteArray(0))
                return
            }
            _logs.tryEmit("$OOB_LOG_PREFIX BOARD_INFO Read 제공: ${device.address}")
            respond(device, requestId, BluetoothGatt.GATT_SUCCESS, payload.copyOfRange(offset.coerceAtMost(payload.size), payload.size))
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            // WoR 권장이지만 폰이 With Response 로 보내도 수용한다 (계약은 payload 만 규정)
            if (responseNeeded) respond(device, requestId, BluetoothGatt.GATT_SUCCESS, ByteArray(0))
            if (characteristic.uuid == phoneInfoUuid) onPhoneInfoWrite(device, value)
        }
    }

    override fun scan() {
        if (boardInfoPayload == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX BOARD_INFO payload 미지정 — 서버를 시작할 수 없습니다 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return
        }
        if (adapter?.isEnabled != true) {
            _logs.tryEmit("$OOB_LOG_PREFIX 서버 시작 실패: BLE 어댑터 없음/꺼짐 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return
        }
        if (!openServer()) return
        serverActive = true
        startAdvertise()
    }

    override fun connect(peripheral: OobPeripheral) {
        if (selected != null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이미 확정됨 — connect 무시")
            return
        }
        selected = peripheral
        // (A) 규칙: 연결은 폰이 이미 걸어왔다 — 확정을 BLE_CONN 으로 재매핑 (§6-1 모드 4)
        _logs.tryEmit("$OOB_LOG_PREFIX 폰 연결 확정: ${peripheral.deviceId} (GATT 서버)")
        emitState(SessionState.BLE_CONN, null)
    }

    override fun readOob() {
        if (selected == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 확정 전 — readOob 무시")
            return
        }
        val data = synchronized(lock) { phonePayload }
        if (data == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 수신된 PHONE_INFO 없음 — readOob 무시")
            return
        }
        val result = deliver(data)
        if (result.kind == OobParseKind.OK) emitState(SessionState.OOB_DONE, null)
    }

    override suspend fun disconnect() {
        serverActive = false
        writeTimeoutJob?.cancel()
        writeTimeoutJob = null
        stopAdvertise()
        closeServer()
        if (selected != null) {
            selected = null
            _logs.tryEmit("$OOB_LOG_PREFIX GATT 서버 종료")
            _disconnects.tryEmit(DISCONNECT_USER)
        }
        synchronized(lock) {
            phone = null
            phonePayload = null
        }
    }

    override fun isConnected(): Boolean = selected != null

    // --- 내부: 서버·광고 수명 ---

    private fun openServer(): Boolean {
        synchronized(lock) { if (gattServer != null) return true } // 재시작 — 기존 서버 재사용
        val server = try {
            manager?.openGattServer(appContext, serverCallback)
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 서버 시작 실패: BLUETOOTH_CONNECT 권한 없음 — ${e.message}")
            null
        }
        if (server == null) {
            if (adapter != null) _logs.tryEmit("$OOB_LOG_PREFIX GATT 서버 열기 실패 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return false
        }
        val service = BluetoothGattService(serviceUuid, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(
                BluetoothGattCharacteristic(
                    boardInfoUuid,
                    BluetoothGattCharacteristic.PROPERTY_READ,
                    BluetoothGattCharacteristic.PERMISSION_READ,
                ),
            )
            addCharacteristic(
                BluetoothGattCharacteristic(
                    phoneInfoUuid,
                    // WoR 확정 (§3-1) — 다만 WRITE 도 열어 With Response 폰을 배제하지 않는다
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or BluetoothGattCharacteristic.PROPERTY_WRITE,
                    BluetoothGattCharacteristic.PERMISSION_WRITE,
                ),
            )
        }
        server.addService(service)
        synchronized(lock) { gattServer = server }
        _logs.tryEmit("$OOB_LOG_PREFIX GATT 서버 기동 (BOARD_INFO Read / PHONE_INFO Write)")
        return true
    }

    private fun closeServer() {
        val server = synchronized(lock) { gattServer.also { gattServer = null } } ?: return
        try {
            server.close()
        } catch (_: SecurityException) {
            // 권한 회수 등 — 이미 서버 유지 불가 상태 (P8)
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            _logs.tryEmit("$OOB_LOG_PREFIX connectable 광고 시작 (UUID 목록, 폰 연결 대기)")
        }

        override fun onStartFailure(errorCode: Int) {
            advertising = false
            _logs.tryEmit(
                "$OOB_LOG_PREFIX 광고 시작 실패 (code=$errorCode) — " +
                    "폰이 콘솔을 발견할 수 없습니다. 폰에서 보드 정보를 수동 입력하세요",
            )
            _scanResults.tryEmit(emptyList()) // 자동 진행(autoOob) 종료 신호
        }
    }

    /** connectable 광고 시작 — §5-4: Flags + 128-bit Service UUID 목록 21B, 이름은 스캔 응답. */
    private fun startAdvertise() {
        if (advertising) return
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            _logs.tryEmit("$OOB_LOG_PREFIX 이 기기는 BLE 광고 미지원 — 모드 4 를 쓸 수 없습니다 (수동 입력 경로는 유효)")
            _scanResults.tryEmit(emptyList())
            return
        }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setConnectable(true) // 모드 2·3 과 반대 — 폰이 연결해 Read/Write (§5-4)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(serviceUuid)) // UUID 목록 AD — iOS 백그라운드 필터 조건 (§5-4)
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        try {
            advertiser.startAdvertising(settings, data, scanResponse, advertiseCallback)
            advertising = true
            emitState(SessionState.BLE_ADV, null) // §6-1 모드 4: BLE_ADV = 광고 시작
        } catch (e: SecurityException) {
            _logs.tryEmit("$OOB_LOG_PREFIX 광고 시작 실패: BLUETOOTH_ADVERTISE 권한 없음 — ${e.message}")
            _scanResults.tryEmit(emptyList())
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

    // --- 내부: 연결·Write 처리 ---

    private fun onPhoneConnected(device: BluetoothDevice) {
        _logs.tryEmit("$OOB_LOG_PREFIX 폰 GATT 연결 수신: ${device.address}")
        stopAdvertise() // 1 연결 가정 (§9-5) — 연결 중 추가 발견 불필요
        writeTimeoutJob?.cancel()
        writeTimeoutJob = scope.launch {
            delay(WRITE_TIMEOUT_MS)
            if (synchronized(lock) { phonePayload == null }) {
                // §7-16: 오류가 아니다 — 수동 폴백 안내 + 자동 진행 종료
                _logs.tryEmit(
                    "$OOB_LOG_PREFIX PHONE_INFO 미수신 (${WRITE_TIMEOUT_MS / 1000}s) — " +
                        "폰 앱이 모드 4(자동)인지 확인하거나 폰 주소를 수동 입력하세요",
                )
                _scanResults.tryEmit(emptyList())
            }
        }
    }

    private fun onPhoneDisconnected(device: BluetoothDevice) {
        writeTimeoutJob?.cancel()
        writeTimeoutJob = null
        val wasSelected = selected?.deviceId == device.address
        if (wasSelected) {
            selected = null
            _disconnects.tryEmit(DISCONNECT_PEER)
        }
        synchronized(lock) {
            if (phone?.deviceId == device.address) {
                phone = null
                phonePayload = null
            }
        }
        if (serverActive) {
            // §7-17: 재발견 가능 상태로 복귀. 레인징 중이어도 UWB 는 무영향 (BLE≠UWB)
            _logs.tryEmit("$OOB_LOG_PREFIX 폰 연결 끊김: ${device.address} — 광고 재개")
            startAdvertise()
        }
    }

    /** PHONE_INFO Write 1건 처리 — 유효하면 "발견" 으로 발행, 재Write 는 재전달 (§7-15 동형). */
    private fun onPhoneInfoWrite(device: BluetoothDevice, value: ByteArray) {
        val result = parseOobInfo(value)
        if (result.kind != OobParseKind.OK) {
            // §7-18: WoR 라 폰에 알릴 수 없다 — 로그 + ERR 만, 기존 유효 값 유지
            _logs.tryEmit("$OOB_LOG_PREFIX 파싱 실패: ${result.error} (raw: ${result.rawHex})")
            _oobInfo.tryEmit(result)
            emitState(SessionState.ERR, REASON_OOB_PARSE)
            return
        }
        writeTimeoutJob?.cancel()
        val p = OobPeripheral(
            deviceId = device.address,
            name = deviceName(device),
            rssi = 0, // 서버 역할 — RSSI 미제공 (발견 판단에 불사용)
            ts = now(),
        )
        val (isNew, rewrite) = synchronized(lock) {
            val new = phone?.deviceId != p.deviceId
            val re = !new && phonePayload?.contentEquals(value) == false && selected?.deviceId == p.deviceId
            phone = p
            phonePayload = value
            new to re
        }
        if (isNew) {
            _logs.tryEmit("$OOB_LOG_PREFIX PHONE_INFO Write 수신: ${device.address}")
            _scanResults.tryEmit(listOf(p)) // "발견" — 자동 진행이 connect→readOob 로 잇는다
        }
        if (rewrite) {
            _logs.tryEmit("$OOB_LOG_PREFIX PHONE_INFO 재Write 감지 (주소 재발급 등) — 재전달")
            deliver(value) // 모드 1 Notify 대응물 — OOB_DONE 재발행은 없다 (§3-1)
        }
    }

    /** payload 를 파싱해 흘린다. INVALID 면 ERR(OOB_PARSE) + raw hex 보존 (§7-13). */
    private fun deliver(data: ByteArray): OobParseResult {
        val result = parseOobInfo(data)
        if (result.kind == OobParseKind.OK) {
            _logs.tryEmit("$OOB_LOG_PREFIX OOB_INFO 수신(PHONE_INFO): ${result.rawHex}")
        } else {
            _logs.tryEmit("$OOB_LOG_PREFIX 파싱 실패: ${result.error} (raw: ${result.rawHex})")
        }
        _oobInfo.tryEmit(result)
        if (result.kind != OobParseKind.OK) emitState(SessionState.ERR, REASON_OOB_PARSE)
        return result
    }

    private fun respond(device: BluetoothDevice, requestId: Int, status: Int, value: ByteArray) {
        try {
            synchronized(lock) { gattServer }?.sendResponse(device, requestId, status, 0, value)
        } catch (_: SecurityException) {
            // 권한 회수 등 (P8)
        }
    }

    private fun deviceName(device: BluetoothDevice): String = try {
        device.name ?: ADV_LOCAL_NAME
    } catch (_: SecurityException) {
        ADV_LOCAL_NAME
    }

    private fun emitState(state: SessionState, reason: String?) {
        val raw = "STATE:${state.name}" + if (reason != null) ",REASON:$reason" else ""
        _logs.tryEmit(raw)
        _events.tryEmit(DeviceEvent(state = state, reason = reason, raw = raw, ts = now()))
    }
}
