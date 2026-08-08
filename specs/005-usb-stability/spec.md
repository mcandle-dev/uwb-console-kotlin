# 005 — USB 실물 안정성 + 최종 검수

## 목적
002에서 만든 `UsbSerialDevice`를 실제 DWM3001CDK 보드로 하드닝(자동 재연결, 수신 워치독,
포트 에러 친화 메시지, 로그 파일 저장)하고, 원본 검수기준 8항목 중 실기기 확인이 필요한
나머지 항목(acceptance-map #1,2,3,5,6,7)을 최종 재확인한다. Phase 1의 마지막 feature다.

## 원본 참조
- `_reference/README.md` §4 "상태 표시" 표 (수신없음 2초·끊김+자동재연결 2초주기),
  §9 "검수 기준 요약" 8항목
- `_reference/radar_device.py`의 `_friendly_open_error()` (포트 점유·미발견 오류 문구 패턴)

## Kotlin 매핑

| 원본 | Kotlin |
|---|---|
| 2초 무수신 → "수신없음"(회) 상태 | 마지막 measurement 수신 시각을 추적하는 워치독 코루틴(`delay` 폴링 또는 `Flow.timeout`) — 2초 초과 시 `events`에 내부 상태 전이 알림 (design.md §5 "데이터 없음 5s"와는 다른 타이머 — UI 표시 임계값(5s)과 디바이스 워치독 임계값(2s)은 별개, spec 003과 정합성 확인 필요) |
| 케이블 분리 → "끊김"(적) + 포트 복귀 시 2초 주기 자동 재연결 | Android는 `UsbManager.ACTION_USB_DEVICE_DETACHED`/`ACTION_USB_DEVICE_ATTACHED` 브로드캐스트로 즉시 감지 가능 (원본의 폴링 방식보다 개선 여지 — 폴링 대신 브로드캐스트 리시버로 구현, 2초 주기 원칙은 재연결 "시도" 간격으로 승계) |
| `_friendly_open_error()` — 포트 점유/미발견 문구 분기 | 동일 분기(권한 거부/기기 없음/이미 점유)를 Android 예외 타입 기준으로 재작성 |
| `logs/radar_log_YYYYMMDD_HHMMSS.txt` 저장 | 앱 전용 저장소(`context.filesDir/logs/`)에 동일 명명 규칙으로 저장. Android는 Scoped Storage 제약 — 외부 공유 저장소 접근 없음(권한 불필요, 이식성 원칙과도 부합) |

## 수용 기준
- [ ] `[needs-device]` 보드 연결 후 5초 내 거리값 표시 (acceptance #1)
- [ ] `[needs-device]` 태그 이동 시 점이 거리·각도에 맞게 실시간 이동 (acceptance #1 연장)
- [ ] `[needs-device]` 케이블 분리 시 2초 내 '끊김' 표시, 포트 복귀 시 자동 재연결 (acceptance #2 실물)
- [ ] 깨진 데이터 수신 시 실물 경로에서도 앱 무중단 (acceptance #2 — 001/002 로직 재사용 확인)
- [ ] 시작/정지 10회 반복(실기기) 시 좀비 스레드/코루틴 없음 (acceptance #5 실물 버전)
- [ ] `[needs-device]` `STATE:ERR` 수신 시 해당 단계 UI 반영 + 사유 로그
- [ ] 로그 파일 저장 확인 (`filesDir/logs/*.txt`)
- [ ] 포트 점유·미발견 오류 각각 친화적 문구로 구분 표시

## 비범위
- BLE OOB 실물 검증 — 004 소관 (별도 [needs-device] 항목)
- 신규 기능 추가 없음 — 이 feature는 002/003의 하드닝 + 최종 확인만
