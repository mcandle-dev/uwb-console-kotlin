# 007 — UCI Device (UciSerialDevice 이관, unicast)

작성일 2026-08-08. constitution **P10-a/P10-b/P10-c 개정**과
`specs/002-device-layer/spec.md` 의 "UciSerialDevice 비범위 확정" **철회**를 동반한다.

## 목적

DWM3001CDK 를 **UCI 호스트로 직접 구동**해 실제 ranging 을 수립하고 측정을 받는다.
원본이 실측 성공한 경로(`_reference/main.py:44` `USE_UCI = True` → `UciSerialDevice`)를
Kotlin 으로 이관한다.

## 문제 (왜 지금 필요한가)

실기기 확인에서 다음이 드러났다:

| 관측 | 원인 |
|---|---|
| BLE OOB 는 `OOB_DONE` 까지 정상, USB 연결도 정상 | OOB 계층은 문제 없음 |
| 수신율 0 Hz, 측정 0건 | 펌웨어가 `DIST:`/`ANGLE:` **텍스트를 출력하지 않는다** |
| `START` 를 보내도 반응 없음 | UCI 펌웨어에 텍스트 명령이 없다 |
| OOB 로 받은 폰 주소가 어디에도 쓰이지 않음 | 주소를 넘길 대상(`setDestMac`)이 없다 |

즉 002 가 세운 "텍스트 라인 펌웨어" 전제가 이 보드에는 성립하지 않는다.

## 원본 참조 (진실의 원천 — 재서술하지 않음)

- `_reference/radar_device.py` — `UciSerialDevice` (연결·세션 시퀀스·NTF 핸들러)
- `_reference/uci_params.py` — **세션 파라미터 단일 출처** (폰과 바이트 단위 일치)
- `_reference/uci/` — Qorvo UCI 스택 (총 6,764줄). 이번 범위는 그중 일부만 이관한다
  - `core.py` — 패킷 헤더/조립, 명령-응답 매칭, NTF 디스패치
  - `transport.py` · `addin_transport_uart.py` — UART 프레이밍
  - `fira.py` · `fira_app.py` · `fira_msg.py` · `fira_enums.py` — 세션 명령·APP_CONFIG·RANGE_DATA
- `_reference_controlee/CLAUDE.md` — **폰 쪽 파라미터의 진실원천** (대조 필수)

## 범위

### 포함 (unicast 만)
- UCI UART 트랜스포트 — 패킷 프레이밍, 수신 루프
- 명령/응답/알림 코어 — `SESSION_INIT` / `SESSION_SET_APP_CONFIG` / `RANGE_START` /
  `RANGE_STOP` / `SESSION_DEINIT`
- `SESSION_INFO_NTF(RANGE_DATA)` 디코딩 → `Measurement`
- `SESSION_STATUS_NTF` → `SessionState.RANGING` / `ERR`
- 세션 파라미터 단일 파일(`UciParams.kt`) — `uci_params.py` 1:1 이관
- OOB 연동 — 수신한 폰 주소·SessionID 를 장치에 반영 + 자동 시작

### 제외 (후속 spec 후보)
- **multicast / one-to-many** (`MULTI_NODE_MODE=1`, controlee 2대 이상) — **이번 범위 아님**.
  단, 파라미터 빌더는 controlee 목록을 받는 형태로 만들어 확장 지점을 남긴다
- 캘리브레이션(`qorvo_cal.py`), 진단·키 회전 옵션, DataPacket(MT=0b000) 경로
- `fira_cap.py`(capability 조회), 벤더 확장(`qorvo*.py`) 전반

## 계약 (임의 변경 금지 — constitution P10-c)

### 패킷 헤더 (4 B, `core.py:196`)
```
byte0 = MT(3b) << 5 | PBF(1b) << 4 | GID(4b)
byte1 = OID
byte2 = 0                    (Control Packet)
byte3 = payload length       (Control Packet — 1바이트)
```
수신 측은 `MT` 로 길이 필드 폭을 구분한다 (Control=byte3 1 B, Data/Test=byte2..3 LE 2 B).

### 세션 파라미터 (`uci_params.py` → `UciParams.kt`)

| 항목 | 값 | 비고 |
|---|---|---|
| SESSION_ID | 42 | 폰 기본값과 쌍. **OOB 로 수신한 값과 교차 검증** |
| DEVICE_TYPE / DEVICE_ROLE | 1 / 1 | controller / initiator |
| DEVICE_MAC_ADDRESS | 0x0000 | 폰의 "보드 MAC" 기본값과 쌍 |
| MULTI_NODE_MODE | 0 | **unicast 고정 (이번 범위)** |
| RANGING_ROUND_USAGE | 2 | DS-TWR deferred |
| SCHEDULE_MODE / RFRAME_CONFIG | 1 / 3 | time-based / SP3 |
| CHANNEL_NUMBER / PREAMBLE_CODE_INDEX / SFD_ID | 9 / 9 / 2 | |
| STS_CONFIG / VENDOR_ID / STATIC_STS_IV | 0 / 0x0708 / 0x060504030201 | LE 인코딩 → 와이어 `08 07` / `01 02 03 04 05 06` |
| RANGING_DURATION | 120 ms | 폰 `RANGING_UPDATE_RATE_FREQUENT` 와 쌍 |
| SLOT_DURATION / SLOTS_PER_RR | 2400 RSTU / 6 | |
| HOPPING_MODE / RSSI_REPORTING / AOA_RESULT_REQ | 1 / 1 / 1 | |
| STS_LENGTH / UWB_INITIATION_TIME | 1(64심볼) / 0 | |
| MAX_NUMBER_OF_MEASUREMENTS / BLOCK_STRIDE_LENGTH | 0(무제한) / 0 | |
| RESULT_REPORT_CONFIG | 0x0B | tof(1) \| azimuth(2) \| fom(8) |
| NUMBER_OF_CONTROLEES | 1 | unicast |
| DST_MAC_ADDRESS | OOB 로 수신 | 리스트 타입 (2 B × N) |
| baud | 115200 | |

**APP_CONFIG 전송 순서도 원본과 동일하게 유지한다** (`build_app_configs()` 순서 승계).

### 폰 주소 변환 (`dest_mac_to_uci`)
`"5F:DD"` → `int("DD5F", 16) = 0xDD5F` → 와이어 LE 2 B = `5F DD`.
**양쪽 화면 문자열이 같으면 무선 구간 바이트도 같다** — 반전하지 않는다 (004 와 동일 원칙).

### 측정 변환
- UCI 거리 단위는 **이미 cm** — 환산하지 않는다
- **각도는 항상 `null`** (보드 안테나 1개 → UI 는 `N/A`). 각도는 폰 쪽에서만 유효
- `target_id` 는 UCI MAC 문자열을 소문자 `xx:xx` 로 정규화
- 로그에는 `DIST:<cm>` 표기를 남겨 기존 로그 분류(✔)를 승계

## 상태 이벤트 매핑

| UCI | 앱 |
|---|---|
| `SESSION_STATUS_NTF` state=Active | `SessionState.RANGING` |
| 위 외 Idle/DeInit 이면서 사유가 `StateChangeWithSessionManagementCommands` 가 **아닌** 경우 | `SessionState.ERR` (사유 = reason 이름) |
| 각 단계 status != Ok | `SessionState.ERR` (사유 = `SESSION_INIT` / `SET_APP_CONFIG` / `RANGE_START` / `UCI_COM` / `DEST_MAC_INVALID`) |
| `CORE_DEVICE_STATUS_NTF` | 로그만 |
| 알 수 없는 NTF | 무시하지 않고 **원문 hex 로그** (전방 호환) |

## OOB 연동 (원본 FR-OOB-3/4/5 승계)

```
OOB_INFO 수신
 → SessionID 교차 검증 (불일치면 경고 + 사용자 선택, 자동 시작은 보류)
 → setDestMac(수신 주소)  ← 지금 없는 연결고리
 → (자동 시작이 켜져 있고 연결됨 && 미레인징이면) startRanging() 을 정확히 한 번
```

주소가 **바뀌어서** 다시 오면(FR-OOB-6): 레인징 중이면 "재시작 필요" 경고,
아니면 로그만 남긴다.

## 수용 기준

1. 실기기에서 `SESSION_INIT → SET_APP_CONFIG → RANGE_START` 가 모두 `Ok` 로 끝난다 `[needs-device]`
2. `SESSION_STATUS_NTF(Active)` 수신 → 타임라인 `RANGING` 칩이 켜진다 `[needs-device]`
3. RANGE_DATA NTF 가 `Measurement(distCm, angleDeg=null)` 로 변환돼 레이더에 찍힌다 `[needs-device]`
4. 파라미터 표가 `_reference/uci_params.py` 및 폰 쪽 문서와 **값·순서 모두 일치**한다 (문서 대조)
5. 패킷 인코딩/디코딩·주소 변환·RANGE_DATA 디코딩은 **JVM 단위테스트**로 검증한다
   (바이트 고정 벡터 — 실기기 없이 검증 가능한 부분은 전부 테스트로 막는다)
6. [해제] 시 `RANGE_STOP → SESSION_DEINIT` 가 수행돼 좀비 세션이 남지 않는다 (P7)
7. UI·Parser·BLE 코드는 **한 줄도 바뀌지 않는다** — 같은 `RadarDevice` 뒤 구현체 교체 (P4)
8. 설정 화면에서 UWB 장치 종류(텍스트 CLI / UCI)를 고를 수 있다 (006 확장)

## 리스크

- **무증상 실패** — 파라미터 1개만 어긋나도 세션은 붙는데 측정 0건.
  `uci_params.py` 와 **줄 단위 대조표**를 tasks 에 남기고 checker 가 재검증한다
- **이관량** — `_reference/uci/` 6,764줄 중 필요한 부분만 골라야 한다. 과다 이관 금지 (P17)
- **동시성** — 명령/응답은 한 번에 하나(원본 `_cmd_lock`). 코루틴 Mutex 로 승계

## 미해결

- multicast(one-to-many) 는 후속 spec
- 보드 펌웨어 버전별 UCI 버전 차이(Fira 1.3 세션 핸들 vs 세션 ID) — 원본은 핸들이 없으면
  세션 ID 로 대체한다. 동일하게 처리하되 실기기에서 확인 필요
