# TODO — 007 UCI Device (인수인계 문서)

> **2026-08-09 갱신: Phase 1~5 구현 완료, 단위테스트 142건 green.
> 남은 것은 Phase 6 실기기 검증(T603~T608)과 T406(세션 시퀀스 테스트)뿐이다.**
> 아래 배경 설명은 그대로 유효하니, 실기기 확인 절차(6장)부터 보면 된다.

작성 2026-08-08. **다음 작업자가 이 문서만 읽고 이어서 작업할 수 있도록** 정리했다.
태스크 체크리스트 원본은 `specs/007-uci-device/tasks.md` 이고, 이 문서는 그 배경·순서·함정을 설명한다.

---

## 0. 한 줄 요약

실기기에서 ranging 이 시작되지 않던 원인은 버그가 아니라 포팅 전제 오류였다 —
보드 펌웨어는 텍스트가 아니라 **UCI 바이너리**로 통신한다.
**`UciSerialDevice` 이관은 끝났고(단위테스트 142건 green), 남은 것은 실기기 검증이다.**

---

## 1. 지금 어떤 상태인가

### 동작하는 것
- 시뮬레이터 모드 전체 흐름 (설정에서 UWB/BLE 를 SIM 으로) — 레이더·타임라인·로그 모두 정상
- 실물 USB 연결·권한 획득 (`[연결]` → 권한 다이얼로그 → 연결됨)
- 실물 BLE OOB — 스캔 → GATT 연결 → Notify 구독 → `OOB_INFO` 수신 → **`OOB_DONE` 도달 확인됨**

### 아직 확인되지 않은 것
- **실물 ranging (UCI 경로)** — 구현은 끝났으나 보드+폰으로 확인한 적이 없다.
  이전에 관측된 "수신율 0 Hz" 는 텍스트 CLI 경로로 시도했을 때의 결과다

### 왜 (실기기 확인으로 확정된 사실)
| 관측 | 해석 |
|---|---|
| `DIST:`/`ANGLE:` 라인이 한 줄도 안 옴 | 펌웨어(DW3_QM33 SDK)가 텍스트를 출력하지 않는다 |
| `START\n` 무반응 | UCI 펌웨어에 텍스트 명령이 없다 |
| 원본(PC)은 성공 | `_reference/main.py:44` 가 `USE_UCI = True` → `UciSerialDevice` 사용 |
| OOB 로 받은 주소가 미사용 | 주소를 넘길 대상(`set_dest_mac`)이 우리 쪽에 없다 |

`specs/002-device-layer/spec.md` 가 "보드가 사람이 읽는 라인을 출력한다" 는 전제로
`UciSerialDevice` 를 비범위로 뒀는데, **그 전제가 틀렸다**. 해당 절은 철회 처리했다.

---

## 2. 먼저 읽을 것 (이 순서대로)

1. `constitution.md` — 특히 **P10-a/b/c**(데이터 계약 2갈래), P1/P2/P4/P7/P8/P17
2. `specs/007-uci-device/spec.md` — **무엇을·왜**. 파라미터 계약표가 여기 있다
3. `specs/007-uci-device/plan.md` — **어떻게**. 파일 배치, 이관 제외 목록, 설계 결정 D1~D7
4. `specs/007-uci-device/tasks.md` — 실행 순서 (T101~T608)
5. 원본 코드:
   - `_reference/radar_device.py` 의 `UciSerialDevice` (363~640줄) — **가장 중요**
   - `_reference/uci_params.py` — 세션 파라미터 단일 출처
   - `_reference/uci/core.py:195~230` — 패킷 헤더 인코딩/디코딩
   - `_reference/uci/addin_transport_uart.py:33~60` — 수신 조립 (MT 별 길이 필드)
6. `_reference_controlee/CLAUDE.md` — 폰 쪽 파라미터의 진실원천 (대조 대상)

> `_reference*` 는 **읽기 전용**이다. 절대 수정하지 않는다.

---

## 3. 작업 순서와 각 단계에서 할 일

### Phase 1 — 파라미터·순수 함수 (T101~T106) — ✅ 완료
실기기 없이 전부 검증 가능하다.

- `device/uci/UciParams.kt` 를 만들고 `uci_params.py` 를 **값·순서 그대로** 옮긴다
  (APP_CONFIG 전송 순서까지 동일해야 한다 — `build_app_configs()` 참고)
- `UciCodes.kt` — GID/OID/Status/SessionState/StateReason enum
- 주소 변환: `"5F:DD"` → `int("DD5F",16)` = `0xDD5F` → 와이어 LE 2 B = `5F DD`.
  **반전하지 않는다.** 양쪽 화면 문자열이 같으면 무선 바이트도 같다는 규칙(004 와 동일)
- `FiraAppConfig.kt` — APP_CONFIG TLV 인코딩 (파라미터별 길이·LE)
- 테스트: 주소 변환 + **APP_CONFIG 바이트 스냅샷**(이게 무증상 실패를 막는 핵심 방어선)

**끝나면**: `T102` 파라미터 대조표를 `tasks.md` 하단 표에 채운다. checker 가 이걸로 재검증한다.

### Phase 2 — 패킷·트랜스포트 (T201~T205) — ✅ 완료
- 헤더 4 B: `byte0 = MT<<5 | PBF<<4 | GID`, `byte1 = OID`, `byte2 = 0`, `byte3 = payload len`
- 수신 조립은 MT 로 길이 필드 폭을 구분한다:
  - Control(`0b001/010/011`) → `byte3` 1 B
  - Data(`0b000`), Test(`0b100/101`) → `byte2..3` LE 2 B
  - 그 외 → 버퍼 flush
- PBF(분할) 재조립 필요
- **주의**: `UsbSerialDevice` 의 포트 열기·권한 로직을 복사하지 말고 공통 헬퍼로 추출한다(T204).
  기존 텍스트 경로의 동작은 바뀌면 안 된다
- 테스트 패턴은 기존 `LineAssemblerTest` 를 그대로 참고 (청크 분할·연속·잘린 헤더)

### Phase 3 — 클라이언트 (T301~T304) — ✅ 완료
- 명령-응답은 **한 번에 하나**(원본 `_cmd_lock`) → 코루틴 `Mutex` + `CompletableDeferred` + `withTimeout`
- NTF 디스패치는 `(Gid, Oid)` 핸들러 테이블. **미등록 NTF 는 버리지 말고 hex 로그**(전방 호환)
- `RangeData.kt` — TWR 측정만 처리. 다른 타입은 로그 후 무시

### Phase 4 — UciSerialDevice (T401~T406) — ✅ 구현 완료 / T406 테스트 미작성
세션 시퀀스는 원본 그대로:
```
start:  SESSION_INIT → SESSION_SET_APP_CONFIG → RANGE_START
stop:   RANGE_STOP → SESSION_DEINIT
```
- 각 단계 status != Ok → `ERR(step)` 이벤트 + 세션 정리. **앱은 죽지 않는다**(P8)
- 측정 변환: 거리는 **이미 cm**(환산 금지), **각도는 항상 null**(보드 안테나 1개),
  `targetId` 는 소문자 `xx:xx`, 로그에 `DIST:<cm>` 표기를 남긴다(로그 분류 승계)
- `SESSION_STATUS_NTF`: `Active` → RANGING / 명령에 의한 정상 전이가 아닌 Idle·DeInit → ERR
- **해제 시 반드시 `RANGE_STOP → SESSION_DEINIT`** — 좀비 세션 금지(P7)

### Phase 5 — OOB 연동·설정 (T501~T506) — ✅ 완료
비어 있던 연결고리를 채웠다. 구현된 흐름:
```
OOB_INFO 수신
 → SessionID 교차 검증 (불일치 → 경고, 자동 시작 보류)
 → device.applyOobParams(destMac, sessionId)
 → 자동 시작 게이트: 연결됨 && SessionID 확인 && 미레인징 → startRanging() 정확히 한 번
```
- `RadarDevice.applyOobParams()` 는 **기본 구현 false** 로 추가 → Simulator/UsbSerialDevice 무수정
- 자동 시작 게이트는 원본 `OobAutoStartGate`(main.py:421~) 승계. 조건 미충족이면 **사유를 로그로**
- `AppSettings` 에 UWB 전송 방식(`UCI` / `TEXT_CLI`) 추가 (기존 Boolean 구조 유지, enum 1개 추가)

### Phase 6 — 실기기 검증 (T603~T608) `[needs-device]` ← **여기서 시작**
사람이 보드+폰을 들고 확인해야 한다. 아래 "실기기 확인 절차" 참고.

---

## 4. 함정 (읽지 않으면 며칠 날린다)

1. **무증상 실패** — 파라미터 하나만 폰과 달라도 오류 없이 "세션은 붙는데 측정 0건" 이 된다.
   `uci_params.py` 원문 주석에 명시된 경고다. 반드시 대조표(T102)를 채우고 검증한다.
2. **이관 범위 팽창** — `_reference/uci/` 는 6,764줄이다. `plan.md` D2 의 제외 목록에 없는 파일은
   손대지 않는다. 필요해지면 **코드보다 spec 을 먼저 고친다**(P15).
3. **원본의 동적 클래스 합성을 흉내내지 말 것** — Python 은 런타임에 메시지 클래스를 만든다.
   Kotlin 에서는 필요한 메시지만 명시적 data class + 수동 인코더로 쓴다. 이게 이관량을 줄이는 핵심.
4. **UI·파서·BLE 를 고치지 말 것** — 007 은 `RadarDevice` 뒤 구현체 하나를 추가하는 작업이다.
   `git diff` 에 `ui/`·`parser/`·`ble/` 가 나오면 설계가 틀어진 것이다(T602 가 이걸 검사한다).
5. **세션 핸들 vs 세션 ID** — Fira 1.3 은 `SESSION_INIT` 응답에 핸들을 준다. 없으면 세션 ID 를
   핸들로 쓴다(원본 동일).
6. **콜백에서 UI 금지**(P2) — 수신 루프는 Flow emit 만 한다.

---

## 5. 개발 환경 · 명령

```bash
git submodule update --init _reference            # 참조 원본 (읽기 전용)
git submodule update --init _reference_controlee

./gradlew testSimDebugUnitTest                    # JVM 단위테스트
./gradlew assembleSimDebug                        # 시뮬 기본값 APK
```

- 사람이 Android Studio 로 빌드 중이면 `gradlew` 동시 실행은 피한다 (락 충돌)
- 빌드·설치·logcat 은 Android Studio 에서 수행한다

---

## 6. 실기기 확인 절차 (Phase 6)

1. 폰(Controlee) 앱을 **먼저** Start 시킨다 — 원본 주석에 명시된 순서다
2. 보드를 OTG 로 연결 → `[연결]` → USB 권한 허용
3. `[OOB]` → 타임라인이 `OOB_DONE` 까지 가는지 확인
4. 자동 시작이 걸리는지(또는 `[START]`) → 로그에 `TX [UCI] SESSION_INIT` → `SET_APP_CONFIG` → `RANGE_START` 가 순서대로 찍히는지
5. `SESSION_STATUS_NTF(Active)` → 타임라인 **RANGING** 점등
6. 레이더에 점이 찍히고 수신율 > 0
7. `[해제]` → `RANGE_STOP` → `SESSION_DEINIT` 로그 확인 → 재연결 시 `SESSION_INIT` 이 정상인지

### 꼭 남겨야 할 캡처 (T608)
**RANGE_DATA NTF 원문 hex 1건**을 로그에서 떠서 `app/src/test/resources/` 에 픽스처로 넣고
디코더 테스트를 실측값으로 고정한다. 이게 있으면 이후 회귀를 테스트로 잡을 수 있다.

---

## 7. 진행 상황 기록 방법

- 태스크를 끝내면 `specs/007-uci-device/tasks.md` 의 `## 기록` 절에 한 줄:
  `- YYYY-MM-DD T201: 무엇을 했고 테스트 몇 건 green`
- 완료 표기는 **`[maker-ready]` 까지만**. `[pass]` 는 checker 세션의 몫이다(P12)
- 실기기 필요 항목은 `[needs-device]`
- **push 전** `docs/CHANGELOG.md` 를 오늘 날짜 절에 갱신한다 (`CLAUDE.md` 푸시 전 체크리스트)

---

## 8. 미해결 / 나중 결정할 것

- **T406** — fake 트랜스포트로 세션 시퀀스(성공/각 단계 실패/해제 정리)를 검증하는 테스트가 아직 없다.
  UciClient 레벨(T304)로 부분 대체돼 있다. 실기기 확인 전에 채우면 디버깅이 훨씬 쉬워진다
- **폰 쪽 파라미터 대조** — `specs/007-uci-device/tasks.md` 의 대조표는 파이썬 원본과만 맞춰 뒀다.
  `_reference_controlee/` 와의 대조는 사람이 해야 한다

- **multicast(one-to-many)** — 이번 범위 밖. 파라미터 빌더는 controlee 목록을 받는 형태로
  만들어 두되, `MULTI_NODE_MODE=1` 경로는 후속 spec 에서
- **명령 응답 타임아웃 값** — 초기 2 s 로 두고 실기기에서 조정
- **001~005 의 `plan.md` 소급 작성 여부** — 새 규칙상 문서 3종이 필수인데 기존 feature 에는
  `plan.md` 가 없다. 신규 feature 부터 적용할지 소급할지 미결
- **006 잔여 테스트** — T103(설정 조합)·T502(전체 green)는 007 작업 중 완료. **T304(ViewModel 교체) 미작성**
