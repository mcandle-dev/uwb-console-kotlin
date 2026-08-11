# 007 — Tasks (UCI Device, unicast)

plan.md 의 단계 1~6 을 태스크로 쪼갠 것. **Phase 1~3 을 먼저 green 으로 만든 뒤**
Phase 4 로 넘어간다 (실기기 없이 검증 가능한 범위를 최대한 앞으로 당긴다).

## Phase 1: 파라미터·순수 함수
- [maker-ready] T101 `device/uci/UciParams.kt` — `_reference/uci_params.py` 1:1 이관.
      값과 **APP_CONFIG 전송 순서**를 그대로. multicast 분기는 상수만 남기고 unicast 고정
- [maker-ready] T102 `UciParams` ↔ `uci_params.py` **줄 단위 대조표**를 이 문서 하단에 기록 (checker 재검증용)
- [maker-ready] T103 `device/uci/UciCodes.kt` — GID/OID/Status/SessionState/StateReason enum
- [maker-ready] T104 주소 변환 순수 함수 — `"5F:DD"` → `0xDD5F`, 형식 오류는 예외
- [maker-ready] T105 `FiraAppConfig.kt` — APP_CONFIG TLV 인코딩 (파라미터 타입별 LE)
- [maker-ready] T106 테스트 — 주소 변환(정상/형식오류/대소문자) + **APP_CONFIG 바이트 스냅샷**

## Phase 2: 패킷·트랜스포트
- [maker-ready] T201 `UciPacket.kt` — 헤더 인코딩 `MT<<5|PBF<<4|GID / OID / 0 / len`
- [maker-ready] T202 수신 조립기 — MT 별 길이 필드 구분(Control=1B, Data/Test=LE 2B), PBF 분할 재조립
- [maker-ready] T203 `UciTransport.kt` — 바이트 채널 추상화 + 수신 루프 (emit 만 — P2)
- [maker-ready] T204 `UsbSerialDevice` 의 포트 열기·권한 처리를 공통 헬퍼로 추출 (중복 금지, 기존 동작 무변경)
- [maker-ready] T205 테스트 — 헤더 인코딩 벡터, 청크 분할/연속 패킷/잘린 헤더, PBF 재조립

## Phase 3: 클라이언트
- [maker-ready] T301 `UciClient.kt` — 명령 전송 + 응답 대기(`Mutex` + `CompletableDeferred` + timeout)
- [maker-ready] T302 NTF 디스패치 — `(Gid, Oid)` 핸들러 테이블, 미등록 NTF 는 hex 로그 (전방 호환)
- [maker-ready] T303 `RangeData.kt` — `SESSION_INFO_NTF(RANGE_DATA)` 디코딩 (TWR 만, 거리 cm, MAC, RSSI)
- [maker-ready] T304 테스트 — 명령-응답 매칭/타임아웃, RANGE_DATA 디코딩(픽스처), 미지원 측정 타입 무시

## Phase 4: UciSerialDevice
- [maker-ready] T401 `UciSerialDevice.kt` — `RadarDevice` 구현. connect/disconnect/isConnected
- [maker-ready] T402 세션 시작 시퀀스 — `SESSION_INIT → SET_APP_CONFIG → RANGE_START`,
      단계별 실패 시 `ERR(step)` + 세션 정리
- [maker-ready] T403 세션 정지 — `RANGE_STOP → SESSION_DEINIT`. 해제 시에도 반드시 수행 (좀비 세션 금지 — P7)
- [maker-ready] T404 NTF → 앱 모델 변환 — 거리는 이미 cm(환산 금지), **각도는 항상 null**,
      `target_id` 소문자 `xx:xx`, 로그에 `DIST:<cm>` 표기 남김
- [maker-ready] T405 `SESSION_STATUS_NTF` → RANGING / ERR 매핑 (spec 표 그대로)
- [ ] T406 fake 트랜스포트로 세션 시퀀스 성공/각 단계 실패/해제 시 정리 확인
      — **미작성**. UciClient 레벨 테스트(T304)로 부분 대체됨. 다음 세션 우선 항목

## Phase 5: OOB 연동 · 설정
- [maker-ready] T501 `RadarDevice.applyOobParams(destMac, sessionId)` 기본 구현 false 로 추가
      (Simulator/UsbSerialDevice 무수정, Watchdog 은 위임)
- [maker-ready] T502 `ConsoleViewModel` 이 `ble.oobInfo` 구독 → 주소 반영 + SessionID 교차 검증(경고)
- [maker-ready] T503 자동 시작 게이트 — 연결됨·SessionID 확인·미레인징일 때 **정확히 한 번** startRanging
- [maker-ready] T504 주소 변경 재수신(FR-OOB-6) — 레인징 중이면 "재시작 필요" 경고, 아니면 로그
- [maker-ready] T505 `AppSettings` 에 UWB 전송 방식(`UCI` / `TEXT_CLI`) 추가 + 설정 화면 반영 (006 확장)
- [maker-ready] T506 테스트 — 자동 시작 게이트 상태표, SessionID 불일치 시 보류

## Phase 6: 검증
- [maker-ready] T601 `gradlew testSimDebugUnitTest` 전체 green — **142건 / 실패 0**
- [maker-ready] T602 `ui/`·`parser/`·`ble/` 무수정 확인 — 예외 2건은 아래 기록 참고
- [needs-device] T603 실기기: `SESSION_INIT/SET_APP_CONFIG/RANGE_START` 모두 Ok
- [needs-device] T604 실기기: `SESSION_STATUS_NTF(Active)` → 타임라인 RANGING 점등
- [needs-device] T605 실기기: RANGE_DATA 수신 → 레이더에 점 표시, 수신율 > 0
- [needs-device] T606 실기기: OOB 자동 시작 — 폰 주소 수신 후 사람 개입 없이 ranging 시작
- [needs-device] T607 실기기: [해제] 후 세션이 남지 않는지 (재연결 시 SESSION_INIT 정상)
- [needs-device] T608 **RANGE_DATA NTF 원문 hex 캡처** → T303 테스트 픽스처를 실측값으로 교체

## 파라미터 대조표 (T102)

`_reference/uci_params.py` ↔ `device/uci/UciParams.kt`. **값·순서·와이어 바이트가 모두 일치**해야 한다.
와이어 열은 `UciParamsTest.unicastAppConfigSnapshot` 의 바이트 스냅샷으로 고정돼 있다.

| APP_CONFIG | id | 길이 | 파이썬 값 | Kotlin 값 | 와이어(hex) |
|---|---|---|---|---|---|
| DeviceType | 0x00 | 1 | 1 | 1 | `00 01 01` |
| DeviceRole | 0x11 | 1 | 1 | 1 | `11 01 01` |
| MultiNodeMode | 0x03 | 1 | 0 (unicast) | 0 | `03 01 00` |
| RangingRoundUsage | 0x01 | 1 | 2 | 2 | `01 01 02` |
| DeviceMacAddress | 0x06 | 2 | 0x0000 | 0x0000 | `06 02 0000` |
| ChannelNumber | 0x04 | 1 | 9 | 9 | `04 01 09` |
| ScheduleMode | 0x22 | 1 | 1 | 1 | `22 01 01` |
| StsConfig | 0x02 | 1 | 0 | 0 | `02 01 00` |
| RframeConfig | 0x12 | 1 | 3 | 3 | `12 01 03` |
| ResultReportConfig | 0x2E | 1 | 0x0B | 0x0B | `2e 01 0b` |
| VendorId | 0x27 | 2 | 0x0708 | 0x0708 | `27 02 0807` |
| StaticStsIv | 0x28 | 6 | 0x060504030201 | 동일 | `28 06 010203040506` |
| AoaResultReq | 0x0D | 1 | 1 | 1 | `0d 01 01` |
| UwbInitiationTime | 0x2B | 8 | 0 | 0 | `2b 08 00×8` |
| PreambleCodeIndex | 0x14 | 1 | 9 | 9 | `14 01 09` |
| SfdId | 0x15 | 1 | 2 | 2 | `15 01 02` |
| SlotDuration | 0x08 | 2 | 2400 | 2400 | `08 02 6009` |
| RangingInterval | 0x09 | 4 | 120 | 120 | `09 04 78000000` |
| SlotsPerRr | 0x1B | 1 | 6 | 6 | `1b 01 06` |
| MaxNumberOfMeasurements | 0x32 | 1 | 0 | 0 | `32 01 00` |
| HoppingMode | 0x2C | 1 | 1 | 1 | `2c 01 01` |
| RssiReporting | 0x13 | 1 | 1 | 1 | `13 01 01` |
| BlockStrideLength | 0x2D | 1 | 0 | 0 | `2d 01 00` |
| NumberOfControlees | 0x05 | 1 | len(macs) | 동일 | `05 01 01` |
| DstMacAddress | 0x07 | 2×N | [0xDD5F] | 동일 | `07 02 5fdd` |
| StsLength | 0x35 | 1 | 1 | 1 | `35 01 01` |

기타: `SESSION_ID = 42`, `baud = 115200`, 페이로드 앞 `session id(4B LE)` + `개수(1B)`.

**폰(`_reference_controlee/`) 쪽 대조는 아직 하지 않았다** — 실기기 확인 전에 사람이 해야 한다.

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 spec/plan/tasks 작성. 구현 착수 전 사람 확인 대기 —
  실기기 확인 결과(수신율 0, TX START 무반응, 원본은 USE_UCI=True 로 성공)로부터
  002 의 "텍스트 라인 펌웨어" 전제가 틀렸음을 확인하고 constitution P10 개정과 함께 신설
- 2026-08-09 T101/T103/T104/T105: UciParams(값+순서+길이표) / UciCodes(모르는 값은 Unknown 폴백) /
  destMacToUci·parseDestMacs / TLV 인코더. 원본 `core.py:tvs_to_bytes` 배치 그대로
- 2026-08-09 T102: 파라미터 대조표 작성 (위). 폰 쪽 대조는 실기기 확인 전 사람 몫
- 2026-08-09 T106: UciParamsTest 11건 green — 주소 변환 4, TLV 4, **26개 파라미터 전체 바이트 스냅샷** 1 등
- 2026-08-09 T201/T202/T205: UciPacketTest 9건 green — 헤더 벡터, PBF 분할·재조립,
  MT별 길이 필드(Control 1B / Data LE 2B), 청크 경계, 알 수 없는 MT 동기 복구
- 2026-08-09 T203/T204: UciByteChannel 추상화 + `openUsbSerialPort()` 공통 헬퍼 추출.
  UsbSerialDevice 는 헬퍼 호출로만 바뀌어 로그 문구·동작 무변경
- 2026-08-09 T301/T302/T304: UciClientTest 5건 green — Mutex 직렬화, 응답 매칭/불일치 거부,
  타임아웃, NTF 디스패치, close 후 명령 거부
- 2026-08-09 T303: RangeDataTest 9건 green — TWR 디코딩, Q8.7 AoA(음수 포함), Q7.1 RSSI,
  MAC 역순 hex→`5f:dd` 정규화, TWR 아닌 타입 무시, 잘린 NTF 방어
- 2026-08-09 T401~T405: UciSerialDevice 구현 (세션 시퀀스·NTF 변환·상태 매핑). 컴파일 검증만,
  시퀀스 레벨 테스트(T406)는 미작성 — 실기기 확인 [needs-device]
- 2026-08-09 T501~T506: RadarDevice.applyOobParams 기본 구현 추가(기존 구현체 무수정),
  ViewModel 이 oobInfo 구독 → SessionID 교차검증 → 주소 반영 → 자동 시작.
  OobAutoStartTest 6건 + AppSettingsTest 4건 green
- 2026-08-09 T601: `gradlew testSimDebugUnitTest` **142/142 green** (기존 87 + 신규 55)
- 2026-08-09 T602: `parser/` 무수정 확인. 예외 2건 —
  (a) `ui/ConsoleViewModel.kt`·`ui/SettingsDialog.kt` 는 **T502/T505 가 요구한 변경**(OOB 연동·설정 UI)이라 의도된 것.
  RadarDevice 인터페이스 뒤 구현체 교체 자체는 UI 무수정으로 성립한다
  (b) `ble/` 는 무수정 — ViewModel 이 기존 `oobInfo` Flow 를 구독만 추가
- 2026-08-09 결함 수정 2건 (테스트 실행 중 발견, 상세는 CHANGELOG 참고):
  (1) `WatchdogRadarDevice` 폴링 루프가 해제 후에도 영구히 돌던 P7 위반 → connect 에서 시작,
      disconnect 에서 cancelAndJoin. 이것이 전체 테스트 스위트를 무한 정지시키던 원인이었다 (005 T101 후속)
  (2) `UciClientTest` 가 `= runBlocking {}` 형태라 값을 반환해 JUnit5 가 5건 중 2건을 건너뛰던 문제 →
      블록 본문으로 교정, 모든 조건 대기에 상한 부여
- 2026-08-10 UciClient TX/RX �� �α� �߰�. `SESSION_INIT` / `SET_APP_CONFIG` / `RANGE_START` �� payload hex �� response hex �� ���⵵�� �����߰�, �α� ���� ���� �׽�Ʈ�� �߰���. �׽�Ʈ�� �̽���(`JAVA_HOME` �̼���).
- 2026-08-11 PR #1(e157b43) 후속 정합: buildAppConfigs 26→22 축소(실기기 [pass], 0x32
  SYNTAX_ERR·100B 제한 대응)가 UciParamsTest 스냅샷에 반영되지 않아 main 이 red 였음 →
  스냅샷을 검증된 22개 구성으로 갱신 (제거 4종: UWB_INITIATION_TIME, MAX_NUMBER_OF_MEASUREMENTS,
  HOPPING_MODE, BLOCK_STRIDE_LENGTH). 142/142 green 복구. P15 관점: 약화가 아니라 코드 변경의
  누락된 테스트 동기화 — 근거는 CHANGELOG 2026-08-10 절 + buildAppConfigs 주석.
