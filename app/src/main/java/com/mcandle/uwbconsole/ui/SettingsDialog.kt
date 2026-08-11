package com.mcandle.uwbconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mcandle.uwbconsole.AppSettings
import com.mcandle.uwbconsole.BleMode
import com.mcandle.uwbconsole.UwbTransport
import com.mcandle.uwbconsole.ui.theme.AccentRadar
import com.mcandle.uwbconsole.ui.theme.AccentWarn
import com.mcandle.uwbconsole.ui.theme.BgPrimary
import com.mcandle.uwbconsole.ui.theme.BgSurface
import com.mcandle.uwbconsole.ui.theme.TextDim
import com.mcandle.uwbconsole.ui.theme.TextPrimary

// 설정 화면 — UWB(레이더)와 BLE(OOB)의 시뮬/실물을 따로 고른다 (AppSettings 참고).
// 저장을 누른 시점에만 적용되고, 적용 시 연결은 해제 후 새 조합으로 다시 만들어진다.

/** 시뮬/실물 설정 다이얼로그. [onSave] 는 사용자가 저장을 눌렀을 때만 호출된다. */
@Composable
fun SettingsDialog(
    current: AppSettings,
    onSave: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var simUwb by remember(current) { mutableStateOf(current.simulateUwb) }
    var simBle by remember(current) { mutableStateOf(current.simulateBle) }
    var transport by remember(current) { mutableStateOf(current.uwbTransport) }
    var bleMode by remember(current) { mutableStateOf(current.bleMode) }
    val edited = AppSettings(
        simulateUwb = simUwb,
        simulateBle = simBle,
        uwbTransport = transport,
        bleMode = bleMode,
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(BgSurface)
                .padding(20.dp),
        ) {
            Text("설정", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(
                "시뮬레이터와 실물 장비를 계층별로 선택합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )

            SettingToggle(
                title = "UWB (레이더)",
                simDesc = "SimulatorDevice — DWM3001CDK 없이 측정 생성",
                realDesc = "USB-OTG 시리얼로 DWM3001CDK 연결",
                simulate = simUwb,
                onChange = { simUwb = it },
            )
            // 실물 UWB 일 때만 의미가 있다 — 시뮬은 전송 방식과 무관
            if (!simUwb) {
                TransportChoice(selected = transport, onChange = { transport = it })
            }
            SettingToggle(
                title = "BLE (OOB)",
                simDesc = "SimulatorBleOobChannel — 폰 없이 OOB 흐름 재현",
                realDesc = "실물 폰(Controlee)과 OOB 정보 교환",
                simulate = simBle,
                onChange = { simBle = it },
            )
            // 시뮬/실물과 직교 — 시뮬에서도 3모드 각각 재현한다 (008 D5)
            BleModeChoice(selected = bleMode, onChange = { bleMode = it })

            ModeSummary(edited)

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("취소", color = TextDim) }
                TextButton(
                    onClick = {
                        onSave(edited)
                        onDismiss()
                    },
                ) { Text("저장", color = AccentRadar) }
            }
        }
    }
}

/** 계층 1개의 SIM/실물 토글 — 켜짐 = 시뮬레이터. */
@Composable
private fun SettingToggle(
    title: String,
    simDesc: String,
    realDesc: String,
    simulate: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                Text(
                    if (simulate) "  SIM" else "  실물",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (simulate) AccentWarn else AccentRadar,
                )
            }
            Text(
                if (simulate) simDesc else realDesc,
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
            )
        }
        Switch(
            checked = simulate,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgPrimary,
                checkedTrackColor = AccentWarn,
                uncheckedThumbColor = TextDim,
            ),
        )
    }
}

/**
 * 실물 보드와 말하는 방식 선택 (007 T505).
 *
 * DWM3001CDK 의 기본 펌웨어(DW3_QM33 SDK)는 UCI 다 — 텍스트 CLI 는 다른 펌웨어용 경로다.
 */
@Composable
private fun TransportChoice(selected: UwbTransport, onChange: (UwbTransport) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp)) {
        Text("보드 통신 방식", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
        UwbTransport.entries.forEach { option ->
            val (label, desc) = when (option) {
                UwbTransport.UCI -> "UCI (기본)" to "세션을 직접 수립 — DWM3001CDK 기본 펌웨어"
                UwbTransport.TEXT_CLI -> "텍스트 CLI" to "START/STOP 명령 + DIST: 라인을 내보내는 펌웨어용"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(option) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (option == selected) "●" else "○",
                    color = if (option == selected) AccentRadar else TextDim,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Column {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = TextDim)
                }
            }
        }
    }
}

/**
 * BLE OOB 교환 모드 선택 (008 T301) — 폰 앱의 모드와 짝이어야 동작한다 (사양서 v0.3 §2).
 *
 * ADVERTISE 는 사양서 §2-1 확정 대기(T202) — 확정 전까지 선택 불가로 노출만 한다.
 */
@Composable
private fun BleModeChoice(selected: BleMode, onChange: (BleMode) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp)) {
        Text("OOB 교환 방식", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
        BleMode.entries.forEach { option ->
            val enabled = option != BleMode.ADVERTISE
            val (label, desc) = when (option) {
                BleMode.SCANNER -> "스캐너 (기본)" to "폰과 GATT 연결해 OOB 정보 수신 — 폰 앱은 '광고(GATT)' 모드"
                BleMode.BEACON -> "비컨 관찰" to "폰 광고를 수신만 (연결 없음) — 폰 앱은 '비컨' 모드"
                BleMode.ADVERTISE -> "광고 송출" to "콘솔이 보드 정보를 광고 — 준비 중 (사양 확정 대기)"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { onChange(option) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (option == selected) "●" else "○",
                    color = if (option == selected) AccentRadar else TextDim,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Column {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled) TextPrimary else TextDim,
                    )
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = TextDim)
                }
            }
        }
    }
}

/** 조합 요약 — 전체 시뮬 / 혼합 / 전체 실물. */
@Composable
private fun ModeSummary(settings: AppSettings) {
    val (text, color) = when {
        settings.isFullSimulation -> "전체 시뮬레이션 — 장비 없이 동작 확인" to AccentWarn
        settings.simulateUwb -> "혼합 — UWB 는 시뮬, OOB 는 실물 폰과 통신" to AccentWarn
        settings.simulateBle -> "혼합 — UWB 는 실물 보드, OOB 는 시뮬" to AccentWarn
        else -> "전체 실물 — USB 보드 + 실물 폰" to AccentRadar
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(BgPrimary)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}
