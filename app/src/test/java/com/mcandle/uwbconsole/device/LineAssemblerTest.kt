package com.mcandle.uwbconsole.device

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// 002 T302 — pyserial readline() 대응 라인 재조립 (순수 JVM 테스트)

class LineAssemblerTest {

    private val asm = LineAssembler()

    /** 한 청크에 여러 완성 라인이 있으면 전부 반환한다. */
    @Test
    fun multiple_lines_in_one_chunk() {
        asm.feed("DIST:85,ANGLE:-12\nSTATE:RANGING\n".toByteArray()) shouldBe
            listOf("DIST:85,ANGLE:-12", "STATE:RANGING")
    }

    /** 라인이 청크 경계에서 잘려도 다음 feed 에서 이어 붙는다 (핵심 시나리오). */
    @Test
    fun line_split_across_chunks() {
        asm.feed("DIST:8".toByteArray()).shouldBeEmpty()
        asm.feed("5,ANGLE:-12\n".toByteArray()) shouldBe listOf("DIST:85,ANGLE:-12")
    }

    /** CRLF 종단은 빈 라인을 만들지 않는다. */
    @Test
    fun crlf_does_not_produce_empty_lines() {
        asm.feed("DIST:85\r\nDIST:86\r\n".toByteArray()) shouldBe listOf("DIST:85", "DIST:86")
    }

    /** CR 단독 종단도 라인으로 인정한다. */
    @Test
    fun cr_only_terminator() {
        asm.feed("STATE:SLEEP\r".toByteArray()) shouldBe listOf("STATE:SLEEP")
    }

    /** 개행 없는 꼬리는 보존되고, reset() 으로 버려진다. */
    @Test
    fun reset_clears_partial_tail() {
        asm.feed("DIST:12".toByteArray()).shouldBeEmpty()
        asm.reset()
        asm.feed("34\n".toByteArray()) shouldBe listOf("34") // 앞 조각이 붙지 않음
    }

    /** length 파라미터로 버퍼 재사용 read(buf) 패턴을 지원한다. */
    @Test
    fun respects_length_parameter() {
        val buf = "DIST:85\nGARBAGE".toByteArray()
        asm.feed(buf, length = 8) shouldBe listOf("DIST:85") // GARBAGE 는 read 범위 밖
    }

    /** 개행이 영영 안 오는 쓰레기 스트림도 버퍼 상한을 넘지 않는다 (P8 — 메모리 보호). */
    @Test
    fun runaway_stream_is_bounded() {
        val small = LineAssembler(maxBufferBytes = 64)
        repeat(100) { small.feed(ByteArray(50) { 'x'.code.toByte() }).shouldBeEmpty() }
        // 상한 이후 개행이 오면, 남은 꼬리만 라인으로 나온다
        val lines = small.feed("\n".toByteArray())
        lines.size shouldBe 1
        lines[0].length shouldBeLessThanOrEqual 64
    }

    /** 공백뿐인 라인은 버린다 (원본 readline 후 strip 승계). */
    @Test
    fun whitespace_only_lines_are_dropped() {
        asm.feed("   \nDIST:85\n".toByteArray()) shouldBe listOf("DIST:85")
    }
}
