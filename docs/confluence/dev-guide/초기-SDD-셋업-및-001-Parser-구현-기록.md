---
title: uwb-console-kotlin 초기 SDD 셋업 및 001(Parser & Models) 구현 기록
audience: dev
status: published
confluence_page_id: "261423117"
confluence_space: "262146"
confluence_parent_id: "261292033"
published_at: "2026-08-08"
source_specs: [CLAUDE.md, constitution.md, design.md, specs/001-parser-models/spec.md, specs/001-parser-models/tasks.md, specs/002-device-layer/spec.md, specs/003-ui-radar-canvas/spec.md, specs/004-ble-oob/spec.md, specs/005-usb-stability/spec.md, specs/acceptance-map.md, KICKOFF_PROMPT.md]
---

# uwb-console-kotlin 초기 SDD 셋업 및 001(Parser & Models) 구현 기록

> 이 문서는 프로젝트 초기 셋업부터 첫 feature(001) 구현 완료, GitHub 저장소 준비(서브모듈
> 전환)와 002~005 spec 초안 작성, 다른 노트북으로의 작업 이관까지 — 실제로 주고받은 프롬프트와
> 작업 순서를 그대로 기록한 것이다. 목적은 "왜 이런 구조가 됐는가"를 나중에 재구성할 수 있도록
> 하는 것과, **유사한 신규 프로젝트를 같은 방식으로 세팅할 때 재사용**하기 위함이다. 스펙 문서
> 자체(specs/NNN-*/spec.md 등)의 내용을 복사하지 않고, "무엇을 왜 그렇게 했는가"의 흐름만 담는다.

## 0. 배경

- 기존 프로젝트 `C:\dev\chchun\saferyn_portal` 은 Spec-Driven Development(SDD) 방식으로 운영 중이며,
  `specs/000-constitution.md`(헌장) → `specs/NNN-이름/{spec,plan,tasks}.md` → `design/` 구조가
  이미 자리 잡혀 있었다.
- 이번 프로젝트(`uwb-console-kotlin`)는 Python Flet 기반 UWB 레이더 테스트 콘솔
  (`_reference/`)을 Kotlin + Jetpack Compose 안드로이드 앱으로 포팅하는 작업이며,
  saferyn_portal과 **동일한 SDD 운영 방식**을 적용하고자 했다.
- 단, 이 프로젝트만의 `constitution.md` / `CLAUDE.md` / `design.md` / spec 샘플 /
  `acceptance-map.md` 는 사용자가 이미 별도로 작성해 다운로드해 둔 상태였고,
  **그 내용을 그대로 쓰는 것**이 조건이었다 (Claude가 임의로 새로 작성하지 않음).

## 1. 초기 프롬프트 (세션 시작)

세션의 첫 실질 요청은 다음과 같았다 (원문 그대로):

> C:\dev\chchun\saferyn_portal 프로젝트의 SDD 구조를 읽고 분석해줘.
> (.specify 폴더, .claude\commands, specs 폴더, constitution.md 형식 등)
>
> 그리고 동일한 방식으로 지금 이 프로젝트(uwb-console-kotlin)를 세팅해줘.
> 단, constitution.md / CLAUDE.md / design.md / spec 샘플 / acceptance-map.md 의
> 내용은 내가 다운로드해서 넣어둔 파일을 그대로 사용해.

이 시점에 `uwb-console-kotlin` 프로젝트 루트에는 이미 다음 5개 파일이 (평평하게, 폴더 구조 없이)
존재하는 상태였다:
```
constitution.md
CLAUDE.md
design.md
spec.md
acceptance-map.md
```

## 2. saferyn_portal 구조 분석 결과

`Glob`/`Bash`로 실제 확인한 결과, **`.specify` 폴더와 `.claude\commands` 폴더는 존재하지 않았다**
(스펙 킷 같은 전용 도구를 쓰지 않고, 순수 마크다운 컨벤션 + `CLAUDE.md` 지침만으로 SDD를 운영).
실제 구조:

| 구성 요소 | 위치 | 역할 |
|---|---|---|
| 헌장(constitution) | `specs/000-constitution.md` | 최상위 원칙·스택·권한. 개별 spec과 충돌 시 우선 |
| 기능 스펙 | `specs/NNN-이름/` (001~027) | 폴더마다 `spec.md`(요구·시나리오·**수용 기준 체크리스트**) → `plan.md`(설계 결정) → `tasks.md`(TNNN 작업 분해, `[x]/[~]/[ ]` 진행 표기) |
| 디자인 | `design/` | `data-model.md`, `design-system.md`, 화면설계서 |
| 지침 | 루트 `CLAUDE.md` | 읽을 문서 순서, 필수 제약, "스펙에 없는 기능 구현 금지" |
| 킥오프 | `KICKOFF_PROMPT.md` | 첫 세션에 붙여넣는 프롬프트 (문서 읽기 순서 → 스펙 생성 → 승인 → 구현) |

핵심 운영 원칙(saferyn_portal `specs/000-constitution.md`, `CLAUDE.md`,
`docs/confluence/dev-guide/스펙-문서-작성-기준.md`에서 확인):
- **스펙이 진실원천** — 스펙에 없는 기능은 구현하지 않는다.
- **새 번호 스펙 vs 기존 스펙 갱신** — 새 도메인(새 테이블·새 메뉴·새 업무 흐름)만 새 `NNN`
  스펙 생성. 기존 기능의 확장·수정은 원 스펙 문서에 **날짜를 병기한 조항**으로 갱신.
- 스펙 변경은 구현과 **같은 커밋**에 포함한다.
- 각 기능은 spec.md의 **수용 기준 체크리스트**를 모두 통과해야 완료.
- 문서는 2종류: `specs/`·`design/`(개발자·AI용, 정확한 명세) vs `docs/confluence/`(사용자·학습자용,
  이해와 활용 — 스펙 복사 금지, 단계 완료 시점에만 발행).

## 3. uwb-console-kotlin 에 적용한 세팅

기존 5개 파일의 **내용은 전혀 수정하지 않고**, `CLAUDE.md`가 참조하는 경로에 맞춰 재배치만 했다.
(saferyn과 달리 이 프로젝트의 `CLAUDE.md`는 constitution을 루트에서 참조하므로 `specs/000-`으로
옮기지 않고 루트에 유지했다 — saferyn 구조를 기계적으로 복사하지 않고, 대상 프로젝트의 실제
`CLAUDE.md` 참조 경로를 우선했다.)

```bash
mkdir -p specs/001-parser-models
mv spec.md specs/001-parser-models/spec.md
mv acceptance-map.md specs/acceptance-map.md
```

신규 작성한 2개 파일은 saferyn의 패턴을 참고해 **이 프로젝트의 `spec.md` 수용 기준에서 도출**했다:

- **`specs/001-parser-models/tasks.md`** — saferyn의 Phase/TNNN 형식을 따르되, 진행 표기는
  이 프로젝트 `CLAUDE.md`의 maker/checker 규칙(`[maker-ready]`/`[pass]`/`[fail: 사유]`/
  `[needs-device]`)으로 맞췄다. "테스트 케이스 이관 후에만 구현 시작"이라는 하네스 규칙을
  Phase 순서(Phase 0 스캐폴딩 → Phase 1 테스트 이관 → Phase 2 구현 → Phase 3 검증)에 반영했다.
- **`KICKOFF_PROMPT.md`** — saferyn의 킥오프 가이드를 이 프로젝트의 **maker/checker 이중 세션
  구조**로 번안. maker 세션 첫 프롬프트, checker 세션(반드시 fresh 세션) 첫 프롬프트, 주의사항을
  포함.

세팅 직후 구조:
```
uwb-console-kotlin/
├── CLAUDE.md                        (그대로, 루트 유지)
├── constitution.md                  (그대로, 루트 유지)
├── design.md                        (그대로, 루트 유지)
├── KICKOFF_PROMPT.md                ★ 신규
└── specs/
    ├── acceptance-map.md            (그대로, 이동)
    └── 001-parser-models/
        ├── spec.md                  (그대로, 이동)
        └── tasks.md                 ★ 신규 초안
```

이 시점에 남은 선행 조건(사람이 수행)으로 안내한 것:
1. `_reference/`(Python Flet 원본)와 `_reference_controlee/`(Controlee 앱) 복사
2. `git init`
3. Gradle 프로젝트 스캐폴딩은 tasks.md의 T001로 잡아 maker 세션이 수행

## 4. 참조 원본 복사 확인 + `_reference/tests/` 질문

사용자가 두 폴더를 복사한 뒤 확인을 요청했고, `_reference/tests/`가 무엇인지 질문했다.

**확인 결과**: 두 폴더 모두 잘 복사됐으나 한 단계 더 깊게 중첩되어 있었다
(`_reference/radar_test_console/parser.py` 형태, `_reference_controlee/uwb_controlee_app/app/...`
형태). 문서들이 `_reference/parser.py`, `_reference/tests/` 등 평평한 경로를 참조하므로,
내용은 그대로 두고 한 단계 위로 평탄화했다:

```bash
mv _reference/radar_test_console/* _reference/     && rmdir _reference/radar_test_console
mv _reference_controlee/uwb_controlee_app/* _reference_controlee/ && rmdir _reference_controlee/uwb_controlee_app
```

**`_reference/tests/`에 대한 답변**: 별도로 복사할 대상이 아니라, 이미 복사한
`radar_test_console` 원본 안에 포함된 pytest 단위테스트 폴더다.
- `tests/test_parser.py` — **파서 단위테스트. 001 feature에서 Kotlin으로 이관할 대상.**
- 그 외 `test_ble_oob.py`, `test_oob_parser.py` 등 5개 — Phase 2(BLE OOB) 때 참조.

`CLAUDE.md`의 "parser는 원본 테스트케이스를 Kotlin으로 이관한 뒤에만 구현 시작"이라는 하네스
규칙이 가리키는 파일이 바로 이것이다.

### ⚠ 발견한 불일치: "19 케이스" 표기가 낡음

`pytest --collect-only`로 실제 수집해보니 `test_parser.py`는 **32 케이스**였다
(테스트 함수 28개 + STATE 5종 파라미터화). 원본이 발전하면서(RSSI, target_id, JSON/UCI 라인,
범위초과 판별 테스트 추가) 원본 `README.md`의 "19케이스" 표기가 갱신되지 않았고, 다운로드된
`constitution.md`·`CLAUDE.md`·spec 001·`acceptance-map.md`가 그 낡은 숫자를 그대로 물려받은
상태였음을 확인했다. 이 시점에는 사용자 승인 없이 수정하지 않고 보고만 했다.

## 5. "다음 작업이 뭐야?" — 진행 방식 확인

사용자가 "이제 다음 작업이 뭐야? 준비는 끝난것 같아."라고 질문했다. 다음 작업(tasks.md를
위에서부터 수행)을 설명한 뒤, 진행 전에 두 가지를 `AskUserQuestion`으로 확인했다:

1. **"19 케이스" → 32로 문서 4곳(constitution·CLAUDE.md·spec 001·tasks.md) 표기 갱신할지**
   → 사용자 선택: **"32로 갱신 (Recommended)"**
2. **구현(T001부터)을 이 세션에서 바로 시작할지, 새 세션에서 시작할지, 아직 시작 안 할지**
   → 사용자 선택: **"이 세션에서 바로 시작 (Recommended)"**

## 6. 문서 갱신 (19 → 32)

승인에 따라 5개 문서의 표기를 일괄 수정:
- `constitution.md` — P13 checker 판정 기준 문구
- `CLAUDE.md` — 하네스 규칙 문구, checker 판정 기준 문구
- `specs/001-parser-models/spec.md` — 원본 참조 절, 수용 기준 체크리스트
  (**2026-08-08 갱신** 날짜 병기로 표기 — saferyn의 "기존 스펙 갱신" 컨벤션 적용)
- `specs/001-parser-models/tasks.md` — T101, T301 문구
- `KICKOFF_PROMPT.md` — maker/checker 프롬프트 본문

## 7. Gradle 프로젝트 스캐폴딩 (T001–T002)

`_reference_controlee/`(같은 PC에서 실제 빌드가 검증된 Controlee 앱)의 버전 조합을 그대로
승계해 `:app` 단일 모듈 프로젝트를 생성했다 — 별도로 버전을 조사·검증하는 시간을 아끼기 위한
선택.

**생성한 파일**:
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`
- `app/build.gradle.kts` (Kotlin + Compose Material3, **JUnit5 + kotest** 테스트 스택 —
  `testOptions { unitTests.all { it.useJUnitPlatform() } }`)
- `app/proguard-rules.pro`
- `app/src/main/AndroidManifest.xml` (USB host 권한만 우선 반영 — BLE는 002 feature 범위)
- `app/src/main/java/com/mcandle/uwbconsole/MainActivity.kt`, `ui/ConsoleScreen.kt` (다크 고정
  placeholder — design.md 토큰 매핑은 003 UI feature 범위)
- 패키지 스캐폴딩: `parser/ device/ ble/` (constitution P17: 멀티모듈·DI 프레임워크 금지 →
  단일 모듈 + 패키지 분리로 충분)
- `app/src/test/.../HarnessSmokeTest.kt` — 배선 확인용 스모크 테스트 1건
- `.gitignore` (`_reference/.venv/` 등 원본 사본의 로컬 산출물 제외 포함)

버전: **AGP 9.1.1 / Kotlin 2.2.10 / Gradle 9.3.1 / JUnit5 5.11.4 / kotest 5.9.1**
(이후 사용자가 Android Studio에서 프로젝트를 열면서 AGP가 9.2.1로, 기타 일부 파일이 IDE에 의해
자동 갱신됨 — 의도된 변경으로 간주하고 되돌리지 않음.)

**빌드 환경 이슈**: 이 PC는 PATH에 `java`가 없어 `gradlew` 실행 시 항상
`JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`를 지정해야 했다. 최초 실행 시
`local.properties`의 `sdk.dir` 경로 표기(백슬래시 이스케이프 문제)로 `Invalid file path` 오류가
났고, 슬래시 경로로 수정해 해결했다. 이 사실은 세션 간 지속되는 **memory**(project 타입)에
별도로 기록해 두었다(`build-env-jdk-sdk.md`) — 다음 세션에서 같은 시행착오를 반복하지 않기 위함.

`gradlew test` **BUILD SUCCESSFUL** 확인 후 T001·T002를 `[maker-ready]`로 표기.

## 8. 원본 계약 재확인 → spec 개정 (2026-08-08)

구현 착수 전 `_reference/models.py`·`_reference/parser.py`·`_reference/tests/test_parser.py`
원문을 정독한 결과, spec.md 초안의 Kotlin 매핑 표(`parseLine(s: String): Measurement?`처럼
단순 nullable 반환)로는 32케이스가 요구하는 다음을 표현할 수 없음을 확인했다:
- STATE 라인(세션 이벤트) 파싱 결과
- invalid 라인의 원문·사유 보존
- JSON(Qorvo CLI 펌웨어) 라인 파싱 경로
- 범위 초과 값은 **파싱 실패가 아니라 성공 + 별도 판별 함수**라는 원본 계약

**"원본 참조가 진실의 원천"** 원칙(spec.md 본문에 명시됨)에 따라, spec을 임의로 재해석하지 않고
**날짜 병기 개정 조항**으로 정정했다:

- Kotlin 매핑 표를 원본 `ParseResult(kind, measurement, event, raw, error, ts)` 구조에
  1:1 대응하도록 재작성 (`ParseKind`, `Measurement`, `DeviceEvent`, `SessionState` 등).
- 수용 기준의 "범위 밖 값 → null 반환" 문구를, "범위 밖 값은 파싱 **성공** +
  `isOutOfRange`=true" 로 정정 (원본 계약과 일치).
- 초안에 있던 `LinkState`(앱 연결상태) enum은 파서가 아니라 002(Device 계층) 소관으로 이동한다고
  명시.

이 개정은 **constitution P15**("테스트가 통과하도록 테스트를 약화시키는 행위 금지. 테스트 수정은
spec 변경이 선행되어야 한다")를 지키기 위한 것이었다 — 코드가 아니라 spec을 먼저 고치고,
그 다음에 테스트/구현을 진행했다.

## 9. TDD 순서: 테스트 이관(red) → 구현(green)

하네스 규칙("parser는 원본 테스트케이스를 Kotlin으로 이관한 뒤에만 구현 시작")을 그대로 지켰다.

1. **T101** — `_reference/tests/test_parser.py`의 32케이스를 `app/src/test/.../ParserTest.kt`로
   이관. Python `class Test*` → Kotlin `@Nested inner class Test*`, `@pytest.mark.parametrize`
   → `@ParameterizedTest @ValueSource`. 케이스명·검증 의도를 그대로 유지.
   이 시점에 `parseLine`/`isOutOfRange`는 `TODO()` 스텁이었고, **33건 중 32건이 실패(red)**
   임을 확인 후 다음 단계로 진행했다 (스모크 테스트 1건만 통과 상태가 정상).
2. **T201/T202** — `parser/Models.kt`(데이터 모델), `parser/Parser.kt`(파싱 로직) 구현.
   원본 `parser.py`의 분기 구조·오류 문구를 최대한 1:1로 옮겼다. JSON 파싱은
   `kotlinx-serialization-json`(순수 Kotlin/JVM, `android.*` 아님 — constitution P3 준수)을
   새로 의존성에 추가해 사용.
3. **T301** — `gradlew test` **BUILD SUCCESSFUL**, `ParserTest` **32/32 통과**
   (CliJson 9, Invalid 4, Measurement 9, OutOfRange 3, State 7) + 스모크 1건.
4. **T302** — invalid 4케이스(원문·사유 보존), OutOfRange 3케이스 개별 재확인.
5. **T303** — `parser/` 패키지 내 `import android` grep **0건** 확인
   (constitution P3: parser는 하드웨어·UI 의존 0, JVM 테스트만으로 완결되어야 함).

전 태스크(T001~T303, 9건)를 `tasks.md`에 `[maker-ready]`로 표기하고, 각 항목의 실행 결과를
"기록" 절에 날짜와 함께 한 줄씩 남겼다 — **maker 세션은 `done`으로 표시하지 않는다**는
constitution P12 규칙을 지킨 것이다.

## 10. 다음 단계 안내 (checker 세션)

이 세션(코드 작성자)은 규칙상 스스로 판정할 수 없으므로, **새 fresh 세션**에서
`KICKOFF_PROMPT.md` §3의 checker 프롬프트를 붙여넣어 `[maker-ready]` 9건을
`[pass]`/`[fail: 사유]`로 판정받아야 한다고 안내했다 (constitution P13: checker는 코드를
작성하지 않은 fresh 세션에서 실행). 이후 spec 002(Device 계층: `RadarDevice` 인터페이스 +
`SimulatorDevice`) 작성이 다음 순서로 예정되어 있다.

## 11. Confluence 프로젝트 스코프 연결 설정

세션 중간에 모델을 Fable 5 → Sonnet 5로 전환한 뒤, "지금 설정된 confluence는 어디야?"라는
질문을 받았다.

- 이 프로젝트 안에는 Confluence 관련 설정이 전혀 없음을 확인 (saferyn_portal과 달리
  `docs/confluence/` 발행 컨벤션이 아직 없는 상태였음).
- MCP로 연결된 Atlassian 계정을 조회(`getAccessibleAtlassianResources`)한 결과,
  `claude.ai Atlassian` 커넥터가 **`s-cloud.atlassian.net`** 사이트 하나에만 연결되어 있음을
  확인.

사용자가 다른 사이트(`https://mcandle.atlassian.net/wiki/spaces/~712020145c163f7a7b448fa9f9afee98def11c/folder/261292033`)에
**이 프로젝트만** 연결하고 싶다고 요청 — 나머지 프로젝트는 계속 `s-cloud`를 쓰도록 유지하는
조건이었다.

**판단**: `claude.ai Atlassian` 커넥터는 **계정 전역(user-level)** 연결이라, 그대로 두면서
프로젝트 하나만 다른 사이트로 바꾸는 것은 불가능. 대신 **이 프로젝트에만 스코프된 별도의 MCP
서버**를 추가하는 방식을 택했다:

```bash
claude mcp add --transport http atlassian-mcandle https://mcp.atlassian.com/v1/mcp --scope local
```

- `--scope local`은 `~/.claude.json`의 **이 프로젝트 디렉터리 항목**(`C:/dev/Android/uwb-console-kotlin`)
  안에만 기록되며, git으로 공유되지도 않고 다른 프로젝트에도 영향을 주지 않는다.
- 신규 서버 이름을 `atlassian-mcandle`로 지정해 기존 계정 전역 커넥터(`claude.ai Atlassian`,
  s-cloud)와 완전히 분리했다.
- 엔드포인트는 Atlassian의 지원 종료 공지(2026-06-30 이후 `/v1/sse` 지원 중단, `/v1/mcp`
  Streamable HTTP로 이전 권고)에 따라 처음부터 `/v1/mcp`로 지정했다.

### 인증 과정에서의 혼선 (기록해 둘 가치가 있는 트러블슈팅)

1. `claude mcp add` 직후 `claude mcp list`로 확인하면 `atlassian-mcandle`이
   `! Needs authentication` 상태로 나타난다 — 정상. 이 시점엔 아직 로그인 전이라 사용 불가.
2. 사용자가 `/mcp`를 실행해 재연결을 시도했으나, 로그에는
   `Disconnected from claude.ai Atlassian` → `Reconnected to claude.ai Atlassian`만 찍혔다.
   이는 **기존 계정 전역 커넥터(s-cloud)를 재연결한 것**이었고, 새로 추가한
   `atlassian-mcandle`과는 무관했다. `getAccessibleAtlassianResources`로 재확인한 결과 여전히
   `s-cloud`만 연결되어 있었다.
3. 원인: `atlassian-mcandle`은 **세션이 이미 실행 중인 상태에서** `claude mcp add`로
   추가되었기 때문에, 현재 세션의 `/mcp` 메뉴에는 반영되지 않은 상태였다. `claude mcp list`
   (CLI에서 별도 프로세스로 설정 파일을 직접 읽음)에는 보이지만, 세션 내 `/mcp` 대화형 메뉴는
   **세션 시작 시점에 로드된 서버 목록**만 보여준다.
4. 해결: 세션을 재시작(`/exit` 또는 `Ctrl+C` 두 번 → 같은 폴더에서 `claude` 재실행, 대화
   맥락을 유지하려면 `claude --continue`/`claude -c`)해야 새로 추가한 프로젝트 스코프 서버가
   `/mcp` 메뉴에 나타난다.

이 문서 작성 시점 기준으로 **`atlassian-mcandle`은 아직 인증 전**이며, 세션 재시작 후
`/mcp` → `atlassian-mcandle` 선택 → 브라우저에서 `mcandle.atlassian.net` 워크스페이스로
로그인하는 절차가 남아 있다. (인증 완료 경위는 §15 참고.)

## 12. GitHub 저장소 준비 (다른 기기에서 이어받기)

사용자가 "다른 기기에서 작업을 계속하려 하니 GitHub에 올려달라"고 요청했다.

**발견한 문제**: `_reference/`, `_reference_controlee/`가 각자 자체 `.git`을 가진 저장소
복사본이었다. 이 상태로 커밋하면 git이 "embedded git repository"로 취급해, 다른 기기에서
clone 시 두 폴더가 빈 껍데기로만 나온다 — spec들이 이 경로를 계속 참조하므로 문제.

**1차 시도(차단됨)**: 두 폴더의 `.git`을 삭제해 일반 파일로 평탄화하려 했으나, 시스템 자동
승인 분류기가 "사용자 승인 없이 읽기전용 참조 원본을 삭제하고 검증되지 않은 외부 저장소로
재연결하려 한다"는 이유로 차단했다. (실제로는 두 폴더 내부의 `git remote -v`에서 이미
존재하던 실제 GitHub 원본 — `mcandle-dev/radar_test_console`, `mcandle-dev/uwb_controlee_app`
— 을 읽은 것이었지만, 시스템은 이를 확인할 수 없어 보수적으로 차단.)

**해결(사용자 승인 후)**: `.git` 삭제 대신 **git submodule로 전환** — 커밋 이력을 버리지 않고
동일 커밋(`_reference`=`01b4c7d`, `_reference_controlee`=`e36272f`)을 정확히 참조하도록 재구성:
```bash
rm -rf _reference _reference_controlee
git submodule add https://github.com/mcandle-dev/radar_test_console.git _reference
git submodule add https://github.com/mcandle-dev/uwb_controlee_app.git _reference_controlee
cd _reference && git checkout codex/fix/oob-scan-timing   # 원래 브랜치로 고정
```

이어서 `git init`, 커밋 작성자 정보 설정(기존 두 저장소 커밋 이력에서 쓰던
`changhyun chun <mcandle.dev@gmail.com>`으로 통일), `https://github.com/mcandle-dev/uwb-console-kotlin`
(사용자가 미리 만들어 둔 빈 저장소)에 push까지 진행했다.

**검증**: 임시 폴더에 `git clone --recurse-submodules`로 실제 clone해보고, 서브모듈이
올바른 커밋으로 채워지는지, `gradlew test`까지 성공하는지 전 과정을 시뮬레이션해 확인한 뒤
임시 폴더는 삭제했다.

## 13. specs 002~005 초안 작성

사용자가 "specs에 전체 내용이 다 작성되어 있지 않은 것 같다"고 지적했다. 확인해보니
`specs/acceptance-map.md`(사용자가 미리 준비해 둔 파일)는 원본 검수기준 8항목을 **001~005**
5개 feature에 매핑해두고 있었는데, 001만 만들고 나머지(002 Device, 003 UI, 004 BLE OOB,
005 실물 안정성)는 spec 자체가 없는 상태였다.

`_reference/radar_device.py`, `ble_oob.py`, `oob_parser.py`, `oob_params.py` 등 원본을
다시 정독해 002~005의 `spec.md`/`tasks.md`를 도출했다. 이 과정에서 두 가지를 확정/발견:

- **`UciSerialDevice`(raw UCI 프로토콜 직접 구동) 비범위 확정** — constitution P10이 데이터
  계약을 `DIST:/ANGLE:` 라인 기반으로 고정하므로, 원본의 세 Device 구현 중 `QorvoSerialDevice`
  (라인 기반)만 포팅 대상이고 `UciSerialDevice`는 대상이 아님을 002 spec에 명시.
- **⚠ design.md와 원본의 실제 불일치 발견** — 원본 앱엔 "세션 타임라인 바"(SLEEP→BLE_ADV→
  BLE_CONN→OOB_DONE→RANGING 단계별 색상 표시, "어느 단계에서 멈췄는지" 진단하는 핵심 가치로
  문서화됨)가 있는데, `design.md`(사용자가 미리 준비한 파일) 레이아웃에는 이 컴포넌트가
  누락되어 있었다. 임의로 하나를 택하지 않고 `AskUserQuestion`으로 확인 →
  **사용자가 "추가" 선택** → `design.md`에 §3.1(세션 타임라인, `accent.info` 토큰 신설 포함)을
  **2026-08-08 날짜 병기로 개정**한 뒤 003 spec/tasks에 반영했다.

작성 완료 후 `git add`·commit·push까지 진행 (`specs 002~005 초안 작성` 커밋).

## 14. 새 노트북으로 작업 이관

사용자가 다른 노트북에서 `git clone`(서브모듈 포함) 후 Claude Code를 실행했다. 이 대화
세션은 여전히 원래 PC에 묶여 있어 새 노트북에는 직접 개입할 수 없었으므로, **새 세션에
붙여넣을 프롬프트를 텍스트로 제공**하는 방식으로 안내했다:

1. 새 노트북에서 `gradlew test`가 처음에 실패 → 원래 PC와 동일하게 JAVA_HOME/`local.properties`
   문제일 가능성이 높다고 안내, 새 노트북의 Claude Code 세션이 스스로 진단·수정하도록
   위임(원격으로 직접 고칠 수 없으므로 "그 세션에게 시켜라" 방식) → 성공.
2. 001의 checker 판정은 **새 노트북 세션이 이상적** — "코드를 작성하지 않은 fresh 세션"이라는
   constitution P13 조건과 정확히 일치하기 때문. `KICKOFF_PROMPT.md` §3 checker 프롬프트에
   "빌드 먼저 고치기" 단계를 앞에 붙여 전달.
3. 이후 "새 노트북에서 계속 작업하겠다"는 요청에, CLAUDE.md 순서대로 읽고 현재 상태
   (001 완료·checker 대기, 002~005 초안·승인 대기)를 스스로 파악해 이어갈 수 있는
   **인계용 프롬프트**를 별도로 제공. Confluence(`atlassian-mcandle`)는 원래 PC에만 저장된
   로컬 스코프 설정이라 새 노트북엔 없다는 점, 작업 후 반드시 `git push`로 동기화해야 한다는
   점을 함께 안내했다.

## 15. Confluence 인증 완료 + 이 문서 게시

이 문서를 "confluence에 업데이트해달라"는 요청을 받아, 원래 PC 세션에서
`mcp__atlassian-mcandle__authenticate`로 OAuth 인증 URL을 발급 → 사용자가 브라우저에서
mcandle.atlassian.net으로 승인 완료. 이후 이 문서 자체를 최신 상태(§12~14)로 갱신한 뒤
`createConfluencePage`로 게시했다 (부모: 사용자가 지정한 폴더, ID `261292033`).

## 16. 부록 — 세션 중 사용한 주요 명령어

```bash
# 1) saferyn_portal 구조 확인
Glob/Bash 로 .specify, .claude, specs 폴더 존재 여부 확인 → 존재하지 않음 확인

# 2) uwb-console-kotlin 파일 재배치
mkdir -p specs/001-parser-models
mv spec.md specs/001-parser-models/spec.md
mv acceptance-map.md specs/acceptance-map.md

# 3) 참조 원본 폴더 평탄화 (한 단계 깊은 중첩 해소)
mv _reference/radar_test_console/* _reference/
rmdir _reference/radar_test_console
mv _reference_controlee/uwb_controlee_app/* _reference_controlee/
rmdir _reference_controlee/uwb_controlee_app

# 4) 원본 파서 테스트 실측 (19 → 32 발견)
cd _reference && ./.venv/Scripts/python.exe -m pytest tests/test_parser.py --collect-only -q

# 5) Gradle 빌드 (이 PC 전용: JAVA_HOME 지정 필요)
JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew test --console=plain

# 6) Confluence 프로젝트 스코프 MCP 서버 추가
claude mcp add --transport http atlassian-mcandle https://mcp.atlassian.com/v1/mcp --scope local
claude mcp list   # 인증 상태 확인

# 7) submodule 전환 + GitHub push
rm -rf _reference _reference_controlee
git submodule add https://github.com/mcandle-dev/radar_test_console.git _reference
git submodule add https://github.com/mcandle-dev/uwb_controlee_app.git _reference_controlee
git remote add origin https://github.com/mcandle-dev/uwb-console-kotlin.git
git push -u origin main

# 8) clone 검증 (다른 기기 시뮬레이션)
git clone --recurse-submodules https://github.com/mcandle-dev/uwb-console-kotlin.git <임시폴더>
```

## 17. 최종 산출물 스냅샷 (이 문서 게시 시점)

```
uwb-console-kotlin/                    (https://github.com/mcandle-dev/uwb-console-kotlin)
├── CLAUDE.md / constitution.md / design.md / KICKOFF_PROMPT.md
├── .gitignore / .gitmodules / local.properties(gitignore 대상)
├── settings.gradle.kts / build.gradle.kts / gradle.properties
├── gradle/libs.versions.toml
├── app/
│   ├── build.gradle.kts / proguard-rules.pro
│   └── src/
│       ├── main/java/com/mcandle/uwbconsole/
│       │   ├── MainActivity.kt / ui/ConsoleScreen.kt
│       │   └── parser/{Models.kt, Parser.kt}         ← 001 구현
│       └── test/java/com/mcandle/uwbconsole/parser/
│           ├── HarnessSmokeTest.kt
│           └── ParserTest.kt                          ← 32케이스, 전체 green
├── specs/
│   ├── acceptance-map.md
│   ├── 001-parser-models/{spec.md, tasks.md}          ← 전 태스크 [maker-ready]
│   ├── 002-device-layer/{spec.md, tasks.md}           ← 초안, 승인 대기
│   ├── 003-ui-radar-canvas/{spec.md, tasks.md}        ← 초안, 승인 대기 (세션 타임라인 포함)
│   ├── 004-ble-oob/{spec.md, tasks.md}                ← 초안, 승인 대기
│   └── 005-usb-stability/{spec.md, tasks.md}          ← 초안, 승인 대기
├── docs/confluence/dev-guide/                         ← 이 문서
├── _reference/            (git submodule, 읽기 전용, mcandle-dev/radar_test_console)
└── _reference_controlee/  (git submodule, 읽기 전용, mcandle-dev/uwb_controlee_app)
```

**상태**: 001 구현 완료(`[maker-ready]`) — checker 판정은 새 노트북 세션에 위임됨(§14).
002~005는 spec 초안만 존재, 구현 미착수. GitHub push 및 다른 기기 clone 검증 완료.
Confluence(`atlassian-mcandle`) 인증 완료, 이 문서 게시로 마무리.

## 18. 전체 진행 현황 정리 (Phase 1~4 = specs 002~005)

사용자가 "전체 phase1~4까지 진행하는 것을 정리해달라"고 요청했다. constitution.md의
"Phase 1: Controller 포팅 + USB 연결"이 프로젝트 전체 범위이고 그 안에서
`acceptance-map.md`가 검수기준 8항목을 001~005 feature로 쪼개놓은 구조이므로, 남은
**4개 feature(002~005)를 Phase 1~4로** 매핑해 정리했다.

### 운영 규칙 (전 phase 공통, 재확인)
- maker 세션: tasks.md를 위에서부터 구현 → 완료해도 `[maker-ready]`까지만
- checker 세션: 코드를 작성하지 않은 fresh 세션에서만 판정
- 스펙에 없는 건 구현 안 함, 코드와 spec이 어긋나면 spec을 날짜 병기로 먼저 고침

### ⚠ 확인된 블로커
001의 checker 판정이 아직 반영되지 않았다. §14에서 새 노트북 세션에 checker 역할을 위임했으나,
GitHub 최신 상태를 pull해 확인한 결과 `specs/001-parser-models/tasks.md`가 여전히 전 항목
`[maker-ready]`이고 `[pass]` 갱신이 push되지 않았다 — 002 착수의 명시적 선행 조건
(002 tasks.md: "선행 조건: 001 checker `[pass]` 완료")이 아직 충족되지 않은 상태.

### Phase별 요약

| Phase | Feature | 핵심 내용 | 상태 | 태스크 | 선행 조건 |
|---|---|---|---|---|---|
| (완료) | 001-parser-models | 파서/모델 (32케이스 TDD) | 구현 완료, checker 대기 | 9/9 maker-ready | — |
| 1 | 002-device-layer | `RadarDevice` 인터페이스 + `SimulatorDevice`(완전구현) + `UsbSerialDevice` | spec 초안, 미착수 | 12개 전부 `[ ]` | 001 checker `[pass]` |
| 2 | 003-ui-radar-canvas | RadarCanvas·측정패널·로그패널·세션타임라인 | spec 초안, 미착수 | 16개 전부 `[ ]` | 002 checker `[pass]` |
| 3 | 004-ble-oob | `BleOobChannel` central 역할, 바이트 계약 | spec 초안, 미착수 | 13개 전부 `[ ]` | 002 checker `[pass]` |
| 4 | 005-usb-stability | 실물 하드닝 + 최종 검수기준 8항목 확인 | spec 초안, 미착수 | 9개 대부분 `[needs-device]` | 002·003 checker `[pass]` |

**의존 관계**: 002가 003·004 공통 전제. 003·004는 서로 독립이라 병렬 가능. 005는 002·003
완료 후 실물 하드닝 단계.

### 다음 액션
1. 001 checker 판정부터 마무리 (fresh 세션 필요)
2. `[pass]` 확인되면 002(Device 계층) spec 승인 → 구현 착수
3. 002 완료 후 003·004 병렬 진행, 마지막 005로 마무리

### 이후 운영 방침 (2026-08-08 확정)
이 시점부터 **실제 빌드·구현 작업은 새 노트북 세션에서 진행**하고, 이 세션(원래 PC)은
**Confluence 문서 갱신 전담**으로 역할을 분리했다. 이 문서의 이후 갱신은 새 노트북 쪽
진행 상황을 반영하는 방식으로 이어진다.
