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
