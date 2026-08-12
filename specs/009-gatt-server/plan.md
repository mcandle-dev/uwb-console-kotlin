# 009 — 구현 계획 (plan)

spec.md 의 모드 4 (콘솔 GATT-SERVER)를 **어떻게** 만들지 정한다.

## 설계 결정

### D1. 인터페이스 유지 + 구현체 흡수 — 008 D1(A) 의 재적용

`BleOobChannel` 3단계(scan→connect→readOob)를 서버 역할에 재매핑한다:

- `scan()` = **GATT 서버 기동 + connectable 광고 시작** → BLE_ADV emit.
  scanResults 에는 "대기 중" 을 나타내는 자기 자신 1건을 흘리지 않고, **폰이 연결해 오면**
  그 기기를 1건짜리 목록으로 emit (UI 목록이 "연결해 온 폰" 표시로 자연 전용된다)
- `connect(p)` = 실제 동작 없음 — 연결은 폰이 걸어온다. 이미 연결돼 있으면 즉시 BLE_CONN
  재emit (008 의 의미 재매핑과 동형, §6-1)
- `readOob()` = 마지막 수신 PHONE_INFO payload 를 `oobInfo` 로 재방출
- 폰 연결 수신 시점에 BLE_CONN, PHONE_INFO Write 수신·검증 통과 시점에 OOB_DONE 을
  **자발 emit** (008 BEACON 관찰과 동일하게 구현체가 능동적으로 흘린다)

버린 대안: 서버 전용 인터페이스 신설 — ViewModel 이 역할을 알게 됨 = P1/P5 위반 (008 D1-C 와 동일 사유).
→ **ViewModel·UI 0줄 변경** 이 성공 판정 기준 (spec 수용기준 5).

### D2. 신규 클래스 `GattServerBleOobChannel` — Beacon 채널과 분리

`ble/GattServerBleOobChannel.kt` 신설. `BeaconBleOobChannel` 에 흡수하지 않는 이유:
공통이 거의 없다 — Beacon 은 scanner/advertiser(커넥션리스), 이쪽은 `BluetoothGattServer`
+ connectable 광고 + 연결 수명 관리. 모드 파라미터로 합치면 분기 지옥이 된다 (008 D2 의
"공통이 압도적일 때만 1클래스" 기준을 역방향으로 적용).

```kotlin
class GattServerBleOobChannel(
    context: Context,
    private val boardInfoPayload: ByteArray, // buildOobInfo(보드 MAC, sessionId) — 팩토리 주입
) : BleOobChannel
```

### D3. BOARD_INFO payload 는 팩토리에서 조립해 주입 (008 D3 승계)

`ble/` 는 `device/` 를 참조하지 않는다. 보드 MAC·Session ID 는 `BleChannelFactory` 파라미터
(기존 `OobAdvertiseInfo` 재사용)로 받아 `buildOobInfo()` 로 조립한다 — ADVERTISE 모드와
동일 경로라 신규 배관 없음.

### D4. 시뮬레이터: 모드 4 이벤트 순서 추가

`SimulatorBleOobChannel` 에 GATT_SERVER 분기 — scan() 후 (지연) 가짜 폰 연결 → BLE_CONN →
(지연) PHONE_INFO 수신 → oobInfo + OOB_DONE. 커넥션리스 분기(008 T103)와 같은 패턴.

### D5. 설정: `BleMode.GATT_SERVER` 추가 (008 D5 승계)

`AppSettings.BleMode` 에 4번째 값. 영속화는 기존 name 문자열 방식 그대로 (unknown → 기본값
폴백이 이미 있으므로 v2→구버전 다운그레이드에도 안전).

### D6. 상수는 `OobParams.kt` 에만 (P11)

```kotlin
const val BOARD_INFO_CHAR_UUID = "5f1d0004-9a8b-4c7d-b2e3-6f4a5d8c9b0a"
const val PHONE_INFO_CHAR_UUID = "5f1d0005-9a8b-4c7d-b2e3-6f4a5d8c9b0a"
const val WRITE_TIMEOUT_MS = 30_000L // 연결 후 PHONE_INFO 미수신 → §7-16 수동 폴백 안내
```

WRITE_TIMEOUT 30s 근거: 콜드 웨이크는 폰 FGS 기동+연결+Read 를 포함해 수 초~수십 초가
걸릴 수 있다 — 스캔류 10s 보다 길게 잡고, 초과해도 오류가 아니라 안내+폴백 (§7-16).

## 영향 파일

| 파일 | 변경 |
|---|---|
| `ble/OobParams.kt` | 특성 UUID 2종 + WRITE_TIMEOUT_MS (D6) |
| `AppSettings.kt` | `BleMode.GATT_SERVER` (D5) |
| `ble/GattServerBleOobChannel.kt` | **신규** (D1·D2) |
| `ble/SimulatorBleOobChannel.kt` | GATT_SERVER 분기 (D4) |
| `ble/BleChannelFactory.kt` | 모드 분기 1줄 + payload 조립 (D3) |
| `ui/SettingsDialog.kt` | 모드 선택지 1건 추가 (ui/ 변경은 이 파일만 — 008 T301 동형) |
| `docs/user_guide/`·README | "OOB 교환 방식" 절에 모드 4 (사용자 언어) |

`device/`·`parser/`·ViewModel diff 0줄이 목표 (D1).

## 검증 전략

1. JVM: 시뮬레이터 모드 4 이벤트 순서·payload 테스트 + AppSettings 영속화 1건.
   기존 테스트 무수정 green (회귀 게이트)
2. grep 게이트: `ui/` bluetooth import 0건, `ble/`→`device.` import 0건 (008 T302 동형)
3. 실물: nRF Connect 로 광고 구성(21B·connectable)·BOARD_INFO Read·PHONE_INFO Write
   확인 → 이후 폰 앱과 합동 E2E `[needs-device]`

## 리스크

1. **BluetoothGattServer + 광고 동시 동작 칩셋 제약** (§9-5) — 실패 시 로그 + 수동 폴백
   안내로 종결, 관찰·UWB 무영향 (008 T202 의 송출 실패 처리와 동형)
2. **WoR 라 폰에 오류 통보 불가** (§7-18) — 검증 실패는 로그만, 기존 유효 값 유지.
   폰 쪽도 응답 대기 로직 금지 (회신 handoff 에 명시)
3. **연결 수명 관리** — 끊김 시 광고 재개(§7-17)를 놓치면 재발견 불가. 시뮬레이터
   테스트로 순서를 고정하고 실기기 검수 18 로 확인
