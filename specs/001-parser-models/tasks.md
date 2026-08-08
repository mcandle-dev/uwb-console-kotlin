# 001 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **초안 (승인 대기)** — spec.md 수용 기준과 CLAUDE.md 하네스 규칙에서 도출.
> 새 작업 추가·변경은 spec 갱신이 선행되어야 한다 (constitution P15).
>
> ⚠ 선행 조건: `_reference/` (Python Flet 원본)가 저장소에 있어야 T101 수행 가능.

## Phase 0: 프로젝트 스캐폴딩 (첫 feature 이므로 포함)
- [pass] T001 Gradle 단일 모듈 Android 프로젝트 생성 — Kotlin + Compose(Material3), 패키지 `parser/ device/ ble/ ui/` (constitution P17: 멀티모듈·DI 프레임워크 금지)
- [pass] T002 JUnit5 + kotest assertions 테스트 의존성 구성, `gradlew test` 빈 실행 확인

## Phase 1: 테스트 이관 (구현 착수 금지 — 하네스 규칙)
- [pass] T101 `_reference/tests/test_parser.py` 파서 32 케이스를 Kotlin 테스트로 이관 — 이 시점에는 전부 실패(red) 상태가 정상

## Phase 2: 구현
- [pass] T201 `Measurement`·`DeviceEvent`·`ParseResult`·`SessionState`·`ParseKind` 모델 (spec.md Kotlin 매핑 표 2026-08-08 개정판 준수 — 초안의 `LinkState` 는 002 로 이동)
- [pass] T202 `parseLine(line, ts): ParseResult` + `isOutOfRange(m)` — 예외 던지지 않음 (P8), JSON 경로는 kotlinx-serialization

## Phase 3: 검증
- [pass] T301 `gradlew test` — 32 케이스 전부 통과
- [pass] T302 깨진 입력에서 `kind=INVALID` + 원문·사유 보존, 범위 밖은 파싱 성공 + `isOutOfRange` 확인 (spec 2026-08-08 정정 조항)
- [pass] T303 `parser/` 패키지에 `android.*` import 0건 (checker 가 grep 으로 재확인)

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 T001: `:app` 단일 모듈 생성 (AGP 9.1.1/Kotlin 2.2.10/Gradle 9.3.1 — Controlee 검증 조합 승계), `gradlew test` BUILD SUCCESSFUL
- 2026-08-08 T002: JUnit5(5.11.4)+kotest(5.9.1) 구성, HarnessSmokeTest 1건 실행·통과 (test-results XML 확인)
- 2026-08-08 T101: ParserTest.kt 로 32케이스 이관 (@Nested 5클래스, STATE 5종은 @ParameterizedTest), 스텁 상태에서 33건 중 32건 실패(red) 확인
- 2026-08-08 T201/T202: Models.kt + Parser.kt 구현 (원본 parser.py 분기·오류 문구 1:1, JSON 은 kotlinx-serialization-json 1.8.1) → 전건 green
- 2026-08-08 T301: `gradlew test` BUILD SUCCESSFUL — ParserTest 32/32 통과 (CliJson 9, Invalid 4, Measurement 9, OutOfRange 3, State 7) + 스모크 1
- 2026-08-08 T302: invalid 4케이스(원문·사유 보존) + OutOfRange 3케이스 green 으로 확인
- 2026-08-08 T303: `parser/` 내 `import android` grep 0건 (maker 자체 확인 — checker 재검증 필요)
- 2026-08-08 checker 판정: 전 항목 [pass]. 근거 — (a) `gradlew test --rerun-tasks` 33/33 green (ParserTest 32 + 스모크 1, test-results XML 로 계수 확인); (b) `_reference/tests/test_parser.py`(서브모듈 미초기화 상태여서 checker 가 `git submodule update --init _reference` 수행 후 대조) 32케이스와 케이스명·입력·단언 1:1 일치 확인, 반올림(-12.60→-13)·UNKNOWN 폴백·원문/사유 보존 계약 동일; (c) parser/ 패키지 android.* import 0건 grep 재확인; (d) 패키지 4종(parser/device/ble/ui) 존재, 단일 모듈 확인. 참고(코드 미수정): settings.gradle.kts 에 `include(":app")` 중복 1줄 — 무해하나 maker 가 다음 작업 시 정리 권장.
