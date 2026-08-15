# 008 — 태스크 (tasks)

plan.md 의 결정(D1~D7)을 실행 순서로 쪼갠 것. 상태는 maker 가 `[maker-ready]` 까지만.

## Phase 0 — 계약 확정 (코드 금지 구간)

- [x] T001 사양서 v0.3 Draft 작성 — 3모드·Service Data 규격·`5F1D0003` (`docs/oob/…사양서.md`)
- [x] T002 repo 규칙 문서화 — `docs/repo_guide.md` + P11-a/b·P18 + CLAUDE.md 체크리스트
- [x] T003 controlee handoff 문서 전달 (`D:\dev\uwb_controlee_app\docs\handoff\`)
- [x] T004 `[human]` 사양서 §2-1 확정 = **병행 송출** (2026-08-12, 폰 리포 세션 경유 —
      `docs/handoff/HANDOFF_T002_병행송출_확정.md`). 사양서 v0.4 개정(Draft 해제 + §2-2 역할
      정리 신설: 콘솔=송출·관찰자, SCANNER 는 v1 회귀용) + 폰 리포 사본 전달 완료

## Phase 1 — 상수·모델·시뮬레이터 (JVM 검증 구간)

- [maker-ready] T100 v1/v2 동시 설치 — `applicationId` → `com.mcandle.uwbconsole.v2`, versionCode 2 /
      versionName 2.0, 런처 이름 "UWB Console 2". provider 없음·USB_PERMISSION 은
      setPackage 로 자기 앱 한정임을 확인 완료 (충돌 요소 0)
- [maker-ready] T101 `OobParams.kt` 에 `ADV_INFO_UUID`·`OBSERVE_TIMEOUT_MS` 추가 (D6)
- [maker-ready] T102 `AppSettings.kt` 에 `BleMode { SCANNER, BEACON, ADVERTISE }` + 영속화 (D5)
- [maker-ready] T103 `SimulatorBleOobChannel` mode 파라미터 + 커넥션리스 이벤트 순서 (D4)
- [maker-ready] T104 JVM 테스트: 커넥션리스 3건 + AppSettings 2건 신규, 기존 테스트 무수정 green

## Phase 2 — 실물 구현체

- [maker-ready] T201 `BeaconBleOobChannel` — BEACON(관찰): Service Data SW 필터(광고에 UUID 목록이
  없어 setServiceUuid 불가, setServiceData 는 값까지 매칭해 payload 가변과 부적합), rssi/ts 갱신,
  OBSERVE_TIMEOUT → "광고 없음+모드 짝 확인", payload 변경 감지 시 재전달(§7-15)
- [maker-ready] T202 `BeaconBleOobChannel` — ADVERTISE(송출+관찰 병행): advertiser(5F1D0003,
  Service Data, connectable=false, BALANCED, 무제한) + T201 관찰 병행. 송출 실패(칩셋
  제약·권한)는 로그 + 수동 폴백 안내로 종결, 관찰은 계속 (R2/P8). 설정 UI ADVERTISE 활성화,
  MainActivity 가 ADVERTISE 선택 시 BLUETOOTH_ADVERTISE 런타임 요청
- [maker-ready] T203 `BleChannelFactory` 모드 분기 + `OobAdvertiseInfo` (D3)
- [maker-ready] T204 Manifest `BLUETOOTH_ADVERTISE` 추가 + MainActivity advertiseInfo 조립.
  ADVERTISE 런타임 권한 요청은 T202 로 이월 (모드가 아직 선택 불가라 불필요)

## Phase 3 — 설정 UI·문서

- [maker-ready] T301 `SettingsDialog` BLE 모드 선택 (TransportChoice 패턴) — ADVERTISE 는 선택 불가
  노출 (§2-1 확정 대기를 사용자 언어로 표기). ui/ 변경은 이 파일만 (수용기준 6 — git diff 확인)
- [maker-ready] T302 grep 게이트: `ui/` bluetooth import 0건 ✓, `ble/`→`device.` import 0건 ✓,
  `device/`·`parser/` diff 0줄 ✓
- [maker-ready] T303 user_guide screen-guide "OOB 교환 방식" 절 + README "OOB 교환 방식(3모드)"
  절 신설(모드 인식형 — Phase 2 정체성 = 송출·관찰자 명시) + CHANGELOG
- [maker-ready] T304 `gradlew testSimDebugUnitTest` 147/147 green (기존 142 + 신규 5)

## Phase 4 — 실기기 (사람)

- [maker-ready] T401 폰 BEACON ↔ 콘솔 BEACON E2E (사양서 검수 10) — 통과 보고 2026-08-15
- [maker-ready] T402 콘솔 ADVERTISE ↔ 폰 SCANNER E2E (검수 12) + 광고 31B 확인 (검수 14) — 통과 보고 2026-08-15 (콘솔 광고 실측은 8-12 기존 기록과 합쳐 완결)
- [maker-ready] T403 SCANNER 회귀 (검수 11, 2026-08-13) + 짝 불일치 안내 (검수 13, 2026-08-15) — 통과 보고
- [ ] T404 `[human]` 완료 시 pin bump + 짝 태그 `v2.0_controller_beacon`/`v2.0_controlee_scanner` (repo_guide §6)

## 기록

- 2026-08-11 T001~T003 완료 — 사양서 v0.3 Draft·repo_guide·P11-a/b·P18·handoff 작성, controlee pin → 38ca0c8 (b49b369). 3모드 (나)안 확정(사용자), ADVERTISE 병행안은 §2-1 미결로 T004 대기.
- 2026-08-11 T100 [maker-ready] (2cee826) — applicationId `.v2` 분리·이름 "UWB Console 2"·versionCode 2. testSimDebugUnitTest 142/142 green (선행: 007 스냅샷 정합 22afd70 으로 main red 복구). 실제 v1 APK 와의 동시 설치는 [needs-device].
- 2026-08-11 T101~T104, T201, T203~T204, T301~T302, T304 [maker-ready] — 3모드 콘솔 측 구현
  (T202 제외 전부). BeaconBleOobChannel 신설, 시뮬 3모드, 설정 UI. ViewModel·나머지 ui/·device/·
  parser/ 0줄 (git diff 게이트). 147/147 green. 폰 세션은 같은 날 모드 2(BEACON 송출)까지
  maker-ready — 실물 E2E(검수 10~14) 는 [needs-device] 로 합동 대기.
- 2026-08-12 T004 확정(병행 송출, 폰 세션 handoff 경유) → 사양서 v0.4 개정 + T202/T303 완료.
  ADVERTISE = 송출+관찰 병행 구현, 설정 UI 활성화, ADVERTISE 런타임 권한. 147/147 green.
  폰의 백그라운드 웨이크는 폰 spec 002(cold-wake) — 콘솔 계약 무변경 (기존 광고가 트리거).
  잔여: Phase 4 실기기 검수 10~14 [needs-device] + 태그 (T401~T404).
- 2026-08-12 검수 14 부분 [pass] — nRF Connect 실측(사람): 콘솔(Galaxy Note20 5G) ADVERTISE
  광고 수신 확인. raw `18 21 <5F1D0003 LE> 01 0000 2A000000` + 스캔응답 이름. UUID·payload 7B·
  session LE 모두 계약 일치, 본 광고 25B ≤ 31B (Flags 생략, 여유 6B). 폰 비컨(5F1D0001) 캡처는 잔여.
- 2026-08-15 T401~T403 통과 보고 (사용자 실물 검수, 폰 세션 handoff 경유 —
  `docs/handoff/HANDOFF_검수10-14_결과통보.md`): **사양서 §8 검수 10~14 전 항목 통과.**
  검수 11(8-13)·검수 10/12/13/14 폰 광고 실측(8-15). §2-1 병행안이 검수 12 로 실물 검증됨.
  `[pass]` 판정은 checker 세션 몫. 운영 주의점 2건 — ① v1 폰 앱이 백그라운드에 살아 있으면
  콘솔이 옛 앱에 붙는다(테스트 전 강제종료/삭제), ② 관찰 창 10초라 발견 확인은
  "폰 광고 중 → 콘솔 [OOB]" 순서가 확실 — docs/TODO.md 에 반영. 폰 검수 기준 커밋 `1fb44f0`.
  잔여: checker 판정 → 폰 main 머지 SHA 로 pin bump + 짝 태그 (T404).
  (handoff §3-4 의 "v0.5 회신 대기" 리마인드는 이미 해소 — 8-12 회신 완료, 폰 `a3c0d17`)
