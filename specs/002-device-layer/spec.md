# 002 — Device 계층 (RadarDevice + SimulatorDevice + UsbSerialDevice)

## 목적
원본 `_reference/radar_device.py`의 `RadarDevice`(ABC)·`SimulatorDevice`를 Kotlin으로 이관하고,
`QorvoSerialDevice`(pyserial 라인 리더)에 대응하는 `UsbSerialDevice`를
`usb-serial-for-android` 기반으로 새로 설계한다. UI는 이 인터페이스에만 의존하며(P1),
콜백이 아니라 **Flow로만** 데이터를 흘린다(P2).

## 원본 참조 (진실의 원천 — 재서술하지 않음)
- `_reference/radar_device.py` — `RadarDevice`(ABC 계약), `SimulatorDevice`(세션 재생 +
  랜덤워크 상수), `QorvoSerialDevice`(readline 루프 패턴)
- `_reference/README.md` §5(3계층 아키텍처·동시성 모델), §7(새 `RadarDevice` 구현 체크리스트)

### ⚠ 2026-08-08 철회 — 아래 "비범위 확정" 은 무효

**전제가 틀렸다.** 아래 절은 "보드 펌웨어가 이미 사람이 읽을 수 있는 라인을 출력한다" 는
가정 위에 서 있었으나, 실기기 확인 결과 DWM3001CDK(DW3_QM33 SDK 펌웨어)는
**텍스트를 전혀 출력하지 않고 UCI 바이너리로만 통신**한다. 증상은 다음과 같았다:

- BLE OOB 는 `OOB_DONE` 까지 정상 도달, USB 연결도 정상
- 그러나 수신율 0 Hz — `DIST:`/`ANGLE:` 라인이 애초에 오지 않는다
- `START\n` 텍스트 명령은 이 펌웨어에 존재하지 않아 무의미하다

원본이 실측 성공한 경로는 `_reference/main.py:44` 의 `USE_UCI = True`,
즉 `UciSerialDevice`(UCI 호스트) 였다. 따라서 `UciSerialDevice` 이관은
**비범위가 아니라 필수**이며, `specs/007-uci-device/` 에서 다룬다
(constitution P10-a/P10-b/P10-c 개정 동반).

002 의 나머지 내용(`RadarDevice` 인터페이스, `SimulatorDevice`, 라인 조립/라우팅)은
그대로 유효하다 — 007 은 같은 인터페이스 뒤에 구현체를 하나 더 놓는 작업이다 (P4).

### ~~비범위로 확정: `UciSerialDevice`~~ (위 철회 참고)
원본에는 raw UCI 프로토콜을 직접 구동하는 `UciSerialDevice`(session_init/set_app_config/
ranging_start 등)도 있으나, **이 프로젝트의 데이터 계약은 constitution P10에 의해
`DIST:<cm>,ANGLE:<deg>` 라인 기반으로 고정**되어 있고 CLAUDE.md 기술스택도
`usb-serial-for-android`만 명시한다. 따라서 `UciSerialDevice`(raw UCI 바이너리 호스트)는
이관 대상이 아니다 — 보드 펌웨어가 이미 사람이 읽을 수 있는 라인을 출력한다고 가정한다
(`QorvoSerialDevice`와 동일 전제).

## Kotlin 매핑 (원본과의 차이만 기록)

| 원본 | Kotlin |
|---|---|
| `RadarDevice`(ABC) + `on_measurement`/`on_state`/`on_log` 콜백 프로퍼티 | `interface RadarDevice` — 콜백 대신 `val measurements: SharedFlow<Measurement>`, `val events: SharedFlow<DeviceEvent>`, `val logs: SharedFlow<String>` (P2: UI는 collect만) |
| `connect(port, baud=115200)` / `disconnect()` / `is_connected()` / `start_ranging()` / `stop_ranging()` / `list_ports()` (staticmethod) | 동일 시그니처 유지, `listPorts(): List<String>`은 companion object 또는 별도 `PortLister` 인터페이스 (Android는 Context 필요 — 아래 참고) |
| 스레드 + `threading.Event` + `queue.Queue` | 전용 `CoroutineScope`(`SupervisorJob` + `Dispatchers.IO`) + `Job`. 종료는 `stop flag → job cancel/join → close` 순서(P7) |
| `SimulatorDevice` 상수 (모두 1:1 이관) | `SIM_DIST_MIN_CM=20, SIM_DIST_MAX_CM=300, SIM_DIST_STEP_CM=10, SIM_DIST_INITIAL_CM=200`; `SIM_ANGLE_MIN_DEG=-90, MAX_DEG=90, STEP_DEG=5, INITIAL_DEG=0`; `SIM_RSSI_MIN_DBM=-95, MAX_DBM=-40, STEP_DBM=2, INITIAL_DBM=-65`; `SIM_NUM_TARGETS=3, SIM_TARGET_DIST_SPACING_CM=40, SIM_TARGET_ANGLE_SPREAD_DEG=35`; `SIM_SESSION_STEP_INTERVAL_S=0.5, SIM_MEASUREMENT_INTERVAL_S=0.1`(10Hz) |
| `SimulatorDevice._emit_session_flow()`: BLE_ADV→BLE_CONN→OOB_DONE→RANGING 0.5s 간격, `simulate_oob_timeout=True`면 OOB_DONE 단계에서 `STATE:ERR,REASON:OOB_TIMEOUT` | 동일 상태 머신. `simulateOobTimeout: Boolean` 생성자 파라미터 유지 |
| `QorvoSerialDevice`(pyserial `Serial(port, baud, timeout=1.0)` + `readline()` 루프) | `UsbSerialDevice` — `usb-serial-for-android`의 `UsbSerialPort` 사용. 라인 단위 재조립은 개행(`\n`) 기준 버퍼링 필요(pyserial의 `readline()`은 usb-serial-for-android에 없음 — **직접 구현**, 001 비범위였던 "스트림 조립"이 여기 해당) |
| `_route_line()`: `parse_line()` 결과 `kind`로 라우팅, `invalid`는 `on_log`만 | 동일 라우팅 로직, `parseLine()`(001) 재사용 |
| 연결 실패 시 예외 던지지 않고 `on_log(f"{LINK_LOG_PREFIX} ...")` | 동일 원칙 — `connect()`는 실패해도 예외를 던지지 않고 `logs` Flow에 `[LINK] ...` 라인 emit (P8) |
| USB 포트 목록 (`serial_list_ports.comports()`) | Android는 COM 포트 개념이 없음 — `UsbManager.deviceList` 중 `UsbSerialProber.getDefaultProber().probeDevice()`가 인식하는 드라이버만 필터링 (신규 설계, 원본에 대응 없음) |
| — (Python은 USB 권한 개념 없음) | **신규**: Android USB-OTG는 런타임 권한 필요 — `UsbManager.requestPermission()` + `ACTION_USB_PERMISSION` 브로드캐스트 리시버. `connect()` 호출 전 권한 확보를 전제하거나, 권한 미보유 시 `logs`에 안내 후 반환 (UI가 권한 요청 버튼 표시 — design.md §5 "권한 대기" 오버레이) |

## 수용 기준
- [ ] `RadarDevice` 인터페이스 정의 (`parser/`가 아니라 `device/` 패키지)
- [ ] `SimulatorDevice` 완전 구현 — 원본과 동일한 랜덤워크 상수·세션 흐름·다중 타겟(3개) 검증
- [ ] `simulateOobTimeout=true`로 `STATE:ERR,REASON:OOB_TIMEOUT` 재현 가능
- [ ] 연결→해제 10회 반복 후 좀비 코루틴 없음 (`Job` 전수 `isActive=false` 확인 — acceptance-map #5)
- [ ] `UsbSerialDevice`: 연결/해제/포트 목록 기본 동작 컴파일·단위 수준 검증 (실기기 스트리밍
      검증은 005 소관, 여기서는 로직 레벨만)
- [ ] `device/` 패키지에 `import androidx.compose.*` 등 UI 의존성 0건 (P1 역방향 검사)
- [ ] `device/` 패키지 밖(UI)에서 `usb-serial-for-android`·`android.hardware.usb` 직접 import 0건

## 비범위
- `UciSerialDevice`(raw UCI 호스트 구동) — 위 "비범위로 확정" 절 참고
- 자동 재연결·수신 워치독·로그 파일 저장·실기기 최종 검증 — 005
- BLE OOB — 004
