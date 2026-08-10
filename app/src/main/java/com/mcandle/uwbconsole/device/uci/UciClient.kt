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

// _reference/uci/core.py Client (command/response pairing + NTF dispatch) (007 T301/T302)

/** Response wait timeout used by spec 007. */
const val UCI_RESPONSE_TIMEOUT_MS = 2_000L

/** Command/response failure. Raised out of I/O, then surfaced as ERR by caller. */
class UciComException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Sends UCI commands and dispatches notifications.
 *
 * - Commands are serialized with [Mutex].
 * - Notifications are emitted only through [onNotification].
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

    /** Stops the read loop and closes the channel in stop-flag -> cancel/join -> close order. */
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
     * Sends a command and waits for the matching response payload.
     */
    suspend fun command(gid: Gid, oid: Int, payload: ByteArray): ByteArray = commandMutex.withLock {
        if (!running) throw UciComException("UCI client is not running")
        val deferred = CompletableDeferred<UciMessage>()
        pendingResponse = deferred
        try {
            onLog(
                "$UCI_LOG_PREFIX TX ${gid.name}/0x%02X len=${payload.size} payload=${payload.toHex()}"
                    .format(oid),
            )
            encodeCommand(gid, oid, payload).forEach { packet ->
                try {
                    channel.write(packet, UCI_WRITE_TIMEOUT_MS)
                } catch (e: Exception) {
                    throw UciComException("command write failed (gid=${gid.name} oid=0x%02X)".format(oid), e)
                }
            }
            val response = try {
                withTimeout(responseTimeoutMs) { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                throw UciComException(
                    "response timeout after ${responseTimeoutMs}ms (gid=${gid.name} oid=0x%02X)".format(oid),
                    e,
                )
            }
            if (response.gid != gid || response.oid != oid) {
                throw UciComException(
                    "response mismatch expected ${gid.name}/0x%02X, got ${response.gid.name}/0x%02X"
                        .format(oid, response.oid),
                )
            }
            onLog(
                "$UCI_LOG_PREFIX RX ${gid.name}/0x%02X len=${response.payload.size} payload=${response.payload.toHex()}"
                    .format(oid),
            )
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
                onLog("$UCI_LOG_PREFIX read error: ${e.message}")
                running = false
                return
            }
            if (n <= 0) continue
            
            // Raw RX 데이터 로그 추가 (Troubleshooting용)
            val rawHex = buf.copyOfRange(0, n).joinToString("") { "%02x".format(it) }
            onLog("$UCI_LOG_PREFIX RAW RX: $rawHex")

            assembler.feed(buf, n).forEach(::dispatch)
        }
    }

    private fun dispatch(message: UciMessage) {
        when (message.messageType) {
            MessageType.RESPONSE -> {
                val waiting = pendingResponse
                if (waiting == null || !waiting.complete(message)) {
                    onLog("$UCI_LOG_PREFIX unexpected response: ${message.gid.name}/0x%02X".format(message.oid))
                }
            }
            MessageType.NOTIFICATION -> onNotification(message)
            else -> onLog(
                "$UCI_LOG_PREFIX unsupported frame mt=${message.messageType.name} " +
                    "gid=${message.gid.name} oid=0x%02X: ${message.payloadHex()}".format(message.oid),
            )
        }
    }
}
