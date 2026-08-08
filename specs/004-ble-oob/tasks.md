# 004 — 작업 분해 (tasks)

> 진행 표기: `[ ]` 미착수 / `[maker-ready]` 구현·테스트 완료(판정 대기) /
> `[pass]` · `[fail: 사유]` checker 판정 / `[needs-device]` 실기기 확인 필요
>
> 상태: **초안 (승인 대기)**. 선행 조건: 002 checker `[pass]` (DeviceEvent/SessionState 재사용).
> 실물 검증(T502)은 `_reference_controlee/` 앱을 설치한 실기기 2대(보드는 불필요) 필요.

## Phase 1: 페이로드 파서 (순수 함수 — 001과 동일 원칙)
- [ ] T101 `ble/OobParams.kt` — 바이트 계약 상수 이관 (spec.md 표 그대로, 수치 diff 없음)
- [ ] T102 `ble/OobParser.kt` — `parseOobInfo`/`buildOobInfo` 구현
- [ ] T103 단위테스트: 정상/짧은 페이로드/버전 불일치/주소 반전 금지 검증

## Phase 2: BleOobChannel 인터페이스 + 시뮬레이터
- [ ] T201 `ble/BleOobChannel.kt` 인터페이스 정의 (Flow 프로퍼티 포함)
- [ ] T202 `SimulatorBleOobChannel` — scan/connect/readOob 지연 재현 (delay_s 파라미터화)
- [ ] T203 `fail_mode`(BLE_CONN_FAIL/OOB_PARSE) 재현 + `simulateAddressChange()`
- [ ] T204 연결→해제 반복 시 좀비 타이머/코루틴 없음 확인

## Phase 3: 실물 구현 (AndroidBleOobChannel)
- [ ] T301 `BluetoothLeScanner` Service UUID 필터 스캔
- [ ] T302 `BluetoothGatt` 연결 + Notify 구독 (`OOB_INFO_CHAR_UUID`)
- [ ] T303 Read/Notify 공통 파싱 경로, 연결 해제 시 UWB 세션 비영향 확인 (코드 리뷰)

## Phase 4: 검증
- [ ] T401 `ble/` 밖 `android.bluetooth.*` import 0건 grep
- [ ] T402 `gradlew test` — Phase 1~2 전체 통과
- [ ] T501 `[needs-device]` `_reference_controlee/` 앱 상대 실제 스캔·연결·OOB_INFO 수신 확인

## 기록
(maker: 각 태스크 완료 시 관련 테스트 실행 결과를 여기에 한 줄씩 기록)
