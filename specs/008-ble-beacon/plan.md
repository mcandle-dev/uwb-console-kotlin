# 008 — 구현 계획 (plan)

spec.md 의 "무엇/왜" 를 **어떻게** 만들지 정한다. tasks.md 는 이 계획을 태스크로 쪼갠 것이다.

## 설계 결정

### D1. 인터페이스는 유지하고 구현체가 흡수한다 — dev_guide 5.1 의 (A)

`BleOobChannel` 은 `scan()/connect()/readOob()` 3단계를 전제하지만 커넥션리스는 1단계다.
세 선택지 중 **(A) 기존 인터페이스 유지 + 내부 흡수**를 택한다:

- `scan()` = 광고 관찰 시작 (ADVERTISE 모드는 송출도 함께 시작)
- `connect(p)` = 실제 동작 없음 — 즉시 `BLE_CONN` emit (사양서 §6-1 의 의미 재매핑)
- `readOob()` = 마지막 수신 광고 payload 를 `oobInfo` 로 재방출

버린 대안: (B) `startObserve()` 기본 구현 추가 → ViewModel 에 분기 발생.
(C) 인터페이스 분리(`ScannerChannel`/`BeaconChannel`) → ViewModel 이 타입을 알게 됨 = **P1/P5 위반, 금지**.
(A) 의 근거: 인터페이스는 "무엇을"(OOB 정보를 다오)을 표현하지 "어떻게"(스캔→연결→읽기)를 표현하지 않는다.
→ **ViewModel·UI 0줄 변경**이 이 feature 의 성공 판정 기준이 된다 (spec 수용기준 6).

### D2. 커넥션리스 구현체는 1개 클래스, 모드는 생성자 파라미터

`ble/BeaconBleOobChannel.kt` 하나가 BEACON(관찰만)과 ADVERTISE(송출+관찰)를 담당한다.
두 모드의 공통이 압도적(observer 코루틴, Service Data 파싱, 캐시 필터)이고 차이는
"advertiser 를 켜는가" 뿐이다. 클래스 2개로 쪼개면 관찰 코드가 복제된다.

```kotlin
class BeaconBleOobChannel(
    context: Context,
    private val mode: BleMode,              // BEACON | ADVERTISE
    private val advertisePayload: ByteArray?, // ADVERTISE 일 때만 — buildOobInfo(보드MAC, sessionId)
) : BleOobChannel
```

### D3. ADVERTISE payload 는 팩토리에서 조립해 주입한다 (계층 유지)

`ble/` 는 `device/`(UciParams)를 참조하지 않는다 (BleOobChannel.kt 기존 규칙 승계).
보드 MAC·Session ID 는 **팩토리 함수의 파라미터**로 받는다:

```kotlin
// ble/BleChannelFactory.kt
fun createBleOobChannel(
    context: Context,
    settings: AppSettings,
    advertiseInfo: OobAdvertiseInfo? = null, // data class(address: String, sessionId: Long) — ble/ 소유
): BleOobChannel
```

호출자(MainActivity 의 팩토리 람다)가 `UciParams.DEFAULT_DEST_MAC`/`SESSION_ID` 로 조립한다.
루트/UI 계층이 UciParams 상수를 읽는 것은 P1 위반이 아니다 (금지 대상은 usb/bluetooth import).

### D4. 시뮬레이터는 기존 클래스 확장, 신규 클래스 없음

`SimulatorBleOobChannel(mode: BleMode = SCANNER)` 파라미터 추가.
- BEACON/ADVERTISE 모드: `scan()` 후 `scanDelay` 만에 BLE_ADV + **즉시 payload 흘림**
  (connect/readOob 는 (A) 규칙대로 no-op·재방출). 실물과 같은 이벤트 순서를 재현.
- 기존 기본값(SCANNER)은 동작 무변경 → 기존 테스트 green 유지 (P15).

### D5. 설정 모델 — `BleMode` 는 `AppSettings.kt` 에 추가

006 D1 과 같은 이유(횡단 관심사)로 루트 패키지. `UwbTransport` 와 같은 패턴:
enum + SharedPreferences 키 `ble_mode` + 기본값 `SCANNER` (검증된 v1 경로 보존 — 사양서 §2).
`simulateBle` 와 직교 — 시뮬에서도 3모드 각각 재현 가능해야 한다 (D4).

### D6. 상수는 `OobParams.kt` 에만 추가, `OobParser.kt` 는 무변경

```kotlin
// 콘솔→폰 방향 Service Data UUID (사양서 v0.3 §5-2)
const val ADV_INFO_UUID = "5f1d0003-9a8b-4c7d-b2e3-6f4a5d8c9b0a"
const val OBSERVE_TIMEOUT_MS = 10_000L  // 관찰 무수신 → "광고 없음 + 모드 짝 확인"
```
방향을 UUID 로 구분하므로 payload 7B·파서가 그대로다 — 이것이 v0.3 설계의 핵심 절약.

### D7. 권한 — ADVERTISE 선택 시점에 `BLUETOOTH_ADVERTISE` 요청

006 D5 패턴 승계: 실물 BLE + ADVERTISE 모드를 저장하는 시점에 MainActivity 가 요청.
Manifest 에 `BLUETOOTH_ADVERTISE` 추가 (`neverForLocation` 은 SCAN 에만 해당 — 기존 유지).

## 영향 범위 (dev_guide 5.1 변경범위 표의 실현)

| 파일 | 변경 |
|---|---|
| `ble/BeaconBleOobChannel.kt` | **신규** — D2 |
| `ble/BleChannelFactory.kt` | 수정 — 모드 분기 + `OobAdvertiseInfo` (D3) |
| `ble/OobParams.kt` | 수정 — `ADV_INFO_UUID` 등 (D6) |
| `ble/SimulatorBleOobChannel.kt` | 수정 — mode 파라미터 (D4) |
| `AppSettings.kt` | 수정 — `BleMode` enum + 영속화 (D5) |
| `ui/SettingsDialog.kt` | 수정 — BLE 모드 선택 (TransportChoice 패턴 재사용) |
| `MainActivity.kt` | 수정 — advertiseInfo 조립, ADVERTISE 권한 요청 (D3/D7) |
| `AndroidManifest.xml` | 수정 — `BLUETOOTH_ADVERTISE` |
| `ble/OobParser.kt` · `ble/BleOobChannel.kt` · `ui/ConsoleViewModel.kt` · `device/` · `parser/` | **0줄** (P5 — 수용기준 6·7) |

## 검증 전략

- JVM 테스트: `SimulatorBleOobChannel` 3모드 이벤트 순서, (A) 규칙(connect 즉시 BLE_CONN,
  readOob 재방출), `BleMode` 영속화 기본값, `OobAdvertiseInfo` → `buildOobInfo` 조립.
- 기존 004/006 테스트 무수정 green (P15 — 약화 금지).
- grep 게이트: `ui/` bluetooth import 0건, `ble/` 에서 `device.` import 0건 (D3).
- 실물 광고 송수신·31B 검증(nRF Connect)은 `[needs-device]`.

## 리스크

- **R1.** Android 스캔 캐시가 죽은 광고를 재보고 → `rssi`/`ts` 필터 (사양서 §7-12, `OobPeripheral` 필드 활용).
- **R2.** 일부 칩셋의 advertiser+scanner 동시 동작 제약 (모드 3) → 시작 실패를 이벤트로 노출하고
  수동 폴백 안내 (§7-14). UWB 는 무영향 (BLE 끊김 무관 원칙 승계).
- **R3.** 사양서 §2-1 미결(병행안)이 뒤집히면 D2 의 advertisePayload 경로가 빠진다 —
  구현 순서를 BEACON 먼저, ADVERTISE 나중으로 배치해 손실을 최소화한다 (tasks 순서 근거).
- **R4.** 폰 쪽(별도 세션) 구현과의 드리프트 → 사양서 v0.3 이 유일 계약, 완성 시
  pin bump + 짝 태그 (`docs/repo_guide.md` §6).
