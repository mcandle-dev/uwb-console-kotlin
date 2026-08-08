package com.mcandle.uwbconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mcandle.uwbconsole.parser.SessionState
import com.mcandle.uwbconsole.ui.theme.AccentError
import com.mcandle.uwbconsole.ui.theme.AccentInfo
import com.mcandle.uwbconsole.ui.theme.AccentRadar
import com.mcandle.uwbconsole.ui.theme.BgPrimary
import com.mcandle.uwbconsole.ui.theme.BgSurface
import com.mcandle.uwbconsole.ui.theme.TextDim

// design.md §3.1 — "어느 단계에서 멈췄는지" 진단용 5단계 가로 바 (T304/T305)

/**
 * 세션 타임라인: 마지막 수신 이벤트를 그대로 반영한다 (클라이언트 추측 금지).
 *
 * [active] 가 false(=연결 해제 상태)면 진행 중이던 세션이 없으므로 5단계를 모두 대기색으로 그린다.
 */
@Composable
fun SessionTimeline(
    reached: SessionState?,
    hasError: Boolean,
    errorReason: String?,
    active: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val statuses =
        if (active) stageStatuses(reached, hasError) else TIMELINE_STAGES.map { StageStatus.PENDING }
    Column(modifier = modifier.fillMaxWidth().background(BgSurface).padding(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TIMELINE_STAGES.forEachIndexed { i, stage ->
                StageChip(
                    label = stage.name,
                    status = statuses[i],
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (active && hasError && errorReason != null) {
            Text(
                text = "REASON: $errorReason",
                style = MaterialTheme.typography.bodySmall,
                color = AccentError,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun StageChip(label: String, status: StageStatus, modifier: Modifier = Modifier) {
    // 완료=radar / 진행중=info / 대기=dim(배경만) / 실패=error — design.md §3.1 색 매핑
    val (bg, fg) = when (status) {
        StageStatus.DONE -> AccentRadar to BgPrimary
        StageStatus.ACTIVE -> AccentInfo to BgPrimary
        StageStatus.PENDING -> TextDim.copy(alpha = 0.2f) to TextDim
        StageStatus.FAILED -> AccentError to BgPrimary
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    )
}
