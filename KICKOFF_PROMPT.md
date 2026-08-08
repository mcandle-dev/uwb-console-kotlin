# Claude Code 시작 가이드 — UWB Console (Kotlin/Android)

## 1. 준비 (1회, 사람이 수행)
```
1) _reference/           ← Python Flet 원본(radar_test_console) 복사
2) _reference_controlee/ ← Controlee 안드로이드 앱(uwb_controlee_app) 복사
3) git init  (선택이지만 권장)
4) claude 실행
```

## 2. maker 세션 첫 프롬프트 (아래를 그대로 붙여넣기)

---

이 프로젝트는 Spec-Driven Development 로 진행한다.
CLAUDE.md 의 "반드시 먼저 읽을 것" 순서대로 문서를 읽어라
(constitution.md → specs/001-parser-models/spec.md + tasks.md → design.md → _reference/README.md).
그다음 specs/001-parser-models/tasks.md 를 위에서부터 순서대로 수행하라.
- 태스크 완료 표기는 [maker-ready] 까지만 (절대 done/pass 금지)
- 각 태스크마다 관련 테스트를 실행하고 결과를 tasks.md 에 한 줄 기록
- parser 는 원본 32 테스트케이스 이관(red) 후에만 구현 시작

---

## 3. checker 세션 (반드시 fresh 세션에서)

---

너는 checker 세션이다. 이 세션은 코드를 작성하지 않았다는 전제로 동작한다.
specs/001-parser-models/tasks.md 의 [maker-ready] 항목을
(a) tasks.md 수용 기준 (b) parser 32 케이스 (c) specs/acceptance-map.md
기준으로 [pass] 또는 [fail: 사유] 로 갱신하라.
구현 코드를 직접 고치지 마라 — 판정과 사유 기록만 한다.

---

## 4. 주의
- `_reference/`, `_reference_controlee/` 는 읽기 전용 — 절대 수정 금지
- 시뮬레이터(SimulatorDevice) 우선. 실기기 확인 항목은 [needs-device] 로 사람에게 넘김
- 스펙과 다른 구현이 필요하면 코드가 아니라 spec 문서를 먼저 고치고 승인받을 것
- 빌드·설치·logcat 은 Android Studio 에서 사람이 수행 (Claude 는 gradlew test 까지)
