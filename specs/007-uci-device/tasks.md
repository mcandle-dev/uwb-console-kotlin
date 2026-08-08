# 007 — Tasks (UCI Device, unicast)

plan.md 의 단계 1~6 을 태스크로 쪼갠 것. **Phase 1~3 을 먼저 green 으로 만든 뒤**
Phase 4 로 넘어간다 (실기기 없이 검증 가능한 범위를 최대한 앞으로 당긴다).

## Phase 1: 파라미터·순수 함수
- [ ] T101 `device/uci/UciParams.kt` — `_reference/uci_params.py` 1:1 이관.
      값과 **APP_CONFIG 전송 순서**를 그대로. multicast 분기는 상수만 남기고 unicast 고정
- [ ] T102 `UciParams` ↔ `uci_params.py` **줄 단위 대조표**를 이 문서 하단에 기록 (checker 재검증용)
- [ ] T103 `device/uci/UciCodes.kt` — GID/OID/Status/SessionState/StateReason enum
- [ ] T104 주소 변환 순수 함수 — `"5F:DD"` → `0xDD5F`, 형식 오류는 예외
- [ ] T105 `FiraAppConfig.kt` — APP_CONFIG TLV 인코딩 (파라미터 타입별 LE)
- [ ] T106 테스트 — 주소 변환(정상/형식오류/대소문자) + **APP_CONFIG 바이트 스냅샷**

## Phase 2: 패킷·트랜스포트
- [ ] T201 `UciPacket.kt` — 헤더 인코딩 `MT<<5|PBF<<4|GID / OID / 0 / len`
- [ ] T202 수신 조립기 — MT 별 길이 필드 구분(Control=1B, Data/Test=LE 2B), PBF 분할 재조립
- [ ] T203 `UciTransport.kt` — `UsbSerialPort` 읽기 루프 → 패킷 Flow (emit 만 — P2)
- [ ] T204 `UsbSerialDevice` 의 포트 열기·권한 처리를 공통 헬퍼로 추출 (중복 금지, 기존 동작 무변경)
- [ ] T205 테스트 — 헤더 인코딩 벡터, 청크 분할/연속 패킷/잘린 헤더, PBF 재조립

## Phase 3: 클라이언트
- [ ] T301 `UciClient.kt` — 명령 전송 + 응답 대기(`Mutex` + `CompletableDeferred` + timeout)
- [ ] T302 NTF 디스패치 — `(Gid, Oid)` 핸들러 테이블, 미등록 NTF 는 hex 로그 (전방 호환)
- [ ] T303 `RangeData.kt` — `SESSION_INFO_NTF(RANGE_DATA)` 디코딩 (TWR 만, 거리 cm, MAC, RSSI)
- [ ] T304 테스트 — 명령-응답 매칭/타임아웃, RANGE_DATA 디코딩(픽스처), 미지원 측정 타입 무시

## Phase 4: UciSerialDevice
- [ ] T401 `UciSerialDevice.kt` — `RadarDevice` 구현. connect/disconnect/isConnected
- [ ] T402 세션 시작 시퀀스 — `SESSION_INIT → SET_APP_CONFIG → RANGE_START`,
      단계별 실패 시 `ERR(step)` + 세션 정리
- [ ] T403 세션 정지 — `RANGE_STOP → SESSION_DEINIT`. 해제 시에도 반드시 수행 (좀비 세션 금지 — P7)
- [ ] T404 NTF → 앱 모델 변환 — 거리는 이미 cm(환산 금지), **각도는 항상 null**,
      `target_id` 소문자 `xx:xx`, 로그에 `DIST:<cm>` 표기 남김
- [ ] T405 `SESSION_STATUS_NTF` → RANGING / ERR 매핑 (spec 표 그대로)
- [ ] T406 테스트 — fake 트랜스포트로 시퀀스 성공/각 단계 실패/해제 시 정리 확인

## Phase 5: OOB 연동 · 설정
- [ ] T501 `RadarDevice.applyOobParams(destMac, sessionId)` 기본 구현 false 로 추가
      (Simulator/UsbSerialDevice 무수정)
- [ ] T502 `ConsoleViewModel` 이 `ble.oobInfo` 구독 → 주소 반영 + SessionID 교차 검증(경고)
- [ ] T503 자동 시작 게이트 — 연결됨·SessionID 확인·미레인징일 때 **정확히 한 번** startRanging.
      조건 미충족이면 사유를 로그로 (원본 `OobAutoStartGate` 승계)
- [ ] T504 주소 변경 재수신(FR-OOB-6) — 레인징 중이면 "재시작 필요" 경고, 아니면 로그
- [ ] T505 `AppSettings` 에 UWB 전송 방식(`UCI` / `TEXT_CLI`) 추가 + 설정 화면 반영 (006 확장)
- [ ] T506 테스트 — 자동 시작 게이트 상태표, SessionID 불일치 시 보류

## Phase 6: 검증
- [ ] T601 `gradlew testSimDebugUnitTest` 전체 green
- [ ] T602 `ui/`·`parser/`·`ble/` 무수정 확인 (git diff — P4 준수 증명)
- [needs-device] T603 실기기: `SESSION_INIT/SET_APP_CONFIG/RANGE_START` 모두 Ok
- [needs-device] T604 실기기: `SESSION_STATUS_NTF(Active)` → 타임라인 RANGING 점등
- [needs-device] T605 실기기: RANGE_DATA 수신 → 레이더에 점 표시, 수신율 > 0
- [needs-device] T606 실기기: OOB 자동 시작 — 폰 주소 수신 후 사람 개입 없이 ranging 시작
- [needs-device] T607 실기기: [해제] 후 세션이 남지 않는지 (재연결 시 SESSION_INIT 정상)
- [needs-device] T608 **RANGE_DATA NTF 원문 hex 캡처** → T303 테스트 픽스처를 실측값으로 교체

## 파라미터 대조표 (T102 에서 채운다)

| 파라미터 | `uci_params.py` | `UciParams.kt` | 폰 쪽 값 | 일치 |
|---|---|---|---|---|
| (T102 에서 작성) | | | | |

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 spec/plan/tasks 작성. 구현 착수 전 사람 확인 대기 —
  실기기 확인 결과(수신율 0, TX START 무반응, 원본은 USE_UCI=True 로 성공)로부터
  002 의 "텍스트 라인 펌웨어" 전제가 틀렸음을 확인하고 constitution P10 개정과 함께 신설
