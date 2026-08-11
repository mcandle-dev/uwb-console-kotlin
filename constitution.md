# Constitution — UWB Console (Kotlin/Android)

이 문서는 모든 feature, 모든 세션에 적용되는 **불변 원칙**이다.
spec/plan/tasks 는 바뀔 수 있으나 이 문서의 규칙은 위반할 수 없다.
원본: `_reference/` (Python Flet, radar_test_console) 의 검증된 규칙을 승계한다.

---

## 1. 계층 구조 (위반 금지)

```
UI (Compose + ViewModel)
   ↑ StateFlow 만 구독
Device (RadarDevice 인터페이스 + 구현체)
   ↑ 순수 함수 호출
Parser (순수 Kotlin 함수)
```

- **P1.** UI 계층은 시리얼/USB/BLE 를 직접 import 하지 않는다.
  (`usb-serial-for-android`, `android.hardware.usb`, `android.bluetooth` 는 Device 계층 전용)
- **P2.** Device 계층 콜백/코루틴에서 UI 를 직접 조작하지 않는다.
  데이터는 **Flow 로만** 흘리고, UI 가 collect 한다.
- **P3.** Parser 는 순수 함수다. Android API·하드웨어·UI 에 의존하지 않으며
  JVM 단위테스트만으로 100% 검증 가능해야 한다.

## 2. 디바이스 추상화 (로드맵 제약)

- **P4.** 모든 데이터 소스는 `RadarDevice` 인터페이스를 구현한다:
  `SimulatorDevice`(Phase 1 최우선), `UsbSerialDevice`(Phase 1), 향후 확장.
- **P5. BLE 는 반드시 `BleOobChannel` 인터페이스 뒤에 둔다.**
  - Phase 2: Beacon/Advertise 모드 → 구현 교체
  - Phase 3: JNI 제조사 SDK → 구현 교체
  - 어느 경우에도 UI·UWB·Parser 코드는 **한 줄도 수정되지 않아야 한다.**
- **P6.** 시뮬레이터 우선(하네스). 실물 보드 없이 전체 앱이 동작·검증 가능해야
  하며, 소스가 아닌 **설정/빌드 플레이버로** 시뮬레이터↔실물을 전환한다.
  - **P6-a (2026-08-08 개정, spec 006).** 전환 단위는 **UWB(RadarDevice)와 BLE(BleOobChannel)
    각각**이다. 한쪽만 시뮬인 혼합 모드가 유효한 상태다 (예: UWB=시뮬 / OOB=실물 폰).
  - **P6-b (2026-08-08 개정, spec 006).** 빌드 플레이버(`BuildConfig.USE_SIMULATOR`)는
    **최초 실행 기본값**이고, 실제 선택은 앱 내 설정 화면이 덮어쓴다(영속화).
    "소스 수정으로 전환 금지" 원칙은 그대로다 — 사람이 코드를 고치지 않고 전환할 수 있으면 된다.
  - 구현체 선택은 반드시 팩토리(`device/DeviceFactory.kt`, `ble/BleChannelFactory.kt`)를
    거친다. UI 는 어떤 구현체가 선택됐는지 타입으로 알지 못한다 (P1 유지).

## 3. 동시성·수명주기

- **P7.** 디바이스 I/O 는 전용 CoroutineScope 에서 수행하고,
  종료 시 `stop flag → job cancel/join → close` 순서를 지킨다. 좀비 코루틴 금지.
- **P8.** 깨진 UART 데이터가 들어와도 앱은 죽지 않는다.
  Parser 는 실패를 null/Result 로 반환하고, Device 는 해당 라인을 건너뛴다.
- **P9.** UI 갱신은 conflate 된 StateFlow 로 스로틀한다 (원본의 50ms 펌프 승계).

## 4. 데이터 계약

- **P10.** UART 계약은 원본과 동일: `DIST:<cm>,ANGLE:<deg>` 라인 기반.
  계약 변경은 spec 수정 + 양쪽(펌웨어 문서) 합의 없이는 금지.
  - **P10-a (2026-08-08 개정, spec 007).** 위 텍스트 라인 계약은 **유일한 계약이 아니다.**
    DWM3001CDK 의 DW3_QM33 SDK 펌웨어는 텍스트를 출력하지 않고 **UCI 바이너리**로만 통신한다
    (원본이 실측 성공한 경로 = `main.py: USE_UCI = True` → `UciSerialDevice`).
    따라서 데이터 계약은 두 갈래를 모두 인정한다:
    1. **텍스트 라인** — `DIST:<cm>,ANGLE:<deg>` (시뮬레이터, 텍스트 CLI 펌웨어)
    2. **UCI 바이너리** — `SESSION_INFO_NTF(RANGE_DATA)` 디코딩 결과
  - **P10-b.** 두 갈래 모두 최종 산출물은 **동일한 `Measurement` 모델**이다.
    UI·ViewModel 은 어느 갈래에서 왔는지 알지 못한다 (P1/P4 유지).
    UCI 경로도 로그에는 `DIST:<cm>` 표기를 남겨 로그 콘솔 분류를 승계한다(원본 동일).
  - **P10-c.** UCI 세션 파라미터(`uci_params.py` 대응)는 **폰(`_reference_controlee/`)과
    바이트 단위로 일치**해야 한다. 값 하나만 달라도 오류 없이 "세션은 붙는데 측정 0건" 인
    무증상 실패가 난다 — 임의 변경 금지, 단일 파일에서만 정의한다 (P11 과 같은 원칙).
- **P11.** BLE OOB 프로토콜은 `_reference_controlee/` 의 Controlee 구현과
  바이트 단위로 호환되어야 한다. Controlee 를 진실의 원천으로 삼는다.
  - **P11-a (2026-08-11 개정, spec 008).** Phase 2 부터 Controlee 앱도 함께 개발한다.
    단 **submodule 워킹트리(`_reference*`) 안에서의 수정·커밋은 여전히 금지**다
    (detached HEAD — 커밋 유실 위험). Controlee 변경은 별도 작업 클론
    (`D:\dev\uwb_controlee_app`)에서 하고, submodule 은 "이 콘솔 커밋이 어느 Controlee
    커밋과 짝이었나"를 기록하는 **계약 pin** 으로만 쓴다.
  - **P11-b (2026-08-11 개정, spec 008).** OOB 사양서 마스터는 v0.3 부터
    `docs/oob/BLE_OOB_인터페이스_사양서.md`(이 리포)다. 바이트 계약 변경 절차는
    `docs/repo_guide.md` §6 (사양서 개정 → 양 리포 구현 → **pin bump 동일 PR** → 짝 태그).

## 5. 루프 엔지니어링 (maker / checker)

- **P12.** 구현 세션(maker)은 작업을 절대 "done" 으로 표시하지 않는다.
  `maker-ready` 까지만. 완료 판정은 checker 의 몫이다.
- **P13.** checker 는 **코드를 작성하지 않은 fresh 세션**에서 실행한다.
  판정 기준: (a) 해당 feature 의 tasks.md 수용 기준
  (b) parser 32 테스트케이스 (c) 원본 검수기준 8항목 매핑표.
- **P14.** checker 실패 시 사유를 tasks.md 에 기록하고 maker 에게 되돌린다.
  maker 는 실패 사유 없이 재시도하지 않는다.
- **P15.** 테스트가 통과하도록 테스트를 약화시키는 행위 금지.
  테스트 수정은 spec 변경이 선행되어야 한다.

## 6. 범위 규율

- **P16.** Phase 1 범위는 Controller 포팅 + USB UWB 연결이다.
  Phase 2/3 기능(Beacon, JNI SDK)을 선구현하지 않는다 — 단, P5 의
  인터페이스 경계는 Phase 1 에 반드시 존재해야 한다.
- **P17.** 이 앱은 bring-up 테스트 도구다. 과도한 아키텍처(DI 프레임워크,
  멀티모듈)를 도입하지 않는다. 단일 모듈 + 패키지 분리로 충분하다.

## 7. 리포·버전 관리 (2026-08-11 신설, spec 008)

- **P18.** 버전은 **태그**로 고정한다 (`v<major>.<minor>_<UWB역할>_<BLE역할>`,
  예: `v1.0_controller_scanner` ↔ `v1.0_controlee_advertise`).
  포크·새 리포·장수 v2 브랜치·버전별 문서 분기(README 2개 등)를 금지한다.
  양 리포의 짝 태그는 같은 날 부착한다. 상세 규칙은 `docs/repo_guide.md`.
