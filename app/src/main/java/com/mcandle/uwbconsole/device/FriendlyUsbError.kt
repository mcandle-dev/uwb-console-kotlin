package com.mcandle.uwbconsole.device

// 005 T103 — 원본 _friendly_open_error() 대응: 포트 열기 실패 원인을 사람이 읽을 문장으로.
// 순수 함수 — Android 예외 타입/메시지 패턴 기준 분기 (JVM 테스트 대상).

/** 포트 열기 실패 원인을 친화적 문구로 바꾼다 (권한 거부/기기 없음/점유 중 구분). */
fun friendlyOpenError(port: String, e: Throwable): String {
    val text = "${e.javaClass.simpleName}: ${e.message ?: ""}"
    return when {
        e is SecurityException || text.contains("permission", ignoreCase = true) ->
            "$port USB 권한이 없습니다 (권한 요청을 허용한 뒤 다시 연결)"
        text.contains("busy", ignoreCase = true) ||
            text.contains("already open", ignoreCase = true) ||
            text.contains("in use", ignoreCase = true) ->
            "$port 포트를 다른 앱이 사용 중입니다 (다른 시리얼 앱을 닫고 재시도)"
        text.contains("not found", ignoreCase = true) ||
            text.contains("no such", ignoreCase = true) ||
            text.contains("no device", ignoreCase = true) ->
            "$port 기기를 찾을 수 없습니다 (케이블 연결과 OTG 어댑터 확인)"
        else -> "$port 열기 실패: ${e.message ?: e.javaClass.simpleName}"
    }
}
