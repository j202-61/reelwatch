package tools.fmc.companion.wire

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.Channel as Queue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

object Uuid {
    const val SHELL_WRITE = "77D4FF01-2FE2-2334-0D35-9CCD078F529C"
    const val SHELL_NOTIFY = "77D4FF02-2FE2-2334-0D35-9CCD078F529C"
    const val CMD_WRITE = "0000FFF2-0000-1000-8000-00805F9B34FB"
    const val CMD_NOTIFY = "0000FFF1-0000-1000-8000-00805F9B34FB"
}

interface Link {
    suspend fun write(uuid: String, data: ByteArray)
    fun onNotify(handler: (String, ByteArray) -> Unit)
}

object Cmd {
    const val MSG = 0x90A5
    const val PING = 0x90A7
    const val EVENT = 0xB0A6
}

enum class Status {
    OK, BAD_REQUEST, IO, SEQUENCE, CRC, BUSY, INVALID, NO_APP, FULL, PAUSED;
    val code get() = ordinal
}

sealed class WireError(message: String) : Exception(message) {
    data class Timeout(val what: String) : WireError(what)
    data object NoApp : WireError("no app running on the watch")
    data class Refused(val status: Int) : WireError("refused (%02X)".format(status))
}

interface Channel {
    suspend fun send(data: ByteArray)
    suspend fun recv(timeoutMs: Long): ByteArray
}

internal fun <T> Queue<T>.drain() {
    while (tryReceive().isSuccess) { }
}

internal suspend fun <T> Queue<T>.next(timeoutMs: Long): T? =
    if (timeoutMs <= 0) tryReceive().getOrNull()
    else withTimeoutOrNull(timeoutMs) { receive() }

class KSession private constructor(
    private val link: Link,
    val key: ByteArray
) : Channel {
    private val frames = Queue<Pair<Int, ByteArray>>(Queue.UNLIMITED)
    private val events = Queue<ByteArray>(Queue.UNLIMITED)
    private val parser = FrameParser()

    companion object {
        suspend fun open(link: Link): Pair<KSession, String> {
            val shell = Queue<ByteArray>(Queue.UNLIMITED)
            val sessionRef = AtomicReference<KSession?>()
            link.onNotify { uuid, value ->
                when (uuid.uppercase()) {
                    Uuid.SHELL_NOTIFY -> shell.trySend(value)
                    Uuid.CMD_NOTIFY -> sessionRef.get()?.feed(value)
                }
            }

            var secret: String? = null
            repeat(3) {
                if (secret == null) {
                    link.write(Uuid.SHELL_WRITE, "AT GETSECRET\r\n".toByteArray())
                    var reply = ""
                    while (listOf("OK", "ERROR", "FAIL").none { reply.contains(it) }) {
                        val part = shell.next(6000) ?: break
                        reply += String(part)
                    }
                    val trimmed = reply.trim()
                    if (trimmed.startsWith("GETSECRET:") && trimmed.endsWith(",OK")) {
                        secret = trimmed.removePrefix("GETSECRET:").removeSuffix(",OK")
                    }
                }
            }

            val secretValue = secret
                ?: throw WireError.Timeout("no pairing secret from watch shell")
            val key = channelKey(secretValue) ?: throw WireError.Refused(0xFF)
            val session = KSession(link, key)
            sessionRef.set(session)
            session.ping()
            return session to secretValue
        }
    }

    @Synchronized
    internal fun feed(value: ByteArray) {
        for (received in parser.feed(value)) {
            if (received.c1 != SYSTEM) continue
            if (received.c2 == Cmd.EVENT) events.trySend(received.body)
            else frames.trySend(received.c2 to received.body)
        }
    }

    private suspend fun request(
        command: Int,
        payload: ByteArray,
        timeoutMs: Long = 6000
    ): ByteArray {
        frames.drain()
        link.write(Uuid.CMD_WRITE, frame(command, payload, key))
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            val (receivedCommand, body) = (if (remaining > 0) frames.next(remaining) else null)
                ?: throw WireError.Timeout("no reply to %04X".format(command))
            if (receivedCommand == (command or 0xA000)) {
                open(key, body)?.let { return it }
            }
        }
    }

    suspend fun ping(): Pair<Int, Int> {
        val response = request(Cmd.PING, bytes(0))
        if (response.size != 3 || response.u8(0) != Status.OK.code) {
            throw WireError.Refused(response.firstOrNull()?.toInt()?.and(0xFF) ?: 0xFF)
        }
        return response.u8(1) to response.u8(2)
    }

    override suspend fun send(data: ByteArray) {
        require(data.size <= 128) { "FMC app message limit is 128 bytes" }
        val deadline = System.currentTimeMillis() + 10_000
        var delayMs = 20L
        while (true) {
            val response = request(Cmd.MSG, bytes(0xFF) + data)
            val status = if (response.isEmpty()) 0xFF else response.u8(0)
            when (status) {
                Status.OK.code -> return
                Status.NO_APP.code -> throw WireError.NoApp
                Status.FULL.code, Status.PAUSED.code -> {
                    if (System.currentTimeMillis() + delayMs >= deadline) {
                        throw WireError.Refused(status)
                    }
                    delay(delayMs)
                    delayMs = minOf(delayMs * 2, 500)
                }
                else -> throw WireError.Refused(status)
            }
        }
    }

    override suspend fun recv(timeoutMs: Long): ByteArray {
        val body = events.next(timeoutMs) ?: throw WireError.Timeout("no message")
        val plain = open(key, body) ?: throw WireError.Timeout("invalid event")
        if (plain.size < 3) throw WireError.Timeout("short event")
        return plain.copyOfRange(2, plain.size)
    }
}
