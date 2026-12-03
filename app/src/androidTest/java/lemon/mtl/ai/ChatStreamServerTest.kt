package lemon.mtl.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The local-endpoint client against a real socket: an SSE answer is assembled,
 * the callback counts what arrived, a non-streaming reply still parses, an
 * error event is reported, and cancelling the job closes the connection instead
 * of waiting for the timeout.
 */
@RunWith(AndroidJUnit4::class)
class ChatStreamServerTest {

    private fun delta(piece: String) =
        "data: {\"choices\":[{\"delta\":{\"content\":${JsonPrimitive(piece)}}}]}\n\n"

    private fun serve(
        contentType: String = "text/event-stream",
        status: String = "200 OK",
        pieces: List<Pair<Long, String>>,
    ): Int {
        val server = ServerSocket(0)
        val port = server.localPort
        Thread {
            runCatching {
                server.accept().use { socket ->
                    readRequest(socket)
                    val out = socket.getOutputStream()
                    out.write(
                        (
                            "HTTP/1.1 $status\r\n" +
                                "Content-Type: $contentType\r\n" +
                                "Connection: close\r\n\r\n"
                            ).toByteArray(Charsets.UTF_8),
                    )
                    out.flush()
                    for ((wait, piece) in pieces) {
                        if (wait > 0) Thread.sleep(wait)
                        out.write(piece.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
            }.onFailure {
                // A cancelled client closes the socket mid-write; that is the
                // point of the cancellation test.
            }
            runCatching { server.close() }
        }.apply { isDaemon = true }.start()
        return port
    }

    private fun readRequest(socket: Socket) {
        socket.soTimeout = 5_000
        val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
        var length = 0
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                length = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }
        var left = length
        val buffer = CharArray(8192)
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, left))
            if (read < 0) break
            left -= read
        }
    }

    private fun translator(port: Int) = ChatTranslator(
        baseUrl = "http://127.0.0.1:$port/v1",
        apiKey = "",
        model = "local-model",
        local = true,
    )

    @Test
    fun anSseAnswerIsAssembledAndCounted() = runBlocking {
        val payload = "[\"hello\",\"world\"]"
        val port = serve(
            pieces = listOf(
                0L to delta(payload.substring(0, 3)),
                30L to delta(payload.substring(3, 9)),
                30L to delta(payload.substring(9)),
                30L to "data: [DONE]\n\n",
            ),
        )
        val counts = CopyOnWriteArrayList<Int>()
        val answer = translator(port).translate(
            texts = listOf("a", "b"),
            sourceLanguage = "Japanese",
            targetLanguage = "English",
            instructions = "",
            onStream = { counts += it },
        )
        assertEquals(listOf("hello", "world"), answer)
        assertTrue("no stream updates arrived", counts.isNotEmpty())
        assertEquals(payload.length, counts.last())
    }

    @Test
    fun aServerThatIgnoresStreamStillParsesItsJson() = runBlocking {
        val port = serve(
            contentType = "application/json",
            pieces = listOf(
                0L to """{"choices":[{"message":{"content":"[\"A\"]"}}]}""",
            ),
        )
        val answer = translator(port).translate(
            texts = listOf("a"),
            sourceLanguage = "Japanese",
            targetLanguage = "English",
            instructions = "",
        )
        assertEquals(listOf("A"), answer)
    }

    @Test
    fun anUppercaseContentTypeStillStreams() = runBlocking {
        val payload = "[\"hello\"]"
        val port = serve(
            contentType = "Text/Event-Stream",
            pieces = listOf(
                0L to delta(payload),
                10L to "data: [DONE]\n\n",
            ),
        )
        val answer = translator(port).translate(
            texts = listOf("a"),
            sourceLanguage = "Japanese",
            targetLanguage = "English",
            instructions = "",
        )
        assertEquals(listOf("hello"), answer)
    }

    @Test
    fun anErrorEventIsReported() = runBlocking {
        val port = serve(
            pieces = listOf(
                0L to """data: {"error":{"message":"model not found"}}""" + "\n\n",
                0L to "data: [DONE]\n\n",
            ),
        )
        val message = try {
            translator(port).translate(
                texts = listOf("a"),
                sourceLanguage = "Japanese",
                targetLanguage = "English",
                instructions = "",
            )
            "no error"
        } catch (error: Throwable) {
            error.message.orEmpty()
        }
        assertTrue(message, message.contains("model not found"))
    }

    @Test
    fun anHttpErrorCarriesTheStatus() = runBlocking {
        val port = serve(
            status = "500 Internal Server Error",
            pieces = listOf(0L to "no model"),
        )
        val message = try {
            translator(port).translate(
                texts = listOf("a"),
                sourceLanguage = "Japanese",
                targetLanguage = "English",
                instructions = "",
            )
            "no error"
        } catch (error: Throwable) {
            error.message.orEmpty()
        }
        assertTrue(message, message.contains("500"))
    }

    @Test
    fun cancellingTheJobClosesTheRequest() = runBlocking {
        // One delta, then a server that never finishes: the read would wait
        // for the ten-minute inactivity timeout without the disconnect.
        val port = serve(
            pieces = listOf(
                0L to delta("[\"A\""),
                10_000L to delta("]"),
            ),
        )
        val job = launch {
            translator(port).translate(
                texts = listOf("a"),
                sourceLanguage = "Japanese",
                targetLanguage = "English",
                instructions = "",
            )
        }
        delay(500)
        val started = System.currentTimeMillis()
        withTimeout(4_000) { job.cancel(); job.join() }
        val elapsed = System.currentTimeMillis() - started
        assertTrue("cancel took ${elapsed}ms", elapsed < 3_000)
        assertTrue(job.isCancelled)
    }
}
