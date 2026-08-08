# 006 — 구현 계획 (plan)

spec.md 의 "무엇/왜" 를 **어떻게** 만들지 정한다. tasks.md 는 이 계획을 태스크로 쪼갠 것이다.

## 설계 결정

### D1. 설정 모델은 앱 루트 패키지에 둔다
`AppSettings` 는 UWB(device)와 BLE(ble) 양쪽에 걸치는 횡단 관심사다.
`device/` 에 두면 `ble/` 가 `device/` 를 참조하게 되어 계층이 꼬인다.
→ `com.mcandle.uwbconsole.AppSettings` (MainActivity 와 같은 루트).
새 패키지를 만들지 않는다 (P17 — 패키지는 parser/device/ble/ui 4개 유지).

### D2. 구현체 선택은 팩토리 2개로 좁힌다
- `device/DeviceFactory.kt` → `createRadarDevice(context, useSimulator)`
- `ble/BleChannelFactory.kt` → `createBleOobChannel(context, useSimulator)` (신규)

UI 는 팩토리 함수 시그니처(Boolean)만 보고, 어떤 구현체인지 타입으로 알지 못한다 (P1).

### D3. 런타임 교체는 ViewModel 이 Flow 로 감싼다
ViewModel 이 `MutableStateFlow<RadarDevice>` / `MutableStateFlow<BleOobChannel>` 를 들고,
수집 코루틴은 `flatMapLatest` 로 구독한다. 설정이 바뀌면 값만 교체하면
**기존 구독이 자동으로 끊기고 새 구현체에 다시 붙는다** — 수집 코루틴을 다시 만들 필요가 없다.

교체 순서 (P7 — 좀비 금지):
```
disconnect(기존 device) → close(기존 ble) → 세션 상태 리셋 → 새 인스턴스 대입 → 영속화
```

대안으로 "설정 변경 시 ViewModel 자체를 재생성" 을 검토했으나, 로그 패널 내용이 날아가고
Activity 재생성 경로와 얽혀 폐기했다.

### D4. 플레이버는 남긴다
`sim`/`hw` 플레이버와 `BuildConfig.USE_SIMULATOR` 는 **기본값 공급원**으로 유지한다.
CI·신규 설치에서 "시뮬 우선" 하네스 규칙이 그대로 지켜진다.

### D5. 권한은 "실물을 고른 시점" 과 "연결 시점" 두 곳에서 확보
- BLE 실물 선택 → `BLUETOOTH_SCAN/CONNECT` 런타임 권한 요청 (MainActivity)
- UWB 실물 연결 → `ensureUsbPermission(port)` 로 USB 권한 확보 후 connect
  (device 계층 헬퍼 — UI 는 `UsbDevice` 타입을 보지 않는다)

## 영향 범위

| 파일 | 변경 |
|---|---|
| `AppSettings.kt` | 신규 — 모델 + `SettingsStore`(SharedPreferences) |
| `ble/BleChannelFactory.kt` | 신규 |
| `ui/SettingsDialog.kt` | 신규 — 토글 2개 + 조합 요약 |
| `ui/ConsoleViewModel.kt` | 디바이스/채널 Flow 화, `applySettings`, `connect()` 권한 경유 |
| `ui/ConsoleScreen.kt` | TopBar 2단화(설정 진입), 상태 칩 라벨, `ConsoleUiState.settings` |
| `MainActivity.kt` | 팩토리 주입, 재연결기 재바인딩, BLE 권한 요청 |
| `device/DeviceFactory.kt` | `ensureUsbPermission` 추가 |

## 검증 전략

- JVM 테스트: `AppSettings` 조합 라벨/기본값, ViewModel 설정 교체 시 구독 전환
  (fake `RadarDevice`/`BleOobChannel` 사용 — 안드로이드 의존 없음)
- `SettingsStore` 는 SharedPreferences 의존이라 JVM 단위테스트 대상에서 제외,
  실기기 확인 `[needs-device]`
- grep 게이트: `ui/` 내 usb/bluetooth import 0건 유지

## 리스크

- **R1.** 교체 중 사용자가 [연결]을 누르면 옛 디바이스에 붙을 수 있다 → `applySettings` 를
  단일 코루틴에서 순차 처리하고, 교체 완료 후 `publish()` 로 스냅샷을 갱신한다.
- **R2.** 혼합 모드에서 타임라인 이벤트가 두 소스(radar/ble)에서 온다 → 마지막 수신
  이벤트를 그대로 반영하는 기존 규칙(design.md §3.1)을 유지하고, 보간하지 않는다.
