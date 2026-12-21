package lemon.mtl.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * The download loop against a real socket, on the device: the first source
 * answers 404, the second serves a complete file with the wrong hash, and the
 * third serves the right bytes.
 *
 * It is the only test of the fallthrough between sources - the JVM tests cover
 * URL resolution only - and it touches no network beyond localhost, so it runs
 * on a clean emulator. The entry is built here; the app's own index is only
 * read, never downloaded from.
 */
@RunWith(AndroidJUnit4::class)
class ModelFallbackTest {

    private val good = ByteArray(64 * 1024) { (it * 7).toByte() }
    private val wrong = ByteArray(good.size) { (it * 13 + 1).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256")
        .digest(good).joinToString("") { "%02x".format(it) }

    private lateinit var dir: File
    private lateinit var server: ServerSocket

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        dir = File(context.cacheDir, "model-fallback-test").apply {
            deleteRecursively()
            mkdirs()
        }
        server = ServerSocket(0)
        thread(isDaemon = true) {
            while (true) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    return@thread
                }
                socket.use { answer(it) }
            }
        }
        ModelLibrary.init(context, dir, "")
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
        dir.deleteRecursively()
    }

    private fun answer(socket: Socket) {
        val input = socket.getInputStream().bufferedReader()
        val request = input.readLine() ?: return
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
        }
        val path = request.split(' ').getOrNull(1).orEmpty()
        val body = when {
            path.startsWith("/wrong/") -> wrong
            path.startsWith("/good/") -> good
            else -> null
        }
        val out = socket.getOutputStream()
        if (body == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        } else {
            out.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            out.write(body)
        }
        out.flush()
    }

    @Test
    fun aMissingSourceAndAWrongHashBothFallThrough() {
        val port = server.localPort
        val entry = ModelLibrary.Entry(
            file = "fallback-test.bin",
            label = "Fallback",
            stages = listOf("ocr"),
            bytes = good.size.toLong(),
            sha256 = sha,
            base = "http://127.0.0.1:$port/missing/",
            fallbacks = listOf(
                ModelSources.Source(base = "http://127.0.0.1:$port/wrong/"),
                ModelSources.Source(base = "http://127.0.0.1:$port/good/"),
            ),
        )
        val fractions = CopyOnWriteArrayList<Float>()
        val ok = ModelLibrary.ensureAll(
            InstrumentationRegistry.getInstrumentation().targetContext,
            listOf(entry),
            onProgress = { _, fraction -> fractions += fraction },
        )
        assertTrue("the third source should finish the download", ok)
        val kept = dir.listFiles().orEmpty()
        assertEquals("one verified file is kept: ${kept.map { it.name }}", 1, kept.size)
        assertTrue("the kept file is the right bytes", kept[0].readBytes().contentEquals(good))
        assertEquals(
            "progress never goes backwards: $fractions",
            fractions.sorted(),
            fractions.toList(),
        )
    }
}
