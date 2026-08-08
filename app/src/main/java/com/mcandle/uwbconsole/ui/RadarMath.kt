package com.mcandle.uwbconsole.ui

import kotlin.math.cos
import kotlin.math.sin

// design.md §4 좌표 변환 (원본 radar_view.py 공식 승계) — 순수 함수, JVM 테스트 대상 (T201)

/** 레이더 최대 표시 거리 (원본 max_dist 기본값 승계). */
const val RADAR_MAX_DIST_CM = 300f

/** 화면 좌표 한 점. */
data class RadarPoint(val x: Float, val y: Float)

/**
 * 극좌표(거리 cm, 각도 °)를 캔버스 좌표로 변환한다.
 *
 * `x = cx + r·sin(θ)`, `y = cy − r·cos(θ)` — 위쪽(12시)이 0°, 좌측 음수/우측 양수.
 * 거리는 maxDistCm 기준으로 radiusPx 에 비례 배분하고, 초과분은 가장자리에 클램프한다.
 */
fun polarToScreen(
    cx: Float,
    cy: Float,
    distCm: Float,
    angleDeg: Float,
    radiusPx: Float,
    maxDistCm: Float = RADAR_MAX_DIST_CM,
): RadarPoint {
    val rPx = (distCm / maxDistCm).coerceIn(0f, 1f) * radiusPx
    val theta = Math.toRadians(angleDeg.toDouble())
    val x = cx + rPx * sin(theta).toFloat()
    val y = cy - rPx * cos(theta).toFloat()
    return RadarPoint(x, y)
}
