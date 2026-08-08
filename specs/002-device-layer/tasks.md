# 002 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **승인됨 (2026-08-08)** — maker 구현 진행.
> 선행 조건: 001 checker `[pass]` 완료 (2026-08-08 충족).

## Phase 1: RadarDevice 인터페이스
- [maker-ready] T101 `device/RadarDevice.kt` — 인터페이스 정의 (`connect/disconnect/isConnected/
      startRanging/stopRanging`, `measurements`/`events`/`logs` Flow 프로퍼티)

## Phase 2: SimulatorDevice
- [maker-ready] T201 상수 이관 (spec.md Kotlin 매핑 표의 `SIM_*` 전부, 원본 값과 diff 없음 확인)
- [maker-ready] T202 세션 흐름 구현 (`BLE_ADV→BLE_CONN→OOB_DONE→RANGING`, 0.5s 간격,
      `simulateOobTimeout` 토글)
- [maker-ready] T203 다중 타겟(기본 3개) 10Hz 랜덤워크 측정 루프 (전용 CoroutineScope, P7 종료 순서)
- [maker-ready] T204 연결→해제 10회 반복 테스트 — 코루틴 leak 없음 (JUnit5, `Job.isActive` 검사)

## Phase 3: UsbSerialDevice (로직 레벨 — 실기기 검증은 005)
- [maker-ready] T301 `usb-serial-for-android` 의존성 추가, `UsbSerialDevice` 스캐폴딩
- [maker-ready] T302 라인 재조립 버퍼 (개행 기준, pyserial `readline()` 대응 자체 구현)
- [maker-ready] T303 `parseLine()`(001) 연동 라우팅 (`_route_line()` 대응)
- [maker-ready] T304 USB 권한 요청 플로우 (`UsbManager.requestPermission` + 브로드캐스트 리시버) [needs-device]
- [maker-ready] T305 연결 실패 시 예외 미던짐 + `[LINK]` 접두 로그 확인 (P8)

## Phase 4: 검증
- [maker-ready] T401 `device/` 패키지 UI 의존성 grep 0건 (checker 재검증 대상)
- [maker-ready] T402 `gradlew test` — Phase 1~3 단위테스트 전체 통과

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 T101: RadarDevice.kt — Flow 3종(SharedFlow) + connect/disconnect(suspend, P7 cancelAndJoin)/isConnected/startRanging/stopRanging. listPorts 는 인터페이스 밖(구현체 companion — spec 매핑 표 옵션 채택)
- 2026-08-08 T201: SIM_* 상수 19종 이관 (초 단위 2종은 ms 환산: 500L/100L). ConstantsTest 로 원본 값과 전수 비교 green
- 2026-08-08 T202: emitSessionFlow — SessionFlow 3테스트 green (순서·raw 계약 왕복·OOB_TIMEOUT 토글, 가상시간)
- 2026-08-08 T203: 다중 타겟 3개 10Hz 랜덤워크 — RangingLoop 4테스트 green (10Hz×3타겟 계수, 클램프 범위, raw 왕복, stop/start 일시정지)
- 2026-08-08 T204: 연결→해제 10회 반복 + Job 전수 isActive=false — Lifecycle 3테스트 green
- 2026-08-08 T301: usb-serial-for-android 3.9.0 (JitPack repo 추가, alias 는 `for` 키워드 충돌로 usb-serial-android), UsbSerialDevice + 매니페스트 usb host/attach filter. settings.gradle.kts 중복 include(":app") 정리(001 checker 지적)
- 2026-08-08 T302: LineAssembler(개행 재조립, CR/LF/CRLF, 청크 분할, 4KB 상한) — 8테스트 green
- 2026-08-08 T303: LineRouter(_route_line 대응, invalid 는 logs 만) — 4테스트 green (오염 주입 포함)
- 2026-08-08 T304: UsbPermission.request() — suspendCancellableCoroutine + ACTION_USB_PERMISSION 리시버 (API33+ RECEIVER_NOT_EXPORTED 분기). JVM 테스트 불가 영역 → 실기기 확인 [needs-device]
- 2026-08-08 T305: UsbSerialDevice.openPort/connect — 기기 없음/권한 없음/드라이버 없음/open 예외 전부 삼키고 `[LINK] 연결 실패:` emit 후 반환 (코드 경로 리뷰, 실기기 오류 문구 세분화는 005)
- 2026-08-08 T401: device/ 내 androidx.compose·android.widget·android.view import 0건, usb import 는 device/ 패키지 안에만 존재 (grep)
- 2026-08-08 T402: `gradlew test` BUILD SUCCESSFUL — 57/57 (기존 33 + device 24: Assembler 8, Router 4, Sim 12)
- 2026-08-08 T304 후속: UsbPermission.request() 가 어디에서도 호출되지 않던 결함 수정 — device/ensureUsbPermission(context, port) 추가, ConsoleViewModel.connect() 가 실물 모드에서 이를 경유. UsbAutoReconnector 도 재부착 시 권한 확보 후 connect (ensurePermission 훅). 상세는 specs/006-runtime-settings T202 [needs-device]
