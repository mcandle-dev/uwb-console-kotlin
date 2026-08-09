# 006 — Tasks (런타임 설정)

plan.md 의 설계 결정(D1~D5)을 태스크로 쪼갠 것. 위에서부터 순서대로 수행한다.

## Phase 1: 설정 모델
- [maker-ready] T101 `AppSettings(simulateUwb, simulateBle)` + 조합 라벨 + `fromBuildConfig()` (D1/D4)
- [maker-ready] T102 `SettingsStore` — SharedPreferences load/save, 최초 실행은 플레이버 기본값
- [maker-ready] T103 `AppSettingsTest` — 4조합 라벨/`isFullSimulation` JVM 테스트

## Phase 2: 팩토리
- [maker-ready] T201 `ble/BleChannelFactory.kt` — `createBleOobChannel(context, useSimulator)` (D2)
- [maker-ready] T202 `device/DeviceFactory.ensureUsbPermission(context, port)` — 연결 전 USB 권한 확보 (D5)

## Phase 3: 런타임 교체
- [maker-ready] T301 ViewModel 이 device/ble 를 `StateFlow` 로 보유, 수집은 `flatMapLatest` (D3)
- [maker-ready] T302 `applySettings()` — 해제 → close → 세션 리셋 → 교체 → 영속화 순서 (P7)
- [maker-ready] T303 `connect()` 가 `portProvider`+권한 경유로 동작 (실물 거부 시 로그만 — P8)
- [ ] T304 ViewModel 교체 테스트 — fake device 2개로 구독이 새 인스턴스로 옮겨가는지 확인

## Phase 4: 화면
- [maker-ready] T401 `SettingsDialog` — 계층별 토글 + 조합 요약 + 저장/취소
- [maker-ready] T402 TopBar 2단 구성 + `⚙ 설정` 진입 + 상태 칩 조합 라벨 (design.md §3.2)
- [maker-ready] T403 `MainActivity` — 팩토리 주입, USB 재연결기 재바인딩, BLE 권한 요청 (D5)

## Phase 5: 검증
- [maker-ready] T501 `ui/` 내 `android.hardware.usb`·`android.bluetooth`·usbserial import 0건 grep (P1)
- [maker-ready] T502 `gradlew testSimDebugUnitTest` 전체 green
- [needs-device] T503 설정 4조합 실기기 확인 — 전환 후 재시작 없이 [연결] 동작, 앱 재실행 시 선택 유지
- [needs-device] T504 UWB=실물/OOB=시뮬 조합에서 보드 스트리밍 + 시뮬 OOB 타임라인 동시 동작 확인

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 T101/T102: AppSettings + SettingsStore 신규. 플레이버는 기본값 공급원으로만 사용 (constitution P6-b 개정 반영)
- 2026-08-08 T201: BleChannelFactory — SimulatorBleOobChannel/AndroidBleOobChannel 선택을 ble/ 안에서 캡슐화
- 2026-08-08 T202: ensureUsbPermission — 002 T304 의 UsbPermission.request() 가 호출부 없이 방치돼 있던 결함 수정 (실기기에서 "USB 권한 없음" 로그만 뜨고 다이얼로그 미표시)
- 2026-08-08 T301/T302/T303: ConsoleViewModel — device/ble StateFlow + flatMapLatest 재구독, applySettings 교체 순서 확정, connect() 권한 경유
- 2026-08-08 T401/T402/T403: SettingsDialog + TopBar 2단 + MainActivity 배선. 컴파일 검증만, 실기기 확인 [needs-device]
- 2026-08-08 T501: ui/ 내 usb/bluetooth import 0건 유지 확인 (grep)
- 2026-08-08 미완: T103/T304/T502 테스트 미작성 — 다음 maker 세션에서 선행할 것
- 2026-08-09 T103/T502: AppSettingsTest 4건 green (4조합 라벨·전체시뮬 판정·전송방식 기본값/동등성), 전체 스위트 142건 green. T304(ViewModel 교체 테스트)는 여전히 미작성
