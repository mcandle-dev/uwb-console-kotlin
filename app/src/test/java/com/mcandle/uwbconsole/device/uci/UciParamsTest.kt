package com.mcandle.uwbconsole.device.uci

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 007 T106 — 주소 변환 + APP_CONFIG 바이트 스냅샷.
// 이 테스트가 "세션은 붙는데 측정 0건" 무증상 실패를 막는 1차 방어선이다 (P10-c).

class UciParamsTest {

    // --- 주소 변환 (T104) ---

    @Test
    @DisplayName("'5F:DD' → 0xDD5F → 와이어 LE 는 5F DD (양쪽 화면 문자열이 같으면 바이트도 같다)")
    fun destMacConversionKeepsDisplayOrderOnWire() {
        val uci = destMacToUci("5F:DD")
        uci shouldBe 0xDD5FL
        uci.toLeBytes(2).toList() shouldContainExactly listOf(0x5F.toByte(), 0xDD.toByte())
    }

    @Test
    @DisplayName("소문자·공백 입력도 같은 값으로 변환된다")
    fun destMacAcceptsLowercaseAndSpaces() {
        destMacToUci(" 5f:dd ") shouldBe 0xDD5FL
    }

    @Test
    @DisplayName("00:00 placeholder 도 유효한 형식이다")
    fun placeholderMacIsValid() {
        destMacToUci(UciParams.DEFAULT_DEST_MAC) shouldBe 0L
    }

    @Test
    @DisplayName("형식이 틀리면 예외 (한 옥텟·구분자 없음·hex 아님)")
    fun invalidMacThrows() {
        shouldThrow<IllegalArgumentException> { destMacToUci("5F") }
        shouldThrow<IllegalArgumentException> { destMacToUci("5FDD") }
        shouldThrow<IllegalArgumentException> { destMacToUci("ZZ:DD") }
        shouldThrow<IllegalArgumentException> { destMacToUci("") }
    }

    @Test
    @DisplayName("빈 목록·중복·상한 초과는 예외")
    fun parseDestMacsValidates() {
        parseDestMacs("5F:DD") shouldContainExactly listOf(0xDD5FL)
        parseDestMacs("5F:DD, 01:02") shouldContainExactly listOf(0xDD5FL, 0x0201L)
        shouldThrow<IllegalArgumentException> { parseDestMacs("  ") }
        shouldThrow<IllegalArgumentException> { parseDestMacs("5F:DD,5F:DD") }
        shouldThrow<IllegalArgumentException> { parseDestMacs("01:01,02:02,03:03,04:04,05:05,06:06") }
    }

    @Test
    @DisplayName("표시용 목록은 소문자 xx:xx (RANGE_DATA target_id 표기와 동일)")
    fun splitDestMacsLowercases() {
        splitDestMacs("5F:DD, 01:02") shouldContainExactly listOf("5f:dd", "01:02")
    }

    // --- APP_CONFIG TLV (T105) ---

    @Test
    @DisplayName("TLV 는 개수(1B) + [tag|length|value LE] 이고 길이는 파라미터마다 다르다")
    fun tlvEncodingUsesPerParameterLength() {
        val encoded = encodeAppConfigs(
            listOf(
                AppConfig(AppConfigId.DEVICE_TYPE, 1), // 1B
                AppConfig(AppConfigId.VENDOR_ID, UciParams.VENDOR_ID), // 2B
                AppConfig(AppConfigId.RANGING_INTERVAL, UciParams.RANGING_DURATION_MS), // 4B
                AppConfig(AppConfigId.STATIC_STS_IV, UciParams.STATIC_STS_IV, null), // 6B
                AppConfig(AppConfigId.UWB_INITIATION_TIME, UciParams.UWB_INITIATION_TIME, null), // 8B
            ),
        )
        encoded.toHex() shouldBe (
            "05" + // 파라미터 개수
                "00 01 01" + // DeviceType = 1
                "27 02 08 07" + // VendorId 0x0708 → 와이어 08 07
                "09 04 78 00 00 00" + // RangingInterval 120ms
                "28 06 01 02 03 04 05 06" + // StaticStsIv → 와이어 01..06
                "2b 08 00 00 00 00 00 00 00 00" // UwbInitiationTime 0
            ).replace(" ", "")
    }

    @Test
    @DisplayName("DST_MAC_ADDRESS 는 리스트 — length = 개수 × 2, 원소별 LE")
    fun dstMacIsEncodedAsList() {
        val encoded = encodeAppConfigs(
            listOf(AppConfig.ofList(AppConfigId.DST_MAC_ADDRESS, listOf(0xDD5FL, 0x0201L))),
        )
        encoded.toHex() shouldBe "01" + "07" + "04" + "5fdd" + "0102"
    }

    @Test
    @DisplayName("SET_APP_CONFIG 페이로드는 session id(4B LE) 로 시작한다")
    fun setAppConfigPayloadStartsWithSessionId() {
        val payload = buildSetAppConfigPayload(
            UciParams.SESSION_ID,
            listOf(AppConfig(AppConfigId.DEVICE_TYPE, 1)),
        )
        payload.copyOfRange(0, 4).toHex() shouldBe "2a000000" // 42 LE
        payload.copyOfRange(4, payload.size).toHex() shouldBe "01" + "0001" + "01"
    }

    @Test
    @DisplayName("unicast 파라미터 목록 전체 스냅샷 — 순서·값·길이가 원본과 일치")
    fun unicastAppConfigSnapshot() {
        val configs = buildAppConfigs(listOf(destMacToUci("5F:DD")))
        configs.size shouldBe 26
        // 순서 (원본 build_app_configs 와 동일)
        configs.map { it.id } shouldContainExactly listOf(
            AppConfigId.DEVICE_TYPE,
            AppConfigId.DEVICE_ROLE,
            AppConfigId.MULTI_NODE_MODE,
            AppConfigId.RANGING_ROUND_USAGE,
            AppConfigId.DEVICE_MAC_ADDRESS,
            AppConfigId.CHANNEL_NUMBER,
            AppConfigId.SCHEDULE_MODE,
            AppConfigId.STS_CONFIG,
            AppConfigId.RFRAME_CONFIG,
            AppConfigId.RESULT_REPORT_CONFIG,
            AppConfigId.VENDOR_ID,
            AppConfigId.STATIC_STS_IV,
            AppConfigId.AOA_RESULT_REQ,
            AppConfigId.UWB_INITIATION_TIME,
            AppConfigId.PREAMBLE_CODE_INDEX,
            AppConfigId.SFD_ID,
            AppConfigId.SLOT_DURATION,
            AppConfigId.RANGING_INTERVAL,
            AppConfigId.SLOTS_PER_RR,
            AppConfigId.MAX_NUMBER_OF_MEASUREMENTS,
            AppConfigId.HOPPING_MODE,
            AppConfigId.RSSI_REPORTING,
            AppConfigId.BLOCK_STRIDE_LENGTH,
            AppConfigId.NUMBER_OF_CONTROLEES,
            AppConfigId.DST_MAC_ADDRESS,
            AppConfigId.STS_LENGTH,
        )
        // 전체 바이트 스냅샷 — 값 하나라도 바뀌면 여기서 잡힌다
        encodeAppConfigs(configs).toHex() shouldBe (
            "1a" + // 26개
                "000101" + // DeviceType=1 (controller)
                "110101" + // DeviceRole=1 (initiator)
                "030100" + // MultiNodeMode=0 (unicast)
                "010102" + // RangingRoundUsage=2 (DS-TWR deferred)
                "0602 0000" + // DeviceMacAddress=0x0000
                "040109" + // ChannelNumber=9
                "220101" + // ScheduleMode=1
                "020100" + // StsConfig=0 (static)
                "120103" + // RframeConfig=3 (SP3)
                "2e010b" + // ResultReportConfig=0x0B
                "2702 0807" + // VendorId 0x0708 → 08 07
                "2806 010203040506" + // StaticStsIv → 01..06
                "0d0101" + // AoaResultReq=1
                "2b08 0000000000000000" + // UwbInitiationTime=0
                "140109" + // PreambleCodeIndex=9
                "150102" + // SfdId=2
                "0802 6009" + // SlotDuration=2400 RSTU
                "0904 78000000" + // RangingInterval=120ms
                "1b0106" + // SlotsPerRr=6
                "320100" + // MaxNumberOfMeasurements=0
                "2c0101" + // HoppingMode=1
                "130101" + // RssiReporting=1
                "2d0100" + // BlockStrideLength=0
                "050101" + // NumberOfControlees=1
                "0702 5fdd" + // DstMacAddress = 5F DD
                "350101" // StsLength=1
            ).replace(" ", "")
    }

    @Test
    @DisplayName("정의되지 않은 파라미터 길이는 즉시 실패한다 (조용한 오인코딩 금지)")
    fun unknownParameterLengthFailsFast() {
        shouldThrow<IllegalStateException> { encodeAppConfigs(listOf(AppConfig(0x7F, 1))) }
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
