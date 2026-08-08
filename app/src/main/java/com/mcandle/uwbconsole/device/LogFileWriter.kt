package com.mcandle.uwbconsole.device

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 005 T201 — 원본 logs/radar_log_YYYYMMDD_HHMMSS.txt 저장 규칙 승계.
// Android Scoped Storage: 앱 전용 저장소(context.filesDir/logs)만 사용 — 권한 불필요.

const val LOG_DIR_NAME = "logs"
private const val LOG_FILE_PREFIX = "radar_log_"
private const val LOG_FILE_SUFFIX = ".txt"
private const val TIMESTAMP_PATTERN = "yyyyMMdd_HHmmss"

/**
 * 로그 라인들을 타임스탬프 파일명으로 저장한다. baseDir 주입으로 JVM 테스트 가능.
 * 실패해도 예외를 던지지 않고 null 반환 — 호출자가 로그로 알린다 (P8).
 */
class LogFileWriter(
    private val baseDir: File,
    private val now: () -> Date = ::Date,
) {
    fun save(lines: List<String>): File? = try {
        baseDir.mkdirs()
        val stamp = SimpleDateFormat(TIMESTAMP_PATTERN, Locale.US).format(now())
        val file = File(baseDir, "$LOG_FILE_PREFIX$stamp$LOG_FILE_SUFFIX")
        file.writeText(lines.joinToString(separator = "\n", postfix = "\n"))
        file
    } catch (e: Exception) {
        null
    }
}
