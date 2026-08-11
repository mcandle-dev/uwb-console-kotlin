# 008 — 태스크 (tasks)

plan.md 의 결정(D1~D7)을 실행 순서로 쪼갠 것. 상태는 maker 가 `[maker-ready]` 까지만.

## Phase 0 — 계약 확정 (코드 금지 구간)

- [x] T001 사양서 v0.3 Draft 작성 — 3모드·Service Data 규격·`5F1D0003` (`docs/oob/…사양서.md`)
- [x] T002 repo 규칙 문서화 — `docs/repo_guide.md` + P11-a/b·P18 + CLAUDE.md 체크리스트
- [x] T003 controlee handoff 문서 전달 (`D:\dev\uwb_controlee_app\docs\handoff\`)
- [ ] T004 `[human]` 사양서 §2-1 미결 확정 (ADVERTISE 병행안 vs 수동 폴백 단순안) + v0.3 Draft 해제

## Phase 1 — 상수·모델·시뮬레이터 (JVM 검증 구간)

- [maker-ready] T100 v1/v2 동시 설치 — `applicationId` → `com.mcandle.uwbconsole.v2`, versionCode 2 /
      versionName 2.0, 런처 이름 "UWB Console 2". provider 없음·USB_PERMISSION 은
      setPackage 로 자기 앱 한정임을 확인 완료 (충돌 요소 0)
- [ ] T101 `OobParams.kt` 에 `ADV_INFO_UUID`·`OBSERVE_TIMEOUT_MS` 추가 (D6)
- [ ] T102 `AppSettings.kt` 에 `BleMode { SCANNER, BEACON, ADVERTISE }` + 영속화 + 라벨 (D5)
- [ ] T103 `SimulatorBleOobChannel` mode 파라미터 + 커넥션리스 이벤트 순서 (D4)
- [ ] T104 JVM 테스트: 3모드 이벤트 순서 / (A) 규칙 / BleMode 영속화 — 기존 테스트 무수정 green

## Phase 2 — 실물 구현체

- [ ] T201 `BeaconBleOobChannel` — BEACON(관찰): ScanFilter(ServiceData 5F1D0001), rssi/ts 캐시 필터, OBSERVE_TIMEOUT → "광고 없음+모드 짝 확인" (R1)
- [ ] T202 `BeaconBleOobChannel` — ADVERTISE(송출+관찰): advertiser(5F1D0003, connectable=false) + T201 관찰 병행, 시작 실패 이벤트화 (R2) ※ T004 확정 후
- [ ] T203 `BleChannelFactory` 모드 분기 + `OobAdvertiseInfo` (D3)
- [ ] T204 Manifest `BLUETOOTH_ADVERTISE` + MainActivity 권한·advertiseInfo 조립 (D3/D7)

## Phase 3 — 설정 UI·문서

- [ ] T301 `SettingsDialog` BLE 모드 선택 (TransportChoice 패턴) — ui/ 변경은 이 파일만 (수용기준 6)
- [ ] T302 grep 게이트: `ui/` bluetooth import 0건, `ble/`→`device.` import 0건
- [ ] T303 `docs/user_guide/` 모드 설명 + README "동작 모드" 절 (모드 인식형) + CHANGELOG
- [ ] T304 `gradlew testSimDebugUnitTest` 전체 green 확인

## Phase 4 — 실기기 (사람)

- [ ] T401 `[needs-device]` 폰 BEACON ↔ 콘솔 BEACON E2E (사양서 검수 10)
- [ ] T402 `[needs-device]` 콘솔 ADVERTISE ↔ 폰 SCANNER E2E (검수 12) + 광고 31B 확인 (검수 14)
- [ ] T403 `[needs-device]` SCANNER 회귀 (검수 11) + 짝 불일치 안내 (검수 13)
- [ ] T404 `[human]` 완료 시 pin bump + 짝 태그 `v2.0_controller_beacon`/`v2.0_controlee_scanner` (repo_guide §6)

## 기록

- 2026-08-11 T001~T003 완료 — 사양서 v0.3 Draft·repo_guide·P11-a/b·P18·handoff 작성, controlee pin → 38ca0c8 (b49b369). 3모드 (나)안 확정(사용자), ADVERTISE 병행안은 §2-1 미결로 T004 대기.
- 2026-08-11 T100 [maker-ready] (2cee826) — applicationId `.v2` 분리·이름 "UWB Console 2"·versionCode 2. testSimDebugUnitTest 142/142 green (선행: 007 스냅샷 정합 22afd70 으로 main red 복구). 실제 v1 APK 와의 동시 설치는 [needs-device].
