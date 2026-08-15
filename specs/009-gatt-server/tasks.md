# 009 — 태스크 (tasks)

plan.md 의 결정(D1~D6)을 실행 순서로 쪼갠 것. 상태는 maker 가 `[maker-ready]` 까지만.

## Phase 0 — 계약 확정

- [x] T001 사양서 **v0.4 → v0.5 개정** — 모드 4 신설(§2 표·§3-1·§5-4·§6 시퀀스·§6-1·§7-16~18·
      §8 검수 15~18), §10 iOS 적합성 신설, §2-2 콜드 웨이크 트리거 서술 갱신. UUID·Write 타입·
      대체 관계 확정 (2026-08-12)
- [x] T002 폰 리포 사본 배치 + 회신 handoff 전달 —
      `D:\dev\uwb_controlee_app\docs\oob\…사양서.md` (v0.5) +
      `docs\handoff\HANDOFF_모드4_v05_확정_회신.md` (§5 회신 4항목). 폰 spec 002 T001 해제
- [x] T003 양 리포 커밋 완료 (사람 지시, 2026-08-12) — 콘솔 `f6598d7` / 폰 `a3c0d17`
      (feature/001-ble-3mode). 회신 handoff §4 에 SHA 기입 완료

## Phase 1 — 상수·모델·시뮬레이터 (JVM 검증 구간)

- [maker-ready] T101 `OobParams.kt` — `BOARD_INFO_CHAR_UUID`·`PHONE_INFO_CHAR_UUID`·`WRITE_TIMEOUT_MS` (D6)
- [maker-ready] T102 `AppSettings.kt` — `BleMode.GATT_SERVER` + 영속화 (D5)
- [maker-ready] T103 `SimulatorBleOobChannel` — GATT_SERVER 분기: scan()=BLE_ADV 즉시 점등 →
      (지연) 폰 연결→Write 체인 → 발견 발행 → connect/readOob 즉시 처리 ((A) 규칙).
      `simulatePeerDisconnect()` 로 §7-17 끊김·광고 재개 재현 (D4)
- [maker-ready] T104 JVM 테스트 — 시뮬 모드 4 4건(흐름·파싱실패·끊김재개·재Write) +
      AppSettings 1건. 152/152 green, 기존 테스트 무수정

## Phase 2 — 실물 구현체

- [maker-ready] T201 `GattServerBleOobChannel` 신설 — GATT 서버(BOARD_INFO Read 제공 /
      PHONE_INFO Write 수신·파싱, WoR + With Response 수용) + connectable 광고(UUID 목록,
      BALANCED/무제한, 이름 스캔 응답). Write 수신=발견 발행→connect(BLE_CONN)→readOob
      (OOB_DONE) 재매핑, WRITE_TIMEOUT 30s→§7-16 안내+수동 폴백, 폰 끊김→광고 재개(§7-17,
      연결 중에는 광고 중지 — 1연결 가정 §9-5), 검증 실패→로그+ERR 만(§7-18), 재Write→재전달.
      실기기 확인 필요 항목은 T401 로 (D1·D2)
- [maker-ready] T202 `BleChannelFactory` GATT_SERVER 분기 + `buildOobInfo` 로 BOARD_INFO payload
      조립 (D3) + MainActivity: GATT_SERVER 선택 시 BLUETOOTH_ADVERTISE 런타임 요청

## Phase 3 — 설정 UI·문서

- [maker-ready] T301 `SettingsDialog` — "자동 연결 대기" 선택지 (ui/ 변경은 이 파일만).
      design.md §3.2 에 OOB 교환 방식 라디오 명세 추가 (008 누락분 포함)
- [maker-ready] T302 grep 게이트 — `ui/` bluetooth import 0건 ✓, `ble/`→`device.` 0건 ✓,
      `device/`·`parser/`·ConsoleViewModel diff 0줄 ✓ (008 브랜치 대비)
- [maker-ready] T303 user_guide screen-guide 표에 모드 4 행 + 30초 안내 문구, README 4모드
      표 갱신(v0.5·정체성=송출자), CHANGELOG 8-15 추가 절
- [maker-ready] T304 `gradlew testSimDebugUnitTest` **152/152 green** (기존 147 + 신규 5)

## Phase 4 — 실기기 (사람)

- [maker-ready] T401 nRF Connect 실측 — 통과 보고 (2026-08-15 사용자): `5F1D0003` 이
      **Service UUID 목록**으로 표시(§5-4 계약 일치), connectable·Service Data 없음·
      BOARD_INFO Read·PHONE_INFO Write 반영까지 "전체 정상" 확인 (검수 16 + 검수 15 전반).
      `[pass]` 판정은 checker 몫
- [ ] T402 `[needs-device]` 폰 앱(spec 002 완성 후) 합동 E2E — 콜드 웨이크 → 자동 레인징
      (검수 15·17) + 끊김 후 재발견 (검수 18)
- [ ] T403 `[human]` 완성 시 짝 태그 + 폰 리포 submodule pin bump (repo_guide §6 원자 규칙)

## 기록

- 2026-08-12 T001·T002: 사양서 v0.5 개정 + 폰 리포 사본·회신 handoff 배치 완료.
  확정값 — Service `5F1D0003` 재사용, BOARD_INFO `5F1D0004`(Read), PHONE_INFO `5F1D0005`
  (Write Without Response), 콘솔 광고 21B connectable, 모드 3 과 **대체 관계**(동시 운용 안 함)
- 2026-08-15 T101~T304 [maker-ready] (`feat/009-gatt-server`) — 모드 4 콘솔 측 전체 구현.
  신설: `GattServerBleOobChannel`. 변경: OobParams(+3 상수)·AppSettings(+GATT_SERVER)·
  시뮬레이터(+모드 4 분기·simulatePeerDisconnect)·팩토리·MainActivity(권한)·SettingsDialog
  ("자동 연결 대기"). ViewModel·device/·parser/ 0줄 (D1 성공 판정 충족). 152/152 green.
  설계 이탈 없음. 잔여: T401(nRF 실측)·T402(폰 spec 002 완성 후 합동 E2E) [needs-device]
- 2026-08-15 T401 통과 보고 (사용자 nRF 실측) — 광고가 UUID 목록·connectable 로 보이고
  Read/Write 교환까지 정상. 콘솔 쪽 모드 4 는 사실상 검증 완료, 잔여는 T402 합동 E2E
  (폰 spec 002 구현 대기) + T403 태그·pin bump
