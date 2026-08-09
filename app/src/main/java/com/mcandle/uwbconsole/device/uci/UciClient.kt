package com.mcandle.uwbconsole.device.uci

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

// 원본: _reference/uci/core.py 의 Client (명령-응답 매칭 + NTF 디스패치) (007 T301/T302)
// 원본은 명령마다 스레드 블로킹 + _cmd_lock 이었다 → Mutex + CompletableDeferred 로 승계.

/** 명령 응답 대기 상한 — 실기기 확인 후 조정 대상 (spec 007 미해결 항목). */
const val UCI_RESPONSE_TIMEOUT_MS = 2_000L

/** 명령 전송/응답 대기 실패. 호출부는 이걸 잡아 ERR 이벤트로 올린다 (앱은 죽지 않는다 — P8). */
class UciComException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * UCI 명령을 보내고 응답을 받는 클라이언트. NTF 는 [onNotification] 으로 흘린다.
 *
 * - 명령은 [Mutex] 로 직렬화한다 (원본 `_cmd_lock` — UCI 는 한 번에 하나).
 * - 수신 루프는 전용 스코프에서 돌며 **콜백 호출만** 한다 (P2).
 */
class UciClient(
    private val channel: UciByteChannel,
    private val onNotification: (UciMessage) -> Unit,
    private val onLog: (String) -> Unit,
    private val responseTimeoutMs: Long = UCI_RESPONSE_TIMEOUT_MS,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val assembler = UciPacketAssembler()
    private val commandMutex = Mutex()

    @Volatile
    private var pendingResponse: CompletableDeferred<UciMessage>? = null

    @Volatile
    private var running = false

    private var readerJob: Job? = null

    fun start() {
        if (running) return
        running = true
        readerJob = scope.launch { readLoop() }
    }

    /** 수신 루프를 멈추고 채널을 닫는다 — stop flag → cancel/join → close (P7). */
    suspend fun close() {
        running = false
        readerJob?.cancelAndJoin()
        readerJob = null
        assembler.reset()
        pendingResponse?.cancel()
        pendingResponse = null
        runCatching { channel.close() }
    }

    fun isRunning(): Boolean = running

    /**
     * 명령을 보내고 대응하는 응답 페이로드를 돌려준다.
     *
     * 같은 (GID, OID) 응답만 받아들이며, 시간 초과·전송 실패는 [UciComException] 이다.
     */
    suspend fun command(gid: Gid, oid: Int, payload: ByteArray): ByteArray = commandMutex.withLock {
        if (!running) throw UciComException("트랜스포트가 닫혀 있음")
        val deferred = CompletableDeferred<UciMessage>()
        pendingResponse = deferred
        try {
            encodeCommand(gid, oid, payload).forEach { packet ->
                try {
                    channel.write(packet, UCI_WRITE_TIMEOUT_MS)
                } catch (e: Exception) {
                    throw UciComException("명령 전송 실패 (gid=${gid.name} oid=0x%02X)".format(oid), e)
                }
            }
            val response = try {
                withTimeout(responseTimeoutMs) { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                throw UciComException(
                    "응답 시간 초과 ${responseTimeoutMs}ms (gid=${gid.name} oid=0x%02X)".format(oid),
                    e,
                )
            }
            if (response.gid != gid || response.oid != oid) {
                throw UciComException(
                    "응답 불일치: 기대 ${gid.name}/0x%02X, 수신 ${response.gid.name}/0x%02X"
                        .format(oid, response.oid),
                )
            }
            response.payload
        } finally {
            pendingResponse = null
        }
    }

    private suspend fun readLoop() {
        val buf = ByteArray(UCI_READ_BUF_BYTES)
        while (running && scope.isActive) {
            val n = try {
                channel.read(buf, UCI_READ_TIMEOUT_MS)
            } catch (e: Exception) {
                onLog("$UCI_LOG_PREFIX 수신 오류 (케이블 분리?): ${e.message}")
                running = false
                return
            }
            if (n <= 0) continue // 타임아웃 — 종료 플래그만 확인하고 계속
            assembler.feed(buf, n).forEach(::dispatch)
        }
    }

    private fun dispatch(message: UciMessage) {
        when (message.messageType) {
            MessageType.RESPONSE -> {
                val waiting = pendingResponse
                if (waiting == null || !waiting.complete(message)) {
                    onLog("$UCI_LOG_PREFIX 대기 없는 응답 무시: ${message.gid.name}/0x%02X".format(message.oid))
                }
            }
            MessageType.NOTIFICATION -> onNotification(message)
            else -> onLog(
                "$UCI_LOG_PREFIX 처리하지 않는 패킷 mt=${message.messageType.name} " +
                    "gid=${message.gid.name} oid=0x%02X: ${message.payloadHex()}".format(message.oid),
            )
        }
    }
}
