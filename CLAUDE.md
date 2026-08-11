# CLAUDE.md — UWB Console (Kotlin/Android)

## 프로젝트 개요
Python Flet 기반 UWB 레이더 테스트 콘솔(`_reference/`)을
Kotlin + Jetpack Compose 안드로이드 앱으로 포팅한다.
Phase 1: Controller 포팅 + 폰 USB-OTG 로 DWM3001CDK 연결.

## 반드시 먼저 읽을 것 (순서대로)
1. `constitution.md` — 불변 원칙. 모든 판단의 최상위.
2. 현재 작업 중인 `specs/NNN-*/` 의 `spec.md` → `plan.md` → `tasks.md`
3. `design.md` — UI 작업 시
4. `_reference/README.md` + 해당 원본 소스 — 포팅 대상 이해
5. `docs/oob/BLE_OOB_인터페이스_사양서.md` — BLE OOB 작업 시 (**v0.3~ 마스터**, 폰 리포에 사본)
6. `docs/repo_guide.md` — 브랜치·태그·크로스 리포 규칙 (Phase 2~)

## 참조 소스 (읽기 전용 — 절대 수정 금지)
- `_reference/` → Python Flet 원본 (radar_test_console)
- `_reference_controlee/` → Controlee 안드로이드 앱 (uwb_controlee_app)

## 기술 스택
- Kotlin + Jetpack Compose (Material3, 다크 고정)
- Coroutines + StateFlow (스레드·큐 대체)
- usb-serial-for-android (UsbSerialDevice)
- JUnit5 + kotest assertions (parser 테스트)
- 단일 모듈, 패키지 분리: `parser/ device/ ble/ ui/`

## 하네스 규칙
- 항상 `SimulatorDevice` 로 먼저 동작 확인. 실물 USB 는 마지막.
- 시뮬레이터↔실물 전환은 빌드 설정으로. 소스 수정으로 전환 금지.
- parser 는 원본 32 테스트케이스를 Kotlin 으로 이관한 뒤에만 구현 시작.

## SDD 문서 3종 (spec → plan → tasks)

feature 디렉터리는 **항상 세 문서를 모두 갖는다**. 하나라도 없으면 코드 작성 전에 만든다.

| 문서 | 답하는 질문 | 누가 갱신 |
|---|---|---|
| `spec.md` | **무엇을·왜** — 범위, 조합/계약 표, 수용 기준 | 사람 요청 시 maker 가 먼저 |
| `plan.md` | **어떻게** — 설계 결정(D1..), 영향 파일 표, 검증 전략, 리스크 | maker |
| `tasks.md` | **순서** — 실행 가능한 태스크 + `## 기록` 절 | maker |

- **대화로 들어온 요청도 반드시 문서에 남긴다.** 코드부터 고치고 문서를 건너뛰지 않는다.
  기존 feature 범위 안이면 해당 `tasks.md` `## 기록` 에 한 줄, 범위 밖이면 새 `specs/NNN-*/` 를 만든다.
- 요청이 `constitution.md` 의 원칙과 충돌하면 **코드보다 constitution 개정이 먼저다**
  (개정일 + 근거 spec 번호 병기). 예: P6-a/P6-b (2026-08-08, spec 006).
- UI 결정은 `design.md` 가 진실원천 — 화면이 바뀌면 여기도 같이 고친다.
- plan.md 없이 tasks.md 부터 쓰지 않는다. 설계 대안을 버린 이유가 남지 않으면
  다음 세션이 같은 대안을 다시 검토한다.

## 문서 배치 (어디에 무엇을 쓰는가)

| 경로 | 대상 독자 | 내용 |
|---|---|---|
| `constitution.md` · `design.md` · `specs/` | 개발자·에이전트 | 원칙 / UI 진실원천 / feature 문서 3종 |
| `docs/CHANGELOG.md` | 개발자·사람 | **날짜별 변경 이력** |
| `docs/user_guide/` | **앱 사용자** | 사용 매뉴얼 (빠른 시작·화면 설명·문제 해결) |
| `docs/confluence/` | 사내 공유 | Confluence 로 옮길 기록 |

- 사용자 매뉴얼은 **`docs/user_guide/` 아래에만** 쓴다. README 는 색인 역할을 겸한다.
- 매뉴얼은 사용자 언어로 쓴다 — 클래스명·spec 번호·`P6` 같은 내부 용어를 본문에 노출하지 않는다.
- 화면·조작·오류 문구가 바뀌면 `docs/user_guide/` 도 같은 커밋에서 고친다.

## 푸시 전 체크리스트

`git push` 하기 전에 아래를 순서대로 확인한다. 하나라도 빠지면 push 하지 않는다.

1. **`docs/CHANGELOG.md` 갱신** — 오늘 날짜 절에 `추가/변경/수정/문서` 로 분류해 기록.
   같은 날짜 절이 이미 있으면 항목을 덧붙인다 (날짜 절을 새로 만들지 않는다).
   문장은 사용자·다음 세션이 이해할 수 있게 쓰고, 관련 spec·태스크 번호를 병기한다.
2. `specs/NNN-*/tasks.md` 의 `## 기록` 절에 태스크별 한 줄이 남아 있는지
3. 화면·조작·오류 문구가 바뀌었으면 `docs/user_guide/` 반영
4. 원칙과 충돌하는 변경이면 `constitution.md` 개정(개정일 + 근거 spec 번호)이 선행됐는지
5. **OOB 바이트 계약을 건드렸으면** 사양서 버전 업 + 폰 리포 동시 반영 + **submodule pin bump 가 같은 PR 에 있는지** (`docs/repo_guide.md` §6)
6. 테스트: `gradlew testSimDebugUnitTest` (사람이 Studio 로 빌드 중이면 충돌 주의)

## 루프 엔지니어링 운영 (maker / checker)
### maker 세션 (이 파일을 읽는 대부분의 세션)
- `specs/NNN-*/tasks.md` 의 태스크를 위에서부터 순서대로 수행
- 태스크 완료 시 상태를 `[maker-ready]` 로만 표시 (절대 done 금지)
- 각 태스크마다: 구현 → 관련 테스트 실행 → 결과를 tasks.md 에 한 줄 기록
- 빌드는 Gradle 로 검증하되, 실기기 확인이 필요한 항목은
  `[needs-device]` 태그를 달아 사람에게 넘긴다

### checker 세션 (fresh 세션에서 명시적으로 지시받았을 때만)
- 자신이 코드를 작성하지 않았다는 전제로 동작
- 판정 기준: tasks.md 수용기준 + parser 32케이스 + `specs/acceptance-map.md`
- 각 `[maker-ready]` 항목을 `[pass]` 또는 `[fail: 사유]` 로 갱신
- 구현 코드를 직접 고치지 않는다. 판정과 사유 기록만.

## 금지사항 (constitution 요약)
- UI 에서 USB/BLE import 금지 · 콜백에서 UI 조작 금지
- 테스트 약화로 통과시키기 금지 · Phase 2/3 선구현 금지
- `_reference*` 수정 금지

## 빌드/실행 (Windows, 사람이 수행)
- 빌드·설치·logcat 은 Android Studio 에서 수행한다.
- Claude 는 코드 작성과 Gradle 테스트(`gradlew test`)까지 담당.
