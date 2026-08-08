# 003 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **승인됨 (2026-08-08)** — maker 구현 진행.
> 선행 조건 (2026-08-08 완화): 002 `[maker-ready]` — 사람 승인으로 002~005 를 maker 가
> 순서대로 연속 구현하고, checker 판정은 별도 fresh 세션에서 002~005 일괄 수행하기로 함
> (P13: maker 세션은 자기 코드를 판정할 수 없음).

## Phase 1: 테마·타이포그래피
- [maker-ready] T101 design.md §1 전체 색상 토큰을 `ui/theme/Color.kt`에 정의, `darkColorScheme` 적용
- [maker-ready] T102 JetBrains Mono 폰트 리소스 확보 및 `Type.kt`에 수치용 텍스트 스타일 정의

## Phase 2: RadarCanvas
- [maker-ready] T201 좌표 변환 함수 (`x = cx + r·sin θ, y = cy − r·cos θ`) 순수 함수로 분리 + 단위테스트
      (acceptance-map #6 스냅샷 3점)
- [maker-ready] T202 배경 렌더: 동심원 4등분 + 각도 가이드 −60/−30/0/+30/+60°
- [maker-ready] T203 측정점 + 최근 10점 페이드 트레일, `animateFloatAsState` 200ms
- [maker-ready] T204 범위 초과(`isOutOfRange`) 경고색 적용

## Phase 3: 패널 + 세션 타임라인
- [maker-ready] T301 측정 패널 (거리/각도 현재값, 수신율·파싱실패·최근 N평균 통계)
- [maker-ready] T302 로그 패널 (LazyColumn 최근 200라인, 접기 가능)
- [maker-ready] T303 TopBar (연결상태 칩: SIM/USB/권한대기/NO DATA — design.md §5 전체 상태 매핑)
- [maker-ready] T304 `SessionTimeline` composable (design.md §3.1: 5단계 칩, 완료/진행중/대기/실패
      4색, `RadarDevice.events` 마지막 이벤트 그대로 반영)
- [maker-ready] T305 `STATE:ERR` 시 멈춘 단계만 실패색+사유, 이후 단계 대기색 유지 확인

## Phase 4: 통합
- [maker-ready] T401 002의 Flow를 conflate + ~50ms 샘플링 StateFlow로 변환하는 ViewModel/State holder
- [needs-device] T402 `SimulatorDevice`로 전체 화면 수동 실행 확인 (Android Studio, 사람이 최종 확인,
      `simulateOobTimeout=true`로 타임라인 실패 표시까지 확인)

## Phase 5: 검증
- [maker-ready] T501 좌표 변환 스냅샷 테스트 3점 통과
- [maker-ready] T502 라이트 테마·동적 색상 코드 경로 grep 0건
- [maker-ready] T503 `ui/` 패키지에 `usb-serial-for-android`·`android.hardware.usb`·`android.bluetooth`
      직접 import 0건 (P1)

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 T101: Color.kt 토큰 10종(accent.info 포함) + Theme.kt 다크 고정 darkColorScheme (라이트/dynamicColor 경로 삭제)
- 2026-08-08 T102: JetBrains Mono v2.304 Regular/Bold ttf 를 res/font/ 에 추가(OFL), Type.kt 에 titleLarge(수치)·bodySmall(통계·로그) 모노 스타일
- 2026-08-08 T201: RadarMath.polarToScreen 순수 함수 + RadarMathTest 5건 green (스냅샷 3점: 0°/100, +45°/200, −45°/50 + 오프셋·클램프)
- 2026-08-08 T202: RadarCanvas.drawGrid — 링 4등분 + 각도선 −60/−30/0/+30/+60° + 링 거리 라벨(text.dim)
- 2026-08-08 T203: 트레일 최근 10점 alpha 감쇠(ConsoleViewModel TRAIL_LENGTH=10) + AnimatedTargetDot animateFloatAsState 200ms
- 2026-08-08 T204: isOutOfRange(001) → 측정점·트레일 accent.error 적용
- 2026-08-08 T301: MeasurementPanel — DIST/ANGLE/TARGETS 모노 표시 + 수신율(Hz)·파싱실패·최근20 평균
- 2026-08-08 T302: LogPanel — LazyColumn 최근 200라인(LOG_MAX_LINES), 헤더 탭 접기, 자동 스크롤, [LINK] 적색
- 2026-08-08 T303: ConsoleTopBar StatusChip — SIM(warn 테두리)/USB·DWM3001(radar)/대기(dim), NO DATA·미연결 오버레이 (권한 대기 오버레이 문구는 USB 연결 실패 로그로 표시 — 전용 오버레이는 005 실기기 시 보강 예정)
- 2026-08-08 T304: SessionTimeline + TimelineLogic.stageStatuses 순수 함수 — TimelineLogicTest 6건 green
- 2026-08-08 T305: err_marks_only_stuck_stage_failed 등 3건으로 검증 (BLE_CONN 후 ERR → OOB_DONE 만 실패색, RANGING 대기색)
- 2026-08-08 T401: ConsoleViewModel — conflate + 50ms 펌프(UI_PUMP_INTERVAL_MS) StateFlow 발행, NO DATA 5s 판정, 파싱실패 계수. 빌드 플레이버 sim/hw(BuildConfig.USE_SIMULATOR) 신설 (P6)
- 2026-08-08 T402: 사람 확인 대기 — Android Studio 에서 simDebug 실행, simulateOobTimeout 토글 확인 필요
- 2026-08-08 T501: RadarMathTest 스냅샷 3점 포함 5건 green (`gradlew test` 68/68)
- 2026-08-08 T502: lightColorScheme·dynamicColorScheme·isSystemInDarkTheme grep 0건 (주석 1건만)
- 2026-08-08 T503: ui/ 내 usbserial·android.hardware.usb·android.bluetooth import 0건 (디바이스 생성은 device/DeviceFactory 경유)
- 2026-08-08 화면검증 후속(1): 시스템바 인셋 미처리로 TopBar 가 상태바, 로그 패널이 제스처바에 깔리던 문제 — MainActivity.enableEdgeToEdge() + ConsoleScreen 루트 Column safeDrawingPadding(). design.md §3 에 규칙 추가 [needs-device]
- 2026-08-08 화면검증 후속(2): RadarCanvas 반원 중심이 바닥 고정이라 세로 영역에서 위쪽이 통째로 비던 문제 — radarGeometry() 로 중심 y=(높이+반지름)/2 세로 중앙정렬, 그리드/트레일/타겟점이 같은 기하 공유. polarToScreen 은 미변경이라 RadarMathTest 영향 없음. design.md §3 에 규칙 추가
- 2026-08-08 화면검증 후속(3): 해제 상태에서 직전 세션 색이 남던 문제 — SessionTimeline(active=false) 시 5단계 전부 대기색 + ViewModel.disconnect() 가 도달단계/에러/측정버퍼 리셋. 순수 함수 stageStatuses() 는 미변경(TimelineLogicTest 영향 없음). design.md §3.1 "세션 없음" 추가
