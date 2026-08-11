# 개발자 가이드 — UWB Console (Kotlin / Android)

> **이 문서의 대상**
> 이 프로젝트에 처음 투입된 **안드로이드 Kotlin 초급 개발자**.
> "왜 이렇게 만들었는가"부터 "무엇을 고쳐야 하는가"까지 한 번에 따라갈 수 있게 쓴다.
>
> **먼저 읽을 것**
> `constitution.md`(불변 원칙) → 이 문서 → `design.md`(UI) → `specs/NNN-*/`(기능별 spec/plan/tasks)
>
> **이 문서의 위치**
> `constitution.md` 는 *지켜야 할 규칙*, 이 문서는 *그 규칙을 코드에서 어떻게 실현했고
> 앞으로 어떻게 바꾸는가* 를 설명한다. 둘이 충돌하면 **constitution 이 이긴다.**

---

## 목차

1. [아키텍처 정의](#1-아키텍처-정의)
2. [프로그램 구조도](#2-프로그램-구조도)
3. [프로그램 파일 설명](#3-프로그램-파일-설명)
4. [레이어 간 인터페이스 정의](#4-레이어-간-인터페이스-정의)
5. [개발 가이드 (변경 시나리오별)](#5-개발-가이드-변경-시나리오별)
   - [5.1 BLE 인터페이스 방식 변경 (Scanner → Beacon Advertise, Phase 2)](#51-ble-인터페이스-방식-변경-scanner--beacon-advertise-phase-2)
   - [5.2 BLE SDK 변경 (AOSP → 제조사 SDK)](#52-ble-sdk-변경-aosp--제조사-sdk)
   - [5.3 UWB 보드 정보가 변경되었을 때](#53-uwb-보드-정보가-변경되었을-때)
   - [5.4 Controlee 앱과의 인터페이스 변경](#54-controlee-앱과의-인터페이스-변경)
   - [5.5 화면 UI 변경](#55-화면-ui-변경)
   - [5.6 디바이스 인터페이스를 JNI 기반 자체 SDK로 제작 (C++ vs Rust)](#56-디바이스-인터페이스를-jni-기반-자체-sdk로-제작-c-vs-rust)
6. [부록](#6-부록)
   - [6.1 빌드·실행·테스트](#61-빌드실행테스트)
   - [6.2 코딩 규칙 체크리스트](#62-코딩-규칙-체크리스트)
   - [6.3 자주 하는 실수 (이 도메인 특유)](#63-자주-하는-실수-이-도메인-특유)
   - [6.4 용어집](#64-용어집)
   - [6.5 신규 개발자 온보딩 순서](#65-신규-개발자-온보딩-순서)

---

# 1. 아키텍처 정의

## 1.1 이 앱이 무엇인가

DWM3001CDK(UWB 보드)를 **폰의 USB-OTG 로 직접 물려서** UWB 레인징을 확인하는
**bring-up 테스트 도구**다. 상용 앱이 아니다. 판단이 갈릴 때는 항상
"현장에서 원인을 빨리 찾을 수 있는 쪽"을 고른다.

원본은 PC용 Python Flet 앱(`_reference/radar_test_console`)이고, 이 프로젝트는 그것을
안드로이드로 포팅한 것이다. 상대 기기(Controlee)는 별도 안드로이드 앱
(`_reference_controlee/uwb_controlee_app`)이다.

**한 문장 요약**
> 폰(Controller 콘솔) ──USB──> UWB 보드 ──UWB 무선──> 폰(Controlee)
> 그리고 세션 파라미터를 주고받기 위한 곁길로 BLE(OOB)가 있다.

## 1.2 아키텍처를 결정한 5가지 제약

| # | 제약 | 여기서 나온 설계 |
|---|---|---|
| C1 | 실물 보드가 항상 있는 게 아니다 | **시뮬레이터 우선** — 모든 데이터 소스를 인터페이스 뒤에 둔다 |
| C2 | BLE 방식이 Phase 2/3 에 두 번 바뀐다 | **BLE 를 인터페이스로 격리** (`BleOobChannel`) |
| C3 | UART/UCI 데이터는 깨져서 들어온다 | **파서는 예외를 던지지 않는다** (실패를 값으로 반환) |
| C4 | 수신은 초당 수~수십 건, UI 는 60fps | **Flow + conflate** 로 생산자·소비자 분리 |
| C5 | 사람이 1명, 코드 수명이 짧다 | **단일 모듈, DI 프레임워크 없음** (과설계 금지) |

## 1.3 채택한 아키텍처: 3계층 + MVVM + 인터페이스/팩토리

```mermaid
flowchart TB
    subgraph UI["UI 계층 — Compose + ViewModel"]
        SCREEN["ConsoleScreen<br/>화면 그리기만"]
        VM["ConsoleViewModel<br/>상태 조립 / 조작 명령"]
    end
    subgraph DOMAIN["Device 계층 — 하드웨어 추상화"]
        RD["RadarDevice 인터페이스"]
        BLE["BleOobChannel 인터페이스"]
    end
    subgraph IMPL["구현체 — 여기만 하드웨어를 안다"]
        SIM["SimulatorDevice"]
        UCI["UciSerialDevice"]
        TXT["UsbSerialDevice"]
        ABLE["AndroidBleOobChannel"]
        SBLE["SimulatorBleOobChannel"]
    end
    subgraph PARSER["Parser 계층 — 순수 Kotlin"]
        P["parseLine / OobParser / RangeData"]
    end

    SCREEN -->|"StateFlow 구독"| VM
    VM -->|"인터페이스 호출"| RD
    VM -->|"인터페이스 호출"| BLE
    RD -.->|"Flow 로 데이터 방출"| VM
    BLE -.->|"Flow 로 데이터 방출"| VM
    RD --- SIM
    RD --- UCI
    RD --- TXT
    BLE --- ABLE
    BLE --- SBLE
    IMPL -->|"순수 함수 호출"| P
```

**읽는 법 (초급자용)**

- **아래로 내려가는 실선** = 함수 호출. 위 계층이 아래 계층을 "쓴다".
- **위로 올라가는 점선** = 데이터. 아래 계층은 위를 **호출하지 않고**, `Flow` 에 값을 흘릴 뿐이다.
- 이 방향 규칙이 깨지면 (예: Device 가 ViewModel 을 직접 부르면) 시뮬레이터·테스트가 전부 무너진다.

### 계층별 책임 한 줄 정의

| 계층 | 책임 | 절대 하면 안 되는 것 |
|---|---|---|
| **UI** (`ui/`) | 상태를 그리고, 사용자의 조작을 ViewModel 에 전달 | `android.hardware.usb` / `android.bluetooth` / `usb-serial` import (**P1**) |
| **ViewModel** (`ui/ConsoleViewModel.kt`) | 여러 Flow 를 하나의 `ConsoleUiState` 로 합치고 50ms 주기로 발행 | 구현체 타입 확인(`is UciSerialDevice`), 하드웨어 API 호출 |
| **Device** (`device/`, `ble/`) | 하드웨어 I/O, 프로토콜 시퀀스, 재연결 | UI 를 직접 건드리기 (**P2**), 예외를 위로 던지기 (**P8**) |
| **Parser** (`parser/`, `ble/OobParser.kt`, `device/uci/RangeData.kt`) | 바이트/문자열 → 데이터 모델 | Android API 의존 (**P3**) — JVM 테스트로 100% 검증돼야 한다 |

### 왜 "인터페이스 + 팩토리" 인가

```mermaid
flowchart LR
    VM["ConsoleViewModel"] --> F["createRadarDevice#40;context, settings#41;"]
    F -->|"simulateUwb = true"| S["SimulatorDevice"]
    F -->|"UCI"| U["UciSerialDevice"]
    F -->|"TEXT_CLI"| T["UsbSerialDevice"]
    S --> W["WatchdogRadarDevice 로 감싸서 반환"]
    U --> W
    T --> W
    W --> VM
```

ViewModel 은 **자기가 받은 게 시뮬인지 실물인지 모른다.** 그래서

- 실물 보드 없이 전체 앱 시연이 된다 (C1)
- Phase 2/3 에서 구현체를 갈아끼워도 UI 코드가 0줄 바뀐다 (C2, **P5**)
- `WatchdogRadarDevice` 같은 **데코레이터**(감싸서 기능을 얹는 패턴)를 중간에 끼울 수 있다

## 1.4 기술 선택 — 어떤 후보가 있었고 왜 이것인가

> 초급 개발자가 가장 궁금해할 부분이다. **"대안이 나쁘다"가 아니라
> "이 프로젝트의 제약(C1~C5)에서 이게 맞다"** 로 읽어야 한다.

### (1) UI 툴킷 — **Jetpack Compose** 채택

| 후보 | 장점 | 단점 | 판정 |
|---|---|---|---|
| XML View + ViewBinding | 자료 많음, 레거시 호환 | 레이더 폴라뷰를 커스텀 View + invalidate 로 직접 관리해야 함. 상태↔뷰 동기화 코드가 늘어남 | ✗ |
| **Compose** | 상태를 그리는 함수 = 화면. `Canvas` 로 폴라뷰가 수십 줄. `StateFlow` 와 직결 | 초급자에게 recomposition 개념이 낯섦 | **✓ 채택** |
| Flutter / React Native | 크로스 플랫폼 | USB-OTG·BLE 네이티브 브리지를 또 만들어야 함. 이 앱은 안드로이드 전용 | ✗ |

**결정 이유**: 이 앱의 화면은 "수신 데이터 → 그림" 단방향이다. Compose 의 선언형 모델과
정확히 맞고, 상태 동기화 버그가 구조적으로 생기지 않는다.
레이더 캔버스(`ui/RadarCanvas.kt` 153줄)가 그 증거다.

### (2) 비동기·상태 전달 — **Coroutines + Flow** 채택

| 후보 | 판정 이유 |
|---|---|
| Java Thread + Handler | 원본 Python 의 스레드+큐 구조를 그대로 옮기면 취소·수명주기 관리를 직접 해야 함. 좀비 스레드 위험 (**P7** 위반 쉬움) ✗ |
| RxJava | 기능은 충분하나 의존성이 크고, Kotlin 표준이 아니며 팀 학습비용이 큼 ✗ |
| LiveData | 수명주기 안전하지만 백그라운드 연산·연산자(conflate/buffer)가 빈약. 하드웨어 스트림에 부적합 ✗ |
| **Coroutines + StateFlow/SharedFlow** | Kotlin 표준. `scope.cancel()` 한 번으로 수신 루프가 정리됨(**P7**). `conflate` 로 UI 과부하 방지(**P9**). 테스트는 `kotlinx-coroutines-test` 로 가상 시간 ✓ **채택** |

**두 Flow 를 구분해서 쓴다 — 초급자가 가장 헷갈리는 지점**

| 종류 | 어디에 | 왜 |
|---|---|---|
| `SharedFlow` | Device → ViewModel (`measurements`, `events`, `logs`) | **사건의 연속**. 하나도 놓치면 안 되고, "현재 값" 개념이 없다 |
| `StateFlow` | ViewModel → UI (`uiState`) | **현재 화면 상태**. 항상 최신 1개만 의미가 있다. 늦게 구독해도 즉시 현재 값을 받는다 |

### (3) 화면 아키텍처 — **MVVM(단방향 상태)** 채택

| 후보 | 판정 |
|---|---|
| MVC / MVP | Presenter 가 View 인터페이스를 직접 호출 → **P2**(콜백에서 UI 조작 금지)와 충돌 ✗ |
| **MVVM + 단일 UiState** | `ConsoleUiState` 하나만 보면 화면 전체가 재현된다. 테스트가 "입력 Flow → UiState 비교"로 끝남 ✓ **채택** |
| MVI (Redux 형) | 상태 관리는 더 엄격하나 Intent/Reducer 보일러플레이트가 화면 1개짜리 앱엔 과함 ✗ |
| Clean Architecture (UseCase 레이어 추가) | 계층이 4~5단이 되고 파일 수가 2배. **P17**(과도한 아키텍처 금지) 위반 ✗ |

실제 구현은 MVVM 이지만 **상태를 단 하나의 불변 data class 로 발행**한다는 점에서
MVI 의 좋은 부분만 빌려왔다 (`ConsoleUiState`, `ui/ConsoleViewModel.kt:38`).

### (4) 의존성 주입 — **DI 프레임워크 없음 (수동 생성자 주입)** 채택

| 후보 | 판정 |
|---|---|
| Hilt / Dagger | 컴파일 타임 안전하지만 어노테이션·모듈·빌드시간 부담. 주입 지점이 5곳뿐인 앱엔 과함 ✗ |
| Koin | 가볍지만 런타임 에러. 또 하나의 DSL 학습 필요 ✗ |
| **수동 생성자 주입 + 최상위 팩토리 함수** | `MainActivity` 에서 람다로 넘긴다(`MainActivity.kt:37`). 테스트는 그냥 가짜 람다를 넘기면 끝 ✓ **채택** (**P17**) |

`ConsoleViewModel` 의 생성자를 보면 **주입 지점이 전부 람다**다:

```kotlin
ConsoleViewModel(
    deviceFactory = { s -> createRadarDevice(applicationContext, s) },
    bleFactory    = { s -> createBleOobChannel(applicationContext, s.simulateBle) },
    portProvider  = { s -> listRadarPorts(applicationContext, s.simulateUwb).firstOrNull() },
    now           = System::currentTimeMillis,   // ← 테스트에서 가짜 시계로 교체
)
```

초급자 팁: **테스트가 어려우면 그건 주입 지점이 없다는 뜻이다.** 새 기능을 넣을 때
"이걸 테스트에서 어떻게 가짜로 바꾸지?"를 먼저 생각하고 람다/인터페이스로 뚫어둔다.

### (5) 모듈 구성 — **단일 모듈 + 패키지 분리** 채택

| 후보 | 판정 |
|---|---|
| 멀티 모듈 (`:parser`, `:device`, `:ui`) | 계층 위반을 **컴파일 에러로** 막을 수 있다는 큰 장점. 그러나 Gradle 설정 4배, 빌드 시간 증가 ✗ (**P17**) |
| **단일 모듈 + 패키지 규율** | 규칙은 사람과 코드리뷰가 지킨다. 위반 검출은 아래 grep 한 줄로 대체 ✓ **채택** |

계층 위반 자가 점검 (푸시 전 1초):

```bash
# UI 가 하드웨어를 import 하면 결과가 나온다 → 나오면 P1 위반
grep -rn "android.hardware.usb\|android.bluetooth\|usbserial" app/src/main/java/com/mcandle/uwbconsole/ui/
```

> 앞으로 사람이 늘거나 계층 위반이 반복되면 **그때** 멀티 모듈로 간다.
> 지금 미리 하지 않는다 (**P16** 선구현 금지의 정신).

### (6) USB 시리얼 — **usb-serial-for-android** 채택

| 후보 | 판정 |
|---|---|
| `android.hardware.usb` 원시 API 직접 | 엔드포인트 탐색·CDC/FTDI 칩별 제어 라인 설정을 직접 구현해야 함 ✗ |
| **usb-serial-for-android** | CDC-ACM/FTDI/CP210x 드라이버 내장, DTR/RTS 처리 포함. 사실상 표준 ✓ **채택** |

단, 이 라이브러리는 **청크 단위 read** 만 준다. `readline()` 이 없다.
그래서 `device/LineAssembler.kt`(텍스트) 와 `device/uci/UciPacket.kt`(바이너리)에서
직접 재조립한다. 이건 선택이 아니라 필연이다.

### (7) 테스트 — **JUnit5 + kotest assertions** 채택

| 후보 | 판정 |
|---|---|
| JUnit4 | 안드로이드 기본이지만 파라미터화 테스트가 불편 ✗ |
| **JUnit5(Jupiter) + kotest assertions** | `@ParameterizedTest` 로 파서 32 케이스를 표로 관리. `shouldBe` 가정문이 읽기 쉬움 ✓ **채택** |
| Robolectric / Instrumented | Android 프레임워크가 필요한 부분에만. 파서·로직은 순수 JVM 이라 불필요(**P3** 의 이득) ✗(주력 아님) |

### (8) 시뮬↔실물 전환 — **빌드 플레이버(기본값) + 런타임 설정(실제 선택)**

| 후보 | 판정 |
|---|---|
| 소스 수정 (`val USE_SIM = true`) | **금지** (**P6**). 실기기 시연 중에 재빌드해야 함 ✗ |
| 빌드 플레이버만 (`sim` / `hw`) | 혼합 모드(UWB=시뮬 / BLE=실물)를 만들 수 없음 ✗ |
| **플레이버 = 최초 기본값 + 앱 내 설정이 덮어씀** | 4가지 조합을 앱에서 즉시 전환. 재빌드 없음 ✓ **채택** (**P6-a / P6-b**) |

---

# 2. 프로그램 구조도

## 2.1 패키지 구조

```
app/src/main/java/com/mcandle/uwbconsole/
├── MainActivity.kt          ← 진입점. 팩토리 배선 + 권한 + 자동재연결 부착
├── AppSettings.kt           ← 시뮬/실물 조합, 전송방식, SharedPreferences 영속화
├── parser/                  ← 순수 함수. Android 의존 0
│   ├── Models.kt            ← Measurement / DeviceEvent / SessionState
│   └── Parser.kt            ← "DIST:120,ANGLE:-15" · JSON 라인 파싱
├── device/                  ← UWB 하드웨어 계층
│   ├── RadarDevice.kt       ← ★ 인터페이스 (UI 가 아는 유일한 타입)
│   ├── DeviceFactory.kt     ← 설정 → 구현체 선택
│   ├── SimulatorDevice.kt   ← 가짜 데이터 생성기
│   ├── UsbSerialDevice.kt   ← 텍스트 CLI 펌웨어용
│   ├── UciSerialDevice.kt   ← UCI 바이너리 펌웨어용 (실측 경로)
│   ├── WatchdogRadarDevice.kt ← 데코레이터: 수신 끊김 감시
│   ├── LineAssembler.kt / LineRouter.kt   ← 청크→라인→Flow 라우팅
│   ├── UsbPortOpener.kt / UsbPermission.kt / UsbAutoReconnector.kt / FriendlyUsbError.kt
│   ├── LogFileWriter.kt
│   └── uci/                 ← UCI 프로토콜 구현
│       ├── UciTransport.kt  ← 바이트 채널 추상화 (테스트 주입점)
│       ├── UciPacket.kt     ← 헤더 인코딩 / PBF 재조립
│       ├── UciClient.kt     ← 명령-응답 대응, NTF 콜백
│       ├── UciCodes.kt      ← GID/OID/Status/State 상수
│       ├── UciParams.kt     ← ★ 세션 파라미터 단일 출처 (폰과 바이트 일치)
│       ├── FiraAppConfig.kt ← TLV 인코딩
│       └── RangeData.kt     ← SESSION_INFO_NTF → 측정값 디코딩
├── ble/                     ← BLE OOB 계층
│   ├── BleOobChannel.kt     ← ★ 인터페이스 (Phase 2/3 교체 지점)
│   ├── BleChannelFactory.kt
│   ├── AndroidBleOobChannel.kt  ← AOSP BLE Central (현재 구현)
│   ├── SimulatorBleOobChannel.kt
│   ├── OobParams.kt         ← ★ GATT UUID / 페이로드 오프셋 단일 출처
│   └── OobParser.kt         ← 7바이트 페이로드 파싱 (순수 함수)
└── ui/                      ← Compose 화면
    ├── ConsoleScreen.kt / RadarCanvas.kt / SessionTimeline.kt / SettingsDialog.kt
    ├── ConsoleViewModel.kt  ← 상태 조립 허브
    ├── RadarMath.kt / TimelineLogic.kt / OobAutoStart.kt  ← 순수 로직 (테스트 대상)
    └── theme/
```

**★ 표시 4개 파일이 이 프로젝트의 관절이다.**
`RadarDevice.kt` · `BleOobChannel.kt` · `UciParams.kt` · `OobParams.kt`
— 변경 영향이 가장 크고, 함부로 고치면 안 되는 파일들이다.

## 2.2 런타임 데이터 흐름 (실물 UCI + 실물 BLE 기준)

```mermaid
flowchart LR
    HW["DWM3001CDK<br/>USB 시리얼"] -->|"바이트 청크"| CH["UsbSerialByteChannel"]
    CH --> ASM["UciPacketAssembler<br/>헤더+PBF 재조립"]
    ASM --> CLI["UciClient<br/>RSP는 응답으로<br/>NTF는 콜백으로"]
    CLI -->|"SESSION_INFO_NTF"| RDATA["RangeData.decode"]
    RDATA -->|"Measurement"| DEV["UciSerialDevice"]
    DEV -->|"measurements / events / logs<br/>SharedFlow"| WD["WatchdogRadarDevice"]
    WD --> VM["ConsoleViewModel"]

    PHONE["Controlee 폰<br/>BLE GATT"] --> ABLE["AndroidBleOobChannel"]
    ABLE -->|"7B 페이로드"| OP["OobParser"]
    OP -->|"OobInfo#40;주소, SessionID#41;"| ABLE
    ABLE -->|"oobInfo / events<br/>SharedFlow"| VM

    VM -->|"applyOobParams#40;#41;"| WD
    VM -->|"uiState : StateFlow<br/>50ms conflate"| UI["ConsoleScreen"]
```

**핵심 포인트**
1. 두 하드웨어(USB / BLE)는 **서로를 모른다.** 만나는 지점은 오직 ViewModel 이다.
2. BLE 가 끊겨도 UWB 세션은 살아 있다 (의도된 설계 — `BleOobChannel.kt` 주석).
3. UI 로 나가는 건 `uiState` 단 하나. 화면 전체가 이 객체 하나로 결정된다.

## 2.3 정상 동작 시퀀스 (전체 실물, OOB 자동 시작)

```mermaid
sequenceDiagram
    autonumber
    participant U as 사용자
    participant S as ConsoleScreen
    participant VM as ConsoleViewModel
    participant D as RadarDevice#40;UCI#41;
    participant B as BleOobChannel
    participant P as Controlee 폰

    U->>S: 연결
    S->>VM: connect#40;#41;
    VM->>D: connect#40;port, 115200#41;
    D-->>VM: logs "[LINK] 포트 열림"
    U->>S: OOB
    S->>VM: startOob#40;#41;
    VM->>B: scan#40;#41;
    B-->>VM: scanResults [UWB-OOB]
    VM->>B: connect#40;첫 기기#41;
    B-->>VM: events BLE_CONN
    VM->>B: readOob#40;#41;
    B->>P: GATT read OOB_INFO
    P-->>B: 7바이트 #40;ver, addr 2B, sessionId 4B LE#41;
    B-->>VM: oobInfo + events OOB_DONE
    VM->>VM: SessionID 교차검증
    VM->>D: applyOobParams#40;"5f:dd", 42#41;
    VM->>D: startRanging#40;#41; #40;조건 충족 시 정확히 1회#41;
    D->>D: SESSION_INIT → SET_APP_CONFIG → RANGE_START
    loop 120ms 주기
        D-->>VM: measurements Measurement#40;distCm, angleDeg#41;
    end
    VM-->>S: uiState #40;50ms conflate#41;
```

## 2.4 상태 전이 (세션 타임라인이 보여주는 것)

```mermaid
stateDiagram-v2
    [*] --> SLEEP
    SLEEP --> BLE_ADV : 폰이 광고 시작
    BLE_ADV --> BLE_CONN : GATT 연결 성공
    BLE_CONN --> OOB_DONE : OOB_INFO 파싱 성공
    OOB_DONE --> RANGING : startRanging 성공
    RANGING --> [*] : 연결 해제

    BLE_ADV --> ERR : 스캔 타임아웃
    BLE_CONN --> ERR : BLE_CONN_FAIL
    OOB_DONE --> ERR : OOB_PARSE
    RANGING --> ERR : SESSION_INIT / SET_APP_CONFIG / RANGE_START 실패
```

> **현장 진단 요령**: 어느 칩에서 빨간색이 뜨는가로 원인이 좁혀진다.
> `BLE_ADV` 에서 멈춤 = 폰이 안 깨어남 / `OOB_DONE` 에서 멈춤 = 페이로드 규격 불일치 /
> `RANGING` 에서 멈춤 = UCI 파라미터 문제. (`design.md` §3.1)

---

# 3. 프로그램 파일 설명

> 파일명 옆 줄 수는 작성 시점 기준 대략값이다. **"이 파일을 왜 열게 되는가"** 열이
> 초급자에게 가장 유용하다.

## 3.1 최상위

| 파일 | 역할 | 이 파일을 여는 순간 |
|---|---|---|
| `MainActivity.kt` | 앱 진입점. ViewModel 에 팩토리 람다를 배선하고, BLE 런타임 권한 요청, USB 자동재연결기 부착 | 새 전역 의존(권한, 브로드캐스트, 저장 경로)을 추가할 때 |
| `AppSettings.kt` | `AppSettings`(simulateUwb / simulateBle / uwbTransport), `SettingsStore`(SharedPreferences) | 새 런타임 설정 항목을 추가할 때 |

## 3.2 `parser/` — 순수 함수 계층

| 파일 | 역할 | 비고 |
|---|---|---|
| `Models.kt` | `Measurement`(거리·각도·raw·ts·targetId·rssi), `DeviceEvent`(state·reason), `SessionState`, `ParseResult` | **모든 데이터 소스의 공통 종착지**. UCI 든 텍스트든 결국 `Measurement` 다 (**P10-b**) |
| `Parser.kt` | `parseLine()` — `DIST:120,ANGLE:-15` 형식 + JSON 라인 파싱. 실패는 `ParseKind.INVALID` 로 반환 | **예외를 절대 던지지 않는다** (**P8**). 원본 32 테스트케이스가 이 파일을 지킨다 |

## 3.3 `device/` — UWB 하드웨어 계층

| 파일 | 역할 | 이 파일을 여는 순간 |
|---|---|---|
| `RadarDevice.kt` | ★ 인터페이스. `measurements/events/logs` Flow + `connect/disconnect/startRanging/stopRanging/applyOobParams` | 새 종류의 UWB 데이터 소스를 추가할 때 |
| `DeviceFactory.kt` | 설정 → 구현체 선택 + Watchdog 데코레이터 씌우기. `listRadarPorts()`, `ensureUsbPermission()` | 새 구현체를 등록할 때 |
| `SimulatorDevice.kt` | 가짜 측정값 생성 (`DIST:` 라인 형식). 실물 없이 전체 흐름 시연 | 시뮬 시나리오(에러 주입 등)를 늘릴 때 |
| `UsbSerialDevice.kt` | 텍스트 CLI 펌웨어 경로. 청크 → `LineAssembler` → `LineRouter` | 텍스트 펌웨어 명령이 바뀔 때 |
| `UciSerialDevice.kt` | ★ 실측 경로. `SESSION_INIT → SET_APP_CONFIG → RANGE_START` 시퀀스 수행, 실패 시 `ERR(단계명)` | UCI 시퀀스나 세션 수명주기가 바뀔 때 |
| `WatchdogRadarDevice.kt` | **데코레이터**. 일정 시간 수신이 없으면 `stale` 로 표시 | "데이터 없음" 판정 기준을 바꿀 때 |
| `LineAssembler.kt` | 청크 스트림 → 개행 기준 라인. 버퍼 상한으로 메모리 폭주 방지 | 개행 규칙이 다른 펌웨어를 만났을 때 |
| `LineRouter.kt` | 파싱 결과를 `measurements` / `events` / `logs` 중 맞는 Flow 로 분배 | 로그 분류 규칙을 바꿀 때 |
| `UsbPortOpener.kt` | 텍스트/UCI 공통 포트 열기. 실패해도 예외 대신 `[LINK]` 로그 + null | 새 시리얼 칩 지원을 넣을 때 |
| `UsbPermission.kt` | USB-OTG 런타임 권한 요청(사용자 응답까지 suspend) | 권한 UX 를 바꿀 때 |
| `UsbAutoReconnector.kt` | ATTACHED/DETACHED 브로드캐스트로 즉시 재연결 | 재연결 정책을 바꿀 때 |
| `FriendlyUsbError.kt` | 예외 → 사람이 읽는 문장 ("권한 거부" / "기기 없음" / "점유 중") | 새 오류 유형이 현장에서 나올 때 |
| `LogFileWriter.kt` | `filesDir/logs/radar_log_*.txt` 저장 (권한 불필요) | 로그 포맷·보관 정책을 바꿀 때 |

## 3.4 `device/uci/` — UCI 프로토콜

| 파일 | 역할 | 위험도 |
|---|---|---|
| `UciTransport.kt` | `UciByteChannel` 인터페이스(read/write/close) — 테스트에서 fake 로 교체 | 낮음 |
| `UciPacket.kt` | 헤더(4B) 인코딩/디코딩 + PBF 분할 패킷 재조립 | 중 |
| `UciClient.kt` | 명령-응답 매칭(Mutex 로 직렬화), NTF 는 콜백으로 | 중 |
| `UciCodes.kt` | GID/OID/Status/SessionState 상수. 모르는 값은 `Unknown` 폴백 | 낮음 |
| `UciParams.kt` | ★★ **세션 파라미터 단일 출처.** 채널·프리앰블·STS·타이밍·역할 | **최고** — 값 하나 틀리면 "세션은 붙는데 측정 0건" (**P10-c**) |
| `FiraAppConfig.kt` | TLV(Tag-Length-Value) 바이트 배치 | **최고** — 길이 필드가 틀리면 위와 같은 증상 |
| `RangeData.kt` | `SESSION_INFO_NTF` → TWR 측정 디코딩(31B/건) | 중 |

## 3.5 `ble/` — BLE OOB 계층

| 파일 | 역할 | 비고 |
|---|---|---|
| `BleOobChannel.kt` | ★ 인터페이스. `scanResults/oobInfo/events/disconnects/logs` + `scan/connect/readOob/disconnect` | **Phase 2/3 교체 지점** (**P5**) |
| `BleChannelFactory.kt` | 설정 → 구현체 선택 | 새 구현체 등록 지점 |
| `AndroidBleOobChannel.kt` | AOSP `BluetoothLeScanner` + `BluetoothGatt` Central 구현 | 391줄. 콜백을 Flow 로 바꾸는 코드가 대부분 |
| `SimulatorBleOobChannel.kt` | 폰 없이 OOB 흐름 재현 | |
| `OobParams.kt` | ★ Service/Characteristic UUID, 페이로드 오프셋, 타임아웃, 오류 REASON | **사양서 개정 없이 수정 금지** (**P11**) |
| `OobParser.kt` | 7바이트 페이로드 → `OobInfo`. 순수 함수 | 주소는 표시 순서 그대로, SessionID 만 LE |

## 3.6 `ui/` — 화면

| 파일 | 역할 |
|---|---|
| `ConsoleScreen.kt` | 전체 레이아웃: TopBar 2행 · 타임라인 · 레이더 · 측정패널 · 로그패널 |
| `ConsoleViewModel.kt` | ★ 상태 허브. Flow 구독 → 내부 버퍼 → `ConsoleUiState` 발행. OOB 자동시작 판단 |
| `RadarCanvas.kt` | 폴라뷰 그리기 (반원·링 4개·각도 가이드·페이드 트레일) |
| `RadarMath.kt` | 좌표 변환 순수 함수 `x = cx + r·sin θ`, `y = cy − r·cos θ` |
| `SessionTimeline.kt` / `TimelineLogic.kt` | 5단계 칩 UI / 칩 상태 판정 순수 함수 |
| `SettingsDialog.kt` | 시뮬↔실물 토글, 보드 통신 방식 선택 |
| `OobAutoStart.kt` | 자동 시작 게이트 — "정확히 한 번만" 을 보장하는 순수 상태기계 |
| `theme/` | 다크 고정 색·타이포 토큰 (`design.md` §1~2 와 1:1) |

> **UI 인데 테스트가 있는 파일** — `RadarMath` / `TimelineLogic` / `OobAutoStart`.
> Compose 함수에서 **판단 로직을 뽑아 순수 함수로 만들면** JVM 테스트가 된다.
> 새 UI 로직을 넣을 때 이 패턴을 따라간다.

---

# 4. 레이어 간 인터페이스 정의

## 4.1 전체 계약 클래스 다이어그램

```mermaid
classDiagram
    class RadarDevice {
        <<interface>>
        +SharedFlow~Measurement~ measurements
        +SharedFlow~DeviceEvent~ events
        +SharedFlow~String~ logs
        +connect(port, baud)
        +disconnect() suspend
        +isConnected() Boolean
        +startRanging()
        +stopRanging()
        +applyOobParams(destMac, sessionId) Boolean
    }
    class BleOobChannel {
        <<interface>>
        +SharedFlow scanResults : List of OobPeripheral
        +SharedFlow~OobParseResult~ oobInfo
        +SharedFlow~DeviceEvent~ events
        +SharedFlow~String~ disconnects
        +SharedFlow~String~ logs
        +scan()
        +connect(peripheral)
        +readOob()
        +disconnect() suspend
        +isConnected() Boolean
    }
    class Measurement {
        +Int distCm
        +Int angleDeg
        +String raw
        +Long ts
        +String targetId
        +Double rssiDbm
    }
    class DeviceEvent {
        +SessionState state
        +String reason
        +String raw
        +Long ts
    }
    class ConsoleUiState {
        +AppSettings settings
        +Boolean connected
        +Boolean oobConnected
        +Map latestByTarget
        +List~Measurement~ trail
        +SessionState reachedStage
        +List~String~ logs
        +Double rateHz
    }
    class ConsoleViewModel
    class SimulatorDevice
    class UsbSerialDevice
    class UciSerialDevice
    class WatchdogRadarDevice
    class AndroidBleOobChannel
    class SimulatorBleOobChannel

    RadarDevice <|.. SimulatorDevice
    RadarDevice <|.. UsbSerialDevice
    RadarDevice <|.. UciSerialDevice
    RadarDevice <|.. WatchdogRadarDevice
    WatchdogRadarDevice o-- RadarDevice : 데코레이터
    BleOobChannel <|.. AndroidBleOobChannel
    BleOobChannel <|.. SimulatorBleOobChannel
    ConsoleViewModel --> RadarDevice
    ConsoleViewModel --> BleOobChannel
    ConsoleViewModel --> ConsoleUiState : 발행
    RadarDevice ..> Measurement
    RadarDevice ..> DeviceEvent
    BleOobChannel ..> DeviceEvent
```

## 4.2 계약 1 — UI ↔ ViewModel

**방향이 완전히 갈린다.** 아래로는 함수 호출, 위로는 `StateFlow` 하나.

```mermaid
flowchart LR
    subgraph SCREEN["ConsoleScreen (Composable)"]
        A["버튼 onClick"]
        B["state 로 그리기"]
    end
    subgraph VM["ConsoleViewModel"]
        C["connect / disconnect<br/>startRanging / stopRanging<br/>startOob / applySettings / saveLogs"]
        D["uiState : StateFlow#60;ConsoleUiState#62;"]
    end
    A -->|"명령 호출"| C
    D -->|"collectAsState#40;#41;"| B
```

| 규칙 | 내용 |
|---|---|
| R1 | UI 는 `ConsoleUiState` **한 개만** 구독한다. 여러 Flow 를 화면에서 합치지 않는다 |
| R2 | UI 는 `RadarDevice` / `BleOobChannel` 을 **직접 부르지 않는다.** 항상 ViewModel 경유 |
| R3 | 발행 주기는 50ms(conflate). 그보다 빠른 갱신이 필요하면 요구사항부터 재검토 (**P9**) |

## 4.3 계약 2 — ViewModel ↔ Device (`RadarDevice`)

| 멤버 | 방향 | 계약 |
|---|---|---|
| `measurements: SharedFlow<Measurement>` | ↑ | 유효 측정 1건. 파싱 실패는 여기로 오지 않는다 |
| `events: SharedFlow<DeviceEvent>` | ↑ | 상태 전이. `ERR` 이면 `reason` 이 채워진다 |
| `logs: SharedFlow<String>` | ↑ | 사람이 읽는 진단 문자열. `[LINK]` `[UCI]` 접두어로 분류 |
| `connect(port, baud)` | ↓ | **예외를 던지지 않는다.** 실패는 로그+이벤트로 (**P8**) |
| `disconnect()` | ↓ | `stop flag → job cancel/join → close` 순서 보장 (**P7**) |
| `startRanging()` / `stopRanging()` | ↓ | 펌웨어 미지원이어도 앱이 죽지 않는다 |
| `applyOobParams(destMac, sessionId)` | ↓ | **기본 구현이 `false`.** 세션 파라미터가 필요한 구현만 override |

> `applyOobParams` 의 기본 구현이 `false` 인 것이 이 인터페이스 설계의 핵심이다.
> 새 메서드를 인터페이스에 추가할 때 **기본 구현을 주면 기존 구현체를 하나도 안 고쳐도 된다.**
> Kotlin 인터페이스 기본 구현을 이런 용도로 쓴다.

## 4.4 계약 3 — ViewModel ↔ BLE (`BleOobChannel`)

표준 호출 순서가 정해져 있다. 이 순서를 바꾸면 안 된다.

```mermaid
sequenceDiagram
    participant VM as ConsoleViewModel
    participant B as BleOobChannel
    VM->>B: scan#40;#41;
    B-->>VM: scanResults : List#60;OobPeripheral#62;
    Note over VM: 빈 리스트 = 스캔 종료#40;타임아웃#41;
    VM->>B: connect#40;peripheral#41;
    alt 성공
        B-->>VM: events : BLE_CONN
        VM->>B: readOob#40;#41;
        B-->>VM: oobInfo + events : OOB_DONE
    else 실패
        B-->>VM: events : ERR#40;BLE_CONN_FAIL#41;
    end
    VM->>B: disconnect#40;#41;
    B-->>VM: disconnects : 사유 문자열
```

| 규칙 | 내용 |
|---|---|
| R4 | BLE 계층은 `RadarDevice` 를 **참조하지 않는다.** 두 하드웨어를 잇는 건 ViewModel 의 일 |
| R5 | BLE 끊김이 UWB 세션을 끊지 않는다 |
| R6 | `scanResults` 에 빈 리스트가 오면 "스캔 종료" 신호다 (오류가 아니다) |

## 4.5 계약 4 — Device ↔ Parser

```mermaid
flowchart LR
    RAW["원시 입력"] --> BR{"입력 종류"}
    BR -->|"텍스트 라인"| PL["parseLine#40;line, ts#41;"]
    BR -->|"UCI 바이너리"| RD["RangeData.decode#40;bytes#41;"]
    BR -->|"BLE 7바이트"| OP["parseOobInfo#40;bytes#41;"]
    PL --> M["Measurement"]
    RD --> M
    OP --> OI["OobInfo"]
    PL --> E["DeviceEvent"]
```

| 규칙 | 내용 |
|---|---|
| R7 | 파서는 `android.*` 를 import 하지 않는다 (**P3**) |
| R8 | 파서는 예외를 던지지 않는다. `null` 또는 실패를 표현하는 결과 타입을 반환 (**P8**) |
| R9 | 두 갈래(텍스트/UCI) 모두 **같은 `Measurement`** 로 수렴한다 (**P10-b**) |

## 4.6 계약 5 — 앱 ↔ 외부 (하드웨어·상대 기기)

이 계약들은 **우리 마음대로 바꿀 수 없다.** 상대가 있다.

| 계약 | 상대 | 진실의 원천 | 파일 |
|---|---|---|---|
| BLE OOB GATT (UUID, 7B 페이로드) | Controlee 폰 | BLE_OOB 인터페이스 사양서 + `_reference_controlee/` | `ble/OobParams.kt` |
| UCI 세션 파라미터 | UWB 보드 펌웨어 + 폰 | `_reference/uci_params.py` + 폰 `UwbDefaults.kt` | `device/uci/UciParams.kt` |
| UART 텍스트 라인 | 텍스트 CLI 펌웨어 | `constitution.md` P10 | `parser/Parser.kt` |

---

# 5. 개발 가이드 (변경 시나리오별)

> 각 절의 구성: **왜 바뀌는가 → 변경 범위(파일) → 절차 → 검증 → 함정**
> 공통 전제: 어떤 변경이든 **`specs/NNN-*/` 에 spec → plan → tasks 3종을 먼저 만든다.**
> 코드부터 고치고 문서를 건너뛰지 않는다 (`CLAUDE.md` SDD 규칙).

## 5.0 모든 변경에 공통인 5단계

```mermaid
flowchart LR
    S1["1. spec.md<br/>무엇을·왜"] --> S2["2. plan.md<br/>설계 결정 D1..<br/>영향 파일 표"]
    S2 --> S3["3. tasks.md<br/>실행 순서"]
    S3 --> S4["4. 구현<br/>시뮬레이터 먼저"]
    S4 --> S5["5. 테스트 + 기록<br/>maker-ready"]
```

원칙과 충돌하면 **constitution 개정이 코드보다 먼저다** (개정일 + 근거 spec 번호 병기).

---

## 5.1 BLE 인터페이스 방식 변경 (Scanner → Beacon Advertise, Phase 2)

> **📌 이 시나리오는 `specs/008-ble-beacon/` 으로 실행 중이다 (2026-08-11 착수).**
> 아래 내용과 008 spec 이 다르면 008 spec 이 최신이다. 주요 차이: 모드가 2개(GATT/BEACON)가
> 아니라 **3개(SCANNER/BEACON/ADVERTISE)** 로 확정됐고(ADVERTISE = 콘솔 송출, 방향 역전),
> 사양서 v0.3 개정이 선행됐다 (`docs/oob/BLE_OOB_인터페이스_사양서.md`).

### 무엇이 바뀌는가

| | 현재 (Phase 1) | Phase 2 |
|---|---|---|
| 콘솔 폰의 역할 | **Central** — 스캔하고 연결해서 GATT read | **Observer/Broadcaster** — 광고만 듣거나 내보냄 |
| 연결 | GATT 연결 필요 | **연결 없음** (커넥션리스) |
| 데이터 | Characteristic read/notify | **광고 패킷의 Manufacturer/Service Data** |
| 지연 | 스캔 + 연결 + read ≈ 수백 ms~수 초 | 광고 수신 즉시 |

```mermaid
flowchart TB
    subgraph P1["Phase 1 — Scanner + GATT"]
        A1["scan#40;#41;"] --> A2["connect#40;#41;"] --> A3["readOob#40;#41;"] --> A4["oobInfo"]
    end
    subgraph P2["Phase 2 — Beacon"]
        B1["startObserve#40;#41;"] --> B2["광고 수신"] --> B3["oobInfo"]
    end
```

### 변경 범위

| 파일 | 변경 | 이유 |
|---|---|---|
| `ble/BeaconBleOobChannel.kt` | **신규** | 새 구현체 |
| `ble/BleChannelFactory.kt` | 수정 | 선택 분기 추가 |
| `ble/OobParams.kt` | 수정 | 광고 payload 규격 상수 추가 (사양서 개정 후) |
| `ble/OobParser.kt` | **가능하면 무변경** | 7B 페이로드 파싱은 그대로 재사용 |
| `AppSettings.kt` | 수정 | `BleMode { GATT, BEACON }` 추가 |
| `ui/SettingsDialog.kt` | 수정 | 모드 선택 UI |
| `AndroidManifest.xml` | 수정 | 광고를 내보낸다면 `BLUETOOTH_ADVERTISE` 권한 |
| `ble/BleOobChannel.kt` | **수정 금지 시도 → 불가피하면 최소 확장** | ★ 아래 참조 |
| `ui/` 나머지, `device/`, `parser/` | **0줄** | **P5** 가 보장하는 것 |

### 인터페이스를 어떻게 유지하는가 (가장 중요한 판단)

`BleOobChannel` 은 `scan()/connect()/readOob()` 3단계를 전제한다. Beacon 은 1단계다.
**세 가지 선택지**가 있고, 권장은 (A) 다.

| 방식 | 내용 | 평가 |
|---|---|---|
| **(A) 기존 인터페이스 유지 + 내부에서 흡수** ✅ | `scan()` = 광고 관찰 시작. `connect()` = 아무것도 안 하고 즉시 `BLE_CONN` emit. `readOob()` = 마지막 수신 광고를 `oobInfo` 로 재방출 | ViewModel·UI 0줄 변경. Phase 1/2 를 런타임에 섞어 쓸 수 있다 |
| (B) 인터페이스에 기본 구현 메서드 추가 | `fun startObserve() {}` 를 기본 구현으로 추가 | 기존 구현체는 안 고쳐도 되지만 ViewModel 에 분기가 생긴다 |
| (C) 인터페이스 분리 (`ScannerChannel` / `BeaconChannel`) | 타입이 갈림 | ViewModel 이 타입을 알게 됨 → **P1/P5 위반. 금지** |

> (A) 가 이상해 보여도 이게 정답이다. **인터페이스는 "무엇을 원하는가"(OOB 정보를 다오)를
> 표현하지, "어떻게"(스캔→연결→읽기)를 표현하지 않는다.** 이름이 안 맞는다면
> 그때는 인터페이스 메서드명을 리네이밍하는 것이 (C)로 쪼개는 것보다 낫다.

### 절차

1. `specs/008-ble-beacon/` 에 spec/plan/tasks 작성. **plan 에 (A)를 고른 이유를 남긴다.**
2. `SimulatorBleOobChannel` 로 Beacon 시나리오를 먼저 흉내 낸다 (하네스 규칙).
3. `BeaconBleOobChannel` 구현 — 콜백을 Flow 로 옮기는 부분은 `AndroidBleOobChannel` 을 참고.
4. 팩토리에 등록, 설정 UI 추가.
5. `constitution.md` **P5 는 개정 불필요** (이 변경을 이미 예상한 조항이다).

### 검증

- [ ] `ConsoleViewModel.kt` / `ui/*` 의 git diff 가 **비어 있다** (설정 UI 제외)
- [ ] 전체 시뮬 → 혼합 → 전체 실물 4조합이 모두 동작
- [ ] 광고를 못 받았을 때 타임라인이 `BLE_ADV` 에서 멈춘다 (조용히 실패하지 않는다)
- [ ] `gradlew testSimDebugUnitTest` 통과

### 함정

- **스캔 권한**: Android 12+ 는 `BLUETOOTH_SCAN` 에 `neverForLocation` 플래그가 없으면 위치 권한도 요구된다.
- **광고 캐시**: 안드로이드는 같은 기기의 광고를 합쳐 보고할 수 있다. `rssi`/`ts` 로 죽은 광고를 걸러야 한다 (`OobPeripheral` 이 이미 두 필드를 갖고 있는 이유).
- **광고 payload 31바이트 제한**: OOB_INFO 7B 는 들어가지만, 여기에 필드를 더 넣을 생각이라면 사양서부터 고친다.

---

## 5.2 BLE SDK 변경 (AOSP → 제조사 SDK)

### 왜 바뀌는가

칩 제조사(Nordic/Qualcomm/Samsung 등) SDK 를 쓰면 AOSP API 로는 안 되는 것을 할 수 있다:
연결 파라미터 미세 조정, 벤더 HCI 명령, 정밀 타임스탬프, 안정성 개선 등.

### 변경 범위 — **`ble/` 패키지 밖으로 나가면 안 된다**

```mermaid
flowchart TB
    UI["ui/ · device/ · parser/<br/>변경 0줄"] --> IF["BleOobChannel 인터페이스<br/>변경 0줄"]
    IF --> A["AndroidBleOobChannel<br/>#40;AOSP — 유지#41;"]
    IF --> V["VendorBleOobChannel<br/>#40;신규#41;"]
    IF --> S["SimulatorBleOobChannel<br/>#40;유지#41;"]
    V --> SDK["제조사 SDK<br/>#40;.aar / .so / JNI#41;"]
```

| 항목 | 작업 |
|---|---|
| `ble/VendorBleOobChannel.kt` | 신규 — SDK 콜백을 `SharedFlow` 로 변환 |
| `ble/BleChannelFactory.kt` | 분기 추가 |
| `app/build.gradle.kts` | `.aar` 의존 추가, 필요 시 `ndk { abiFilters }` |
| `app/libs/*.aar`, `jniLibs/` | SDK 바이너리 배치 |
| `proguard-rules.pro` | SDK 클래스 keep 규칙 (release 축소 시) |
| `AndroidManifest.xml` | SDK 가 요구하는 권한·서비스 |
| `AppSettings.kt` + `SettingsDialog.kt` | AOSP ↔ 벤더 전환 스위치 (현장 A/B 비교용 — 강력 권장) |

### 절차

1. `specs/NNN-vendor-ble/spec.md` — **왜 AOSP 로 부족한가**를 증상·수치로 적는다.
   (예: "연결 성공률 60%", "OOB read 지연 3초 초과") 이게 없으면 되돌릴 근거도 없다.
2. SDK 초기화 수명주기 확인 — 대부분 `Application.onCreate` 에서 init 을 요구한다.
   그렇다면 `MainActivity` 가 아니라 `Application` 서브클래스가 필요하다 (이 프로젝트엔 아직 없다).
3. 스레드 모델 확인 — SDK 콜백이 어느 스레드로 오는가.
   **어느 스레드로 오든 우리 쪽은 `MutableSharedFlow.tryEmit()` 로 받는다** (`AndroidBleOobChannel` 과 동일 패턴).
4. 자원 해제를 `close()` 에 반드시 연결 (**P7**). SDK 는 보통 명시적 `deinit` 을 요구한다.
5. AOSP 구현을 **지우지 않는다.** 설정으로 전환 가능하게 두면 현장에서 원인 분리가 된다.

### 검증

- [ ] 벤더/AOSP 두 구현이 **같은 OOB_INFO 바이트**를 만들어낸다 (로그 hex 비교)
- [ ] 앱 종료·화면 회전·모드 전환 후 SDK 리소스 누수 없음 (logcat 경고, 메모리 프로파일러)
- [ ] `ble/` 밖 파일 diff 없음
- [ ] 벤더 SDK 없는 빌드(시뮬)에서도 앱이 켜진다 — **SDK 클래스 참조가 `ble/` 밖으로 새면 여기서 터진다**

### 함정

- **ABI**: `.so` 가 `arm64-v8a` 만 있으면 에뮬레이터(x86_64)에서 크래시. `abiFilters` 로 명시하고, 없으면 시뮬 모드로 폴백.
- **라이선스**: 벤더 SDK 는 재배포 제한이 흔하다. 저장소 커밋 전 확인.
- **R8/ProGuard**: 리플렉션 기반 SDK 는 난독화되면 런타임에만 실패한다. release 빌드로 반드시 1회 검증.

---

## 5.3 UWB 보드 정보가 변경되었을 때

"보드 정보 변경"은 실제로 **4가지 서로 다른 사건**이다. 먼저 어느 쪽인지 판별한다.

```mermaid
flowchart TD
    Q0{"무엇이 바뀌었나?"}
    Q0 -->|"USB VID/PID<br/>새 보드 모델"| A["A. 인식 문제"]
    Q0 -->|"펌웨어가<br/>텍스트↔UCI 로 바뀜"| B["B. 전송 방식"]
    Q0 -->|"채널/프리앰블/STS<br/>타이밍 값"| C["C. 세션 파라미터"]
    Q0 -->|"UCI 버전 업<br/>새 NTF/필드"| D["D. 프로토콜"]
```

### A. USB 식별 정보 변경 (VID/PID, 새 보드)

| 파일 | 변경 |
|---|---|
| `app/src/main/res/xml/usb_device_filter.xml` | VID/PID 추가 — **여기를 안 고치면 OTG 꽂아도 앱이 안 뜬다** |
| `device/UsbPortOpener.kt` | 필요 시 드라이버 프로버(`CdcAcmSerialDriver` 등) 지정 |
| `device/UsbSerialDevice.kt` (`listPorts`) | 필터링 조건 |
| `docs/user_guide/troubleshooting.md` | 사용자 문구 |

> 팁: 새 보드가 인식 안 될 때 가장 먼저 `adb shell dumpsys usb` 로 실제 VID/PID 를 확인한다.

### B. 전송 방식 변경 (텍스트 CLI ↔ UCI)

**코드 변경이 필요 없다.** 설정 화면의 "보드 통신 방식"으로 전환한다 (`UwbTransport`).
새 펌웨어가 **제3의 방식**이라면 `RadarDevice` 를 구현하는 새 클래스를 만들고
`UwbTransport` enum + `DeviceFactory` 에 등록한다.

```kotlin
// AppSettings.kt
enum class UwbTransport { UCI, TEXT_CLI, /* NEW_PROTOCOL */ }

// DeviceFactory.kt
when (settings.uwbTransport) {
    UwbTransport.UCI      -> UciSerialDevice(usbManager)
    UwbTransport.TEXT_CLI -> UsbSerialDevice(usbManager)
    // UwbTransport.NEW_PROTOCOL -> NewProtocolDevice(usbManager)
}
```

### C. 세션 파라미터 변경 — ★ 가장 위험

**`device/uci/UciParams.kt` 한 파일만 고친다.** 다른 곳에 하드코딩된 값이 있으면 그게 버그다.

| 반드시 지킬 것 | 이유 |
|---|---|
| `UciParams` 와 `APP_CONFIG_LENGTHS` 를 **같이** 고친다 | 값만 바꾸고 길이를 안 바꾸면 TLV 가 깨진다 |
| 폰(`_reference_controlee/UwbDefaults.kt`)과 **동시에** 바꾼다 | 한쪽만 바꾸면 무증상 실패 |
| `buildAppConfigs()` 의 **순서를 유지**한다 | 원본과 diff 가 나면 실패 추적이 불가능해진다 |
| spec 을 먼저 고친다 | **P10-c** |

> **무증상 실패 (이 도메인 최악의 버그)**
> 파라미터가 하나만 어긋나면 **에러가 하나도 안 나고 세션도 붙는데 측정만 0건**이다.
> "연결됐는데 데이터가 안 와요"의 90% 는 이것이다.
> 진단: `RANGE_START` 까지 성공 로그가 찍혔는데 `SESSION_INFO_NTF` 가 0건 → 파라미터 의심.

### D. UCI 프로토콜 버전 변경

| 파일 | 변경 |
|---|---|
| `device/uci/UciCodes.kt` | 새 GID/OID/Status 상수 추가 |
| `device/uci/RangeData.kt` | 측정 레코드 크기·필드 오프셋 (현재 TWR 31B 고정) |
| `device/uci/UciPacket.kt` | 헤더 포맷이 바뀐 경우에만 |
| `device/UciSerialDevice.kt` | 세션 시퀀스 단계 변경 시 |
| `parser/Models.kt` | 새 측정 필드(고도각 등)를 화면에 올릴 때만 |

**호환 전략**: `UciCodes` 는 이미 "모르는 값은 `Unknown` 으로 살려 전달" 방식이다.
새 NTF 가 와도 앱은 죽지 않고 로그만 남는다 (**P8**). 이 성질을 깨지 말 것.

### 검증 (C·D 공통)

- [ ] `UciParamsTest` / `FiraAppConfig` 바이트 스냅샷 테스트 갱신 및 통과
- [ ] 원본(`_reference/uci_params.py`)과 값 대조표를 `plan.md` 에 첨부
- [ ] 폰 앱 기본값과 대조 (SessionID, MAC, STS, RANGING_INTERVAL)
- [ ] `[needs-device]` — 실물 30초 연속 측정, 수신율(Hz) 확인

---

## 5.4 Controlee 앱과의 인터페이스 변경

### 성격이 다르다 — 여긴 **양쪽 리포지토리 동시 변경**이다

```mermaid
flowchart LR
    SPEC["BLE_OOB 인터페이스 사양서<br/>#40;진실의 원천#41;"] --> C["콘솔 앱<br/>ble/OobParams.kt<br/>ble/OobParser.kt"]
    SPEC --> P["Controlee 폰 앱<br/>uwb_controlee_app"]
    C -.->|"바이트 단위 일치 필수 #40;P11#41;"| P
```

### 변경 순서 (이 순서를 반드시 지킨다)

1. **사양서를 먼저 고친다** — 버전을 올린다 (v1 → v2). 문서 없는 프로토콜 변경 금지.
2. `specs/NNN-oob-v2/spec.md` 에 **바이트 레이아웃 표**를 그린다 (오프셋·길이·엔디언·예시 hex).
3. **양쪽 앱을 같은 날 커밋**한다. 한쪽만 배포되면 현장이 멈춘다.
4. 콘솔 앱: `OobParams.kt` 상수 → `OobParser.kt` 파싱 → 테스트 순으로 수정.
5. 폰 앱은 이 저장소에서 **읽기만 한다** (`_reference_controlee/` 는 수정 금지).

### 변경 범위

| 변경 유형 | 콘솔 앱에서 고칠 곳 |
|---|---|
| GATT UUID 변경 | `OobParams.kt` (`SERVICE_UUID`, `OOB_INFO_CHAR_UUID`) |
| 페이로드 필드 추가 | `OobParams.kt`(오프셋·길이) + `OobParser.kt` + `OobParserTest` |
| 프로토콜 버전 업 | `PROTOCOL_VERSION` + 파서의 버전 분기 |
| Session ID 기본값 변경 | `device/uci/UciParams.SESSION_ID` (**UCI 쪽**과 쌍이다) |
| 광고 이름 변경 | `ADV_LOCAL_NAME` |
| 타임아웃 조정 | `SCAN_TIMEOUT_MS` / `CONNECT_TIMEOUT_MS` |
| 새 오류 사유 | `REASON_*` 상수 + `ui/SessionTimeline` 표시 문구 |

### 전방 호환 규칙 (이미 코드에 들어 있다 — 계속 지킨다)

```kotlin
const val PAYLOAD_MIN_LEN = 7   // "이상"만 검사 — 뒤에 붙은 추가 바이트는 무시
```

- **필드는 뒤에만 추가**한다. 기존 오프셋을 밀지 않는다.
- 버전이 높으면 **거부하지 않고 v1 규칙으로 해석 + 경고 로그** (`ConsoleViewModel` 의 `versionMismatch` 처리).
- 이렇게 하면 구버전 콘솔 + 신버전 폰 조합에서도 최소 동작이 유지된다.

### 바이트 순서 — 이 도메인 최대 함정

| 필드 | 규칙 |
|---|---|
| `uwbAddress` (2B) | **표시 순서 그대로. 반전 금지.** 양쪽 화면 문자열이 같으면 무선 바이트도 같다 |
| `sessionId` (4B) | **little-endian** |
| UCI `VENDOR_ID` / `STATIC_STS_IV` | LE 인코딩 (`0x0708` → 와이어 `08 07`) |

> 과거 실제로 STS IV 를 한 번 더 반전시켜 며칠을 날린 전례가 있다 (`OobParser.kt` 주석).
> **의심되면 반전하지 말고, 양쪽 로그의 hex 를 나란히 찍어 비교한다.**

### 검증

- [ ] `OobParserTest` 에 새 레이아웃 케이스 추가 (정상 + 짧은 페이로드 + 버전 불일치)
- [ ] 시뮬(`SimulatorBleOobChannel`)이 새 페이로드를 내도록 갱신 — 폰 없이 회귀 확인
- [ ] `[needs-device]` 실물 폰과 hex 로그 대조
- [ ] 구버전 폰 ↔ 신버전 콘솔 조합 1회 확인

---

## 5.5 화면 UI 변경

### 진실의 원천은 `design.md` 다

```mermaid
flowchart LR
    D["design.md<br/>#40;UI 진실의 원천#41;"] -->|"먼저 고친다"| T["ui/theme/<br/>색·타이포 토큰"]
    D --> C["ConsoleScreen<br/>SessionTimeline<br/>RadarCanvas<br/>SettingsDialog"]
    C -->|"필요한 값만"| S["ConsoleUiState"]
    S --> VM["ConsoleViewModel"]
    C --> UG["docs/user_guide/<br/>#40;같은 커밋에서#41;"]
```

### 변경 유형별 범위

| 하려는 것 | 고칠 파일 | 주의 |
|---|---|---|
| 색·폰트 조정 | `design.md` §1~2 → `ui/theme/Color.kt`, `Type.kt` | Composable 에 색 리터럴을 직접 쓰지 않는다. 반드시 토큰 경유 |
| 레이아웃 배치 | `design.md` §3 → `ConsoleScreen.kt` | edge-to-edge 강제 — 콘텐츠 Column 에 `safeDrawingPadding()` 유지 |
| 레이더 표현 | `design.md` §4 → `RadarCanvas.kt`, `RadarMath.kt` | 좌표 공식은 원본 승계. 바꾸려면 `RadarMathTest` 부터 |
| 새 표시값 추가 | `ConsoleUiState` 필드 추가 → `publish()` 채우기 → Composable | ViewModel 이 계산하고 UI 는 그리기만 |
| 새 버튼/조작 | `ConsoleScreen` → `ConsoleViewModel` 에 함수 추가 | UI 에서 device 를 직접 부르지 않는다 (**R2**) |
| 새 판단 로직 | `ui/*Logic.kt` 순수 함수로 분리 후 호출 | Composable 안에 `if` 를 쌓지 않는다 — 테스트 불가해진다 |
| 새 화면/다이얼로그 | `design.md` 에 절 추가 → `ui/` 신규 파일 | 화면이 3개를 넘으면 그때 Navigation 도입을 논의 |

### Compose 초급자가 반드시 지킬 것

| 규칙 | 이유 |
|---|---|
| 상태는 `collectAsState()` 로 한 번만 받는다 | 여러 번 구독하면 recomposition 이 엇갈린다 |
| Composable 안에서 `System.currentTimeMillis()` 를 쓰지 않는다 | recomposition 마다 값이 바뀌어 무한 루프가 된다. 시각은 ViewModel 이 준다 |
| 리스트는 `LazyColumn` + `key` | 로그 200줄을 `Column` 으로 그리면 프레임이 떨어진다 |
| 애니메이션은 `animateFloatAsState` | 수동 타이머 금지 |
| 무거운 계산은 `remember(key)` 로 캐시 | 캔버스 좌표 변환 등 |

### 검증

- [ ] `design.md` 를 **같은 커밋에서** 갱신했다
- [ ] 화면·조작·오류 문구가 바뀌었다면 `docs/user_guide/` 도 같은 커밋 (`CLAUDE.md` 푸시 체크리스트 3)
- [ ] 세로/가로, 폰/태블릿에서 잘림 없음
- [ ] 다크 테마 고정 — 라이트 모드에서도 색이 뒤집히지 않는지 확인
- [ ] `RadarMathTest` / `TimelineLogicTest` 통과

---

## 5.6 디바이스 인터페이스를 JNI 기반 자체 SDK로 제작 (C++ vs Rust)

### 언제 이 길을 가는가

**대부분의 경우 가지 말아야 한다.** JNI 는 빌드·디버깅·크래시 분석 비용을 크게 올린다.
아래 중 **2개 이상** 해당할 때만 검토한다.

| 판단 기준 | 설명 |
|---|---|
| 코드 재사용 | 펌웨어/PC 툴과 **UCI 코덱을 한 벌로** 유지해야 한다 |
| 성능 | 자바 힙을 거치지 않는 대량 바이너리 처리, GC 지터 회피 |
| 이식성 | 같은 코어를 iOS·PC·리눅스 게이트웨이에서 재사용 |
| 보안 | 키·STS 처리를 네이티브에 두고 싶다 |
| 벤더 요구 | 제조사가 C 헤더/정적 라이브러리만 제공 |

**가지 않아도 되는 이유들**: 현재 UCI 코덱은 Kotlin 으로 이미 동작하고, 순수 JVM 테스트가
가능하며(**P3**), 시뮬레이터로 하드웨어 없이 검증된다. 네이티브로 내리면 이 세 가지를 다 잃는다.

### 어디에 넣는가 — 경계는 바뀌지 않는다

```mermaid
flowchart TB
    UI["ui/ · parser/ — 변경 0줄"] --> RD["RadarDevice 인터페이스<br/>변경 0줄"]
    RD --> NAT["NativeUciDevice.kt<br/>#40;Kotlin 얇은 래퍼#41;"]
    NAT -->|"external fun / JNI"| BR["JNI 브리지 계층<br/>#40;C ABI#41;"]
    BR --> CORE["네이티브 코어<br/>UCI 코덱 · 세션 상태기계"]
    CORE --> HAL["시리얼 I/O"]
    HAL -.->|"권장: I/O 는 Kotlin 에 남긴다"| NAT
```

> **강력 권장 설계**: **바이트 I/O(USB 권한·포트 열기)는 Kotlin 에 남기고,
> 네이티브에는 "바이트 → 메시지" 코덱만 내린다.**
> 안드로이드 USB 권한 모델은 자바 API 에 묶여 있어서, 네이티브에서 USB 를 직접 열려면
> 파일 디스크립터를 넘겨야 하고 디버깅이 급격히 어려워진다.
> 즉 네이티브의 입력은 `ByteArray`, 출력은 디코딩된 이벤트다. 이러면 순수 함수라 테스트도 쉽다.

### 변경 범위

| 항목 | 내용 |
|---|---|
| `app/src/main/cpp/` 또는 `rust/` | 네이티브 소스 |
| `app/build.gradle.kts` | `externalNativeBuild { cmake { ... } }` 또는 카고 플러그인, `ndk { abiFilters }` |
| `CMakeLists.txt` / `Cargo.toml` | 빌드 스크립트 |
| `device/NativeUciDevice.kt` | `RadarDevice` 구현 + `external fun` 선언 |
| `device/DeviceFactory.kt` | 등록 |
| `AppSettings.kt` / `SettingsDialog.kt` | Kotlin 코덱 ↔ 네이티브 코덱 전환 스위치 (**A/B 비교용, 필수**) |
| `proguard-rules.pro` | JNI 로 호출되는 클래스/메서드 keep |
| CI | ABI 별 빌드, 네이티브 유닛테스트 |

### C++ vs Rust 비교

| 항목 | C++ | Rust | 이 프로젝트 판단 |
|---|---|---|---|
| **NDK 지원** | 1급. `externalNativeBuild` + CMake 로 Gradle 이 그대로 빌드 | 공식 지원 아님. `cargo-ndk` + `jniLibs` 복사 또는 Gradle 플러그인 필요 | C++ 유리 |
| **JNI 바인딩** | `extern "C" JNIEXPORT` 직접 작성. 보일러플레이트 많고 실수 잦음 | `jni` crate 로 타입 안전. 또는 **UniFFI** 로 바인딩 자동 생성 | Rust 유리 |
| **메모리 안전** | 수동. UAF/버퍼 오버런이 **앱 전체 크래시**(SIGSEGV) | 컴파일 타임 보장. 패닉은 잡아서 예외로 변환 가능 | **Rust 크게 유리** |
| **바이너리 크기** | 작다 (수십 KB~) | 런타임 포함으로 더 큼 (수백 KB, LTO/`panic=abort` 로 감축 가능) | C++ 유리(미미) |
| **빌드 시간** | 빠름 | 느림 (특히 클린 빌드) | C++ 유리 |
| **벤더 SDK 연동** | C 헤더를 그대로 include | `bindgen` 필요 (한 단계 더) | C++ 유리 |
| **테스트** | GoogleTest 별도 구성 | `cargo test` 기본 내장 | Rust 유리 |
| **크래시 분석** | ndk-stack + 심볼. 원인 파악 어려움 | 패닉 메시지 + 백트레이스가 명확 | Rust 유리 |
| **인력 확보** | 흔함 | 상대적으로 적음 | C++ 유리 |
| **동시성** | 데이터 레이스를 컴파일러가 못 막음 | `Send`/`Sync` 로 컴파일 타임 차단 | Rust 유리 |

### 권장 판단

```mermaid
flowchart TD
    Q1{"벤더가 C/C++<br/>라이브러리만 제공하나?"}
    Q1 -->|"예"| CPP["C++ — 얇은 래퍼만"]
    Q1 -->|"아니오"| Q2{"코덱을 여러 플랫폼에서<br/>재사용하나?"}
    Q2 -->|"예"| RUST["Rust + UniFFI 권장"]
    Q2 -->|"아니오"| Q3{"정말 네이티브가<br/>필요한가?"}
    Q3 -->|"아니오"| KT["Kotlin 유지 — 기본 답"]
    Q3 -->|"예"| RUST
```

| 상황 | 권장 |
|---|---|
| 벤더 C 라이브러리 래핑이 목적 | **C++** — 헤더 직결이 압도적으로 편하다 |
| UCI 코덱을 자체 제작 + 멀티플랫폼 | **Rust** — 프로토콜 파싱은 버퍼 경계 실수가 치명적인 영역이라 Rust 의 안전성이 정확히 값어치를 한다 |
| 그 외 전부 | **네이티브로 가지 않는다** |

### 절차 (Rust 기준 예시)

1. `specs/NNN-native-sdk/spec.md` — **성능/재사용 목표를 수치로**. "빠를 것 같아서"는 근거가 아니다.
2. **경계 API 를 먼저 설계**한다. 함수 수를 10개 이하로 유지:
   ```
   uwb_core_new() -> handle
   uwb_core_feed(handle, bytes) -> events[]   // 바이트 입력 → 디코딩 이벤트 출력
   uwb_core_build_start(handle, params) -> bytes  // 보낼 명령 바이트
   uwb_core_free(handle)
   ```
   **핵심: 상태를 네이티브가 갖되, I/O 와 스레딩은 Kotlin 이 갖는다.**
3. 네이티브 쪽 단위테스트를 먼저 작성 (기존 Kotlin 테스트 벡터를 그대로 이식).
4. `NativeUciDevice` 로 `RadarDevice` 구현. **기존 `UciSerialDevice` 를 지우지 않는다.**
5. 설정에서 두 구현을 전환하며 **같은 입력 → 같은 출력**을 비교 검증한다.

### JNI 초급자가 반드시 지킬 것

| 규칙 | 이유 |
|---|---|
| 네이티브에서 **JNI 콜백으로 UI 를 건드리지 않는다** | **P2**. 결과는 반환값으로 주고 Kotlin 이 Flow 에 넣는다 |
| 네이티브 스레드에서 JVM 호출 시 `AttachCurrentThread` 필수 | 안 하면 즉시 크래시 |
| 예외/패닉은 **경계에서 반드시 잡는다** | 네이티브 패닉이 JNI 를 넘어가면 프로세스가 죽는다 (**P8** 위반) |
| 핸들 해제를 `disconnect()`/`close()` 에 연결 | **P7**. 네이티브 메모리는 GC 가 회수하지 않는다 |
| `abiFilters` 를 명시 | 안 하면 APK 가 커지고, 없는 ABI 기기에서 런타임 크래시 |
| 시뮬레이터 경로는 **네이티브 없이도 동작** | **P6**. 네이티브 로드 실패 시 시뮬로 폴백 |

### 검증

- [ ] 네이티브 코덱과 Kotlin 코덱이 **동일 바이트 입력에 동일 결과** (양쪽 통과하는 테스트 벡터)
- [ ] 4개 ABI(최소 `arm64-v8a`) 빌드 성공, 실기기 확인 `[needs-device]`
- [ ] 30분 연속 구동 후 네이티브 메모리 증가 없음
- [ ] 잘린 패킷·쓰레기 바이트 주입 시 크래시 없이 무시 (**P8**)
- [ ] release(R8) 빌드에서 JNI 심볼 정상

---

# 6. 부록

## 6.1 빌드·실행·테스트

### 빌드 변형 (Build Variant)

| 변형 | 의미 |
|---|---|
| `simDebug` | **기본.** 첫 실행 시 UWB·BLE 모두 시뮬 |
| `hwDebug` | 첫 실행 시 모두 실물 |

> 플레이버는 **최초 실행 기본값**일 뿐이다. 실제 조합은 앱 내 ⚙ 설정에서 바꾸고
> SharedPreferences 에 저장된다 (**P6-b**). 그래서 `simDebug` 로 빌드해도 실물 테스트가 된다.

### 명령

```bash
# 단위 테스트 (Claude 세션이 실행하는 유일한 Gradle 명령)
gradlew testSimDebugUnitTest

# 빌드·설치·logcat 은 Android Studio 에서 사람이 수행
```

> ⚠️ 사람이 Android Studio 로 빌드 중일 때 `gradlew` 를 동시에 돌리면 락 충돌이 난다.

### 테스트 구조

| 대상 | 테스트 | 성격 |
|---|---|---|
| `parser/` | `ParserTest` (원본 32 케이스) | 순수 JVM. **약화 금지** (**P15**) |
| `ble/OobParser` | `OobParserTest` | 순수 JVM |
| `device/uci/*` | `UciPacketTest`, `UciParamsTest`, `UciClientTest`, `RangeDataTest` | fake 채널 주입 |
| `device/*` | `LineAssemblerTest`, `LineRouterTest`, `WatchdogRadarDeviceTest`, `FriendlyUsbErrorTest`, `SimulatorDeviceTest` | 가짜 시계·가짜 채널 |
| `ui/*Logic` | `RadarMathTest`, `TimelineLogicTest`, `OobAutoStartTest` | 순수 함수 |

**새 코드를 짤 때**: "이 로직을 순수 함수로 뽑을 수 있나?"를 먼저 묻는다.
뽑히면 테스트가 공짜다. 안 뽑히면 하드웨어가 있어야만 검증 가능한 코드가 된다.

## 6.2 코딩 규칙 체크리스트

푸시 전에 이 목록을 훑는다.

- [ ] `ui/` 에 `android.hardware.usb` / `android.bluetooth` / `usbserial` import 없음 (**P1**)
- [ ] Device 구현이 UI 를 직접 부르지 않음 — Flow 로만 (**P2**)
- [ ] 파서에 `android.*` import 없음 (**P3**)
- [ ] 새 데이터 소스는 `RadarDevice` 를 구현하고 팩토리에 등록 (**P4**)
- [ ] BLE 변경이 `ble/` 밖으로 새지 않음 (**P5**)
- [ ] 시뮬레이터로 먼저 검증했다 (**P6**)
- [ ] `disconnect()` 가 `stop flag → cancel/join → close` 순서다 (**P7**)
- [ ] 깨진 입력에 예외를 던지지 않는다 (**P8**)
- [ ] UI 발행이 conflate 되어 있다 (**P9**)
- [ ] 프로토콜 상수를 단일 파일에서만 정의 (**P10-c / P11**)
- [ ] `docs/CHANGELOG.md` 오늘 날짜 절 갱신
- [ ] `specs/NNN-*/tasks.md` `## 기록` 에 한 줄
- [ ] 화면·문구 변경 시 `docs/user_guide/` 반영
- [ ] `gradlew testSimDebugUnitTest` 통과

## 6.3 자주 하는 실수 (이 도메인 특유)

| 증상 | 진짜 원인 | 확인 방법 |
|---|---|---|
| **연결은 되는데 측정 0건** | UCI 세션 파라미터 불일치 (**최다**) | `RANGE_START` 성공 로그 후 `SESSION_INFO_NTF` 가 오는지. 폰 앱 기본값과 대조 |
| OTG 꽂아도 앱이 안 뜸 | `usb_device_filter.xml` 에 VID/PID 없음 | `adb shell dumpsys usb` |
| BLE 스캔이 조용히 실패 | 런타임 권한 미보유 | logcat 권한 경고. `MainActivity.requestBlePermissionsIfNeeded()` |
| 주소는 맞는데 안 붙음 | 바이트 순서를 한 번 더 반전 | 양쪽 로그 hex 나란히 비교 |
| 앱 재시작하면 설정이 실물로 돌아감 | 플레이버 기본값과 저장값을 혼동 | `SettingsStore.load()` 동작 이해 |
| 화면이 끊김 | UI 에서 무거운 계산 / conflate 누락 | Layout Inspector, recomposition 카운트 |
| 테스트만 통과하고 실물이 안 됨 | fake 가 실물과 다른 동작 | fake 를 실물 로그 기준으로 다시 만든다 |

## 6.4 용어집

| 용어 | 뜻 |
|---|---|
| **UWB** | Ultra-Wideband. 수 cm 정밀도의 거리 측정 무선 |
| **UCI** | UWB Command Interface. FiRa 표준 호스트↔칩 바이너리 프로토콜 |
| **Controller / Controlee** | 세션을 주도하는 쪽 / 따르는 쪽. 이 앱+보드가 Controller, 상대 폰이 Controlee |
| **Initiator / Responder** | 레인징 라운드를 시작하는 쪽 / 응답하는 쪽 |
| **TWR / DS-TWR** | Two-Way Ranging. 왕복 시간으로 거리 계산. DS = Double-Sided(정밀도↑) |
| **AoA** | Angle of Arrival. 도래각 (안테나 2개 이상 필요 — 이 보드는 1개) |
| **STS** | Scrambled Timestamp Sequence. 보안 레인징용 시퀀스. 양쪽 키가 같아야 한다 |
| **OOB** | Out-Of-Band. UWB 세션 파라미터를 다른 채널(BLE)로 미리 주고받는 것 |
| **GATT** | BLE 의 속성 프로토콜. Service/Characteristic 구조 |
| **PBF** | Packet Boundary Flag. UCI 패킷이 여러 조각으로 나뉘었음을 표시 |
| **TLV** | Tag-Length-Value. UCI APP_CONFIG 의 인코딩 형식 |
| **RSTU** | UWB 시간 단위 (`SLOT_DURATION` 등에서 사용) |
| **OTG** | On-The-Go. 폰이 USB 호스트가 되는 모드 |
| **conflate** | 소비자가 느리면 중간 값을 버리고 최신만 전달하는 Flow 연산자 |
| **데코레이터** | 같은 인터페이스로 감싸서 기능을 얹는 패턴 (`WatchdogRadarDevice`) |
| **maker / checker** | 구현 세션 / 검수 세션. maker 는 `done` 을 못 붙인다 (**P12**) |

## 6.5 신규 개발자 온보딩 순서

**Day 1 — 돌려본다**
1. Android Studio 로 열고 변형을 `simDebug` 로 두고 실행.
2. 연결 → OOB → START 를 눌러 레이더가 도는 걸 본다. **실물 없이 전부 된다.**
3. `gradlew testSimDebugUnitTest` 를 돌려 전부 초록인지 확인.

**Day 2 — 읽는다 (이 순서대로)**
1. `constitution.md` (10분) — 규칙
2. `parser/Models.kt` (5분) — 데이터가 무엇인가
3. `device/RadarDevice.kt` + `ble/BleOobChannel.kt` (15분) — 계약이 무엇인가
4. `device/SimulatorDevice.kt` (20분) — 가장 단순한 구현체로 흐름 파악
5. `ui/ConsoleViewModel.kt` (40분) — 모든 게 만나는 곳
6. `device/UciSerialDevice.kt` (60분) — 실제 프로토콜

**Day 3 — 작게 고쳐본다**
- 추천 연습: 측정 패널에 "최근 1초 수신 건수"를 추가한다.
  → `ConsoleUiState` 에 필드 추가 → `publish()` 에서 계산 → Composable 에서 표시.
  계층을 한 바퀴 도는 최소 변경이라 구조가 몸에 남는다.

**하지 말아야 할 것**
- `_reference/` · `_reference_controlee/` 수정 (읽기 전용)
- 테스트를 통과시키려고 테스트를 고치기 (**P15**)
- Phase 2/3 기능 선구현 (**P16**)
- spec/plan/tasks 없이 코드부터 쓰기

---

**관련 문서**

| 문서 | 내용 |
|---|---|
| `constitution.md` | 불변 원칙 (P1~P17) |
| `design.md` | UI 진실의 원천 |
| `specs/NNN-*/` | 기능별 spec / plan / tasks |
| `docs/CHANGELOG.md` | 날짜별 변경 이력 |
| `docs/user_guide/` | 앱 사용자 매뉴얼 |
| `_reference/README.md` | Python 원본 구조 |
| `_reference_controlee/` | Controlee 폰 앱 (BLE OOB 진실의 원천) |
