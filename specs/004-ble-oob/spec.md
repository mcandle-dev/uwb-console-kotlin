# 004 — BLE OOB (BleOobChannel)

## 목적
`BleOobChannel` 인터페이스(constitution P5)와 그 Phase 1 구현체를 이관한다. 이 앱은
USB-OTG로 DWM3001CDK에 연결된 **Controller** 역할이며, BLE OOB에서는 원본 `_reference`의
PC와 동일하게 **central**(스캔+연결) 역할을 맡는다. 상대는 `_reference_controlee/`
(별도 Controlee 폰 앱, GATT **peripheral**/광고)이다.

## 원본 참조 (진실의 원천 — 재서술하지 않음)
- `_reference/ble_oob.py` — `BleOobClient`(ABC 계약), `SimulatorOobClient`(하네스),
  `BleakOobClient`(실물 central, bleak 기반 — Android BLE API로 재설계 필요)
- `_reference/oob_parser.py` + `_reference/oob_params.py` — 페이로드 파싱/빌드 순수 함수 +
  바이트 계약 상수 (001과 동일한 "순수 함수 + 단위테스트" 원칙 적용 대상)
- `_reference_controlee/CLAUDE.md` — **폰(Controlee) 쪽 확정 사항의 진실원천**.
  세션 파라미터·UWB 세션 계약이 이 문서와 바이트 단위로 일치해야 한다.

## 바이트 계약 (양쪽 리포와 반드시 일치 — 임의 변경 금지, constitution P11)

| 항목 | 값 |
|---|---|
| Service UUID | `5f1d0001-9a8b-4c7d-b2e3-6f4a5d8c9b0a` |
| OOB_INFO Characteristic UUID | `5f1d0002-9a8b-4c7d-b2e3-6f4a5d8c9b0a` (Read + Notify, Write 없음) |
| 광고 Local Name | `UWB-OOB` |
| 페이로드 최소 길이 | 7B (초과분은 무시 — 전방 호환) |
| Offset 0 (1B) | `protocol_version`, v1 = `0x01` |
| Offset 1 (2B) | `uwb_address` — **표시 순서 그대로, 반전 금지** ("5F:DD" → `5F DD`) |
| Offset 3 (4B) | `session_id` — **little-endian** uint32 (42 = `2A 00 00 00`) |
| 스캔 타임아웃 | 10.0s |
| GATT 연결 타임아웃 | 10.0s → 초과 시 `ERR,REASON:BLE_CONN_FAIL` |

버전이 `0x01`보다 크면 앞 7B는 v1 규칙으로 파싱을 **시도**하고 "버전 불일치" 경고만
표시한다 (하드 실패 금지 — 원본과 동일).

## Kotlin 매핑

| 원본 | Kotlin |
|---|---|
| `BleOobClient`(ABC) + 콜백 5종 프로퍼티 | `interface BleOobChannel` — `scan()/connect(peripheral)/readOob()/disconnect()/isConnected()/close()`, 콜백 대신 Flow: `scanResults: SharedFlow<List<OobPeripheral>>`, `oobInfo: SharedFlow<OobParseResult>`, `events: SharedFlow<DeviceEvent>`(002와 동일 타입 재사용), `disconnects: SharedFlow<String>`, `logs: SharedFlow<String>` (P2) |
| `OobPeripheral`(device_id, name, rssi, ts) | `data class OobPeripheral(deviceId: String, name: String, rssi: Int, ts: Long)` |
| `parse_oob_info(data: bytes) -> OobParseResult` / `build_oob_info(...)` | `parseOobInfo(data: ByteArray): OobParseResult` / `buildOobInfo(address, sessionId, version): ByteArray` — **순수 함수**, `ble/` 패키지 (001의 `parser/`와 동일 원칙: android.* 의존 0, JVM 테스트로 완결) |
| `SimulatorOobClient`(하네스, addresses/session_id/fail_mode/delay_s) | `SimulatorBleOobChannel` — 동일 파라미터, `REASON_BLE_CONN_FAIL`/`REASON_OOB_PARSE` fail 모드, `simulateAddressChange()` 포함. **Phase 1 최우선 구현체** (P6) |
| `BleakOobClient`(bleak, asyncio 전용 스레드) | `AndroidBleOobChannel` — `BluetoothLeScanner`(Service UUID 필터) + `BluetoothGatt`. bleak의 "전용 asyncio 루프" 대응 없음 — Android BLE 콜백은 이미 별도 Binder 스레드에서 오므로, 콜백에서 Flow로 emit만 하고 UI 스레드 접근 금지(P2와 동일 원칙 재확인) |
| `close()` 시 loop/thread join(3.0s) | `disconnect()` 호출 후 `BluetoothGatt.close()`, 코루틴은 `Job.cancelAndJoin()`(P7) |
| UI 코드에 `import bleak` 절대 금지 | UI 코드에 `android.bluetooth.*` 직접 import 금지 (P1) |

**P5 인터페이스 경계**: `BleOobChannel`은 Phase 2(Beacon/Advertise 모드로 역할 전환)·
Phase 3(제조사 JNI SDK)에서 구현체만 교체된다. 이번 feature에서 인터페이스 시그니처를
확정하되, Phase 2/3 구현체는 만들지 않는다(P16).

## 수용 기준
- [ ] `parseOobInfo`/`buildOobInfo` 단위테스트: 정상 7B, 8B 이상(전방호환), 7B 미만(invalid),
      버전 불일치(경고, 파싱은 성공), 주소 반전 금지 검증(원본 함정 재현 방지)
- [ ] `SimulatorBleOobChannel`로 스캔→연결→OOB_DONE 전체 흐름이 보드·폰 없이 검증됨
- [ ] `fail_mode=BLE_CONN_FAIL`/`OOB_PARSE` 재현 시 각각 올바른 `ERR` 이벤트 발생
- [ ] `ble/` 패키지 밖(UI)에 `android.bluetooth.*` import 0건 (P1)
- [ ] BLE 연결 해제가 UWB 세션(002)에 영향 주지 않음 — 인터페이스 상 독립적으로 설계됨을
      코드 리뷰로 확인 (원본 "BLE 끊김은 UWB 세션과 무관" 원칙)
- [ ] `_reference_controlee/` 앱을 상대로 실제 스캔→연결→OOB_INFO 수신 확인
      `[needs-device]` (acceptance-map #8, 사람 확인)

## 비범위
- Beacon/Advertise 모드 구현체 (Phase 2)
- 제조사 JNI SDK 구현체 (Phase 3)
- UWB 레인징 세션 자체 (002/005 소관 — 이 feature는 OOB 정보 교환까지만)
