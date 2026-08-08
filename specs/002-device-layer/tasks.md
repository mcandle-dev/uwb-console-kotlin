# 002 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **초안 (승인 대기)** — spec.md 수용 기준에서 도출. 착수 전 사람 승인 필요.
> 선행 조건: 001 checker `[pass]` 완료.

## Phase 1: RadarDevice 인터페이스
- [ ] T101 `device/RadarDevice.kt` — 인터페이스 정의 (`connect/disconnect/isConnected/
      startRanging/stopRanging`, `measurements`/`events`/`logs` Flow 프로퍼티)

## Phase 2: SimulatorDevice
- [ ] T201 상수 이관 (spec.md Kotlin 매핑 표의 `SIM_*` 전부, 원본 값과 diff 없음 확인)
- [ ] T202 세션 흐름 구현 (`BLE_ADV→BLE_CONN→OOB_DONE→RANGING`, 0.5s 간격,
      `simulateOobTimeout` 토글)
- [ ] T203 다중 타겟(기본 3개) 10Hz 랜덤워크 측정 루프 (전용 CoroutineScope, P7 종료 순서)
- [ ] T204 연결→해제 10회 반복 테스트 — 코루틴 leak 없음 (JUnit5, `Job.isActive` 검사)

## Phase 3: UsbSerialDevice (로직 레벨 — 실기기 검증은 005)
- [ ] T301 `usb-serial-for-android` 의존성 추가, `UsbSerialDevice` 스캐폴딩
- [ ] T302 라인 재조립 버퍼 (개행 기준, pyserial `readline()` 대응 자체 구현)
- [ ] T303 `parseLine()`(001) 연동 라우팅 (`_route_line()` 대응)
- [ ] T304 USB 권한 요청 플로우 (`UsbManager.requestPermission` + 브로드캐스트 리시버)
- [ ] T305 연결 실패 시 예외 미던짐 + `[LINK]` 접두 로그 확인 (P8)

## Phase 4: 검증
- [ ] T401 `device/` 패키지 UI 의존성 grep 0건 (checker 재검증 대상)
- [ ] T402 `gradlew test` — Phase 1~3 단위테스트 전체 통과

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
