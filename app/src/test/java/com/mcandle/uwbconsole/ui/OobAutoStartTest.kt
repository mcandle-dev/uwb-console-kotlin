package com.mcandle.uwbconsole.ui

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 007 T506 — 자동 시작 게이트 (원본 OobAutoStartGate, FR-OOB-5)

class OobAutoStartTest {

    @Test
    @DisplayName("요청이 없으면 조건이 맞아도 시작하지 않는다")
    fun noRequestNoStart() {
        val gate = OobAutoStartGate()
        gate.consumeIfReady(connected = true, sessionReady = true, ranging = false) shouldBe false
    }

    @Test
    @DisplayName("조건이 모두 맞으면 정확히 한 번만 소비된다")
    fun consumesExactlyOnce() {
        val gate = OobAutoStartGate()
        gate.request()
        gate.consumeIfReady(connected = true, sessionReady = true, ranging = false) shouldBe true
        gate.pending shouldBe false
        gate.consumeIfReady(connected = true, sessionReady = true, ranging = false) shouldBe false
    }

    @Test
    @DisplayName("조건이 안 맞으면 요청을 보존하고 사유를 남긴다 — 나중에 이어서 시작된다")
    fun keepsPendingUntilReady() {
        val gate = OobAutoStartGate()
        gate.request()

        gate.consumeIfReady(connected = false, sessionReady = true, ranging = false) shouldBe false
        gate.lastBlocker shouldBe AutoStartBlocker.NOT_CONNECTED
        gate.pending shouldBe true

        gate.consumeIfReady(connected = true, sessionReady = false, ranging = false) shouldBe false
        gate.lastBlocker shouldBe AutoStartBlocker.SESSION_ID_MISMATCH

        gate.consumeIfReady(connected = true, sessionReady = true, ranging = true) shouldBe false
        gate.lastBlocker shouldBe AutoStartBlocker.ALREADY_RANGING

        gate.consumeIfReady(connected = true, sessionReady = true, ranging = false) shouldBe true
    }

    @Test
    @DisplayName("SessionID 불일치가 연결 여부보다 먼저 보고된다 (사용자가 먼저 고쳐야 할 것)")
    fun sessionMismatchTakesPriority() {
        val gate = OobAutoStartGate()
        gate.request()
        gate.consumeIfReady(connected = false, sessionReady = false, ranging = false) shouldBe false
        gate.lastBlocker shouldBe AutoStartBlocker.SESSION_ID_MISMATCH
    }

    @Test
    @DisplayName("cancel 은 대기 요청과 사유를 모두 지운다 (해제·모드 변경)")
    fun cancelClearsEverything() {
        val gate = OobAutoStartGate()
        gate.request()
        gate.consumeIfReady(connected = false, sessionReady = true, ranging = false)
        gate.cancel()
        gate.pending shouldBe false
        gate.lastBlocker shouldBe null
        gate.consumeIfReady(connected = true, sessionReady = true, ranging = false) shouldBe false
    }

    @Test
    @DisplayName("대기 사유 문구는 사용자 언어다")
    fun waitReasonsAreUserFacing() {
        autoStartWaitReason(AutoStartBlocker.SESSION_ID_MISMATCH) shouldBe "SessionID 확인 대기"
        autoStartWaitReason(AutoStartBlocker.NOT_CONNECTED) shouldBe "UWB 연결 대기"
        autoStartWaitReason(AutoStartBlocker.ALREADY_RANGING) shouldBe "레인징 종료 대기"
    }
}
