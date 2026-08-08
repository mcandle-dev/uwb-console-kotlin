# 003 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **초안 (승인 대기)** — 세션 타임라인 포함 (2026-08-08 design.md §3.1 추가 반영).
> 선행 조건: 002 checker `[pass]` 완료 (RadarDevice/SimulatorDevice 필요).

## Phase 1: 테마·타이포그래피
- [ ] T101 design.md §1 전체 색상 토큰을 `ui/theme/Color.kt`에 정의, `darkColorScheme` 적용
- [ ] T102 JetBrains Mono 폰트 리소스 확보 및 `Type.kt`에 수치용 텍스트 스타일 정의

## Phase 2: RadarCanvas
- [ ] T201 좌표 변환 함수 (`x = cx + r·sin θ, y = cy − r·cos θ`) 순수 함수로 분리 + 단위테스트
      (acceptance-map #6 스냅샷 3점)
- [ ] T202 배경 렌더: 동심원 4등분 + 각도 가이드 −60/−30/0/+30/+60°
- [ ] T203 측정점 + 최근 10점 페이드 트레일, `animateFloatAsState` 200ms
- [ ] T204 범위 초과(`isOutOfRange`) 경고색 적용

## Phase 3: 패널 + 세션 타임라인
- [ ] T301 측정 패널 (거리/각도 현재값, 수신율·파싱실패·최근 N평균 통계)
- [ ] T302 로그 패널 (LazyColumn 최근 200라인, 접기 가능)
- [ ] T303 TopBar (연결상태 칩: SIM/USB/권한대기/NO DATA — design.md §5 전체 상태 매핑)
- [ ] T304 `SessionTimeline` composable (design.md §3.1: 5단계 칩, 완료/진행중/대기/실패
      4색, `RadarDevice.events` 마지막 이벤트 그대로 반영)
- [ ] T305 `STATE:ERR` 시 멈춘 단계만 실패색+사유, 이후 단계 대기색 유지 확인

## Phase 4: 통합
- [ ] T401 002의 Flow를 conflate + ~50ms 샘플링 StateFlow로 변환하는 ViewModel/State holder
- [ ] T402 `SimulatorDevice`로 전체 화면 수동 실행 확인 (Android Studio, 사람이 최종 확인,
      `simulateOobTimeout=true`로 타임라인 실패 표시까지 확인)

## Phase 5: 검증
- [ ] T501 좌표 변환 스냅샷 테스트 3점 통과
- [ ] T502 라이트 테마·동적 색상 코드 경로 grep 0건
- [ ] T503 `ui/` 패키지에 `usb-serial-for-android`·`android.hardware.usb`·`android.bluetooth`
      직접 import 0건 (P1)

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
