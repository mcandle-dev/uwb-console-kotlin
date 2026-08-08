package com.mcandle.uwbconsole.ui

import com.mcandle.uwbconsole.parser.SessionState

// design.md §3.1 세션 타임라인 — 칩 상태 판정을 순수 함수로 분리 (JVM 테스트 대상, T304/T305)

/** 타임라인에 표시하는 5단계 (ERR/UNKNOWN 은 단계가 아니라 판정 입력). */
val TIMELINE_STAGES = listOf(
    SessionState.SLEEP,
    SessionState.BLE_ADV,
    SessionState.BLE_CONN,
    SessionState.OOB_DONE,
    SessionState.RANGING,
)

/** 칩 표시 상태 — design.md §3.1 의 4상태 매핑. */
enum class StageStatus { DONE, ACTIVE, PENDING, FAILED }

/**
 * 마지막으로 도달한 정상 단계(reached)와 ERR 여부로 5단계 칩 상태를 계산한다.
 *
 * ERR 는 "다음 단계로 못 넘어감"을 뜻하므로 실패 칩은 reached 다음 단계다
 * (예: BLE_CONN 까지 오고 ERR=OOB_TIMEOUT → OOB_DONE 칩만 실패색, 이후는 대기색 유지).
 */
fun stageStatuses(reached: SessionState?, hasError: Boolean): List<StageStatus> {
    val reachedIdx = reached?.let { TIMELINE_STAGES.indexOf(it) } ?: -1
    if (hasError) {
        val failedIdx = (reachedIdx + 1).coerceAtMost(TIMELINE_STAGES.lastIndex)
        return TIMELINE_STAGES.indices.map { i ->
            when {
                i < failedIdx -> StageStatus.DONE
                i == failedIdx -> StageStatus.FAILED
                else -> StageStatus.PENDING
            }
        }
    }
    return TIMELINE_STAGES.indices.map { i ->
        when {
            reachedIdx < 0 -> StageStatus.PENDING
            i < reachedIdx -> StageStatus.DONE
            i == reachedIdx -> StageStatus.ACTIVE
            else -> StageStatus.PENDING
        }
    }
}
