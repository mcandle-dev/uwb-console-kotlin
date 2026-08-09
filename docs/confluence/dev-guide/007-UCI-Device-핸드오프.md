---
title: uwb-console-kotlin 핸드오프 — 현재 상태·이슈·007(UCI Device) 착수 배경
audience: dev
status: draft
confluence_page_id: ""
confluence_space: "mcandle"
confluence_parent_id: ""
published_at: ""
source_specs: [constitution.md, specs/002-device-layer/spec.md, specs/007-uci-device/spec.md, specs/007-uci-device/plan.md, specs/007-uci-device/tasks.md, docs/TODO.md, docs/CHANGELOG.md]
---

# uwb-console-kotlin 핸드오프 — 현재 상태·이슈·007(UCI Device) 착수 배경

> 작성 2026-08-09. **다른 개발자가 이 문서만 읽고 이어받을 수 있도록** 정리한 인수인계 문서다.
> 저장소: https://github.com/mcandle-dev/uwb-console-kotlin (main, 최신 커밋 `908f825`)
> 저장소 안의 대응 문서: `docs/TODO.md`(실행용 체크리스트), `specs/007-uci-device/`(spec·plan·tasks)

---

## 1. 이 프로젝트가 무엇인가

Python Flet 로 만든 PC 도구 `radar_test_console`(`_reference/`)을
**Kotlin + Jetpack Compose 안드로이드 앱**으로 포팅하는 작업이다.

- 이 앱 = UWB **Controller**. 폰에 DWM3001CDK 보드를 USB-OTG 로 연결해 구동한다
- 상대 = **Controlee** 폰 앱(`uwb_controlee_app`, `_reference_controlee/`)
- 세션 파라미터(폰 UWB 주소·Session ID)는 **BLE OOB** 로 교환한다
- 운영 방식은 SDD(Spec-Driven Development) — `specs/NNN-*/{spec,plan,tasks}.md` 가 코드보다 먼저다

---

## 2. 현재 작업 상태

### 완료 (구현 + 커밋됨)

| Feature | 내용 | 상태 |
|---|---|---|
| 001 | Parser & Models — 원본 32 테스트케이스 이관 | 완료 |
| 002 | Device Layer — `RadarDevice` 인터페이스, `SimulatorDevice`, `UsbSerialDevice`, 라인 조립/라우팅, USB 권한 | 완료 |
| 003 | UI & RadarCanvas — 반원 폴라뷰, 세션 타임라인, 측정/로그 패널, 50ms 펌프 ViewModel | 완료 |
| 004 | BLE OOB — `BleOobChannel`, 시뮬/실물 구현체, OOB 페이로드 파서 | 완료 (실기기 부분 확인) |
| 005 | USB 안정화 — 수신 워치독, 자동 재연결, 친화 오류 문구, 로그 저장 | 완료 |
| 006 | 런타임 설정 — UWB·BLE 를 각각 시뮬/실물로 전환(4조합), 재빌드 불필요 | 완료, 테스트 3건 잔여 |
| **007** | **UCI Device (실측 ranging 경로)** | **문서만 작성, 구현 착수 전** |

JVM 단위테스트는 최근 전체 실행 기준 87건 green. 시뮬레이터 모드는 장비 없이 전 흐름이 동작한다.

### 실기기에서 확인된 것

- USB-OTG 연결·권한 획득 정상 (`[연결]` → 권한 다이얼로그 → 연결됨)
- BLE OOB 정상 — 스캔 → GATT 연결 → Notify 구독 → `OOB_INFO` 수신 → **`OOB_DONE` 도달**
- **그러나 ranging 이 시작되지 않는다. 수신율 0 Hz, 측정 0건.** ← 아래 3장

---

## 3. 이슈 — 실물 ranging 이 되지 않는다

### 증상

| 관측 | 해석 |
|---|---|
| `DIST:`/`ANGLE:` 라인이 한 줄도 오지 않음 | 펌웨어가 텍스트를 출력하지 않는다 |
| `START` 명령을 보내도 무반응 | UCI 펌웨어에 텍스트 명령이 존재하지 않는다 |
| OOB 로 받은 폰 주소가 아무데도 안 쓰임 | 주소를 장치에 넘길 경로가 없다 |
| 같은 보드·폰으로 **원본(PC 도구)은 성공** | 원본은 다른 경로를 쓴다 |

### 원인 (확정)

원본이 실측 성공한 경로는 `_reference/main.py:44` 의 **`USE_UCI = True`** 다.
즉 `UciSerialDevice` — 시리얼 위에서 **UCI 바이너리 프로토콜을 직접 구동**하는 구현이다.

```python
USE_SIMULATOR = False
USE_UCI = True                                   # ← 실측 성공 경로
...
return UciSerialDevice() if USE_UCI else QorvoSerialDevice()
```

DWM3001CDK 의 DW3_QM33 SDK 펌웨어는 사람이 읽는 텍스트를 내보내지 않는다.
`SESSION_INIT` → `SESSION_SET_APP_CONFIG` → `RANGE_START` 를 UCI 명령으로 보내야 하고,
측정값은 `DIST:` 라인이 아니라 **`SESSION_INFO_NTF(RANGE_DATA)` 바이너리 알림**으로 온다.

우리가 포팅한 것은 텍스트 라인을 읽는 `QorvoSerialDevice` 계열(`UsbSerialDevice`) 뿐이다.

### 왜 그렇게 됐나 (책임 소재가 아니라 기록)

`specs/002-device-layer/spec.md` 가 `UciSerialDevice` 를 **명시적으로 비범위로 확정**했었다.
근거는 "보드 펌웨어가 이미 사람이 읽을 수 있는 라인을 출력한다고 가정" 이었다.
**이 가정이 틀렸다.** 해당 절은 철회 처리했고(같은 파일 상단에 철회 블록),
constitution 도 함께 개정했다.

---

## 4. 007 을 왜 하려는가

**실측 ranging 을 만들려면 UCI 호스트가 반드시 필요하기 때문이다.** 우회로가 없다.

### 동반된 원칙 개정 (constitution P10)

기존 P10 은 데이터 계약을 `DIST:<cm>,ANGLE:<deg>` 라인 하나로 못박고 있었다. 개정 내용:

- **P10-a** 계약을 두 갈래로 인정 — ① 텍스트 라인(시뮬레이터, 텍스트 CLI 펌웨어)
  ② **UCI 바이너리**(`SESSION_INFO_NTF(RANGE_DATA)`)
- **P10-b** 두 갈래 모두 최종 산출물은 **동일한 `Measurement` 모델**.
  UI·ViewModel 은 출처를 알지 못한다 → **UI·파서·BLE 코드는 한 줄도 바뀌지 않는다**
- **P10-c** UCI 세션 파라미터는 폰과 **바이트 단위로 일치**해야 한다.
  값 하나만 어긋나도 오류 없이 "세션은 붙는데 측정 0건" 인 **무증상 실패**가 난다

### 007 의 범위

**unicast(폰 1대) DS-TWR 만** 목표로 한다. multicast 는 후속 spec 으로 미뤘다.

포함: UCI UART 트랜스포트 · 명령/응답/알림 코어 · 세션 시퀀스 5종 ·
`RANGE_DATA` 디코딩 · 세션 파라미터 단일 파일 · **OOB 연동(지금 완전히 비어 있는 연결고리)**

제외: multicast, 캘리브레이션(`qorvo_cal.py`), capability 조회(`fira_cap.py`),
벤더 확장(`qorvo*.py`), DataPacket 경로

> 원본 `_reference/uci/` 는 **6,764줄**이다. 전부 옮기지 않는다.
> `plan.md` 의 "이관 제외 목록" 에 없는 파일은 손대지 않는다 — 필요해지면 spec 을 먼저 고친다.

### 작업 단계

| Phase | 내용 | 실기기 필요 |
|---|---|---|
| 1 | 파라미터·코드 상수 이관, 주소 변환·TLV 순수 함수 + 테스트 | 불필요 |
| 2 | 패킷 인코딩/조립, UART 트랜스포트 + 테스트 | 불필요 |
| 3 | 클라이언트(명령-응답 매칭, NTF 디스패치, RANGE_DATA 디코딩) | 불필요 |
| 4 | `UciSerialDevice` — 세션 시퀀스 + NTF → `Measurement` 변환 | 불필요(fake 트랜스포트) |
| 5 | OOB 연동 + 자동 시작 + 설정 확장 | 불필요 |
| 6 | 실기기 검증 | **필요** |

**Phase 1~3 을 먼저 green 으로 만든 뒤 4 로 넘어간다** (시뮬레이터 우선 하네스 규칙).

---

## 5. 확인 사항

### 5-1. 착수 전에 사람이 확인해야 할 것

1. **`_reference_controlee/` 의 현재 파라미터가 문서와 같은가**
   폰 앱이 그동안 바뀌었다면 대조 기준값 자체가 달라진다. 코드보다 먼저 확인할 것
2. **RANGE_DATA NTF 원문 hex 캡처 1건**
   디코더 테스트를 실측값으로 고정하는 데 필요하다. 없으면 합성 픽스처로 시작해야 하는데,
   그러면 "테스트는 green 인데 실기기는 0건" 이 가능해진다
3. **보드 펌웨어 버전** — `SESSION_INIT` 응답에 세션 핸들이 오는지(Fira 1.3) 여부가 갈린다

### 5-2. 구현 중 특히 조심할 것 (틀리면 조용히 실패)

**① APP_CONFIG TLV 인코딩** — 가장 위험하다.
```
SET_APP_CONFIG payload = session_id(4B LE) + 파라미터 개수(1B)
                       + [ tag(1B) | length(1B) | value(LE) ] × N
```
길이는 파라미터마다 다르다 (`_reference/uci/fira_app.py` 의 `App.defs` 가 진실원천):
`RangingInterval` 4B, `UwbInitiationTime` 8B, `StaticStsIv` 6B, `VendorId` 2B,
`DeviceMacAddress`/`DstMacAddress` 2B, `SlotDuration` 2B, 나머지 대부분 1B.
리스트 값은 `length = 개수 × 원소길이`. "다 1바이트겠지" 로 짜면 세션은 붙고 측정만 안 나온다.

**② STS 값은 와이어 바이트로 확인** — `VENDOR_ID=0x0708` → LE → `08 07`,
`STATIC_STS_IV` → `01 02 03 04 05 06`. 폰 `sessionKeyInfo` 와 이 바이트열이 같아야 한다.
정수로 비교하면 뒤집힌 것을 못 잡는다.

**③ 폰 주소 변환** — `"5F:DD"` → `int("DD5F",16)=0xDD5F` → 와이어 LE `5F DD`.
"LE 니까 뒤집자" 로 한 번 더 뒤집는 실수가 가장 흔하다.
**양쪽 화면 문자열이 같으면 무선 바이트가 같다**는 규칙이다.

**④ 패킷 길이 필드 폭이 MT 마다 다르다** — Control 은 `byte3` 1바이트,
Data/Test 는 `byte2..3` LE 2바이트. 하나로 통일하면 특정 응답에서만 프레이밍이 깨진다.

**⑤ PBF 분할 재조립** — APP_CONFIG 는 파라미터가 25개라 실제로 분할될 수 있다.

**⑥ RANGE_DATA 해석** — TWR 아닌 측정은 무시. **측정 항목마다 status 가 따로 있으니
실패 건은 버린다.** 거리는 이미 cm(환산 금지). **각도는 항상 null**(보드 안테나 1개 → UI 는 N/A).

**⑦ 세션 상태 판정** — Idle/DeInit 이라도 사유가 `StateChangeWithSessionManagementCommands` 면
우리가 정지시킨 정상 전이다. 구분하지 않으면 정상 종료가 매번 에러로 표시된다.

**⑧ 순서와 정리** — 폰을 **먼저** Start 시킨 뒤 보드 `start_ranging()`.
해제 시 `RANGE_STOP → SESSION_DEINIT` 를 반드시 수행(좀비 세션이 남으면 다음 `SESSION_INIT` 실패).

### 5-3. 완료 판정 기준

- Phase 1~5: `gradlew testSimDebugUnitTest` 전체 green +
  **`git diff` 에 `ui/`·`parser/`·`ble/` 가 나오지 않을 것**(설계가 맞았다는 증명)
- Phase 6 실기기: `SESSION_INIT/SET_APP_CONFIG/RANGE_START` 모두 Ok →
  `SESSION_STATUS_NTF(Active)` → 타임라인 RANGING 점등 → 레이더에 점, 수신율 > 0 →
  OOB 수신 후 사람 개입 없이 자동 시작 → 해제 후 재연결 시 `SESSION_INIT` 정상

---

## 6. 이어받는 사람이 읽을 순서

1. `constitution.md` — 특히 **P10-a/b/c**, P1/P2/P4/P7/P8/P17
2. `specs/007-uci-device/spec.md` — 무엇을·왜. **세션 파라미터 계약표**가 여기 있다
3. `specs/007-uci-device/plan.md` — 어떻게. 파일 배치, 이관 제외 목록, 설계 결정 D1~D7
4. `specs/007-uci-device/tasks.md` — T101~T608 실행 순서
5. `docs/TODO.md` — 위 내용을 작업 순서로 풀어 쓴 실행 문서 (함정 6가지 포함)
6. 원본 코드: `_reference/radar_device.py`(363~640, `UciSerialDevice`),
   `_reference/uci_params.py`, `_reference/uci/core.py:45~90`,
   `_reference/uci/fira_app.py`(`App.defs`), `_reference/uci/addin_transport_uart.py:33~60`

> `_reference/` 와 `_reference_controlee/` 는 **읽기 전용 진실원천**이다. 수정 금지.

---

## 7. 그 외 미해결 항목

- **006 잔여 테스트** — T103(설정 조합), T304(ViewModel 교체), T502(전체 green) 미작성
- **001~005 의 `plan.md` 소급 작성 여부** — 문서 3종(spec→plan→tasks)이 규칙이 됐는데
  기존 feature 에는 `plan.md` 가 없다. 신규부터 적용할지 소급할지 미결
- **명령 응답 타임아웃 값** — 초기 2s, 실기기에서 조정 필요
- **multicast(one-to-many)** — 후속 spec
