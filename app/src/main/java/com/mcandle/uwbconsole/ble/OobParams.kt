package com.mcandle.uwbconsole.ble

// 원본: _reference/oob_params.py — BLE OOB 계약 상수의 단일 출처.
// 사양서(BLE_OOB_인터페이스_사양서 v0.2)·폰 앱(uwb_controlee_app)과 바이트 단위 일치 필수 (P11).
// 여기 값은 사양서 개정(버전 업 + 양 리포 동시 커밋) 없이 바꾸지 말 것.

// --- GATT 스키마 (사양서 §3 확정값, 소문자 정규화) ---
const val SERVICE_UUID = "5f1d0001-9a8b-4c7d-b2e3-6f4a5d8c9b0a"
const val OOB_INFO_CHAR_UUID = "5f1d0002-9a8b-4c7d-b2e3-6f4a5d8c9b0a"
const val ADV_LOCAL_NAME = "UWB-OOB" // 광고 Local Name (스캔 필터는 Service UUID 가 1차)

// --- OOB_INFO 페이로드 v1 (사양서 §4 — 7B 고정) ---
const val PROTOCOL_VERSION = 0x01
const val PAYLOAD_MIN_LEN = 7 // 이상만 검사, 뒤 추가 바이트는 무시 (전방 호환)
const val OFFSET_VERSION = 0 // uint8
const val OFFSET_ADDRESS = 1 // raw 2B — 표시 순서 그대로, 반전 금지
const val OFFSET_SESSION_ID = 3 // uint32 little-endian
const val ADDRESS_LEN = 2
const val SESSION_ID_LEN = 4

// --- 커넥션리스 광고 (사양서 v0.3 §5 — spec 008) ---
// 방향은 UUID 로 구분한다 (payload 7B v1 은 그대로): 폰 송출 = SERVICE_UUID 재사용,
// 콘솔 송출(ADVERTISE 모드) = 아래 신규 UUID. 광고 예산 = Flags 3B + ServiceData128 25B = 28B ≤ 31B.
const val ADV_INFO_UUID = "5f1d0003-9a8b-4c7d-b2e3-6f4a5d8c9b0a"

// --- 타임아웃 (사양서 §7 / 검수 §8) ---
const val SCAN_TIMEOUT_MS = 10_000L // 1회 스캔 시간
const val CONNECT_TIMEOUT_MS = 10_000L // GATT 연결 타임아웃 → 초과 시 ERR,REASON:BLE_CONN_FAIL
const val OBSERVE_TIMEOUT_MS = 10_000L // 관찰(BEACON) 무발견 → "광고 없음 + 모드 짝 확인" 안내 (§7-11)

// ERR 이벤트 REASON 값 (사양서 §7)
const val REASON_BLE_CONN_FAIL = "BLE_CONN_FAIL"
const val REASON_OOB_PARSE = "OOB_PARSE"

/** OOB 계층 로그 표식 (UI 가 색으로 구분). */
const val OOB_LOG_PREFIX = "[OOB]"

// 연결 해제 사유 (UI 로그 표기 — 사용자 조작인지 상대 종료인지 구분)
const val DISCONNECT_USER = "사용자 요청"
const val DISCONNECT_PEER = "상대 기기 연결 종료"
