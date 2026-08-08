# 005 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **승인됨 (2026-08-08)** — maker 구현 진행.
> 선행 조건 (2026-08-08 완화): 002·003 `[maker-ready]` — 사람 승인으로 002~005 연속 구현,
> checker 판정은 별도 fresh 세션에서 일괄 수행 (003/004 tasks.md 와 동일 결정).
> 이 feature 대부분은
> 실제 DWM3001CDK 보드 + USB-OTG 케이블이 있어야 최종 확인 가능 — 사람에게 넘길
> `[needs-device]` 비중이 Phase 1 중 가장 높다.

## Phase 1: 워치독·재연결 (로직은 시뮬레이터로도 일부 검증 가능)
- [ ] T101 수신 워치독 (2초 무수신 감지, 002 `logs`/`events` Flow 연동)
- [ ] T102 `ACTION_USB_DEVICE_ATTACHED/DETACHED` 브로드캐스트 리시버 + 2초 주기 재연결 시도
- [ ] T103 `_friendly_open_error()` 대응 오류 문구 분기 (권한 거부/기기 없음/점유 중)

## Phase 2: 로그 파일 저장
- [ ] T201 `filesDir/logs/radar_log_YYYYMMDD_HHMMSS.txt` 저장 구현
- [ ] T202 저장 트리거(UI 버튼) 연동 확인

## Phase 3: 실기기 최종 검수 (사람 — Android Studio + 실물 보드)
- [ ] T301 `[needs-device]` 보드 연결 5초 내 거리 표시
- [ ] T302 `[needs-device]` 태그 이동 반영, 케이블 분리 2초 내 끊김 + 자동 재연결
- [ ] T303 `[needs-device]` 시작/정지 10회 반복, 좀비 스레드/코루틴 없음 (프로파일러 확인)
- [ ] T304 `[needs-device]` `STATE:ERR` 실물 재현(가능하면) 또는 로그 기반 확인

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
