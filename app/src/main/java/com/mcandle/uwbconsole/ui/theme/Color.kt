package com.mcandle.uwbconsole.ui.theme

import androidx.compose.ui.graphics.Color

// design.md §1 테마 토큰 — 다크 고정, 상태 색 의미 고정(녹=정상/황=열화/적=단절/청=진행중)

val BgPrimary = Color(0xFF0E1116) // 앱 배경
val BgSurface = Color(0xFF161B22) // 패널·카드
val BgCanvas = Color(0xFF0A0D12) // 레이더 캔버스 배경
val AccentRadar = Color(0xFF2EE6A8) // 측정점, 스윕, 활성 상태
val AccentWarn = Color(0xFFF0B429) // 신호 약함, 재연결 중
val AccentError = Color(0xFFF4553F) // 파싱 실패율 경고, 연결 끊김
val AccentInfo = Color(0xFF3FA7FF) // 세션 타임라인 "진행중" 단계 전용 (2026-08-08 추가)
val TextPrimary = Color(0xFFE6EDF3) // 본문
val TextDim = Color(0xFF8B949E) // 보조·단위
val GridLine = Color(0xFF263040) // 레이더 그리드/링
