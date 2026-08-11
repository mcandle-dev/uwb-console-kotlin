# 008 — BLE 3모드 (Scanner / Beacon / Advertise)

작성일 2026-08-11. **Phase 2 의 본체.** constitution **P11-a/P11-b 개정 + P18 신설**을 수반한다.
사양서 **v0.3** (`docs/oob/BLE_OOB_인터페이스_사양서.md` — 이 리포가 마스터) 개정이 선행됐다.

## 목적

콘솔의 BLE OOB 교환 경로를 1가지(GATT central)에서 **3모드 런타임 선택**으로 확장한다:

| 콘솔 모드 | 짝(폰 모드) | 방향 | 내용 |
|---|---|---|---|
| **SCANNER** (현행 v1) | ADVERTISE-GATT | 폰→콘솔 | 스캔→GATT 연결→Read/Notify |
| **BEACON** (관찰) | BEACON | 폰→콘솔 | 폰 광고의 Service Data 를 관찰만 — **연결 없음** |
| **ADVERTISE** (송출) | SCANNER | **콘솔→폰** | 콘솔이 보드 MAC·Session ID 를 광고로 송출 (+ 폰 BEACON 관찰 병행) |

UWB 역할은 모든 모드에서 불변 (보드=controller, 폰=controlee). **`device/`·`parser/` 는 0줄 변경** (P5).

## 왜 필요한가

1. GATT 왕복(스캔+연결+read ≈ 수백 ms~수 초)이 커넥션리스에선 광고 수신 즉시로 준다.
2. 매장형 시나리오(콘솔이 고정 설치되어 접근하는 폰에게 세션 정보를 알림)는 방향이
   역전된 ADVERTISE 가 자연스럽다 — 이것이 Phase 2 의 목표 시나리오다 (2026-08-11 사용자 확정).
3. P5/P16 이 Phase 1 내내 이 확장을 위해 `BleOobChannel` 경계를 지켜 왔다 — 그 회수.

## 범위

### 포함
- **v1/v2 동시 설치** (2026-08-11 사용자 요청): v2 의 `applicationId` 를
  `com.mcandle.uwbconsole.v2` 로 분리 — v1 APK(태그 `v1.0_controller_scanner` 빌드)와
  한 폰에 공존. 런처 이름도 "UWB Console 2" 로 구분. namespace·코드 패키지는 무변경
- 사양서 v0.3 의 모드 2·3 콘솔 측 구현 (`ble/` 안에서만)
- `AppSettings` 에 `BleMode { SCANNER, BEACON, ADVERTISE }` + 영속화 + 설정 UI 선택
- 시뮬레이터가 3모드 전부 재현 (하네스 — 폰 없이 검증)
- Manifest `BLUETOOTH_ADVERTISE` 권한 + 런타임 요청
- 광고 payload 는 기존 `buildOobInfo()`/`parseOobInfo()` 7B 재사용 — **`OobParser.kt` 무변경 목표**

### 제외
- 폰 쪽 구현 → **별도 리포·별도 세션** (`D:\dev\uwb_controlee_app`, handoff 문서로 인계)
- multicast 자동 구성 (여러 폰 동시 — 후속 spec)
- 광고 payload 필드 추가 (31B 예산 소진 — 사양서 개정이 선행돼야 함)
- 보안 (평문 유지 — bring-up 도구)

## 계약 표 (사양서 v0.3 §5 요약 — 진실원천은 사양서)

| 항목 | 값 |
|---|---|
| 광고 배치 | **Service Data (128-bit UUID)** — Flags 3B + 25B = 28B ≤ 31B |
| 폰→콘솔 UUID | `5F1D0001-…` (기존 Service UUID 재사용) |
| 콘솔→폰 UUID | `5F1D0003-…` (신규 — 방향은 UUID 로 구분, payload 무변경) |
| payload | OOB_INFO v1 7B 그대로 (version + address 2B raw + sessionId u32 LE) |
| connectable | 모드 2·3 광고는 false |
| 타임라인 매핑 | BLE_CONN = 광고 수신 확정 시점 (연결이 없으므로 의미 재매핑, §6-1) |

## 수용 기준

1. 설정에서 BLE 모드를 BEACON 으로 바꾸면 **재시작 없이** 다음 OOB 시작이 관찰 경로로 간다 (006 과 동일 UX).
2. 전체 시뮬에서 3모드 각각 타임라인이 BLE_ADV→BLE_CONN→OOB_DONE→(RANGING) 으로 진행된다.
3. BEACON 모드: 광고를 못 받으면 타임라인이 BLE_ADV 에서 멈추고 "광고 없음 + 모드 짝 확인" 안내가 남는다 (조용한 실패 금지, 사양서 §7-11).
4. ADVERTISE 모드: 송출 중 폰 BEACON 광고를 수신하면 DST_MAC 이 자동 반영된다. 미수신이면 수동 입력 폴백 안내 (사양서 §7-14).
5. SCANNER 모드(기본값)는 v1 과 바이트·동작 동일 — 기존 테스트 전부 green (회귀 없음).
6. `ConsoleViewModel.kt`·`ui/*` git diff 가 설정 UI 제외 **비어 있다** (P5 검증 — dev_guide 5.1).
7. `ui/` 에 `android.bluetooth` import 0건 유지 (P1).
8. `gradlew testSimDebugUnitTest` 통과.
9. [needs-device] 실물 폰과 모드 2·3 E2E — 사양서 §8 검수 10~14.

## 미해결 (구현 전 사람 확정 필요)

- **사양서 §2-1 미결**: ADVERTISE 모드의 "송출+관찰 병행" 안 vs "폰 주소 수동 입력" 단순안.
  초안은 병행안 — 폰 쪽 handoff 도 병행안 기준으로 작성됨. 뒤집히면 사양서 버전 업 + 양 리포 갱신.
- 시뮬레이터에서 모드 짝 불일치 시나리오(§7-11)를 failMode 로 노출할지.
