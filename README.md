# UWB Console (Kotlin / Android)

DWM3001CDK(Qorvo UWB 보드)를 폰에 USB-OTG 로 물려 **거리·각도를 실시간으로 보는 bring-up 테스트 콘솔**이다.
Python Flet 로 만든 PC 도구([radar_test_console](https://github.com/mcandle-dev/radar_test_console))를
Kotlin + Jetpack Compose 안드로이드 앱으로 포팅했다.

이 앱은 UWB 세션에서 **Controller** 역할을 맡고, 상대(Controlee)는 별도 폰 앱
([uwb_controlee_app](https://github.com/mcandle-dev/uwb_controlee_app))이다.
세션 파라미터는 BLE OOB(Out-Of-Band)로 교환한다.

> **장비가 없어도 전부 돌아간다.** 시뮬레이터가 1급 구현체라, 보드도 상대 폰도 없이
> 앱 전체 흐름(스캔 → OOB → ranging → 레이더 표시)을 확인할 수 있다.

---

## 목차

- [화면](#화면)
- [주요 기능](#주요-기능)
- [동작 모드 — 시뮬 / 실물 4조합](#동작-모드--시뮬--실물-4조합)
- [빠른 시작](#빠른-시작)
- [하드웨어 연결 (DWM3001CDK)](#하드웨어-연결-dwm3001cdk)
- [아키텍처](#아키텍처)
- [프로젝트 구조](#프로젝트-구조)
- [테스트](#테스트)
- [개발 워크플로 (SDD)](#개발-워크플로-sdd)
- [문서 지도](#문서-지도)
- [기여 규칙](#기여-규칙)
- [현재 상태](#현재-상태)

---

## 화면

```
┌──────────────────────────────────────┐
│ UWB Console  [SIM]            ⚙ 설정 │  TopBar 1행 — 제목·모드칩·설정
│ [연결] [OOB]          [START] [STOP] │  TopBar 2행 — 컨트롤
├──────────────────────────────────────┤
│ SLEEP  BLE_ADV  BLE_CONN  OOB_DONE … │  세션 타임라인 (어디서 멈췄나)
├──────────────────────────────────────┤
│                                      │
│            레이더 (반원 폴라뷰)        │  RadarCanvas
│         링 4개 · 각도 가이드 · 트레일   │
│                                      │
├──────────────────────────────────────┤
│  DIST 146cm   ANGLE -28°   TARGETS 3 │  측정 패널
│  수신율 30.0Hz · 파싱실패 0 · 평균 …  │
├──────────────────────────────────────┤
│ 로그 (157)          저장     접기 ▼  │  로그 패널 (최근 200줄)
└──────────────────────────────────────┘
```

화면 각 영역의 의미는 [`docs/user_guide/screen-guide.md`](docs/user_guide/screen-guide.md) 참고.

## 주요 기능

- **실시간 폴라 레이더** — 반원 뷰, 링 4등분(최대 300 cm), −60°~+60° 각도 가이드,
  최근 10점 페이드 트레일, 새 측정마다 200 ms 위치 애니메이션
- **세션 타임라인** — `SLEEP → BLE_ADV → BLE_CONN → OOB_DONE → RANGING` 5단계를
  색으로 표시. **어느 칩이 빨간지로 실패 지점을 즉시 특정**한다 (원본 도구의 핵심 진단 기능)
- **BLE OOB 3모드** (v2) — 폰과 주소·세션 정보를 교환하는 방식을 런타임에 선택:
  스캐너(v1 GATT)·비컨 관찰·광고 송출. 아래 "동작 모드" 참조
- **USB 안정화** — 수신 워치독, 케이블 분리/복귀 자동 재연결(2 s 간격),
  친화적 오류 문구(권한/기기없음/드라이버없음/점유중 구분), 로그 파일 저장
- **런타임 모드 전환** — UWB·BLE 를 각각 시뮬/실물로. 재빌드·재설치 없이 앱 안에서 전환
- **깨진 데이터 내성** — 오염된 UART 라인이 들어와도 앱이 죽지 않는다. 파싱 실패는 카운터로만 표시

## 동작 모드 — 시뮬 / 실물 4조합

⚙ 설정에서 **UWB(레이더)** 와 **BLE(OOB)** 를 따로 고른다. 선택은 저장되고 앱 재시작 후에도 유지된다.

| UWB | BLE | 필요 장비 | 쓰는 상황 |
|---|---|---|---|
| SIM | SIM | 없음 | 화면·흐름만 확인 (기본값) |
| SIM | 실물 | Controlee 폰 | 보드 없이 **OOB 프로토콜만** 검증 |
| 실물 | SIM | DWM3001CDK + OTG | 폰 없이 **보드 스트리밍만** 검증 |
| 실물 | 실물 | 둘 다 | 실제 측정 |

빌드 플레이버(`sim` / `hw`)는 **최초 실행 기본값**만 정한다. 모드를 바꾸려고 다시 빌드하지 않는다.
상태 칩은 **한쪽이라도 시뮬이면 주황색**이라, 가짜 데이터를 실측으로 오인할 일이 없다.

### OOB 교환 방식 (v2 — 4모드)

같은 설정 화면에서 폰과 정보를 주고받는 **방식**도 고른다. **폰 앱(uwb_controlee_app)의
모드와 짝이어야 동작**하며, 짝이 어긋나면 오류 대신 "광고 없음" 안내가 뜬다.

| 콘솔 | 폰 앱 | BLE 방향 | 특징 |
|---|---|---|---|
| 스캐너 (v1) | 광고(GATT) | 폰→콘솔 | 검증된 v1 방식 — 회귀 기준 |
| 비컨 관찰 | 비컨 | 폰→콘솔 | 연결 없음 — 광고 수신 즉시 반영 |
| 광고 송출 | 스캐너 | **콘솔→폰** | 콘솔이 보드 정보를 광고 + 폰 비컨 관찰 병행 — 폰이 다가오면 자동으로 세션 성립 |
| **자동 연결 대기** | 자동(모드 4) | 양방향 (연결) | 콘솔이 광고로 폰을 부르고 폰이 연결해 정보 교환. **iPhone 지원의 유일한 방식** — 크로스 플랫폼 목표 시나리오 |

콘솔의 Phase 2 정체성은 **송출자(광고로 폰을 부르는 쪽)**다 — 스캐너는 v1 호환용으로 유지된다.
바이트 계약은 `docs/oob/BLE_OOB_인터페이스_사양서.md` (v0.5, 이 리포가 마스터).

## 빠른 시작

### 요구사항

| 항목 | 값 |
|---|---|
| Android Studio | AGP 9.2.1 을 지원하는 버전 |
| JDK | 11 (`sourceCompatibility` / `targetCompatibility`) |
| Gradle | 9.4.1 (wrapper 포함) |
| minSdk / targetSdk / compileSdk | 31 / 36 / 36.1 |
| 언어·UI | Kotlin 2.2.10 · Compose BOM 2026.02.01 · Material3 |

### 클론

참조 원본 2개가 **git submodule** 로 붙어 있다. 함께 받아야 한다.

```bash
git clone --recurse-submodules <this-repo>
# 이미 클론했다면
git submodule update --init _reference
git submodule update --init _reference_controlee
```

### 빌드 · 실행

```bash
./gradlew assembleSimDebug        # 시뮬레이터 기본값 (권장)
./gradlew assembleHwDebug         # 실물 기본값
./gradlew testSimDebugUnitTest    # JVM 단위테스트
```

Android Studio 에서는 Build Variant 를 `simDebug` 로 두고 실행하면 장비 없이 바로 동작한다.

사용법은 [`docs/user_guide/README.md`](docs/user_guide/README.md),
문제가 생기면 [`docs/user_guide/troubleshooting.md`](docs/user_guide/troubleshooting.md) 를 본다.

## 하드웨어 연결 (DWM3001CDK)

- **데이터 지원 USB-OTG 케이블**이 필요하다 (충전 전용 케이블은 인식되지 않는다).
- 보드에는 USB 포트가 2개이고 역할이 다르다:

| 포트 | VID | 특징 |
|---|---|---|
| J-Link OB (디버거/프로그래밍) | `0x1366` | PC 에 꽂으면 `JLINK` 드라이브가 마운트됨 |
| 모듈 네이티브 USB (nRF CDC) | `0x1915` | 드라이브 없이 시리얼만 열거 |

  앱은 두 VID 를 모두 인식한다(`app/src/main/res/xml/usb_device_filter.xml`).
  다만 **펌웨어가 데이터를 어느 UART 로 내보내는지는 별개**라, 한쪽에서 데이터가 없으면
  반대 포트로 바꿔 꽂는다.
- 첫 연결 시 USB 권한 다이얼로그에서 *"이 USB 기기에 항상 열기"* 를 체크하면
  이후 케이블을 꽂을 때마다 자동으로 연결된다.

## 아키텍처

단일 모듈, 4개 패키지의 단방향 의존 구조다. **경계 위반은 실패로 간주한다.**

```
        ui/  (Compose + ViewModel)
         │  StateFlow 만 구독 — USB/BLE 타입을 모른다
         ▼
device/  (RadarDevice)      ble/  (BleOobChannel)
         │  순수 함수 호출        │
         ▼                        ▼
              parser/  (순수 Kotlin 함수)
```

핵심 규칙 (전문은 [`constitution.md`](constitution.md)):

- **P1** — `ui/` 는 `android.hardware.usb` · `android.bluetooth` · usb-serial 을 import 하지 않는다.
  구현체 선택은 `device/DeviceFactory.kt` · `ble/BleChannelFactory.kt` 팩토리를 거친다.
- **P2** — 콜백에서 UI 를 만지지 않는다. 디바이스 구현체는 **Flow emit 만** 한다.
- **P4 / P5** — 모든 데이터 소스는 `RadarDevice`, 모든 BLE 는 `BleOobChannel` 뒤에 둔다.
  Phase 2(Beacon)·Phase 3(제조사 SDK)로 교체돼도 UI·Parser 는 한 줄도 바뀌지 않아야 한다.
- **P6** — 시뮬레이터 우선. 소스 수정 없이 전환한다 (설정/플레이버).
- **P7** — 디바이스 I/O 는 전용 CoroutineScope. 종료는 `stop flag → cancel/join → close`. 좀비 금지.
- **P8** — 깨진 UART 데이터에도 앱은 죽지 않는다. 파서는 실패를 값으로 반환한다.
- **P9** — UI 갱신은 conflate 된 StateFlow + 50 ms 펌프로 스로틀 (원본 타이머 승계).

데이터 흐름:

```
UART 라인 → LineAssembler → LineRouter → parseLine()
                                            ├─ Measurement → ViewModel 버퍼
                                            └─ DeviceEvent → 세션 타임라인
                                                   ▲
                            BleOobChannel.events ──┘   (혼합 모드에서 같은 타임라인에 합류)

ViewModel: 내부 버퍼 ──(50ms 펌프)──> ConsoleUiState(StateFlow) ──> Compose
```

## 프로젝트 구조

```
app/src/main/java/com/mcandle/uwbconsole/
├─ AppSettings.kt              # 시뮬/실물 조합 모델 + SharedPreferences 영속화
├─ MainActivity.kt             # 팩토리 주입 · 권한 · USB 자동재연결기 배선
├─ parser/                     # 순수 함수 (안드로이드 의존 0)
│  ├─ Models.kt                #   Measurement / DeviceEvent / SessionState
│  └─ Parser.kt                #   parseLine() — 원본 32 케이스 이관
├─ device/                     # UWB 데이터 소스
│  ├─ RadarDevice.kt           #   인터페이스 (Flow 3종)
│  ├─ SimulatorDevice.kt       #   하네스 구현 (1급 시민)
│  ├─ UsbSerialDevice.kt       #   실물 — 텍스트 라인 CLI 펌웨어용
│  ├─ UciSerialDevice.kt       #   실물 — UCI 바이너리 (DW3_QM33 SDK, 실측 경로)
│  ├─ UsbPortOpener.kt         #   포트 열기·권한 공통 헬퍼 (두 경로 공용)
│  ├─ uci/                     #   UCI 스택 (파라미터·패킷·클라이언트·RANGE_DATA)
│  ├─ WatchdogRadarDevice.kt   #   수신 워치독 데코레이터
│  ├─ UsbAutoReconnector.kt    #   분리/복귀 자동 재연결
│  ├─ UsbPermission.kt         #   런타임 권한 (suspend)
│  ├─ LineAssembler.kt         #   청크 → 라인 재조립
│  ├─ LineRouter.kt            #   라인 → 측정/이벤트/로그 분기
│  ├─ LogFileWriter.kt         #   로그 파일 저장
│  ├─ FriendlyUsbError.kt      #   오류 문구 변환
│  └─ DeviceFactory.kt         #   구현체 선택 + ensureUsbPermission()
├─ ble/                        # BLE OOB
│  ├─ BleOobChannel.kt         #   인터페이스 (Flow 5종)
│  ├─ SimulatorBleOobChannel.kt#   하네스 구현
│  ├─ AndroidBleOobChannel.kt  #   실물 central (Scanner + GATT)
│  ├─ OobParser.kt / OobParams.kt  # 7B 페이로드 파싱·상수
│  └─ BleChannelFactory.kt     #   구현체 선택
└─ ui/                         # Compose + ViewModel
   ├─ ConsoleViewModel.kt      #   50ms 펌프 · 런타임 구현체 교체(flatMapLatest)
   ├─ ConsoleScreen.kt         #   TopBar · 측정 패널 · 로그 패널
   ├─ SettingsDialog.kt        #   시뮬/실물 · 보드 통신 방식 설정
   ├─ OobAutoStart.kt          #   OOB 수신 → ranging 자동 시작 게이트
   ├─ SessionTimeline.kt / TimelineLogic.kt
   ├─ RadarCanvas.kt / RadarMath.kt
   └─ theme/                   #   다크 고정 토큰
```

## 테스트

JVM 단위테스트 (JUnit5 + kotest assertions) — 최근 전체 실행 기준 **142건 green**.
안드로이드 의존이 없는 계층만 대상으로 한다.

```bash
./gradlew testSimDebugUnitTest
```

| 영역 | 내용 |
|---|---|
| `parser/` | 원본 32 케이스 이관 — 정상/결측/오염/경계값 |
| `device/` | LineAssembler, LineRouter, SimulatorDevice, 워치독, 로그저장, 오류문구 |
| `ble/` | OOB 페이로드 파싱(LE·바이트 순서·전방호환), 시뮬 채널 전 흐름·실패모드·좀비 |
| `device/uci/` | APP_CONFIG **바이트 스냅샷**, 주소 변환, 패킷 조립·PBF, RANGE_DATA 디코딩, 명령-응답·타임아웃 |
| `ui/` | 폴라 좌표 변환 스냅샷, 타임라인 상태 판정 (순수 함수만) |

실기기 확인이 필요한 항목은 `specs/*/tasks.md` 에 **`[needs-device]`** 로 표시돼 있다.

## 개발 워크플로 (SDD)

Spec-Driven Development — **코드보다 문서가 먼저**다. feature 디렉터리는 문서 3종을 모두 갖는다.

| 문서 | 답하는 질문 |
|---|---|
| `spec.md` | **무엇을·왜** — 범위, 계약 표, 수용 기준 |
| `plan.md` | **어떻게** — 설계 결정, 영향 파일, 검증 전략, 리스크, 버린 대안 |
| `tasks.md` | **순서** — 실행 태스크 + `## 기록` 절 |

**maker / checker 루프**로 진행한다:

- **maker** — tasks.md 를 위에서부터 수행. 완료 표기는 `[maker-ready]` 까지만 (`done` 금지)
- **checker** — 코드를 작성하지 않은 fresh 세션에서만. `[pass]` / `[fail: 사유]` 판정만 하고
  구현 코드는 고치지 않는다

원본(`_reference*`)과 구현이 다르면 **원본이 옳다**. 다르게 가야 하면 spec 을 먼저 고친다.

## 문서 지도

| 경로 | 대상 | 내용 |
|---|---|---|
| [`constitution.md`](constitution.md) | 개발자·에이전트 | **불변 원칙 P1~P17** — 모든 판단의 최상위 |
| [`design.md`](design.md) | 개발자 | UI 진실원천 — 테마 토큰, 레이아웃, 캔버스 사양 |
| [`specs/`](specs) | 개발자 | feature 001~006 의 spec / plan / tasks |
| [`specs/acceptance-map.md`](specs/acceptance-map.md) | checker | 원본 검수기준 ↔ feature 매핑 (최종 판정표) |
| [`docs/dev_guide.md`](docs/dev_guide.md) | **개발자(신규 포함)** | 아키텍처·구조도·파일 설명·레이어 인터페이스·변경 시나리오별 가이드 |
| [`docs/uwb_dev_guide.md`](docs/uwb_dev_guide.md) | **임베디드 입문자** | UWB 보드 인터페이스 개발 — 물리 계층·프레이밍·UCI·파라미터 정합·오류 대체 방안·브링업 |
| [`docs/CHANGELOG.md`](docs/CHANGELOG.md) | 전체 | 날짜별 변경 이력 |
| [`docs/TODO.md`](docs/TODO.md) | 다음 작업자 | **007 인수인계** — 현재 상태·작업 순서·함정·실기기 절차 |
| [`docs/user_guide/`](docs/user_guide) | **앱 사용자** | 사용 매뉴얼·화면 설명·문제 해결 |
| [`CLAUDE.md`](CLAUDE.md) · [`AGENTS.md`](AGENTS.md) | 코딩 에이전트 | 세션 규칙 (문서 3종, 푸시 전 체크리스트 등) |
| `_reference/` · `_reference_controlee/` | 전체 | **읽기 전용 진실원천** (submodule) — 수정 금지 |

## 기여 규칙

1. `constitution.md` 를 먼저 읽는다. 원칙과 충돌하는 변경은 **코드보다 constitution 개정이 먼저**다
   (개정일 + 근거 spec 번호 병기).
2. 기능 변경은 `spec.md` → `plan.md` → `tasks.md` 순으로 문서를 먼저 갱신한다.
3. `_reference/` · `_reference_controlee/` 는 **절대 수정하지 않는다**.
4. 테스트를 약화시켜 통과시키지 않는다. Phase 2/3 기능을 미리 구현하지 않는다.
5. **push 전 [`docs/CHANGELOG.md`](docs/CHANGELOG.md) 를 오늘 날짜 절에 갱신**하고,
   화면·조작·오류 문구가 바뀌었으면 `docs/user_guide/` 도 같은 커밋에서 고친다.
   전체 체크리스트는 `CLAUDE.md` "푸시 전 체크리스트".

## 현재 상태

**Phase 1** — Controller 포팅 + 폰 USB-OTG 로 DWM3001CDK 연결.

| Feature | 내용 | 상태 |
|---|---|---|
| 001 | Parser & Models | 구현 완료 (32 케이스 green) |
| 002 | Device Layer (Simulator / USB) | 구현 완료, 실기기 확인 일부 잔여 |
| 003 | UI & RadarCanvas | 구현 완료 |
| 004 | BLE OOB | 구현 완료, **Controlee 폰 상대 실기기 확인 잔여** |
| 005 | USB 안정화 | 구현 완료, 실기기 확인 잔여 |
| 006 | 런타임 설정 (시뮬/실물 4조합) | 구현 완료, 테스트 3건·실기기 확인 잔여 |
| 007 | UCI Device (unicast 실측 경로) | 구현 완료(Phase 1~5), **실기기 확인 잔여** |

> **실기기 상태.** DWM3001CDK 의 DW3_QM33 SDK 펌웨어는 텍스트가 아니라 **UCI 바이너리**로 통신한다.
> 007 에서 `UciSerialDevice`(UCI 호스트)를 구현했고 단위테스트는 통과했으나, **실기기 확인은 아직**이다
> (보드 + Controlee 폰 필요). 설정에서 보드 통신 방식을 UCI(기본) / 텍스트 CLI 로 고를 수 있다.

Phase 2(Beacon/Advertise)·Phase 3(제조사 SDK JNI)는 인터페이스 뒤 구현체 교체로만 진행한다 —
선구현하지 않는다.
