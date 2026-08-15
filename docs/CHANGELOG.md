# CHANGELOG — UWB Console (Kotlin/Android)

이 프로젝트의 변경 이력을 **날짜별로** 기록한다. push 하기 전에 반드시 갱신한다
(규칙: `CLAUDE.md` "푸시 전 체크리스트").

## 기록 규칙

- 최신 날짜가 위로 온다 (역순).
- 날짜 아래에 분류별로 묶는다: `추가` / `변경` / `수정` / `문서`.
- 한 줄은 **사용자·다음 세션이 이해할 수 있는 문장**으로 쓴다. 커밋 해시 나열이 아니다.
- 관련 spec·태스크 번호가 있으면 괄호로 병기한다 (예: `(006 T301)`).
- `[needs-device]` 처럼 사람 확인이 남은 항목은 문장 끝에 태그를 붙인다.

---

## 2026-08-15

### 추가
- **모드 4 "자동 연결 대기" (GATT 역방향) 구현** — 콘솔이 connectable 광고(128-bit UUID
  목록)로 폰을 부르고 GATT 서버(BOARD_INFO Read / PHONE_INFO Write)로 정보를 교환하는
  4번째 OOB 방식. iPhone 을 지원하는 유일한 자동 경로 (사양서 v0.5). 설정에서 선택 가능,
  선택 시 광고 권한 자동 요청. 폰 연결 후 30초 내 정보 미수신이면 수동 입력 안내(오류 아님),
  연결이 끊기면 광고 재개. 시뮬레이터도 모드 4 흐름 재현. `testSimDebugUnitTest`
  152/152 green (기존 147 무수정 + 신규 5). (009 T101~T304, ViewModel·device/·parser/ 0줄 변경)
- **모드 4 nRF Connect 실측 통과 보고** — 광고에 `5F1D0003` 이 Service UUID 목록으로 표시
  (계약 §5-4 일치), connectable·Service Data 없음·BOARD_INFO Read·PHONE_INFO Write 반영
  확인 (검수 16 + 15 전반, 사용자). 잔여는 폰 앱 완성 후 합동 E2E (검수 15 후반·17·18). (009 T401)

### 문서
- **실기기 검수 10~14 전 항목 통과 보고 반영** — 폰 세션 handoff
  (`docs/handoff/HANDOFF_검수10-14_결과통보.md`, 폰 기준 커밋 `1fb44f0`) 수령.
  검수 11(8-13)·10/12/13/14 폰쪽(8-15) 통과, §2-1 병행안 실물 검증. spec 008 T401~T403
  `[maker-ready]` 표기 + `## 기록` 갱신 — `[pass]` 확정은 checker 세션 몫. TODO A 절을
  결과·운영 주의점(v1 앱 잔존 함정, 관찰 창 10초 순서)으로 재편, B 절에 checker 판정·
  pin bump(폰 main 머지 SHA 대기) 순서 정리. (008 T401~T403)

---

## 2026-08-13

### 문서
- **검수 TODO 재편 — 메인 문서를 폰 리포로 이관** — 합동 검수(검수 10~13 + 14 잔여)의
  상세 절차·통과 기준·실패 시 기록 요령을 폰 리포 `docs/TODO.md` 에 제3자 검증자용으로
  전면 개정하고, 콘솔 `docs/TODO.md` 는 콘솔 쪽 진단 보조로 역할 축소. 사양서 v0.5 반영
  (모드 4 는 코드 미착수 — 검수 대상 아님 명시), C 절의 폐기된 콜드 웨이크 서술
  (ADV_INFO 트리거) 을 모드 4 기준으로 교체. (008 검수 / 009 참조)

---

## 2026-08-12

### 추가
- **ADVERTISE 모드(광고 송출) 완성** — 사양서 §2-1 이 "병행 송출"로 확정(사람, 폰 리포 세션
  경유)되어 게이트 해제. 콘솔이 보드 정보를 광고(`5F1D0003`, Service Data)하면서 폰 비컨을
  관찰 병행. 송출 실패(칩셋 제약·권한)는 안내 후 관찰·수동 폴백 유지. 설정에서 선택 가능해짐,
  ADVERTISE 선택 시 광고 권한 자동 요청. (008 T202, 근거: docs/handoff/HANDOFF_T002)

### 문서
- **BLE OOB 사양서 v0.5 — 모드 4 (GATT 역방향) 신설** — iOS 지원 확정(G0)에 따라 폰이
  아무것도 송출하지 않는 유일한 자동 경로를 계약화. 콘솔=GATT 서버(`5F1D0003` 서비스 +
  BOARD_INFO `5F1D0004` Read / PHONE_INFO `5F1D0005` Write Without Response) +
  connectable 광고(UUID 목록 21B), 폰=central. 모드 3 과 대체 관계(동시 운용 안 함),
  §10 iOS 적합성 절 신설, 모드 1~3·payload 7B 무변경. 폰 리포 사본 배치 + 회신 handoff
  전달(폰 spec 002 T001 해제). (009 T001·T002, 근거: 폰 handoff 모드4 개정 요청)
- **spec 009 신설** — 콘솔 GATT-SERVER 모드 구현 계획 (spec/plan/tasks, 코드는 미착수)
- **`docs/TODO.md` 를 008 검수 인수인계로 교체** — 이전 007 인수인계는 실기기 검증까지 전부
  해소(git 이력 참조). 실기기 검수 10~14 절차·콘솔 쪽 로그 진단 지도·마무리 절차(태그·pin bump)·
  후속 검토 항목 포함. 폰 리포 `docs/TODO.md`(feature/001-ble-3mode) 와 나란히 펴놓고 합동
  테스트하는 구조. 검수 14 부분 통과(콘솔 ADVERTISE 광고 nRF 실측) 기록
- **BLE OOB 사양서 v0.4** — §2-1 Draft 해제(병행 송출 확정) + §2-2 역할 정리 신설:
  **콘솔의 Phase 2 정체성은 송출·관찰자(BEACON/ADVERTISE)**, SCANNER 는 v1 회귀용.
  폰 백그라운드 웨이크는 폰 리포 spec 002(cold-wake) — 콘솔 계약 무변경. 폰 리포 사본 전달
- README "OOB 교환 방식(3모드)" 절 신설, user_guide 광고 송출 설명 갱신 (008 T303)

---

## 2026-08-11

### 수정
- **main 테스트 red 복구** — 2026-08-10 실기기 최적화(PR #1)가 `buildAppConfigs` 를 26→22개로
  축소하면서 `UciParamsTest` 스냅샷을 갱신하지 않아 `testSimDebugUnitTest` 가 실패하던 것을
  검증된 22개 구성으로 동기화. 142/142 green. (007 후속)

### 추가
- **BLE OOB 3모드 — 콘솔 측 구현** (008 T100~T301). 설정에 "OOB 교환 방식" 선택 신설:
  스캐너(v1 GATT, 기본값)·비컨 관찰(커넥션리스 수신)·광고 송출(준비 중 — 사양 §2-1 확정 대기).
  - `BeaconBleOobChannel` 신설 — 폰 광고의 Service Data 에서 OOB 정보 수신, 연결 없음.
    무발견 10초 후 "광고 없음 + 모드 짝 확인" 안내(조용한 실패 금지), 광고 내용 변경(주소
    재발급) 감지 시 자동 재전달
  - 시뮬레이터도 3모드 재현 (폰 없이 검증) — 커넥션리스 모드는 connect/read 지연 0
  - `ViewModel`·나머지 UI·`device/`·`parser/` **0줄 변경** (P5 검증: git diff 게이트 통과)
  - 검증: `testSimDebugUnitTest` **147/147 green** (신규 5건), ui/ bluetooth import 0건,
    ble/→device import 0건. 실물 폰과의 E2E 는 `[needs-device]` (사양서 검수 10~14)

### 문서
- **Phase 2 착수 — repo 관리 규칙 확정** (`docs/repo_guide.md` 신설). 새 리포 없이 main 단일 trunk,
  버전은 태그 `v<M>.<m>_<UWB역할>_<BLE역할>` 로 고정 (v1 짝: `v1.0_controller_scanner` ↔
  `v1.0_controlee_advertise`). 장수 v2 브랜치·버전별 문서 분기 금지. (008 T002)
- **constitution 개정** — P11-a/P11-b (controlee 동시 개발·사양서 마스터 이관), P18 신설 (태그·원자 규칙). (008 T002)
- **BLE OOB 사양서 v0.3 Draft** — 마스터를 이 리포 `docs/oob/` 로 이관. 3모드(SCANNER/BEACON/ADVERTISE)
  도입, 광고 Service Data 규격(28B≤31B), 콘솔→폰 방향 UUID `5F1D0003` 신설. payload v1 7B 무변경.
  ADVERTISE 병행안은 §2-1 미결 `[human]`. (008 T001)
- **specs/008-ble-beacon 신설** — spec/plan/tasks 3종. 인터페이스 유지 전략 (A) 채택 근거를 plan D1 에 기록. (008)
- **controlee handoff** — 폰 리포(`D:\dev\uwb_controlee_app`) `docs/handoff/` 에 인수 문서 + 사양서 v0.3 사본 전달 (커밋은 폰 세션 몫). (008 T003)

### 변경
- **controlee submodule pin → `38ca0c8`** (`v1.0_controlee_advertise`) — v1 짝 태그를 pin 으로 기록.
  이전 pin 은 OOB 없던 시절(e36272f). (008)
- **v1/v2 동시 설치 지원** — v2 의 `applicationId` 를 `com.mcandle.uwbconsole.v2` 로 분리
  (versionCode 2 / versionName 2.0), 런처 이름 "UWB Console 2". v1 APK 와 한 폰에 공존.
  provider 없음·USB_PERMISSION 브로드캐스트는 `setPackage` 자기 앱 한정이라 충돌 요소 없음. (008 T100)

---

## 2026-08-10 (2)

### 수정
- **`toHex` 미정의 빌드 오류** — `UciClient.kt` 등에서 참조하던 `ByteArray.toHex()`가 누락되어 빌드가 실패하던 문제 해결. `device/uci/UciUtils.kt`에 공통 확장 함수로 신설 및 테스트 코드의 중복 정의 제거.
- **DWM3001CDK J20(User USB) 통신 불가** — 호스트가 통신 준비가 되었음을 알리는 DTR/RTS 신호가 없어 보드가 데이터를 수용하지 않던 문제. `UsbPortOpener.kt`에서 포트 오픈 시 `dtr=true`, `rts=true` 설정을 추가하여 해결.
- **`SET_APP_CONFIG` 실패 (0x32 SYNTAX_ERR)** — 보드 펌웨어가 `MAX_NUMBER_OF_MEASUREMENTS`(0x32) 파라미터를 거부하고 100바이트 이상의 페이로드를 처리하지 못하던 문제. `buildAppConfigs()`에서 문제 항목을 제거하고 필수 파라미터 위주로 최적화하여 세션 수립 성공.
- **레인징 데이터 수신 시 간헐적 Crash** — 보드마다 미세하게 다른 `RANGE_DATA` 규격이나 빠른 수신 속도(100ms)로 인해 발생할 수 있는 파싱 예외 대응. `RangeData.kt`에 개별 측정치 단위의 try-catch를 추가하여 안정성 강화.

### 변경
- **UCI 진단 로그 강화** — 보드로부터 들어오는 가공되지 않은 바이트를 확인하기 위한 `RAW RX` 로그 추가. 모든 UCI 관련 로그(TX/RX/RAW)를 안드로이드 **Logcat(`tag:UciSerialDevice`)**으로도 동시 출력하도록 연동하여 디버깅 편의성 개선.

### 테스트
- **실기기 확인 성공 `[pass]`** — DWM3001CDK(J20 포트) 연결 후 `Connect` -> `Start Ranging` 시퀀스가 정상 동작하며, 실제 거리 측정 데이터가 `RAW RX`로 들어오는 것을 확인 (007 T603~T608).

---

### 문서
- **`docs/dev_guide.md` 신설** — 개발자용 종합 가이드. 안드로이드 Kotlin 초급자 기준으로 작성.
  - 아키텍처 정의 + **기술 선택 근거** (Compose vs XML View, Coroutines/Flow vs RxJava/LiveData,
    MVVM vs MVI/Clean, DI 프레임워크 미도입, 단일 모듈, usb-serial-for-android, JUnit5+kotest,
    플레이버+런타임 설정 전환) — 각 항목마다 후보와 탈락 사유 병기
  - 프로그램 구조도 (패키지 트리 / 런타임 데이터 흐름 / 정상 시퀀스 / 상태 전이) — mermaid
  - 프로그램 파일별 설명표 ("이 파일을 여는 순간" 열 포함)
  - 레이어 간 인터페이스 계약 5종 (UI↔VM / VM↔Device / VM↔BLE / Device↔Parser / 앱↔외부) — mermaid
  - 변경 시나리오별 가이드 6종: BLE Scanner→Beacon(Phase 2), BLE SDK AOSP→제조사,
    UWB 보드 정보 변경(4갈래 판별), Controlee 인터페이스 변경, 화면 UI 변경,
    JNI 자체 SDK 제작(C++ vs Rust 비교표 + 권장 판단 흐름)
  - 부록: 빌드/테스트, 코딩 규칙 체크리스트, 이 도메인 특유의 실수, 용어집, 신규 개발자 3일 온보딩
- **`docs/uwb_dev_guide.md` 신설** — UWB 보드 인터페이스 개발 가이드. **임베디드 입문자** 기준.
  앱 구조(dev_guide)·사용법(README)과 내용이 겹치지 않게 "보드와 폰 사이"만 다룬다.
  - 임베디드 마인드셋(앱 개발 가정이 왜 안 통하는가), ToF/TWR 원리와 1ns=30cm 감각
  - 보드 해부(MCU/UWB칩/J-Link OB/안테나 분리), DW1000 vs DW3000 세대 차이,
    펌웨어 종류(UCI vs 텍스트 CLI)에 따라 통신이 달라진다는 점
  - 물리 계층: OTG 전원·케이블·VCOM 2포트·8N1·DTR/RTS·부팅 쓰레기 데이터
  - 프레이밍: "바이트 스트림에는 경계가 없다", 텍스트/UCI 재조립, PBF, 재동기화
  - UCI: CMD/RSP/NTF 구분, 명령 직렬화, 타임아웃 산정법, 세션 수명주기, **좀비 세션**
  - 파라미터 정합: **무증상 실패** 진단 흐름, 양쪽 일치 항목표, 엔디언·단위 함정
  - 타이밍(버퍼 오버런, 안드로이드 Doze/권한), RF·안테나(NLOS·안테나 딜레이 캘리브레이션)
  - **오류 유형별 대체 방안** — 연결/프로토콜/측정 3계층 × (원인→진단→즉시 우회→근본 대응) 표
    + "어디부터 볼 것인가" 결정 트리
  - 방어적 코딩 8패턴, 이분법 디버깅과 필수 도구 5종, 새 보드 브링업 10단계 체크리스트,
    숫자 참조표(이 프로젝트 실제 값)·용어집
- README 문서 지도에 `docs/dev_guide.md` · `docs/uwb_dev_guide.md` 행 추가

---

## 2026-08-09

### 추가 — 007 UCI Device 구현 (Phase 1~5, unicast)
- **`UciSerialDevice`** — DWM3001CDK 를 UCI 호스트로 직접 구동한다.
  `SESSION_INIT → SET_APP_CONFIG → RANGE_START` / `RANGE_STOP → SESSION_DEINIT`,
  단계별 실패는 `ERR(단계명)` 이벤트로 타임라인에 표시 (007 T401~T405)
- `device/uci/` 신설 — `UciParams`(세션 파라미터 단일 출처 + 길이표), `UciCodes`(GID/OID/Status/State),
  `FiraAppConfig`(TLV 인코딩), `UciPacket`(헤더·PBF 재조립), `UciClient`(명령-응답·NTF), `RangeData`(TWR 디코딩)
- **OOB → ranging 자동 시작** — 폰 주소·SessionID 를 받으면 장치에 반영하고, 준비 조건이
  갖춰지는 순간 **정확히 한 번** ranging 을 시작한다. SessionID 불일치면 경고 후 보류 (007 T502~T504)
- 설정에 **보드 통신 방식**(UCI / 텍스트 CLI) 추가. 기본값 UCI (007 T505)
- `RadarDevice.applyOobParams()` — 기본 구현 false 라 기존 구현체는 수정 없이 동작 (007 T501)
- `openUsbSerialPort()` 공통 헬퍼 — 텍스트/UCI 두 경로가 같은 포트 열기·권한 로직을 쓴다 (007 T204)

### 수정
- **`WatchdogRadarDevice` 좀비 코루틴 (P7 위반)** — 500ms 폴링 루프가 `init` 에서 시작돼
  **연결을 해제해도 영구히** 돌고 있었다. connect 에서 시작하고 disconnect 에서 정리하도록 수정.
  이 루프가 가상시간 스케줄러를 끝없이 돌려 **전체 테스트 스위트를 무한 정지**시키고 있었다 (005 T101 후속)
- `UciClientTest` 가 값을 반환하는 형태(`= runBlocking {}`)라 JUnit5 가 5건 중 2건만 실행하던 문제.
  블록 본문으로 교정하고 모든 조건 대기에 상한을 뒀다

### 문서
- `specs/007-uci-device/tasks.md` — 태스크 상태·기록 갱신 + **파라미터 대조표(T102)** 작성
- `specs/005-usb-stability/tasks.md` — 워치독 결함 수정 기록

### 테스트
- `gradlew testSimDebugUnitTest` **142건 green / 실패 0** (기존 87 + 신규 55:
  UciParams 11 · UciPacket 9 · RangeData 9 · UciClient 5 · OobAutoStart 6 · AppSettings 4 등)
- 실기기 확인(T603~T608)은 미완 — 폰·보드 필요 `[needs-device]`

---

## 2026-08-08 (2)

### 문서 — UCI 경로 확인에 따른 전제 수정 (구현 착수 전)
- **실기기 확인에서 002 의 전제가 틀렸음이 드러남.** DWM3001CDK(DW3_QM33 SDK)는
  `DIST:`/`ANGLE:` 텍스트를 출력하지 않고 **UCI 바이너리로만 통신**한다.
  증상: BLE OOB 는 `OOB_DONE` 정상 도달·USB 연결 정상이나 수신율 0 Hz, `START` 무반응.
  원본이 실측 성공한 경로는 `_reference/main.py:44` 의 `USE_UCI = True`(`UciSerialDevice`)
- `constitution.md` P10 개정 (P10-a/b/c) — 데이터 계약을 텍스트 라인 / UCI 바이너리
  **두 갈래**로 인정. 둘 다 산출물은 동일한 `Measurement`. UCI 파라미터는 폰과 바이트 일치 필수
- `specs/002-device-layer/spec.md` — "UciSerialDevice 비범위 확정" **철회** + 사유 기록
- `specs/007-uci-device/{spec,plan,tasks}.md` 신설 — **unicast 한정** UCI 호스트 이관 계획.
  파라미터 계약표, 이관 제외 목록(6,764줄 중 필요한 부분만), 6단계 태스크, 파라미터 대조표 틀
- `specs/acceptance-map.md` — 10번 항목(UCI 세션 수립 → 실측 ranging) 추가
- `docs/TODO.md` 신설 — 007 인수인계 문서. 현재 상태·읽을 순서·Phase 별 할 일·함정 6가지·
  실기기 확인 절차·기록 방법. 다른 작업자가 이 문서만 읽고 이어받을 수 있도록 작성

> 구현은 아직 착수하지 않았다. 문서 확인 후 Phase 1(파라미터·순수 함수)부터 시작한다.

---

## 2026-08-08

### 추가
- **런타임 설정 화면** — TopBar `⚙ 설정` 에서 UWB(레이더)와 BLE(OOB)의 시뮬/실물을
  각각 선택. 4조합(전체 시뮬 / UWB만 시뮬 / BLE만 시뮬 / 전체 실물)을 재빌드 없이 전환하고
  SharedPreferences 에 저장한다 (006 T101/T102/T401) [needs-device]
- `ble/BleChannelFactory.kt` — 설정에 따라 시뮬/실물 BLE 채널 선택 (006 T201)
- `device/ensureUsbPermission()` — 연결 전 USB 런타임 권한 확보 (006 T202)
- TopBar `OOB` 버튼 — scan → 첫 기기 connect → readOob 자동 진행 (004 표준 순서)
- BLE 스캔 사전점검 — 블루투스 꺼짐 / 권한 미허용 / 위치 서비스 꺼짐을 `[OOB]` 로그로 알림 (004 T301 후속)

### 변경
- 시뮬↔실물 전환 단위가 빌드 플레이버 1축에서 **UWB·BLE 2축**으로 바뀜.
  빌드 플레이버(`sim`/`hw`)는 최초 실행 기본값으로만 남는다 (constitution P6-a/P6-b 개정)
- `ConsoleViewModel` 이 디바이스·BLE 채널을 StateFlow 로 보유하고 `flatMapLatest` 로 재구독 —
  설정이 바뀌면 수집 코루틴 재생성 없이 새 구현체로 전환된다 (006 T301/T302)
- TopBar 를 2단으로 분리 (1행: 제목·상태칩·설정 / 2행: 연결·OOB·START·STOP)
- 상태 칩이 현재 조합 라벨을 표시 (`SIM` / `SIM UWB / 실물 OOB` / `REAL` …)

### 수정
- **USB "권한 없음" 오류** — `UsbPermission.request()` 가 어디에서도 호출되지 않아
  권한 다이얼로그가 뜨지 않던 결함. 연결 전 권한 확보 경로를 배선하고,
  케이블 재부착 시 자동 재연결도 같은 경로를 타게 함 (002 T304 후속)
- **시스템바 침범** — targetSdk 36 edge-to-edge 미처리로 TopBar 가 상태바,
  로그 패널이 제스처바에 깔리던 문제. `enableEdgeToEdge()` + `safeDrawingPadding()` (003 후속)
- **레이더가 화면 아래로 쏠림** — 반원 중심이 캔버스 바닥에 고정돼 세로로 긴 영역에서
  위쪽이 통째로 비던 문제. 중심 y 를 세로 중앙으로 계산 (003 후속)
- **해제 후에도 세션 색이 남음** — 연결 해제 시 5단계 타임라인을 전부 대기색으로 되돌리고
  도달단계·에러·측정 버퍼를 실제로 리셋 (003 후속)

### 문서
- `specs/006-runtime-settings/` 신설 — `spec.md` / `plan.md` / `tasks.md`
- `constitution.md` P6 개정 (P6-a, P6-b)
- `design.md` — §3 인셋·레이더 배치 규칙, §3.1 "세션 없음", §3.2 설정 화면, §5 상태표,
  §6 "설정 화면 신설 금지" 철회
- `CLAUDE.md` / `AGENTS.md` — **SDD 문서 3종(spec → plan → tasks)** 규칙,
  대화로 들어온 요청도 문서에 남기는 규칙 추가
- `specs/acceptance-map.md` — 9번 항목(4조합 런타임 전환) 추가
- `docs/CHANGELOG.md`(이 문서) / `docs/user_guide/`(README·화면 설명·문제 해결) 신설
- 루트 `README.md` 신설 — GitHub 공개용. 개요·기능·모드·빌드·아키텍처·구조·테스트·SDD 워크플로·문서 지도
- `CLAUDE.md` / `AGENTS.md` — 문서 배치 규칙 + **푸시 전 체크리스트**(CHANGELOG 갱신 의무) 추가

---

## 2026-08-08 (이전 — 초기 구축)

### 추가
- SDD 셋업 (constitution / design / specs 001~005 / acceptance-map)
- 001 Parser & Models — 원본 32 테스트케이스 이관 후 구현
- 002 Device Layer — `RadarDevice` 인터페이스, `SimulatorDevice`, `UsbSerialDevice`,
  LineAssembler/LineRouter, USB 권한 헬퍼
- 003 UI & RadarCanvas — Compose 단일 화면, 폴라뷰, 세션 타임라인, 50ms 펌프 ViewModel
- 004 BLE OOB — `BleOobChannel`, 시뮬/실물 구현체, OOB 페이로드 파서
- 005 USB 안정화 — 수신 워치독, 자동 재연결, 친화 오류 문구, 로그 파일 저장
