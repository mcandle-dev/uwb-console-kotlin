# 004 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **승인됨 (2026-08-08)** — maker 구현 진행.
> 선행 조건 (2026-08-08 완화): 002 `[maker-ready]` — 사람 승인으로 002~005 연속 구현,
> checker 판정은 별도 fresh 세션에서 일괄 수행 (003 tasks.md 와 동일 결정).
> 실물 검증(T502)은 `_reference_controlee/` 앱을 설치한 실기기 2대(보드는 불필요) 필요.

## Phase 1: 페이로드 파서 (순수 함수 — 001과 동일 원칙)
- [maker-ready] T101 `ble/OobParams.kt` — 바이트 계약 상수 이관 (spec.md 표 그대로, 수치 diff 없음)
- [maker-ready] T102 `ble/OobParser.kt` — `parseOobInfo`/`buildOobInfo` 구현
- [maker-ready] T103 단위테스트: 정상/짧은 페이로드/버전 불일치/주소 반전 금지 검증

## Phase 2: BleOobChannel 인터페이스 + 시뮬레이터
- [maker-ready] T201 `ble/BleOobChannel.kt` 인터페이스 정의 (Flow 프로퍼티 포함)
- [maker-ready] T202 `SimulatorBleOobChannel` — scan/connect/readOob 지연 재현 (delay_s 파라미터화)
- [maker-ready] T203 `fail_mode`(BLE_CONN_FAIL/OOB_PARSE) 재현 + `simulateAddressChange()`
- [maker-ready] T204 연결→해제 반복 시 좀비 타이머/코루틴 없음 확인

## Phase 3: 실물 구현 (AndroidBleOobChannel)
- [maker-ready] T301 `BluetoothLeScanner` Service UUID 필터 스캔 [needs-device]
- [maker-ready] T302 `BluetoothGatt` 연결 + Notify 구독 (`OOB_INFO_CHAR_UUID`) [needs-device]
- [maker-ready] T303 Read/Notify 공통 파싱 경로, 연결 해제 시 UWB 세션 비영향 확인 (코드 리뷰)

## Phase 4: 검증
- [maker-ready] T401 `ble/` 밖 `android.bluetooth.*` import 0건 grep
- [maker-ready] T402 `gradlew test` — Phase 1~2 전체 통과
- [needs-device] T501 `_reference_controlee/` 앱 상대 실제 스캔·연결·OOB_INFO 수신 확인

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
- 2026-08-08 T101: OobParams.kt — UUID 2종·페이로드 오프셋·타임아웃(ms 환산)·REASON 상수 이관, 원본 oob_params.py 와 수치 diff 없음
- 2026-08-08 T102: OobParser.kt — parseOobInfo/buildOobInfo 순수 함수 (uint32 LE, 주소 표시순서 유지, rawHex "01 5F DD ..." 표기 승계). sessionId 는 부호 함정 방지로 Long
- 2026-08-08 T103: OobParserTest 10건 green — 정상 7B/LE 바이트 배치/8B 전방호환/짧은 페이로드/빈 페이로드/버전 0x02 경고/uint32 최대값/왕복 항등/반전 금지/형식 오류 예외
- 2026-08-08 T201: BleOobChannel 인터페이스 — Flow 5종(scanResults/oobInfo/events/disconnects/logs), suspend disconnect/close (P7). OobPeripheral data class
- 2026-08-08 T202: SimulatorBleOobChannel — threading.Timer 를 코루틴 delay 로 대체, delayMs 파라미터로 테스트 단축. 전체 흐름·다중 폰 테스트 green
- 2026-08-08 T203: failMode 2종 + simulateAddressChange(지정/랜덤) 테스트 4건 green
- 2026-08-08 T204: 연결→해제 10회 반복 pendingJobs 전수 비활성 + 해제가 대기 read 를 끊음 — 3건 green
- 2026-08-08 T301/T302: AndroidBleOobChannel — ScanFilter(Service UUID)+10s 타임아웃+첫 발견 즉시 종료, connectGatt+10s 타임아웃(ERR:BLE_CONN_FAIL), CCCD Notify 구독(실패해도 경고만). 매니페스트 BLUETOOTH_SCAN(neverForLocation)/CONNECT 추가. 컴파일 검증만 — 실기기 확인 [needs-device]
- 2026-08-08 T303: deliver() Read/Notify 공통 경로 (OOB_DONE 은 최초 Read 성공에만). BLE 계층은 RadarDevice/UCI 를 참조하지 않음 — 상대 끊김 시 disconnects emit 만 (코드 리뷰)
- 2026-08-08 T401: ble/ 밖 android.bluetooth import 0건 grep 확인
- 2026-08-08 T402: `gradlew testSimDebugUnitTest` 87/87 green (ble 19: OobParser 10 + SimulatorBleOobChannel 9)
- 2026-08-08 T301 후속: 실기기에서 startScan 이 프레임워크 콜백(onScannerRegistered) 안에서 SecurityException(BLUETOOTH_PRIVILEGED) 으로 거부되어 앱 로그에 아무 흔적이 남지 않던 문제 — scanBlockers() 사전점검 추가(블루투스 꺼짐/BLUETOOTH_SCAN·CONNECT 미허용/위치 서비스 꺼짐)로 사유를 [OOB] 로그에 남기고 스캔을 시작하지 않는다. try/catch 로는 잡을 수 없는 비동기 경로임을 주석에 명시 [needs-device]
