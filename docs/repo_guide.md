# Repo 관리 규칙 — UWB Console / Controlee 양 리포

> 확정일 2026-08-11 · 근거: spec 008 착수 전 결정 (Confluence 사본: "UWB Console — Repo 관리 규칙 및 Phase 2 이행 계획")
> **저장소의 이 파일이 진실의 원천이고 Confluence 는 사본이다.**

## 1. 리포 지도

```mermaid
flowchart LR
    C["uwb-console-kotlin<br/>콘솔 앱 (이 리포)"]
    P["uwb_controlee_app<br/>상대 폰 앱"]
    R["radar_test_console<br/>Python 원본 (동결)"]
    C -- "submodule _reference_controlee<br/>= 계약 pin" --> P
    C -- "submodule _reference<br/>= 포팅 원본" --> R
```

| 리포 | 진실의 원천인 것 | 개발 위치 |
|---|---|---|
| `mcandle-dev/uwb-console-kotlin` | 앱 코드, `constitution.md`, `specs/`, UCI 파라미터, **OOB 사양서 마스터(v0.3~)** | 이 디렉터리 |
| `mcandle-dev/uwb_controlee_app` | 폰 측 UWB 세션·BLE OOB 제공 | **`D:\dev\uwb_controlee_app` 별도 작업 클론** (별도 세션) |
| `mcandle-dev/radar_test_console` | v0.2 이전 사양서·parser 32케이스 원본 | 동결 — 수정 없음 |

**submodule pin 의 의미:** "이 콘솔 커밋이 어느 상대 커밋과 짝이었나"의 **계약 기록**이다.
코드를 가져다 쓰기 위한 것이 아니며, **submodule 워킹트리 안에서 커밋하지 않는다**
(detached HEAD — 커밋 유실 위험. constitution P11 개정 참조).

## 2. 왜 새 리포로 가지 않았는가 (재검토 방지 기록)

- P5 가 BLE 를 `BleOobChannel` 뒤에 격리한 목적이 곧 "Phase 2 는 구현체 교체"다.
  `docs/dev_guide.md` 5.1 절은 `device/`·`parser/`·나머지 `ui/` 를 0줄 변경으로 규정한다
  → 실제 분기는 `ble/` 3~4 파일. **91개 파일을 포크해 4개를 바꾸는 거래**가 된다.
- `device/uci/UciParams.kt` 는 "폰과 바이트 단위로 일치해야 하는 값의 단일 출처"다.
  새 리포는 이 단일 출처를 둘로 쪼갠다 — 무증상 실패(P10-c)의 지름길.
- 문서가 어긋나는 것은 문서 구조로 푼다 (§5).
- 새 리포가 정답인 조건(현재 해당 없음): Phase 2 가 다른 고객·하드웨어를 겨냥하고
  Phase 1 을 수년간 독립 유지보수해야 할 때.

## 3. 태그 규칙 — `v<major>.<minor>_<UWB역할>_<BLE역할>`

| 리포 | v1 (Phase 1) | v2 (Phase 2 예정) |
|---|---|---|
| uwb-console-kotlin | `v1.0_controller_scanner` | `v2.0_controller_beacon` |
| uwb_controlee_app | `v1.0_controlee_advertise` | `v2.0_controlee_scanner` |

- **태그 이름이 짝(pairing)을 명시한다** — `controller↔controlee`, `scanner↔advertise`.
  태그 목록만 봐도 어느 버전끼리 통신 가능한지 보인다.
- 별도 프로토콜 태그(`oob-vN`)는 두지 않는다 — 이름에 아키텍처가 이미 들어 있어 중복.
  바이트 계약 버전은 사양서 버전 + `OobParams.PROTOCOL_VERSION` + submodule pin 으로 관리.
- 구분자는 밑줄. 기존 하이픈 태그(`v1.0-non-oob` 등)는 과거 이력으로 둔다.
- **양 리포에 짝 태그를 같은 날 부착한다.** 한쪽만 태그된 상태는 규칙 위반.
- 태그는 마일스톤 완료 시점에만. 중간 커밋에 붙이지 않는다.

## 4. 브랜치 규칙

| 브랜치 | 용도 | 수명 |
|---|---|---|
| `main` | trunk. 항상 `gradlew testSimDebugUnitTest` green | 영구 |
| `feat/NNN-slug` | spec 디렉터리와 **1:1** (예: `feat/008-ble-beacon`) | PR 머지 후 삭제 |
| `release/v1` | Phase 1 을 계속 배포해야 할 때만 태그에서 딴다 | 조건부 |

- **장수 `v2` 브랜치 금지** — 리포를 안 나눈 척하는 포크다.
- 상대 폰 리포는 기존 관례(`feature/` 접두사)를 존중한다.
- 머지 완료된 브랜치는 삭제한다. 날짜 접미 임의 브랜치명은 신규로 만들지 않는다.

## 5. 문서 배치 (버전별 분기 금지)

| 문서 | 규칙 |
|---|---|
| `specs/` | append-only. 001~007 재작성·삭제 금지. Phase 2 = `specs/008-ble-beacon/` |
| `README.md` | 단일 파일 — "동작 모드" 절을 갖는 모드 인식형으로. README 2개 금지 |
| `docs/oob/BLE_OOB_인터페이스_사양서.md` | **마스터 (v0.3~).** 사본은 폰 리포 `docs/oob/`. 개정 = 버전 업 + 양 리포 동시 커밋 |
| `docs/dev_guide.md` 5.1 절 | Phase 2 이행 문서로 유지 — 삭제 금지, "spec 008 로 실행됨" 표시만 추가 |
| `docs/user_guide/` | 모드별 페이지 추가. 버전별 디렉터리 금지 |

## 6. 크로스 리포 원자 규칙 (OOB 바이트 계약 변경 시)

1. **이 리포의 사양서 개정 먼저** (버전 업 + 바이트 레이아웃 표)
2. 폰 작업 클론(`D:\dev\uwb_controlee_app`)에서 구현 → push → 태그
3. 콘솔에서 `ble/OobParams.kt` → `ble/OobParser.kt` → 테스트 순서로 구현
4. **submodule pin bump 를 같은 PR 에 포함** — 커밋 메시지에 양쪽 SHA + spec 번호
5. 콘솔에 짝 태그 부착

> pin bump 없는 OOB 변경, 한쪽만 태그된 머지 = **금지**

## 7. 세션 분담 (Phase 2)

| 워크스페이스 | 담당 | 산출 태그 |
|---|---|---|
| `D:\dev\mcandle\uwb-console-kotlin` | 콘솔 3모드 (spec 008) | `v2.0_controller_beacon` |
| `D:\dev\uwb_controlee_app` | 폰 3모드 — **별도 Claude 세션**, handoff 문서로 인수 | `v2.0_controlee_scanner` |

handoff 문서: 폰 리포 `docs/handoff/` (콘솔 세션이 작성해 전달, 커밋은 폰 세션 몫).
