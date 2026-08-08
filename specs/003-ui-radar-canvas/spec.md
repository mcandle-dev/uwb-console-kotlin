# 003 — UI (RadarCanvas · 측정 패널 · 로그 패널)

## 목적
`design.md`(이 프로젝트의 Compose UI 진실원천)를 기준으로 화면 전체를 구현한다.
`RadarDevice`(002) 인터페이스에만 의존하며, **`SimulatorDevice`만으로 전체 UI가
완결 검증되어야 한다**(constitution P6, acceptance-map #3).

## 원본 참조
- **`design.md`** — 이 feature의 1차 진실원천 (테마 토큰·레이아웃·좌표식·상태 표현·금지사항).
  원본 Flet 화면을 승계하되 Compose 기준으로 **재정의**된 문서이므로, 아래 원본과 수치가
  다르면 **design.md를 따른다**.
- `_reference/radar_view.py` — 좌표 변환 로직의 1차 구현 참고 (수치는 design.md 우선)
- `_reference/README.md` §4 — 원본 사용성 흐름 참고용 (진단 요령 등 UX 의도 이해)

## design.md 개정 이력 (2026-08-08)

003 spec 작성 중, 원본(`_reference`) 화면의 **세션 타임라인 바**(`SLEEP → BLE_ADV →
BLE_CONN → OOB_DONE → RANGING`, "어느 단계에서 멈췄는지" 진단하는 원본의 핵심 가치 —
`_reference/README.md` "진단 요령" 절)가 `design.md` §3 레이아웃에 누락되어 있음을
발견했다. 사람 승인을 받아 `design.md`에 **§3.1 세션 타임라인**을 날짜 병기로 추가했다
(`accent.info` 토큰 신설 포함 — 완료/진행중/대기/실패 4상태 매핑). 이 spec은 그 결과를
반영한다.

## Kotlin/Compose 매핑

| design.md 절 | Compose 구현 |
|---|---|
| §1 테마 토큰 | `Color.kt`(이미 존재)에 `bg.primary #0E1116` 등 전체 토큰 정의, `darkColorScheme` 매핑, `dynamicColor` 끔 |
| §2 타이포그래피 | 수치(거리·각도·통계)는 JetBrains Mono 폰트 리소스 추가 필요 (`res/font/`) — 원본엔 없는 신규 요구사항이므로 폰트 파일 확보 필요 |
| §3 레이아웃 | `ConsoleScreen`(이미 스캐폴딩됨, 002 연동 후 실제 레이아웃으로 교체) — 세로 Column(TopBar/세션타임라인/RadarCanvas 55~60%/측정패널/로그패널), 가로는 2-pane |
| §3.1 세션 타임라인 | `SessionTimeline` composable — 5단계 Row, 칩 색상 완료=`accent.radar`/진행중=`accent.info`/대기=`text.dim`/실패=`accent.error`+사유. 데이터 소스는 `RadarDevice.events`(002)의 마지막 `DeviceEvent` 그대로 (클라이언트 추측 금지) |
| §4 RadarCanvas | `x = cx + r·sin(θ)`, `y = cy − r·cos(θ)` — Compose `Canvas` + `drawCircle`/`drawLine`. 링 4등분(최대거리 기준), 각도 가이드 −60/−30/0/+30/+60°(design.md 값 — 원본 −90/−45/0/+45/+90°와 다름, design.md 우선). 측정점 8dp + 최근 10점 페이드 트레일(alpha 감쇠) |
| §4 애니메이션 | `animateFloatAsState` 200ms, 점 목록은 `SnapshotStateList`가 아닌 단일 `State<List<Point>>` (recomposition 최소화 — design.md 명시 제약) |
| §5 상태 표현 | SIM 칩(accent.warn 테두리) / USB·DWM3001 칩(accent.radar) / 권한 대기 오버레이(002 USB 권한 플로우 연동) / NO DATA 5s(text.dim) |
| P9 (constitution) | `measurements`/`events` Flow(002)를 `conflate()` + UI에서 약 50ms 간격으로 샘플링해 StateFlow로 변환 — 원본 "50ms 펌프" 승계 |
| §6 금지 | 라이트 테마·동적 색상·장식 그라데이션·캔버스 위 과다 텍스트·Phase 1 설정 화면 신설 금지 |

## 수용 기준
- [ ] `SimulatorDevice`만으로 앱 전체 화면이 정상 동작 (보드 없이 실행 — acceptance-map #3)
- [ ] 폴라뷰 좌표 정확성: 기준 각도/거리 3점(예: 0°/100cm, +45°/200cm, −45°/50cm)에서
      계산된 화면 좌표가 좌표식과 일치 (스냅샷 테스트 — acceptance-map #6)
- [ ] 범위 초과 값(거리>5000cm, 각도>±90°, 001의 `isOutOfRange`) 캔버스 경고색 표시
- [ ] 데이터 없음 5초 → "NO DATA" 오버레이 (design.md §5)
- [ ] 다크 테마만 존재 (라이트 모드·동적 색상 코드 경로 자체가 없음 — grep으로 checker 확인 가능)
- [ ] 로그 패널 최근 200라인, 접기 가능
- [ ] 세션 타임라인: `STATE:ERR` 수신 시 멈춘 단계 칩만 `accent.error`+사유, 이후 단계는
      `text.dim` 유지 (원본 진단 요령 재현 — 예: BLE_ADV에서 멈춤=폰 미기동)
- [ ] 세션 타임라인 4상태(완료/진행중/대기/실패) 색상이 design.md §3.1 토큰과 일치

## 비범위
- 설정 화면 신설 (design.md §6 금지)
- 실물 USB 연결 상태의 실기기 검증 — 005
