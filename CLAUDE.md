# CLAUDE.md — UWB Console (Kotlin/Android)

## 프로젝트 개요
Python Flet 기반 UWB 레이더 테스트 콘솔(`_reference/`)을
Kotlin + Jetpack Compose 안드로이드 앱으로 포팅한다.
Phase 1: Controller 포팅 + 폰 USB-OTG 로 DWM3001CDK 연결.

## 반드시 먼저 읽을 것 (순서대로)
1. `constitution.md` — 불변 원칙. 모든 판단의 최상위.
2. 현재 작업 중인 `specs/NNN-*/spec.md` 와 `tasks.md`
3. `design.md` — UI 작업 시
4. `_reference/README.md` + 해당 원본 소스 — 포팅 대상 이해
5. `_reference_controlee/` — BLE OOB 작업 시 (프로토콜 진실의 원천)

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
