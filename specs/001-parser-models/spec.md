# 001 — Parser & Models

## 목적
원본 `_reference/parser.py`, `_reference/models.py` 를 Kotlin 순수 함수/타입으로 이관.
하드웨어·UI 의존 0, JVM 테스트만으로 완결.

## 원본 참조 (진실의 원천 — 재서술하지 않음)
- 데이터 계약: `_reference/README.md` 의 UART 포맷 절 (`DIST:<cm>,ANGLE:<deg>`)
- 테스트: `_reference/tests/test_parser.py` 의 파서 32 케이스
  (2026-08-08 갱신: pytest 실측 32건 — 원본 README 의 "19케이스" 는 낡은 표기)

## Kotlin 매핑 (원본과의 차이만 기록)

> 2026-08-08 개정: 원본 `tests/test_parser.py` 32케이스가 요구하는 실제 계약으로 정정.
> 초안의 `parseLine(): Measurement?` 단순화는 STATE 라인·오류 사유·JSON CLI 경로를
> 표현할 수 없어 폐기한다 (원본 참조가 진실의 원천 — 본 문서 상단 원칙).

| 원본 (`models.py` / `parser.py`) | Kotlin (`parser/` 패키지) |
|---|---|
| `ParseResult(kind, measurement, event, raw, error, ts)` | `data class ParseResult(...)` + `enum class ParseKind { MEASUREMENT, STATE, INVALID }` |
| `Measurement(dist_cm, angle_deg, raw, ts, target_id, rssi_dbm)` | `data class Measurement(distCm: Int?, angleDeg: Int?, raw: String, ts: Long, targetId: String? = null, rssiDbm: Double? = null)` |
| `DeviceEvent(state, reason, raw, ts)` | `data class DeviceEvent(state: SessionState, reason: String?, raw: String, ts: Long)` |
| `SessionState` 7종 (미지값 → UNKNOWN) | `enum class SessionState { SLEEP, BLE_ADV, BLE_CONN, OOB_DONE, RANGING, ERR, UNKNOWN }` |
| `parse_line(line, ts) -> ParseResult` (예외 없음) | `parseLine(line: String, ts: Long = now): ParseResult` (예외 던지지 않음 — P8) |
| `is_out_of_range(m) -> bool` | `isOutOfRange(m: Measurement): Boolean` |
| `ts: float` (epoch 초) | `ts: Long` (epoch 밀리초) |
| JSON 파싱: 표준 `json` 모듈 | `kotlinx-serialization-json` (순수 Kotlin/JVM — android.* 아님) |
| — | 초안의 `LinkState`(앱 연결상태)는 파서 소관이 아님 — 002 Device feature 로 이동 |

## 수용 기준
- [ ] 32 케이스 전부 Kotlin 테스트로 존재하고 통과 (`gradlew test`)
- [ ] 깨진 입력(빈 줄, 미지 키만, 비숫자, 깨진 JSON)은 `kind=INVALID` + 원문·사유 보존, 예외 없음
      (2026-08-08 정정: 범위 밖 값은 invalid 가 아니라 **파싱 성공 + `isOutOfRange`=true** — 원본 계약)
- [ ] `parser/` 패키지에 android.* import 0건 (checker 가 grep 으로 확인)

## 비범위
- 스트림 조립(부분 라인 버퍼링)은 002 Device 계층 담당
