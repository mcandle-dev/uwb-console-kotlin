package com.mcandle.uwbconsole.ui

import com.mcandle.uwbconsole.parser.SessionState
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// 003 T304/T305 — 세션 타임라인 칩 판정 (design.md §3.1)

class TimelineLogicTest {

    /** 이벤트 수신 전에는 전 단계 대기색. */
    @Test
    fun no_event_all_pending() {
        stageStatuses(reached = null, hasError = false) shouldBe
            List(5) { StageStatus.PENDING }
    }

    /** 정상 진행: 지나온 단계 완료, 현재 진행중, 나머지 대기. */
    @Test
    fun normal_progress_marks_done_active_pending() {
        stageStatuses(SessionState.BLE_CONN, hasError = false) shouldBe listOf(
            StageStatus.DONE, // SLEEP
            StageStatus.DONE, // BLE_ADV
            StageStatus.ACTIVE, // BLE_CONN
            StageStatus.PENDING, // OOB_DONE
            StageStatus.PENDING, // RANGING
        )
    }

    /** RANGING 도달 시 마지막 칩이 진행중. */
    @Test
    fun ranging_is_active_last() {
        stageStatuses(SessionState.RANGING, hasError = false).last() shouldBe StageStatus.ACTIVE
    }

    /** T305: BLE_CONN 후 ERR(OOB_TIMEOUT) → OOB_DONE 칩만 실패색, RANGING 은 대기색 유지. */
    @Test
    fun err_marks_only_stuck_stage_failed() {
        stageStatuses(SessionState.BLE_CONN, hasError = true) shouldBe listOf(
            StageStatus.DONE,
            StageStatus.DONE,
            StageStatus.DONE, // BLE_CONN 까지는 성공했음
            StageStatus.FAILED, // 멈춘 단계
            StageStatus.PENDING, // 이후 단계는 대기색 유지 (원본 진단 요령)
        )
    }

    /** 아무 단계도 못 밟고 ERR → 첫 단계(SLEEP)가 실패색 (BLE_ADV 에서 멈춤=폰 미기동 진단). */
    @Test
    fun err_without_progress_fails_first_stage() {
        stageStatuses(reached = null, hasError = true)[0] shouldBe StageStatus.FAILED
    }

    /** RANGING 중 ERR → 실패 칩은 마지막 단계에 클램프. */
    @Test
    fun err_at_ranging_clamps_to_last_stage() {
        stageStatuses(SessionState.RANGING, hasError = true).last() shouldBe StageStatus.FAILED
    }
}
