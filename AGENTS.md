# Codex Project Instructions — UWB Console (Kotlin/Android)

## Primary project instructions

작업 시작 전 반드시 아래 순서로 읽는다:

1. `./CLAUDE.md` — 프로젝트 개발 규칙의 1차 출처
2. `./constitution.md` — **불변 원칙 (P1~P17)**. 모든 판단의 최상위이며 spec/plan/tasks 보다 우선한다
3. 현재 작업 중인 `specs/NNN-*/spec.md` → `plan.md` → `tasks.md` (3종 모두)
4. `./design.md` — UI 작업 시 (Compose 화면의 진실원천)
5. `specs/acceptance-map.md` — 원본 검수기준 8항목 ↔ feature 매핑 (최종 판정표)

`CLAUDE.md` 의 규칙을 여기서 중복 정의하거나 재해석하지 않는다.
Codex 고유 동작이 필요한 경우에만 이 문서에 추가한다.

## 이 프로젝트의 성격 (오해 방지)

- Python Flet 원본(`_reference/`)을 Kotlin + Jetpack Compose 안드로이드 앱으로 **포팅**하는 작업이다.
  새 기능을 창작하는 프로젝트가 아니다 — 원본 동작·상수·오류 문구를 1:1 로 옮기는 것이 기본이다.
- **Spec-Driven Development (SDD)** 로 진행한다. 코드가 아니라 `specs/` 문서가 먼저다.
- bring-up 테스트 도구다. 과도한 아키텍처(DI 프레임워크, 멀티모듈) 도입 금지 (P17).

## 읽기 전용 경로 (수정 절대 금지)

- `_reference/` — Python Flet 원본 (radar_test_console). git submodule
- `_reference_controlee/` — Controlee 안드로이드 앱 (uwb_controlee_app). git submodule

두 디렉터리는 **진실의 원천**이며 읽기만 한다. 비어 있으면 다음으로 초기화한다:

```bash
git submodule update --init _reference
git submodule update --init _reference_controlee
```

원본과 Kotlin 구현이 다르면 **원본이 옳다**. 다르게 가야 할 이유가 있으면
코드보다 `specs/NNN-*/spec.md` 를 먼저 갱신하고(날짜 병기) 진행한다.

## SDD 작업 루프 (maker / checker)

### maker 세션 (대부분의 세션)

- `specs/NNN-*/tasks.md` 의 태스크를 **위에서부터 순서대로** 수행한다
- 각 태스크: 구현 → 관련 테스트 실행 → `tasks.md` 의 `## 기록` 절에 결과를 한 줄 기록
  (형식: `- YYYY-MM-DD T101: 무엇을 했고 테스트 몇 건 green`)
- 완료 표기는 **`[maker-ready]` 까지만**. `[done]`·`[pass]` 로 표기하지 않는다 (P12)
- 실기기 확인이 필요한 항목은 `[needs-device]` 태그를 달아 사람에게 넘긴다
- 새 태스크 추가·변경은 spec 갱신이 선행되어야 한다 (P15)
- **문서 3종 규칙 (2026-08-08 추가).** feature 디렉터리는 `spec.md`(무엇/왜) →
  `plan.md`(어떻게: 설계 결정·영향 파일·검증 전략·리스크) → `tasks.md`(순서) 를 모두 갖는다.
  `plan.md` 없이 태스크부터 쓰지 않는다. 상세는 `CLAUDE.md` "SDD 문서 3종" 절.
- **대화로 들어온 요청도 문서에 남긴다.** 기존 범위면 `tasks.md` `## 기록` 한 줄,
  범위 밖이면 새 `specs/NNN-*/`. constitution 과 충돌하면 코드보다 constitution 개정이 먼저다.
- **푸시 전 (2026-08-08 추가).** `git push` 전에 `docs/CHANGELOG.md` 를 오늘 날짜 절에
  `추가/변경/수정/문서` 로 분류해 갱신한다. 화면·조작·오류 문구가 바뀌었으면
  `docs/user_guide/` 도 같은 커밋에서 고친다. 전체 항목은 `CLAUDE.md` "푸시 전 체크리스트".

### checker 세션 (명시적으로 지시받았을 때만)

- **코드를 작성하지 않은 fresh 세션**에서만 수행한다 (P13). 자기가 짠 코드를 판정하지 않는다
- 판정 기준: (a) 해당 feature `tasks.md` 수용 기준 (b) parser 32 테스트케이스
  (c) `specs/acceptance-map.md` 8항목 매핑
- 각 `[maker-ready]` 를 `[pass]` 또는 `[fail: 사유]` 로 갱신한다
- **구현 코드를 직접 고치지 않는다.** 판정과 사유 기록만 남기고 maker 에게 되돌린다 (P14)

## 아키텍처 경계 (위반 시 즉시 실패로 간주)

```
ui/      (Compose + ViewModel)   ← StateFlow 만 구독
device/  (RadarDevice 구현체)     ← 순수 함수 호출
ble/     (BleOobChannel 구현체)
parser/  (순수 Kotlin 함수)
```

- `ui/` 에서 `android.hardware.usb`·`com.hoho.android.usbserial`·`android.bluetooth` import 금지 (P1)
- `device/`·`ble/` 콜백에서 UI 를 직접 조작 금지. 데이터는 **Flow 로만** 흘린다 (P2)
- `parser/` 는 순수 함수 — `android.*` 의존 0, JVM 단위테스트만으로 100% 검증 가능해야 한다 (P3)
- 디바이스 I/O 종료는 `stop flag → job cancel/join → close` 순서. 좀비 코루틴 금지 (P7)
- 깨진 UART 데이터에도 앱이 죽지 않는다 — 파서는 실패를 `ParseResult(kind=INVALID)` 로
  반환하고 예외를 던지지 않는다 (P8)

## 빌드 · 테스트 (Windows / PowerShell)

- **빌드·설치·logcat 은 사람이 Android Studio 에서 수행한다.** Codex 는 코드 작성과
  Gradle 단위테스트까지 담당한다.
- 테스트는 **한 변형만** 돌린다:

  ```powershell
  .\gradlew.bat testSimDebugUnitTest
  ```

  전체 `.\gradlew.bat test` 는 sim/hw × debug/release **4개 변형**을 모두 실행해
  10분 이상 걸린다. 특별한 이유 없이 쓰지 않는다.
- **사용자가 Android Studio 로 빌드·실행 중일 때는 Gradle 을 돌리지 않는다.**
  `R.jar` 파일 잠금 충돌이 발생한다. 충돌 시 복구: 실행 중인 Gradle 중지 → `.\gradlew.bat --stop`
- 시뮬레이터↔실물 전환은 **빌드 플레이버**로만 한다 (P6). 소스 수정으로 전환 금지:
  - `simDebug` — `SimulatorDevice` (기본 변형, 보드 없이 전체 UI 검증)
  - `hwDebug` — `UsbSerialDevice` (실물 DWM3001CDK OTG 연결)
  - 분기는 `BuildConfig.USE_SIMULATOR` 한 곳에서만 읽는다 (`device/DeviceFactory.kt`)

## 테스트 규율

- **테스트를 약화시켜 통과시키는 행위 금지.** 테스트 수정은 spec 변경이 선행되어야 한다 (P15)
- parser 는 원본 32 테스트케이스(`_reference/tests/test_parser.py`)를 Kotlin 으로 이관한 뒤에만
  구현을 시작한다. 이관 직후 전부 red 인 것이 정상이다
- 코루틴 테스트는 `kotlinx-coroutines-test` 의 가상 시간(`runTest` + `StandardTestDispatcher` +
  `advanceTimeBy`)을 쓴다. 실시간 `Thread.sleep` 대기 금지
- 시간·난수는 생성자로 주입한다(`now: () -> Long`, `random: Random`) — 테스트 결정성 확보용

## Codex-specific instructions

기존 코드를 수정할 때:

1. 구현 전에 기존 코드 패턴을 먼저 확인한다 (특히 대응되는 `_reference/` 원본 파일)
2. 기존 아키텍처·네이밍 규칙을 따른다. 상수는 파일 상단에 이름을 붙여 선언한다(매직넘버 금지)
3. 명시적 지시 없이 새 프레임워크·패턴을 도입하지 않는다
4. 기존 유틸리티·컴포넌트·인터페이스를 최대한 재사용한다
   (예: 라인 파싱은 `parser/parseLine()`, 라우팅은 `device/LineRouter`)
5. 변경 후 관련 테스트를 실행하고, 결과를 해당 `tasks.md` 기록 절에 남긴다
6. 주석은 '왜' 위주로 한국어로 쓴다. 원본과 다르게 구현한 지점에는 그 근거를 남긴다

## 범위 규율

- Phase 1 범위 = Controller 포팅 + USB UWB 연결
- Phase 2(Beacon/Advertise), Phase 3(제조사 JNI SDK) 기능을 선구현하지 않는다 (P16).
  단 `BleOobChannel` 인터페이스 경계는 Phase 1 에 반드시 존재해야 한다 (P5)
- BLE OOB 바이트 계약은 `_reference_controlee/` 를 진실의 원천으로 삼는다.
  UUID·페이로드 오프셋·엔디안을 임의로 바꾸지 않는다 (P11)
  - `uwb_address` 2B 는 **표시 순서 그대로** (반전 금지), `session_id` 는 uint32 **little-endian**
