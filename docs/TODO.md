# TODO — BLE OOB 3모드(spec 008) 검수·마무리 (콘솔 쪽 보조 문서)

- 갱신일: 2026-08-13 (사양서 v0.5 반영 — 검수 절차 자체는 무변경)
- 기준 브랜치: `feat/008-ble-beacon`
- **합동 검수의 메인 문서는 폰 리포다:**
  [uwb_controlee_app `docs/TODO.md`](https://github.com/mcandle-dev/uwb_controlee_app/blob/feature/001-ble-3mode/docs/TODO.md)
  — 검수 순서·항목별 상세 절차·통과 기준·실패 시 기록 요령이 전부 그쪽에 있다.
  **검증자는 그 문서 순서대로 진행하고, 이 문서는 콘솔 쪽 진단(로그→소스 매핑)이
  필요할 때만 편다.** (함수 수준 추적: 폰 리포 `docs/guide/검수10-13_함수_호출_맵.md`)
- 세션이 이어받을 때 정독 순서: `CLAUDE.md` → `constitution.md` → `specs/008-ble-beacon/` 3종 → 이 문서.

## 현재 상태 요약

| 구분 | 상태 |
|---|---|
| spec 008 코드 (3모드 + ADVERTISE 병행 송출 + 설정 UI) | 전부 `[maker-ready]` — `testSimDebugUnitTest` **147/147 green** |
| 사양서 | **v0.5** (2026-08-12, 모드 4 신설 — **모드 1~3 은 바이트 단위 무변경**이라 이 검수에 영향 없음). **이 리포가 마스터**, 폰 리포 사본 배치됨 |
| 폰 쪽 (uwb_controlee_app, spec 001) | 3모드 전부 maker-ready (`feature/001-ble-3mode`) |
| spec 009 (모드 4 GATT-SERVER) | **문서 3종만 — 코드 미착수, 검수 대상 아님.** 구현 후 사양서 §8 검수 15~18 로 별도 진행 |
| 실기기 검수 | **§8 검수 10~14 전 항목 통과 보고** (11: 8-13 / 10·12·13·14 폰쪽: 8-15 — `docs/handoff/HANDOFF_검수10-14_결과통보.md`). **`[pass]` 판정은 checker 세션 대기** |
| v1/v2 동시 설치 | applicationId `com.mcandle.uwbconsole.v2`, 이름 "UWB Console 2". v1 APK(`v1.0_controller_scanner` 빌드)와 공존 |
| P5 게이트 | `ConsoleViewModel`·나머지 `ui/`·`device/`·`parser/` **0줄 변경** (설정 UI 제외) — git diff 로 확인됨 |

P9 대응 원칙(통과 전 단정 금지)은 2026-08-15 통과 보고로 해소 — 단 확정은 checker `[pass]` 후.

**콘솔의 Phase 2 
정체성 = 송출자 (광고로 폰을 부르는 쪽).** SCANNER 는 v1 회귀 기준으로만
유지한다 (사양서 v0.5 §2-2). 기본값은 아직 SCANNER — 검수 통과 후 기본값 전환을 검토한다 (아래 C).

---

## A. 실기기 검수 — ✅ 전 항목 통과 보고 (2026-08-15, checker 판정 대기)

**결과는 폰 handoff `docs/handoff/HANDOFF_검수10-14_결과통보.md` + 폰 리포 `docs/TODO.md` §3
(항목별 결과·원인 분석 포함) 참조.** 아래 절차는 재검·회귀 테스트용으로 보존한다.

**검수 중 발견된 운영 주의점 (재테스트 시 필독):**
- **v1/v2 동시 설치 함정**: v1 폰 앱("UWB Controlee")이 백그라운드 FGS+GATT 로 살아 있으면
  콘솔이 옛 앱/옛 주소에 붙는다 — 테스트 전 v1 앱 강제종료/삭제 (검수 11 최초 실패 원인 추정)
- **관찰 창 10초(`OBSERVE_TIMEOUT_MS`)**: 콘솔 [OOB] 후 10초 내 폰 광고가 없으면 관찰 종료.
  발견 확인 목적이면 "폰 광고 중 → 콘솔 [OOB]" 순서가 확실 (검수 10 최초 실패 원인 후보)

### 준비물·설치

- 폰 ①: UWB Galaxy (controlee 앱) / 폰 ②: 콘솔 앱 폰 / DWM3001CDK 보드(USB-OTG)
- 콘솔 설치: `.\gradlew.bat assembleHwDebug` → `app\build\outputs\apk\hw\debug\` APK
  (sim flavor 도 동작하지만 최초 기본값이 전체 시뮬 — 설정에서 실물로 바꿔야 함. hw 가 편하다)
- 설치된 앱이 **"UWB Console 2"** 인지 확인 — "UWB Console"(v1)은 SCANNER 만 있다
- 콘솔 설정(⚙): UWB=실물(UCI), BLE=실물, **OOB 교환 방식**을 검수 항목에 맞게 선택

### 검수 항목 (권장 순서 — 결과는 `specs/008-ble-beacon/tasks.md` `## 기록` 에)

- [x] **검수 11 — SCANNER 회귀** (T403): 통과 (2026-08-13). 콘솔 "스캐너 (v1)" ↔ 폰 모드 1. v1 흐름
      (스캔→GATT→Read→자동 레인징→거리) 그대로면 통과. 콘솔 쪽 유일한 변경점은
      `BleChannelFactory` 분기 — 실패 시 여기부터 의심.
- [x] **검수 14 잔여 — 폰 비컨 캡처**: 통과 (2026-08-15) — Service Data `5F1D0001` + 7B payload,
      session_id LE 정상 (콘솔 `5F1D0003` 쪽은 2026-08-12 통과 — 검수 14 완결).
- [x] **검수 10 — BEACON E2E** (T401): 통과 (2026-08-15). **콘솔 "비컨 관찰"을 먼저 [OOB] 로 시작** → 폰 모드 2 Start.
      기대 로그 체인(콘솔): `광고 관찰 시작` → `광고 수신 확정` → `OOB_INFO 수신(광고)` →
      `폰 주소 자동 반영` → `자동 시작: 준비 완료`. 3초 내 주소 반영 + 거리 표시면 통과.
      추가: 폰 재Start(주소 재발급) → 콘솔 `광고 내용 변경 감지 … 재전달` 로그(§7-15) 확인.
- [x] **검수 12 — ADVERTISE E2E** (T402): 통과 (2026-08-15) — §2-1 병행안 실물 검증.
      콘솔 "광고 송출" 선택(광고 권한 팝업 허용) → [OOB] →
      폰 모드 3 Start. 확인 체인: ① 콘솔 `ADV_INFO 광고 송출 시작` ② 폰 입력칸 자동 반영
      ③ 폰 병행 송출 → **콘솔 `폰 주소 자동 반영` + 자동 레인징** (§2-1 병행안의 핵심) ④ 거리.
      ⚠ 일부 칩셋은 송출+관찰 동시 제약 (plan R2) — `광고 송출 실패 (code=…)` 로그가 뜨면
      관찰·수동 폴백은 유지돼야 정상이고, code 를 기록에 남길 것.
- [x] **검수 13 — 짝 불일치** (T403): 통과 (2026-08-15) — 스캔 측 "0대 발견" 안내 종결,
      상대 크래시 없음. 예) 콘솔 "비컨 관찰" ↔ 폰 모드 1. 크래시 없이 10초 후
      `광고 없음 — … 모드가 짝인지 확인` 안내로 종결 + 타임라인이 조용히 성공으로 넘어가지
      않으면 통과 (§7-11).
- [x] 검수 14 부분 — 콘솔 ADVERTISE 광고 프레임 (2026-08-12 nRF 실측 통과: `5F1D0003`,
      payload `01 0000 2A000000`, 25B ≤ 31B)

### 검수 실패 시 (콘솔 쪽 진단 지도)

| 로그 문구 | 발생 지점 | 의심 순서 |
|---|---|---|
| `관찰 실패: BLE 어댑터/권한` | `BeaconBleOobChannel.scan()` | 폰 ② 블루투스·권한 |
| `광고 없음 — … 짝인지 확인` | 〃 `observeTimeoutJob` | 폰 모드 설정 → 폰이 Start 상태인지 → nRF 로 광고 존재 확인 |
| `광고 송출 실패 (code=…)` | 〃 `advertiseCallback.onStartFailure` | 칩셋 동시 동작 제약(R2) — code 기록, 수동 폴백 확인 |
| `파싱 실패: … (raw: …)` | 〃 `deliver()` | raw hex 를 사양서 §4 와 대조 (길이·엔디언) |
| 주소는 반영되는데 측정 0건 | UCI 파라미터 | `UciParams` ↔ 폰 `UwbDefaults` 바이트 대조 (무증상 실패 — P10-c) |

- BLE 는 부가 경로(P6 정신) — 어떤 BLE 실패도 수동 입력 경로를 막으면 그 자체가 버그다.
- 시뮬로 먼저 재현 가능: 설정에서 BLE=SIM + 모드 선택 → 폰 없이 3모드 이벤트 순서 확인.

---

## B. 검수 통과 후 — 마무리 절차 (사람 + 세션)

1. [x] 검수 결과를 `specs/008-ble-beacon/tasks.md` T401~T403 에 기록 (2026-08-15 —
       `[maker-ready]` 표기. `[pass]` 판정은 fresh checker 세션 몫 — P12/P13)
2. [ ] **checker 세션 판정** (fresh 세션): T401~T403 통과 보고를 `[pass]`/`[fail]` 로 확정
3. [ ] **콘솔 submodule pin bump**: 폰 검수 기준 커밋은 `1fb44f0` 통보됨 — 단 폰 main
       머지 예정이므로 **머지 커밋 SHA 로** bump (`_reference_controlee`, 같은 PR — repo_guide §6)
4. [ ] main 머지 (PR) + `feat/008-ble-beacon` 삭제. 머지 완료된 `UWB_Qorvo-0810` 도 삭제 (repo_guide §4)
5. [ ] **짝 태그 부착 `[human]`**: `v2.0_controller_beacon`(이 리포) ↔ `v2.0_controlee_scanner`(폰).
       **같은 날 부착** (P18)
6. [ ] 폰 v1 태그 위치 결정 `[human]` — fix 2건 포함 지점으로 `v1.0_controlee_advertise` 재태그 시
       콘솔 pin 도 함께 (폰 TODO B-2 와 동일 건)

---

## C. 검수 후 검토 항목 (후속 spec 후보 — 지금 하지 말 것)

- **spec 009 구현 (모드 4 GATT-SERVER)** — 이미 착수 가능 (사양서 v0.5 확정, T101 부터).
  이 검수(3모드)와 독립적으로 병행 가능하나, 검수 회귀 기준선을 흐리지 않게 **별도
  브랜치**로. 완성 후 모드 4 합동 검수(§8 검수 15~18)는 폰 TODO 를 개정해 절차 추가.
- **기본 모드 전환**: SCANNER → 송출자 모드 (Phase 2 정체성 — v0.5 부터는 모드 4 가
  유력 후보). 폰 기본값과의 짝이 깨지므로 **양 리포 기본값을 같은 날 함께** 바꿔야
  한다 — 검수 통과 + 사람 결정 후.
- **multicast (one-to-many)**: 007 부터 이월된 후속 spec. 모드 4 의 다중 폰 동시 연결
  (사양서 §9-5 에서 명시적으로 범위 밖 처리)과 묶어서 다루는 게 자연스럽다
  (`MAX_CONTROLEES = 5` 준비돼 있음).
- ~~폰 spec 002: 콘솔 계약 변경 없음 — ADV_INFO 광고가 트리거~~ **v0.5 로 폐기된 서술.**
  콜드 웨이크 트리거는 **모드 4 의 connectable 광고**로 변경됐고, 콘솔 쪽 할 일이
  생겼다 = spec 009 (위 첫 항목).
- 007 T406 (UciSerialDevice 시퀀스 레벨 테스트) — 미작성 이월분.

---

## D. 참고

- 합동 테스트 절차 상세: 폰 리포 `docs/TODO.md` A 절 + `docs/검수10-13_함수_호출_맵.md`
- nRF 캡처 해석 예 (검수 14 통과분): raw `18 21 <UUID LE 16B> 01 0000 2A000000` —
  `18`=길이24, `21`=ServiceData128, payload = version 1 + 보드 MAC `00:00` + session 42 LE.
  마지막 4B 가 `00 00 00 2A` 로 보이면 엔디언 버그다 (이 도메인 최대 함정).
- 폰 앱의 "콘솔시뮬" 버튼: 폰 2대만으로 모드 3 예비 검증 가능 — 정식 검수는 실제 콘솔로.
- 검증 명령: `.\gradlew.bat testSimDebugUnitTest` (사람이 Studio 빌드 중이면 gradlew 실행 금지 — 충돌).
