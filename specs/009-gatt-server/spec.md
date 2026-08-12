# 009 — 모드 4: 콘솔 GATT-SERVER (peripheral, iOS 대응)

작성 2026-08-12. 근거: 사양서 **v0.5** (§0·§3-1·§5-4·§6·§10), 폰 리포 handoff
(`docs/handoff/HANDOFF_모드4_사양서개정_요청.md`), G0 확정 (Android+iOS 모두 지원, iOS-first).

## 무엇을 — 콘솔의 4번째 BLE 모드

콘솔이 **peripheral** 이 된다: connectable 광고(`5F1D0003` 128-bit UUID 목록, 21B) +
GATT 서버(BOARD_INFO `5F1D0004` Read / PHONE_INFO `5F1D0005` Write Without Response).
폰(Android/iOS)이 central 로 스캔·연결해 보드 MAC·SID 를 **Read** 하고 자기 UWB 주소를
**Write** 한다. Write 수신·검증 통과 = OOB_DONE → DST_MAC 확보 → 레인징 시작.

## 왜

- iOS 는 광고 송출(Service Data)·백그라운드 광고가 불가 → 모드 1~3 전부 iOS 불성립.
  폰이 아무것도 송출하지 않는 모드 4 만 크로스 플랫폼 자동 경로가 된다 (사양서 §10).
- 폰 콜드 웨이크(폰 spec 002)의 트리거가 이 광고다 — UUID 목록 AD 가 있어야
  iOS/Android 백그라운드 필터가 매치된다.

## 조합/계약 (사양서 v0.5 요약 — 진실원천은 사양서)

| 항목 | 값 |
|---|---|
| 짝 | 콘솔 **GATT-SERVER** ↔ 폰 **GATT-CLIENT** (§2 표 4행) |
| 광고 | Flags 3B + Complete 128-bit UUID 목록 18B = 21B, connectable=true, BALANCED/무제한, 이름은 스캔 응답, Service Data 없음 (§5-4) |
| GATT | Service `5F1D0003` / BOARD_INFO `5F1D0004` Read / PHONE_INFO `5F1D0005` **WoR** (§3-1) |
| payload | v1 7B 무변경 — BOARD_INFO=`uwb_address`:보드 MAC, PHONE_INFO=`uwb_address`:폰 주소 (§4) |
| 타임라인 | BLE_ADV=광고 시작 / BLE_CONN=폰 연결 수신 / OOB_DONE=Write 수신·검증 통과 (§6-1) |
| 모드 3 관계 | **대체** — 동시 운용 안 함 (§5-4) |
| 예외 | Write 미수신 타임아웃→수동 DST_MAC 폴백(§7-16), 끊김→광고 재개(§7-17), 검증 실패→로그만(§7-18) |

## 범위

### 포함
- `BleMode.GATT_SERVER` 신설 + 설정 UI 선택지
- `GattServerBleOobChannel` — connectable 광고 + `BluetoothGattServer`, 기존
  `BleOobChannel` 인터페이스 뒤에서 동작 (P5 — ViewModel·UI 0줄 목표)
- `SimulatorBleOobChannel` 모드 4 이벤트 순서 + JVM 테스트
- `OobParams.kt` 특성 UUID 상수 (사양서 §3-1 확정값)

### 제외
- 폰 쪽 구현 (폰 리포 spec 002 몫 — v0.5 회신으로 T001 해제됨)
- 다중 폰 동시 연결 (1 연결 가정 — §9-5, multicast 후속 spec)
- 모드 1~3 변경 (무변경 존치 — 회귀 0 이 수용 기준)
- iOS 앱 (별도 리포 후속)

## 수용 기준

1. 시뮬레이터: GATT_SERVER 모드에서 BLE_ADV → BLE_CONN → OOB_DONE 순서로 이벤트가 나오고
   `oobInfo` 에 폰 주소가 실린다 (JVM 테스트)
2. 실물: nRF Connect 에서 콘솔 광고가 21B(Flags+UUID 목록)·connectable 로 보이고,
   BOARD_INFO Read 값이 보드 MAC·SID 와 일치한다 `[needs-device]` (검수 16)
3. 실물: 폰(또는 nRF Connect Write)이 PHONE_INFO 를 Write 하면 콘솔에 폰 주소가 자동
   반영되고 레인징이 성립한다 `[needs-device]` (검수 15)
4. 연결 끊김 시 광고가 재개된다 `[needs-device]` (검수 18)
5. 모드 1~3 회귀 없음 — 기존 테스트 무수정 green, `ui/` bluetooth import 0건 (P1),
   `device/`·`parser/` diff 0줄
6. `gradlew testSimDebugUnitTest` green
