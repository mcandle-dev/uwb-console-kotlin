package com.mcandle.uwbconsole.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.parser.isOutOfRange
import com.mcandle.uwbconsole.ui.theme.AccentError
import com.mcandle.uwbconsole.ui.theme.AccentRadar
import com.mcandle.uwbconsole.ui.theme.BgCanvas
import com.mcandle.uwbconsole.ui.theme.GridLine
import com.mcandle.uwbconsole.ui.theme.TextDim
import kotlin.math.min

// design.md §4 — 반원(위쪽) 폴라뷰: 링 4등분 + 각도 가이드 −60/−30/0/+30/+60° + 트레일

private const val RING_COUNT = 4
private val ANGLE_GUIDES_DEG = listOf(-60f, -30f, 0f, 30f, 60f)
private const val POINT_RADIUS_DP = 4f // 지름 8dp
private const val ANIM_MS = 200
private const val CANVAS_PADDING_DP = 24f

/** 측정점 + 트레일을 그리는 폴라뷰. 수치 표시는 패널 몫 (캔버스 위 텍스트 최소화 — §6). */
@Composable
fun RadarCanvas(
    latestByTarget: Map<String, Measurement>,
    trail: List<Measurement>,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val pointRadiusPx = with(density) { POINT_RADIUS_DP.dp.toPx() }
    val paddingPx = with(density) { CANVAS_PADDING_DP.dp.toPx() }

    Box(modifier = modifier.background(BgCanvas)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val (cx, cy, radius) = radarGeometry(size, paddingPx)

            drawGrid(cx, cy, radius)

            // 링 거리 라벨 (text.dim)
            for (i in 1..RING_COUNT) {
                val r = radius * i / RING_COUNT
                val label = "${(RADAR_MAX_DIST_CM * i / RING_COUNT).toInt()}"
                drawText(
                    textMeasurer = textMeasurer,
                    text = label,
                    topLeft = Offset(cx + 4f, cy - r + 2f),
                    style = TextStyle(color = TextDim, fontSize = 9.sp),
                )
            }

            // 페이드 트레일 — 오래된 점일수록 투명 (최근 10점)
            trail.forEachIndexed { idx, m ->
                val alpha = (idx + 1).toFloat() / (trail.size + 1)
                drawMeasurement(m, cx, cy, radius, pointRadiusPx * 0.75f, alpha * 0.5f)
            }
        }

        // 현재 측정점 — 타겟별 200ms 위치 애니메이션 (animateFloatAsState)
        latestByTarget.forEach { (targetId, m) ->
            key(targetId) {
                AnimatedTargetDot(m = m, paddingPx = paddingPx, pointRadiusPx = pointRadiusPx)
            }
        }
    }
}

/** 타겟 1개의 현재 위치 점 — 새 측정마다 200ms 이내로 미끄러진다. */
@Composable
private fun AnimatedTargetDot(m: Measurement, paddingPx: Float, pointRadiusPx: Float) {
    val dist = (m.distCm ?: 0).toFloat()
    val angle = (m.angleDeg ?: 0).toFloat()
    val animDist by animateFloatAsState(dist, tween(ANIM_MS), label = "dist")
    val animAngle by animateFloatAsState(angle, tween(ANIM_MS), label = "angle")
    val warning = isOutOfRange(m)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val (cx, cy, radius) = radarGeometry(size, paddingPx)
        val p = polarToScreen(cx, cy, animDist, animAngle, radius)
        drawCircle(
            color = if (warning) AccentError else AccentRadar,
            radius = pointRadiusPx,
            center = Offset(p.x, p.y),
        )
    }
}

/** 반원 배치 기준값 (중심 x, 중심 y, 반지름). */
private data class RadarGeometry(val cx: Float, val cy: Float, val radius: Float)

/**
 * 반원이 캔버스 폭/높이 중 좁은 쪽에 맞춰지고, 남는 세로 여백은 위아래로 균등 분배된다.
 * (중심을 바닥에 고정하면 세로로 긴 영역에서 위쪽이 통째로 비어 보인다.)
 */
private fun radarGeometry(size: Size, paddingPx: Float): RadarGeometry {
    val radius = (min(size.width / 2f, size.height) - paddingPx).coerceAtLeast(1f)
    val cx = size.width / 2f
    val cy = ((size.height + radius) / 2f).coerceAtMost(size.height - paddingPx)
    return RadarGeometry(cx, cy, radius)
}

/** 링 4등분 + 각도 가이드선. */
private fun DrawScope.drawGrid(cx: Float, cy: Float, radius: Float) {
    for (i in 1..RING_COUNT) {
        drawCircle(
            color = GridLine,
            radius = radius * i / RING_COUNT,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
    for (deg in ANGLE_GUIDES_DEG) {
        val end = polarToScreen(cx, cy, RADAR_MAX_DIST_CM, deg, radius)
        drawLine(
            color = GridLine,
            start = Offset(cx, cy),
            end = Offset(end.x, end.y),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

/** 트레일 점 1개 (알파 감쇠 적용, 애니메이션 없음). */
private fun DrawScope.drawMeasurement(
    m: Measurement,
    cx: Float,
    cy: Float,
    radius: Float,
    pointRadiusPx: Float,
    alpha: Float,
) {
    val p = polarToScreen(cx, cy, (m.distCm ?: 0).toFloat(), (m.angleDeg ?: 0).toFloat(), radius)
    val color = if (isOutOfRange(m)) AccentError else AccentRadar
    drawCircle(color = color.copy(alpha = alpha), radius = pointRadiusPx, center = Offset(p.x, p.y))
}
