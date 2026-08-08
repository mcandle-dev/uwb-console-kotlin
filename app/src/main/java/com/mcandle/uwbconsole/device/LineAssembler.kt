package com.mcandle.uwbconsole.device

// pyserial readline() 대응 — usb-serial-for-android 는 청크 단위 read 만 제공하므로
// 개행(\n) 기준 라인 재조립을 직접 구현한다 (spec 002, 001 비범위였던 "스트림 조립").

/** 재조립 버퍼 상한 — 개행 없는 쓰레기 스트림이 메모리를 무한히 먹지 않게 자른다 (P8). */
const val LINE_BUFFER_MAX_BYTES = 4096

/**
 * USB 청크 스트림을 개행 기준 라인으로 재조립한다.
 *
 * CR/LF 모두 수용(CRLF 는 빈 라인을 만들지 않음), 미완성 꼬리는 다음 feed 까지 보존.
 * 순수 클래스 — JVM 단위테스트로 완결 (T302).
 */
class LineAssembler(private val maxBufferBytes: Int = LINE_BUFFER_MAX_BYTES) {

    private val buffer = StringBuilder()

    /** 수신 청크를 넣고, 완성된 라인들을 (공백 트림 후 비어 있지 않은 것만) 반환한다. */
    fun feed(chunk: ByteArray, length: Int = chunk.size): List<String> {
        // 깨진 바이트는 U+FFFD 로 치환 — 파서가 invalid 로 분류하고 앱은 죽지 않는다 (P8)
        buffer.append(String(chunk, 0, length, Charsets.UTF_8))

        val lines = mutableListOf<String>()
        while (true) {
            val nl = buffer.indexOfFirst { it == '\n' || it == '\r' }
            if (nl < 0) break
            val line = buffer.substring(0, nl).trim()
            buffer.deleteRange(0, nl + 1)
            if (line.isNotEmpty()) lines.add(line)
        }

        // 개행이 영영 안 오는 스트림 보호 — 상한 초과 시 앞부분을 버린다
        if (buffer.length > maxBufferBytes) {
            buffer.deleteRange(0, buffer.length - maxBufferBytes)
        }
        return lines
    }

    /** 미완성 꼬리를 비운다 (연결 해제 시). */
    fun reset() {
        buffer.setLength(0)
    }
}
