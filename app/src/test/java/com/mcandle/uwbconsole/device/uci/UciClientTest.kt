package com.mcandle.uwbconsole.device.uci

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

// 007 T304 — 명령-응답 매칭 / 타임아웃 / NTF 디스패치. 실기기 없이 fake 채널로 검증한다.
//
// 두 가지 함정을 겪고 나서 이 형태가 됐다:
//  1) 조건 대기에 상한이 없으면 전체 스위트가 통째로 멈춘다 → 모든 대기에 타임아웃을 둔다.
//  2) JUnit5 는 **값을 반환하는 @Test 를 실행하지 않는다** → `= runBlocking {}` 대신 블록 본문을 쓴다.

private const val AWAIT_TIMEOUT_MS = 3_000L

/** 보낸 명령을 기록하고, 미리 넣어둔 바이트를 돌려주는 fake 트랜스포트. */
private class FakeChannel : UciByteChannel {
    private val written = LinkedBlockingQueue<ByteArray>()
    private val inbound = LinkedBlockingQueue<ByteArray>()

    @Volatile
    var closed = false

    /** 수신 큐에 바이트를 넣는다 (여러 패킷을 한 청크로 넣을 수도 있다). */
    fun push(data: ByteArray) = inbound.put(data)

    /** 명령이 나갈 때까지 최대 [AWAIT_TIMEOUT_MS] 기다린다. 안 오면 null. */
    fun awaitWritten(): ByteArray? = written.poll(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)

    override fun read(buf: ByteArray, timeoutMs: Int): Int {
        val next = inbound.poll(timeoutMs.toLong(), TimeUnit.MILLISECONDS) ?: return 0
        next.copyInto(buf)
        return next.size
    }

    override fun write(data: ByteArray, timeoutMs: Int) {
        written.put(data)
    }

    override fun close() {
        closed = true
    }
}

class UciClientTest {

    private fun client(
        channel: FakeChannel,
        notifications: LinkedBlockingQueue<UciMessage> = LinkedBlockingQueue(),
        logs: MutableList<String>? = null,
        timeoutMs: Long = 1_000,
    ) = UciClient(
        channel = channel,
        onNotification = { notifications.put(it) },
        onLog = { line -> logs?.add(line) },
        responseTimeoutMs = timeoutMs,
        dispatcher = Dispatchers.IO,
    )

    @Test
    @DisplayName("명령을 보내고 같은 GID/OID 응답 페이로드를 돌려준다")
    fun commandReturnsMatchingResponse() {
        runBlocking {
            val channel = FakeChannel()
            val logs = mutableListOf<String>()
            val c = client(channel, logs = logs)
            c.start()
            try {
                val deferred = async(Dispatchers.IO) {
                    c.command(Gid.SESSION, OidSession.INIT, buildSessionInitPayload(42, SessionType.RANGING))
                }
                // 명령이 실제로 나간 것을 확인한 뒤 응답을 흘린다 (상한 있는 대기)
                val sent = channel.awaitWritten()
                (sent != null) shouldBe true
                sent!!.toHex() shouldBe "2100" + "00" + "05" + "2a000000" + "00"
                channel.push(
                    encodePacket(MessageType.RESPONSE, Gid.SESSION, OidSession.INIT, byteArrayOf(0x00, 0x2A, 0, 0, 0)),
                )
                val response = withTimeout(AWAIT_TIMEOUT_MS) { deferred.await() }
                parseSessionInitResponse(response) shouldBe (UciStatus.OK to 42L)
                logs.first() shouldBe "$UCI_LOG_PREFIX TX SESSION/0x00 len=5 payload=2a00000000"
                logs.last() shouldBe "$UCI_LOG_PREFIX RX SESSION/0x00 len=5 payload=002a000000"
            } finally {
                c.close()
            }
        }
    }

    @Test
    @DisplayName("응답이 오지 않으면 UciComException (앱은 죽지 않는다)")
    fun commandTimesOut() {
        runBlocking {
            val channel = FakeChannel()
            val c = client(channel, timeoutMs = 150)
            c.start()
            try {
                withTimeout(AWAIT_TIMEOUT_MS) {
                    shouldThrow<UciComException> {
                        c.command(Gid.RANGING, OidRanging.START, buildSessionHandlePayload(42))
                    }
                }
            } finally {
                c.close()
            }
        }
    }

    @Test
    @DisplayName("기대와 다른 GID/OID 응답은 받아들이지 않는다")
    fun mismatchedResponseIsRejected() {
        runBlocking {
            val channel = FakeChannel()
            val c = client(channel, timeoutMs = 500)
            c.start()
            try {
                val deferred = async(Dispatchers.IO) {
                    shouldThrow<UciComException> {
                        c.command(Gid.RANGING, OidRanging.START, buildSessionHandlePayload(42))
                    }
                }
                channel.awaitWritten()
                channel.push(encodePacket(MessageType.RESPONSE, Gid.SESSION, OidSession.DEINIT, byteArrayOf(0x00)))
                withTimeout(AWAIT_TIMEOUT_MS) { deferred.await() }
            } finally {
                c.close()
            }
        }
    }

    @Test
    @DisplayName("NTF 는 응답 대기와 무관하게 콜백으로 흐른다")
    fun notificationsAreDispatched() {
        runBlocking {
            val channel = FakeChannel()
            val notifications = LinkedBlockingQueue<UciMessage>()
            val c = client(channel, notifications)
            c.start()
            try {
                channel.push(
                    encodePacket(MessageType.NOTIFICATION, Gid.RANGING, OidRanging.START, byteArrayOf(1, 2, 3)),
                )
                val ntf = notifications.poll(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                (ntf != null) shouldBe true
                ntf!!.payload.toHex() shouldBe "010203"
                ntf.gid shouldBe Gid.RANGING
            } finally {
                c.close()
            }
        }
    }

    @Test
    @DisplayName("닫힌 뒤 명령을 보내면 예외이고 채널도 닫혀 있다 (P7)")
    fun commandAfterCloseFails() {
        runBlocking {
            val channel = FakeChannel()
            val c = client(channel)
            c.start()
            c.close()
            channel.closed shouldBe true
            shouldThrow<UciComException> { c.command(Gid.CORE, OidCore.RESET, ByteArray(0)) }
        }
    }
}
