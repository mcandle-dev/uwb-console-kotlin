package com.mcandle.uwbconsole.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// 005 T102 — 원본 "포트 복귀 시 2초 주기 자동 재연결" 승계.
// Android 는 폴링 대신 ATTACHED/DETACHED 브로드캐스트로 즉시 감지 (spec 005 개선 항목),
// 2초 주기 원칙은 재연결 "시도" 간격으로 유지한다.

const val RECONNECT_INTERVAL_MS = 2_000L
private const val RECONNECT_MAX_ATTEMPTS = 30 // 1분 상한 — 무한 루프 방지

/**
 * USB 케이블 분리/복귀를 감지해 자동 재연결을 시도한다.
 *
 * device 계층 전용 (P1 — UI 는 이 클래스를 모름). start()/stop() 은 Activity 수명주기에 맞춘다.
 * 분리 시 disconnect 로 좀비 코루틴을 정리하고(P7), 복귀 시 2초 간격으로 connect 를 재시도한다.
 */
class UsbAutoReconnector(
    private val context: Context,
    private val device: RadarDevice,
    private val scope: CoroutineScope,
    private val portProvider: () -> String?, // 재연결 대상 포트 (null 이면 시도 안 함)
    // 재부착 기기는 권한이 초기화될 수 있다 — connect 전에 확보 (기본값은 테스트용 no-op)
    private val ensurePermission: suspend (String) -> Boolean = { true },
) {
    private var receiver: BroadcastReceiver? = null
    private var reconnectJob: Job? = null

    fun start() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> onDetached()
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> onAttached()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        }
        context.registerReceiver(r, filter)
        receiver = r
    }

    fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun onDetached() {
        reconnectJob?.cancel()
        scope.launch { device.disconnect() } // 읽기 루프가 이미 오류로 끝났어도 안전한 no-op
    }

    private fun onAttached() {
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            repeat(RECONNECT_MAX_ATTEMPTS) {
                val port = portProvider() ?: return@launch
                if (device.isConnected()) return@launch
                if (ensurePermission(port)) device.connect(port)
                delay(RECONNECT_INTERVAL_MS)
            }
        }
    }
}
