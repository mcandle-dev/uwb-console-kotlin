package com.mcandle.uwbconsole.ui

// 원본: _reference/main.py 의 OobAutoStartGate (FR-OOB-5) — 순수 로직이라 JVM 테스트 대상 (007 T503/T506)

/** 자동 시작이 대기 중인 이유 (사용자에게 그대로 로그로 알린다). */
enum class AutoStartBlocker { SESSION_ID_MISMATCH, NOT_CONNECTED, ALREADY_RANGING }

/**
 * OOB 로 주소를 받은 뒤 "준비되면 정확히 한 번" ranging 을 시작하기 위한 게이트.
 *
 * 조건(연결됨 / SessionID 확인됨 / 미레인징)이 갖춰질 때까지 요청을 보존한다.
 * 조건이 안 맞아 흘려보내면 [lastBlocker] 로 사유를 알 수 있다.
 */
class OobAutoStartGate {

    var pending: Boolean = false
        private set

    var lastBlocker: AutoStartBlocker? = null
        private set

    /** 주소 수신으로 자동 시작이 필요함을 기록한다. */
    fun request() {
        pending = true
    }

    /** 모드 이탈·해제 등으로 더 이상 자동 시작하면 안 될 때 요청을 지운다. */
    fun cancel() {
        pending = false
        lastBlocker = null
    }

    /** 모든 조건이 맞으면 요청을 **한 번** 소비하고 true 를 반환한다. */
    fun consumeIfReady(connected: Boolean, sessionReady: Boolean, ranging: Boolean): Boolean {
        if (!pending) return false
        val blocker = when {
            !sessionReady -> AutoStartBlocker.SESSION_ID_MISMATCH
            !connected -> AutoStartBlocker.NOT_CONNECTED
            ranging -> AutoStartBlocker.ALREADY_RANGING
            else -> null
        }
        lastBlocker = blocker
        if (blocker != null) return false
        pending = false
        return true
    }
}

/** 대기 사유를 사용자 문구로 (원본 `_show_oob_autostart_wait`). */
fun autoStartWaitReason(blocker: AutoStartBlocker): String = when (blocker) {
    AutoStartBlocker.SESSION_ID_MISMATCH -> "SessionID 확인 대기"
    AutoStartBlocker.NOT_CONNECTED -> "UWB 연결 대기"
    AutoStartBlocker.ALREADY_RANGING -> "레인징 종료 대기"
}
