package com.mcandle.uwbconsole.device.uci

/**
 * ByteArray 를 구분자 없는 소문자 hex 문자열로 바꾼다 (원본 bytes.hex() 대응).
 *
 * `[0x01, 0x0A, 0xFF]` -> `"010aff"`
 */
fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
