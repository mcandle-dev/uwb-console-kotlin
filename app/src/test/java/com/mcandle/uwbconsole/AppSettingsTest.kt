package com.mcandle.uwbconsole

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 006 T103 — 시뮬/실물 4조합의 의미와 라벨 (SettingsStore 는 SharedPreferences 의존이라 실기기 확인)

class AppSettingsTest {

    @Test
    @DisplayName("둘 다 시뮬일 때만 전체 시뮬이다")
    fun fullSimulationOnlyWhenBothSimulated() {
        AppSettings(simulateUwb = true, simulateBle = true).isFullSimulation shouldBe true
        AppSettings(simulateUwb = true, simulateBle = false).isFullSimulation shouldBe false
        AppSettings(simulateUwb = false, simulateBle = true).isFullSimulation shouldBe false
        AppSettings(simulateUwb = false, simulateBle = false).isFullSimulation shouldBe false
    }

    @Test
    @DisplayName("4조합 라벨 — 혼합 모드는 어느 쪽이 시뮬인지 드러난다")
    fun labelsDescribeCombination() {
        AppSettings(simulateUwb = true, simulateBle = true).label shouldBe "SIM"
        AppSettings(simulateUwb = true, simulateBle = false).label shouldBe "SIM UWB / 실물 OOB"
        AppSettings(simulateUwb = false, simulateBle = true).label shouldBe "실물 UWB / SIM OOB"
        AppSettings(simulateUwb = false, simulateBle = false).label shouldBe "REAL"
    }

    @Test
    @DisplayName("전송 방식 기본값은 UCI — DWM3001CDK 기본 펌웨어가 UCI 이기 때문 (007)")
    fun defaultTransportIsUci() {
        AppSettings(simulateUwb = false, simulateBle = false).uwbTransport shouldBe UwbTransport.UCI
    }

    @Test
    @DisplayName("전송 방식은 조합 비교에 포함된다 (설정 변경으로 인식돼야 재생성이 일어난다)")
    fun transportIsPartOfEquality() {
        val uci = AppSettings(simulateUwb = false, simulateBle = false, uwbTransport = UwbTransport.UCI)
        val text = AppSettings(simulateUwb = false, simulateBle = false, uwbTransport = UwbTransport.TEXT_CLI)
        (uci == text) shouldBe false
    }

    @Test
    @DisplayName("BLE 모드 기본값은 SCANNER — 검증된 v1 경로가 회귀 기준 (008, 사양서 v0.3 §2)")
    fun defaultBleModeIsScanner() {
        AppSettings(simulateUwb = false, simulateBle = false).bleMode shouldBe BleMode.SCANNER
    }

    @Test
    @DisplayName("BLE 모드는 조합 비교에 포함된다 — 모드 변경 저장 시 채널이 재생성돼야 한다 (008)")
    fun bleModeIsPartOfEquality() {
        val scanner = AppSettings(simulateUwb = true, simulateBle = true, bleMode = BleMode.SCANNER)
        val beacon = AppSettings(simulateUwb = true, simulateBle = true, bleMode = BleMode.BEACON)
        (scanner == beacon) shouldBe false
    }

    @Test
    @DisplayName("모드 4 (GATT_SERVER) 는 4번째 선택지다 — 이름 영속화가 왕복된다 (009, 사양서 v0.5 §2)")
    fun gattServerModeRoundTripsByName() {
        // SettingsStore 는 enum name 문자열로 저장한다 — name 왕복이 영속화 안전성의 근거
        BleMode.entries.size shouldBe 4
        BleMode.valueOf(BleMode.GATT_SERVER.name) shouldBe BleMode.GATT_SERVER
        val gatt = AppSettings(simulateUwb = true, simulateBle = true, bleMode = BleMode.GATT_SERVER)
        (gatt == AppSettings(simulateUwb = true, simulateBle = true)) shouldBe false
    }
}
