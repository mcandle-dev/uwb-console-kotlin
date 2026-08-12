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

- [ ] T101 `OobParams.kt` — `BOARD_INFO_CHAR_UUID`·`PHONE_INFO_CHAR_UUID`·`WRITE_TIMEOUT_MS` (D6)
- [ ] T102 `AppSettings.kt` — `BleMode.GATT_SERVER` + 영속화 (D5)
- [ ] T103 `SimulatorBleOobChannel` — GATT_SERVER 분기: scan()→BLE_ADV→(지연)BLE_CONN→
      (지연)oobInfo+OOB_DONE, 끊김 후 광고 재개 시나리오 (D4)
- [ ] T104 JVM 테스트 — 시뮬 모드 4 이벤트 순서·payload + AppSettings 1건. 기존 테스트 무수정 green

## Phase 2 — 실물 구현체

- [ ] T201 `GattServerBleOobChannel` — GATT 서버(BOARD_INFO Read / PHONE_INFO WoR Write 수신·
      파싱·검증) + connectable 광고(UUID 목록 21B, BALANCED/무제한, 이름 스캔 응답).
      연결 수신=BLE_CONN, Write 검증 통과=OOB_DONE, WRITE_TIMEOUT→§7-16 안내,
      끊김→광고 재개(§7-17), 검증 실패→로그만(§7-18) (D1·D2)
- [ ] T202 `BleChannelFactory` — GATT_SERVER 분기 + `buildOobInfo` 로 BOARD_INFO payload 조립 (D3)

## Phase 3 — 설정 UI·문서

- [ ] T301 `SettingsDialog` — 모드 4 선택지 (ui/ 변경은 이 파일만). 사용자 언어 라벨
      (예: "자동 연결 대기 (권장)" — design.md 갱신 동반)
- [ ] T302 grep 게이트 — `ui/` bluetooth import 0건, `ble/`→`device.` 0건, `device/`·`parser/` diff 0줄
- [ ] T303 user_guide "OOB 교환 방식" 절에 모드 4 + README + CHANGELOG
- [ ] T304 `gradlew testSimDebugUnitTest` green

## Phase 4 — 실기기 (사람)

- [ ] T401 `[needs-device]` nRF Connect: 광고 21B·connectable·Service Data 없음 (검수 16) +
      BOARD_INFO Read 값 일치 + nRF Write 로 콘솔 주소 반영 (검수 15 전반)
- [ ] T402 `[needs-device]` 폰 앱(spec 002 완성 후) 합동 E2E — 콜드 웨이크 → 자동 레인징
      (검수 15·17) + 끊김 후 재발견 (검수 18)
- [ ] T403 `[human]` 완성 시 짝 태그 + 폰 리포 submodule pin bump (repo_guide §6 원자 규칙)

## 기록

- 2026-08-12 T001·T002: 사양서 v0.5 개정 + 폰 리포 사본·회신 handoff 배치 완료.
  확정값 — Service `5F1D0003` 재사용, BOARD_INFO `5F1D0004`(Read), PHONE_INFO `5F1D0005`
  (Write Without Response), 콘솔 광고 21B connectable, 모드 3 과 **대체 관계**(동시 운용 안 함)
