package com.mcandle.uwbconsole.device

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.Date
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

// 005 T201 — radar_log_YYYYMMDD_HHMMSS.txt 저장 규칙 (원본 명명 규칙 승계)

class LogFileWriterTest {

    private val fixedDate = Date(1_754_000_000_000L) // 고정 시각 (파일명 결정성)

    @Test
    fun saves_lines_with_timestamped_name(@TempDir dir: File) {
        val writer = LogFileWriter(baseDir = File(dir, "logs"), now = { fixedDate })
        val file = writer.save(listOf("DIST:85,ANGLE:-12", "STATE:RANGING")).shouldNotBeNull()

        file.name.matches(Regex("radar_log_\\d{8}_\\d{6}\\.txt")) shouldBe true
        file.readText() shouldBe "DIST:85,ANGLE:-12\nSTATE:RANGING\n"
    }

    @Test
    fun creates_missing_directories(@TempDir dir: File) {
        val nested = File(dir, "a/b/logs")
        val file = LogFileWriter(nested, now = { fixedDate }).save(listOf("x")).shouldNotBeNull()
        file.parentFile shouldBe nested
    }

    @Test
    fun failure_returns_null_instead_of_throwing(@TempDir dir: File) {
        // baseDir 자리에 파일을 만들어 mkdirs/쓰기를 실패시킨다 (P8 — 예외 금지)
        val blocked = File(dir, "blocked")
        blocked.writeText("not a dir")
        LogFileWriter(blocked, now = { fixedDate }).save(listOf("x")).shouldBeNull()
    }
}
