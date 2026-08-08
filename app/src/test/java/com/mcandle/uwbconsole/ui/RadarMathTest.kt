package com.mcandle.uwbconsole.ui

import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// 003 T201/T501 — 폴라뷰 좌표 스냅샷 3점 (acceptance-map #6)
// 기준: cx=cy=0, radiusPx=300, maxDist=300cm → r_px = dist(cm) 와 동일 스케일

private const val EPS = 0.01f

class RadarMathTest {

    /** 스냅샷 1: 0°/100cm — 정면(12시) 위쪽으로 100px. */
    @Test
    fun snapshot_front_100cm() {
        val p = polarToScreen(cx = 0f, cy = 0f, distCm = 100f, angleDeg = 0f, radiusPx = 300f)
        p.x shouldBe (0f plusOrMinus EPS)
        p.y shouldBe (-100f plusOrMinus EPS)
    }

    /** 스냅샷 2: +45°/200cm — 우상단 대각선, x=y 크기 동일 (200/√2). */
    @Test
    fun snapshot_right45_200cm() {
        val p = polarToScreen(cx = 0f, cy = 0f, distCm = 200f, angleDeg = 45f, radiusPx = 300f)
        p.x shouldBe (141.42f plusOrMinus EPS)
        p.y shouldBe (-141.42f plusOrMinus EPS)
    }

    /** 스냅샷 3: −45°/50cm — 좌상단 대각선 (좌측 음수 규약). */
    @Test
    fun snapshot_left45_50cm() {
        val p = polarToScreen(cx = 0f, cy = 0f, distCm = 50f, angleDeg = -45f, radiusPx = 300f)
        p.x shouldBe (-35.36f plusOrMinus EPS)
        p.y shouldBe (-35.36f plusOrMinus EPS)
    }

    /** 중심 오프셋(cx, cy)이 그대로 평행이동으로 반영된다. */
    @Test
    fun center_offset_translates() {
        val p = polarToScreen(cx = 500f, cy = 400f, distCm = 100f, angleDeg = 0f, radiusPx = 300f)
        p.x shouldBe (500f plusOrMinus EPS)
        p.y shouldBe (300f plusOrMinus EPS)
    }

    /** 범위 초과 거리는 캔버스 가장자리에 클램프된다 (그려는 주되 밖으로 안 나감). */
    @Test
    fun over_max_distance_clamps_to_edge() {
        val p = polarToScreen(cx = 0f, cy = 0f, distCm = 9999f, angleDeg = 0f, radiusPx = 300f)
        p.y shouldBe (-300f plusOrMinus EPS)
    }
}
