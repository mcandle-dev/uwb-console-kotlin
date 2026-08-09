package com.mcandle.uwbconsole.device.uci

// 원본: _reference/uci/transport.py + addin_transport_uart.py — pyserial ReaderThread 를
// 코루틴 수신 루프로 대체 (007 T203). 여기서는 UsbSerialPort 를 직접 참조하지 않도록
// 바이트 입출력만 추상화해 JVM 테스트에서 fake 로 갈아끼울 수 있게 한다.

/** 바이트 단위 양방향 채널 — 실물은 UsbSerialPort, 테스트는 fake. */
interface UciByteChannel {
    /** 최대 [buf].size 바이트를 읽고 읽은 길이를 반환한다. 타임아웃이면 0. */
    fun read(buf: ByteArray, timeoutMs: Int): Int

    /** 전량 전송. 실패 시 예외를 던진다 (상위에서 로그 처리 — P8). */
    fun write(data: ByteArray, timeoutMs: Int)

    fun close()
}

/** 수신 루프 파라미터 — 원본 pyserial 기본값 대응. */
const val UCI_READ_TIMEOUT_MS = 200
const val UCI_READ_BUF_BYTES = 1024
const val UCI_WRITE_TIMEOUT_MS = 500
