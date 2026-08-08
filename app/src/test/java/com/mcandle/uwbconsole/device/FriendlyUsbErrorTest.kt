package com.mcandle.uwbconsole.device

import io.kotest.matchers.string.shouldContain
import java.io.IOException
import org.junit.jupiter.api.Test

// 005 T103 — 원본 _friendly_open_error() 대응 분기 (권한/점유/미발견 구분)

class FriendlyUsbErrorTest {

    @Test
    fun security_exception_maps_to_permission_message() {
        friendlyOpenError("/dev/bus/usb/001/002", SecurityException("user denied")) shouldContain "권한"
    }

    @Test
    fun busy_port_maps_to_in_use_message() {
        friendlyOpenError("PORT", IOException("Port busy")) shouldContain "사용 중"
        friendlyOpenError("PORT", IOException("connection already open")) shouldContain "사용 중"
    }

    @Test
    fun missing_device_maps_to_not_found_message() {
        friendlyOpenError("PORT", IOException("device not found")) shouldContain "찾을 수 없습니다"
    }

    @Test
    fun unknown_error_keeps_original_message() {
        friendlyOpenError("PORT", IOException("weird failure")) shouldContain "weird failure"
    }
}
