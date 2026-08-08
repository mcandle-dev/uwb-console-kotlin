package com.mcandle.uwbconsole.device

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// Android USB-OTG 런타임 권한 (spec 002 신규 항목 — Python 원본에 대응 없음, T304)

private const val ACTION_USB_PERMISSION = "com.mcandle.uwbconsole.USB_PERMISSION"

/**
 * UsbSerialDevice.connect() 전에 USB 권한을 확보하는 헬퍼 (UI 계층이 아닌 device 계층 소관 — P1).
 *
 * 사용: `val granted = UsbPermission.request(context, device)` — 사용자의 허용/거부 다이얼로그
 * 응답까지 suspend 한다. 이미 권한이 있으면 즉시 true.
 */
object UsbPermission {

    fun hasPermission(usbManager: UsbManager, device: UsbDevice): Boolean =
        usbManager.hasPermission(device)

    suspend fun request(context: Context, device: UsbDevice): Boolean {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        if (usbManager.hasPermission(device)) return true

        return suspendCancellableCoroutine { cont ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.action != ACTION_USB_PERMISSION) return
                    ctx.unregisterReceiver(this)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (cont.isActive) cont.resume(granted)
                }
            }
            val filter = IntentFilter(ACTION_USB_PERMISSION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE, // 시스템이 EXTRA_PERMISSION_GRANTED 를 채워야 함
            )
            usbManager.requestPermission(device, pendingIntent)
            cont.invokeOnCancellation {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }
}
