# 007 — 구현 계획 (plan)

`_reference/uci/` 6,764줄을 통째로 옮기지 않는다. **unicast DS-TWR 한 흐름을 세우는 데
필요한 최소 경로만** 이관하고, 나머지는 확장 지점만 남긴다 (P17).

## 설계 결정

### D1. 패키지는 `device/uci/` 하위에 둔다
UCI 는 UWB 장치 전송 계층이므로 `device/` 안이다. 새 최상위 패키지를 만들지 않는다.
`ui/` 는 007 이 존재하는지도 모른다 — `RadarDevice` 뒤 구현체 하나가 늘 뿐이다 (P4).

```
device/
├─ UciSerialDevice.kt        # RadarDevice 구현 — 세션 시퀀스 + NTF → Measurement
└─ uci/
   ├─ UciPacket.kt           # 헤더 인코딩/디코딩, 분할(PBF) 조립
   ├─ UciTransport.kt        # UsbSerialPort 위 프레이밍 + 수신 루프
   ├─ UciClient.kt           # 명령-응답 매칭, NTF 디스패치
   ├─ UciCodes.kt            # GID/OID/Status/SessionState/StateReason enum
   ├─ FiraAppConfig.kt       # APP_CONFIG TLV 인코딩
   ├─ RangeData.kt           # SESSION_INFO_NTF(RANGE_DATA) 디코딩
   └─ UciParams.kt           # 세션 파라미터 단일 출처 (uci_params.py 1:1)
```

### D2. 이관하지 않는 것
| 원본 | 판단 |
|---|---|
| `qorvo_msg.py`(1,514) · `qorvo_cal.py`(823) · `qorvo.py`(490) | 벤더 확장·캘리브레이션 — 미사용 |
| `fira_cap.py`(462) | capability 조회 — 미사용 |
| `utils.py`(539) 대부분 | 파이썬 동적 클래스 합성 도우미 — Kotlin 에선 불필요 |
| `fira_msg.py`(1,097) | **RANGE_DATA 디코딩 부분만** 발췌 |
| DataPacket(MT=0b000) 경로 | TWR 에 불필요 |

원본은 런타임에 메시지 클래스를 동적 합성하지만, Kotlin 에서는 **필요한 메시지만
명시적 data class + 수동 인코더**로 쓴다. 이것이 이관량을 한 자릿수로 줄이는 핵심이다.

### D3. 트랜스포트는 기존 USB 스택을 재사용
`UsbSerialDevice` 가 이미 `UsbSerialPort` 열기·권한·재연결을 처리한다.
포트 열기/닫기 로직을 `UciSerialDevice` 가 복제하지 않도록 **공통 헬퍼로 추출**한다.
차이는 "읽은 바이트를 라인으로 조립하느냐(`LineAssembler`) / 패킷으로 조립하느냐(`UciPacketAssembler`)" 뿐이다.

### D4. 명령-응답은 코루틴 Mutex + CompletableDeferred
원본의 `_cmd_lock`(한 번에 하나) + 워커 스레드를 다음으로 승계한다:
- `Mutex` 로 명령 직렬화
- 응답 대기는 `CompletableDeferred<UciResponse>` + `withTimeout`
- 세션 시퀀스 전체는 `suspend fun`. `startRanging()` 은 scope 에 launch (UI 무정지)

타임아웃 값은 실기기 확인 후 확정한다 (초기값 2 s — 원본은 트랜스포트 기본값에 의존).

### D5. NTF 는 Flow 로 흘린다
수신 루프는 **emit 만** 한다 (P2). NTF → `Measurement`/`DeviceEvent` 변환은
`UciSerialDevice` 가 맡고, 알 수 없는 NTF 는 hex 로그로 남긴다.

### D6. 장치 종류 선택은 006 설정을 확장
`AppSettings` 에 UWB 전송 방식을 추가한다: `TEXT_CLI` / `UCI`.
현재 Boolean 2개 구조를 깨지 않도록 **enum 필드 1개 추가**로 처리한다.

```
simulateUwb=true            → SimulatorDevice
simulateUwb=false, UCI      → UciSerialDevice      ← 실기기 기본값
simulateUwb=false, TEXT_CLI → UsbSerialDevice      ← 기존 경로 유지
```

### D7. OOB → 세션 파라미터 연결
`RadarDevice` 인터페이스에 **선택적 메서드**를 추가한다:

```kotlin
/** OOB 로 받은 세션 파라미터를 반영한다. 지원하지 않는 구현은 false + 로그 (P8). */
fun applyOobParams(destMac: String, sessionId: Long): Boolean = false
```

기본 구현을 두면 `SimulatorDevice` · `UsbSerialDevice` 는 수정이 필요 없다.
`ConsoleViewModel` 이 `ble.oobInfo` 를 구독해 이 메서드를 호출하고,
SessionID 불일치 시에는 경고만 남기고 자동 시작을 보류한다 (원본 FR-OOB-4).

자동 시작은 원본 `OobAutoStartGate` 를 승계한다 — **정확히 한 번**만 start 하고,
조건(연결됨 / SessionID 확인 / 미레인징)이 갖춰질 때까지 요청을 보존한다.

## 검증 전략

실기기 없이 막을 수 있는 것은 전부 JVM 테스트로 막는다 — 무증상 실패를 줄이는 유일한 방법이다.

| 대상 | 방법 |
|---|---|
| 패킷 헤더 인코딩 | 고정 벡터 — `MT/PBF/GID/OID/len` 조합 |
| 수신 조립 | 청크 분할·연속 패킷·잘린 헤더 (`LineAssemblerTest` 와 같은 패턴) |
| 주소 변환 | `"5F:DD"` → `0xDD5F` → 와이어 `5F DD`, 형식 오류 |
| APP_CONFIG TLV | **바이트 스냅샷** — 파라미터 순서·LE 인코딩 고정 |
| RANGE_DATA 디코딩 | 실기기 캡처 hex 를 픽스처로 (없으면 원본 구조로 합성) |
| 상태 매핑 | `SESSION_STATUS_NTF` state/reason → RANGING/ERR 판정 |

**실기기 캡처가 필요하다** — RANGE_DATA NTF 원문 hex 1건을 확보하면 디코더 테스트의
신뢰도가 크게 올라간다. 없으면 합성 픽스처로 시작하고 캡처 후 교체한다.

## 리스크 대응

| 리스크 | 대응 |
|---|---|
| 파라미터 1개 차이로 무증상 실패 | `UciParams.kt` ↔ `uci_params.py` **줄 단위 대조표**를 tasks 에 남기고 checker 재검증 |
| 이관 범위 팽창 | D2 표에 없는 파일은 손대지 않는다. 필요해지면 spec 을 먼저 고친다 |
| 세션 핸들 vs 세션 ID (Fira 1.3) | 원본과 동일: 응답에 핸들이 없으면 세션 ID 를 핸들로 쓴다 |
| 기존 텍스트 경로 회귀 | `UsbSerialDevice` 는 건드리지 않는다. 설정으로 선택만 추가 (D6) |

## 단계 (tasks.md 와 1:1)

1. **Phase 1** 파라미터·코드 상수 이관 + 순수 함수(주소 변환, TLV) + 테스트
2. **Phase 2** 패킷 인코딩/조립 + 트랜스포트 + 테스트
3. **Phase 3** 클라이언트(명령-응답, NTF 디스패치)
4. **Phase 4** `UciSerialDevice` — 세션 시퀀스 + NTF 변환
5. **Phase 5** OOB 연동 + 자동 시작 + 설정 확장(D6)
6. **Phase 6** 실기기 검증 `[needs-device]`

Phase 1~3 은 실기기 없이 전부 테스트 가능하다. **여기까지를 먼저 green 으로 만든 뒤**
Phase 4 로 넘어간다 (하네스 규칙).
