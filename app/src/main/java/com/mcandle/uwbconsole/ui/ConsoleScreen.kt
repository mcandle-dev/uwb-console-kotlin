package com.mcandle.uwbconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mcandle.uwbconsole.parser.Measurement
import com.mcandle.uwbconsole.ui.theme.AccentError
import com.mcandle.uwbconsole.ui.theme.AccentRadar
import com.mcandle.uwbconsole.ui.theme.AccentWarn
import com.mcandle.uwbconsole.ui.theme.BgPrimary
import com.mcandle.uwbconsole.ui.theme.BgSurface
import com.mcandle.uwbconsole.ui.theme.TextDim
import com.mcandle.uwbconsole.ui.theme.TextPrimary
import com.mcandle.uwbconsole.ui.theme.UwbConsoleTheme

// design.md §3 레이아웃 — 세로 Column: TopBar / 세션타임라인 / RadarCanvas / 측정패널 / 로그패널
// P1: 이 파일을 포함한 ui/ 는 RadarDevice 인터페이스(ViewModel 경유)에만 의존한다.

@Composable
fun ConsoleScreen(viewModel: ConsoleViewModel) {
    val state by viewModel.uiState.collectAsState()
    var showSettings by remember { mutableStateOf(false) }

    UwbConsoleTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = BgPrimary) {
            // targetSdk 36 = edge-to-edge 강제 — 상태바/제스처바 영역을 피해서 배치한다
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                ConsoleTopBar(
                    state = state,
                    onConnectToggle = {
                        if (state.connected) viewModel.disconnect() else viewModel.connect()
                    },
                    onStart = viewModel::startRanging,
                    onStop = viewModel::stopRanging,
                    onOob = viewModel::startOob,
                    onSettings = { showSettings = true },
                )
                SessionTimeline(
                    reached = state.reachedStage,
                    hasError = state.hasError,
                    errorReason = state.errorReason,
                    // 해제 상태에서는 진행 중인 세션이 없다 → 5단계 모두 회색
                    active = state.connected || state.oobConnected,
                )
                Box(modifier = Modifier.fillMaxWidth().weight(0.58f)) {
                    RadarCanvas(
                        latestByTarget = state.latestByTarget,
                        trail = state.trail,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (state.noData) {
                        NoDataOverlay(connected = state.connected)
                    }
                }
                MeasurementPanel(state = state)
                LogPanel(
                    logs = state.logs,
                    onSave = viewModel::saveLogs,
                    modifier = Modifier.weight(0.42f),
                )
            }
        }
        if (showSettings) {
            SettingsDialog(
                current = state.settings,
                onSave = viewModel::applySettings,
                onDismiss = { showSettings = false },
            )
        }
    }
}

/**
 * TopBar — 제목·상태칩·설정(윗줄) + 연결/OOB/시작/정지(아랫줄).
 *
 * 버튼이 5개라 한 줄에 넣으면 좁은 폰에서 잘린다 → 2단으로 나눈다.
 */
@Composable
private fun ConsoleTopBar(
    state: ConsoleUiState,
    onConnectToggle: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOob: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(BgSurface).padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("UWB Console", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(4.dp))
            StatusChip(state)
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            Text(
                "⚙ 설정",
                style = MaterialTheme.typography.labelMedium,
                color = TextDim,
                modifier = Modifier.clickable { onSettings() }.padding(8.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onConnectToggle) {
                Text(if (state.connected) "해제" else "연결", color = AccentRadar)
            }
            TextButton(onClick = onOob) { Text("OOB") }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onStart, enabled = state.connected) { Text("START") }
            TextButton(onClick = onStop, enabled = state.connected) { Text("STOP") }
        }
    }
}

/** 연결상태 칩: 모드 라벨(설정 기반) + 연결 여부. 미연결이면 dim. */
@Composable
private fun StatusChip(state: ConsoleUiState) {
    val settings = state.settings
    val label = if (state.connected) settings.label else "${settings.label} · 대기"
    val color = when {
        !state.connected -> TextDim
        settings.simulateUwb -> AccentWarn // 시뮬 데이터임을 항상 눈에 띄게 (design.md §5)
        else -> AccentRadar
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** 데이터 없음 5s — 캔버스 딤 + NO DATA (design.md §5). */
@Composable
private fun NoDataOverlay(connected: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize().background(BgPrimary.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (connected) "NO DATA" else "미연결 — [연결] 을 누르세요",
            style = MaterialTheme.typography.titleLarge,
            color = TextDim,
        )
    }
}

/** 측정 패널 — 대표 타겟 DIST/ANGLE 현재값(모노) + 수신율·파싱실패·최근 N 평균. */
@Composable
private fun MeasurementPanel(state: ConsoleUiState) {
    val primary: Measurement? = state.latestByTarget.values.firstOrNull()
    Column(modifier = Modifier.fillMaxWidth().background(BgSurface).padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ValueWithUnit("DIST", primary?.distCm?.toString() ?: "N/A", "cm")
            ValueWithUnit("ANGLE", primary?.angleDeg?.toString() ?: "N/A", "°")
            ValueWithUnit("TARGETS", state.latestByTarget.size.toString(), "")
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            StatText("수신율 ${"%.1f".format(state.rateHz)} Hz")
            StatText(
                "파싱실패 ${state.parseFailCount}",
                color = if (state.parseFailCount > 0) AccentError else TextDim,
            )
            StatText("최근${RECENT_AVG_WINDOW} 평균 ${state.avgDistCm ?: "-"} cm / ${state.avgAngleDeg ?: "-"}°")
        }
    }
}

@Composable
private fun ValueWithUnit(label: String, value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextDim)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            if (unit.isNotEmpty()) {
                Text(
                    " $unit",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StatText(text: String, color: androidx.compose.ui.graphics.Color = TextDim) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

/** 로그 패널 — LazyColumn 최근 200라인, 헤더 탭으로 접기 + 파일 저장 (005 T202). */
@Composable
private fun LogPanel(logs: List<String>, onSave: () -> Unit, modifier: Modifier = Modifier) {
    var collapsed by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // 새 로그가 오면 맨 아래로 따라간다
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.size - 1)
    }

    Column(modifier = if (collapsed) Modifier.fillMaxWidth() else modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgSurface)
                .clickable { collapsed = !collapsed }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("로그 (${logs.size})", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            Text(
                "저장",
                style = MaterialTheme.typography.labelMedium,
                color = AccentRadar,
                modifier = Modifier.clickable { onSave() }.padding(end = 16.dp),
            )
            Text(if (collapsed) "펼치기 ▲" else "접기 ▼", style = MaterialTheme.typography.labelMedium, color = TextDim)
        }
        if (!collapsed) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                items(logs) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (line.startsWith("[LINK]")) AccentError else TextDim,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}
