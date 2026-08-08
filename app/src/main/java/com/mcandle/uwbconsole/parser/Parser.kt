package com.mcandle.uwbconsole.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

// 원본: _reference/parser.py — 분기 구조·오류 문구까지 1:1 이관 (순수 함수, android.* 금지 — P3)

// 정상 범위 (요구사항정의서 5.2) — 벗어나도 파싱은 성공, UI가 경고색으로 표시한다.
const val DIST_MIN_CM = 0
const val DIST_MAX_CM = 5000
const val ANGLE_MIN_DEG = -90
const val ANGLE_MAX_DEG = 90

private const val FIELD_SEP = ","
private const val KEY_VALUE_SEP = ":"

// Qorvo DWM3001CDK CLI 펌웨어(DW3_QM33 SDK)의 JSON 블록 키 — 소문자로 비교한다.
private const val JSON_PREFIX = "{"
private const val JSON_RESULTS_KEY = "results"
private const val JSON_DIST_KEY = "d_cm"
private const val JSON_ANGLE_KEY = "laoa_deg"
private const val JSON_STATUS_KEY = "status"

private val json = Json { ignoreUnknownKeys = true }

/** 수신 라인 한 줄을 측정/세션/무효 중 하나로 분류해 ParseResult 로 반환한다. 예외를 던지지 않는다 (P8). */
fun parseLine(line: String, ts: Long = System.currentTimeMillis()): ParseResult {
    val raw = line.trim()
    if (raw.isEmpty()) return invalid(raw, "empty line", ts)

    // Qorvo CLI 펌웨어는 한 블록을 JSON 오브젝트 한 줄로 출력한다 → 전용 분기
    if (raw.startsWith(JSON_PREFIX)) return parseJsonLine(raw, ts)

    val fields = splitFields(raw)
    // STATE 키가 있으면 세션 이벤트, DIST 키가 있으면 측정으로 분기 (키 순서·대소문자 무관)
    return when {
        "STATE" in fields -> parseState(fields, raw, ts)
        "DIST" in fields -> parseMeasurement(fields, raw, ts)
        else -> invalid(raw, "no known keys (DIST/STATE)", ts)
    }
}

/** 측정값이 정상 범위를 벗어났는지 판별한다 (UI 경고색 표시용). */
fun isOutOfRange(m: Measurement): Boolean {
    val dist = m.distCm
    if (dist != null && dist !in DIST_MIN_CM..DIST_MAX_CM) return true
    val angle = m.angleDeg
    if (angle != null && angle !in ANGLE_MIN_DEG..ANGLE_MAX_DEG) return true
    return false
}

/** "KEY:VALUE,KEY:VALUE" 형식을 대문자 키 맵으로 분해한다. 형식이 아닌 토큰은 버린다. */
private fun splitFields(raw: String): Map<String, String> =
    raw.split(FIELD_SEP)
        .filter { KEY_VALUE_SEP in it }
        .associate { token ->
            val (key, value) = token.split(KEY_VALUE_SEP, limit = 2)
            key.trim().uppercase() to value.trim()
        }

/** DIST(필수)/ANGLE·RSSI(선택)를 추출한다. 그 외 미지 필드(Q 등)는 무시 = 전방 호환. */
private fun parseMeasurement(fields: Map<String, String>, raw: String, ts: Long): ParseResult {
    val distRaw = fields.getValue("DIST")
    val distCm = distRaw.toIntOrNull()
        ?: return invalid(raw, "DIST is not an integer: '$distRaw'", ts)

    var angleDeg: Int? = null
    val angleRaw = fields["ANGLE"]
    if (angleRaw != null) {
        angleDeg = angleRaw.toIntOrNull()
            ?: return invalid(raw, "ANGLE is not an integer: '$angleRaw'", ts)
    }

    var rssiDbm: Double? = null
    val rssiRaw = fields["RSSI"]
    if (rssiRaw != null) {
        rssiDbm = rssiRaw.toDoubleOrNull()
            ?: return invalid(raw, "RSSI is not a number: '$rssiRaw'", ts)
    }

    val targetId = fields["TARGET"]?.takeIf { it.isNotEmpty() } ?: fields["ID"]
    val measurement = Measurement(
        distCm = distCm,
        angleDeg = angleDeg,
        raw = raw,
        ts = ts,
        targetId = targetId,
        rssiDbm = rssiDbm,
    )
    return ParseResult(ParseKind.MEASUREMENT, measurement, null, raw, null, ts)
}

/** STATE 값을 SessionState 로 매핑한다. 모르는 값은 UNKNOWN 으로 살려서 전달. */
private fun parseState(fields: Map<String, String>, raw: String, ts: Long): ParseResult {
    val value = fields.getValue("STATE").uppercase()
    val state = SessionState.entries.firstOrNull { it.name == value } ?: SessionState.UNKNOWN
    val event = DeviceEvent(state = state, reason = fields["REASON"], raw = raw, ts = ts)
    return ParseResult(ParseKind.STATE, null, event, raw, null, ts)
}

/** Qorvo CLI 펌웨어의 JSON 블록에서 첫 유효 측정(D_cm/LAoA_deg)을 추출한다. */
private fun parseJsonLine(raw: String, ts: Long): ParseResult {
    val data: JsonElement = try {
        json.parseToJsonElement(raw)
    } catch (e: Exception) {
        return invalid(raw, "JSON decode failed: ${e.message}", ts)
    }
    if (data !is JsonObject) return invalid(raw, "JSON root is not an object", ts)

    val entry = findJsonMeasurement(data)
        ?: return invalid(raw, jsonFailureReason(data), ts)

    val distElement = entry.getValue(JSON_DIST_KEY)
    val distCm = numberToInt(distElement)
        ?: return invalid(raw, "D_cm is not a number: $distElement", ts)

    var angleDeg: Int? = null
    val angleElement = entry[JSON_ANGLE_KEY]
    if (angleElement != null) {
        angleDeg = numberToInt(angleElement)
            ?: return invalid(raw, "LAoA_deg is not a number: $angleElement", ts)
    }

    val measurement = Measurement(
        distCm = distCm,
        angleDeg = angleDeg,
        raw = raw,
        ts = ts,
        targetId = null,
    )
    return ParseResult(ParseKind.MEASUREMENT, measurement, null, raw, null, ts)
}

/** results 배열(없으면 최상위)에서 D_cm 키를 가진 첫 항목을 소문자 키 맵으로 반환한다. */
private fun findJsonMeasurement(data: JsonObject): Map<String, JsonElement>? {
    val root = lowerKeys(data)
    val results = root[JSON_RESULTS_KEY] as? JsonArray
    val candidates = if (results != null) {
        results.filterIsInstance<JsonObject>().map { lowerKeys(it) }
    } else {
        listOf(root)
    }
    return candidates.firstOrNull { JSON_DIST_KEY in it }
}

/** 측정이 없는 JSON 블록의 사유를 만든다 (Rx timeout 등 Status 를 로그로 살린다). */
private fun jsonFailureReason(data: JsonObject): String {
    val root = lowerKeys(data)
    val results = root[JSON_RESULTS_KEY] as? JsonArray ?: return "no D_cm in JSON"
    val statuses = results.filterIsInstance<JsonObject>()
        .map { entry -> lowerKeys(entry)[JSON_STATUS_KEY]?.let(::scalarToString) ?: "?" }
    if (statuses.isEmpty()) return "empty JSON results"
    return "no D_cm in JSON results (Status: ${statuses.joinToString(", ")})"
}

/** JSON 오브젝트의 키를 소문자로 통일한다 (키 대소문자 무관 비교용). */
private fun lowerKeys(obj: JsonObject): Map<String, JsonElement> =
    obj.entries.associate { it.key.lowercase() to it.value }

/** JSON 숫자(정수/실수/숫자 문자열)를 반올림 정수로 변환한다. 실패하면 null. */
private fun numberToInt(element: JsonElement): Int? {
    val primitive = element as? JsonPrimitive ?: return null
    return primitive.doubleOrNull?.roundToInt()
}

/** JSON 스칼라 값을 따옴표 없는 문자열로 만든다 (오류 사유 표시용). */
private fun scalarToString(element: JsonElement): String =
    (element as? JsonPrimitive)?.content ?: element.toString()

/** 깨진 라인 — 앱을 죽이지 않고 원문과 사유를 보존한다 (NFR-5). */
private fun invalid(raw: String, error: String, ts: Long): ParseResult =
    ParseResult(ParseKind.INVALID, null, null, raw, error, ts)
