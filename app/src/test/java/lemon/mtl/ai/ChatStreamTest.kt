package lemon.mtl.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStreamTest {

    private fun lines(vararg items: String) = items.asList().asSequence()

    @Test
    fun `deltas are concatenated in order`() {
        val seen = ArrayList<String>()
        val content = ChatStream.read(
            lines(
                """data: {"choices":[{"delta":{"content":"["}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"\"A\""}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":","}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"\"B\""}}]}""",
                "",
                """data: {"choices":[{"delta":{"content":"]"}}]}""",
                "",
                "data: [DONE]",
                "",
            ),
        ) { seen += it }
        assertEquals("[\"A\",\"B\"]", content)
        assertEquals(listOf("[", "\"A\"", ",", "\"B\"", "]"), seen)
    }

    @Test
    fun `a message content chunk counts as a delta`() {
        val content = ChatStream.read(
            lines(
                """data: {"choices":[{"message":{"content":"[\"A\"]"}}]}""",
                "",
                "data: [DONE]",
            ),
        )
        assertEquals("[\"A\"]", content)
    }

    @Test
    fun `a usage chunk without choices is skipped`() {
        val content = ChatStream.read(
            lines(
                """data: {"choices":[{"delta":{"content":"[]"}}]}""",
                "",
                """data: {"choices":[],"usage":{"total_tokens":3}}""",
                "",
                "data: [DONE]",
            ),
        )
        assertEquals("[]", content)
    }

    @Test
    fun `an error event throws with the server message`() {
        val message = try {
            ChatStream.read(
                lines(
                    """data: {"error":{"message":"model not found"}}""",
                    "",
                    "data: [DONE]",
                ),
            )
            "no error"
        } catch (error: IllegalStateException) {
            error.message.orEmpty()
        }
        assertTrue(message, message.contains("model not found"))
    }

    @Test
    fun `an event split across data lines is one JSON object`() {
        val content = ChatStream.read(
            lines(
                """data: {"choices":[{"delta":""",
                """data: {"content":"[\"A\"]"}}]}""",
                "",
                "data: [DONE]",
            ),
        )
        assertEquals("[\"A\"]", content)
    }

    @Test
    fun `a stream that ends without done keeps what arrived`() {
        val content = ChatStream.read(
            lines(
                """data: {"choices":[{"delta":{"content":"[\"A\"]"}}]}""",
                "",
            ),
        )
        assertEquals("[\"A\"]", content)
    }

    @Test
    fun `event names and comments are ignored`() {
        val content = ChatStream.read(
            lines(
                ": keepalive",
                "event: message",
                """data: {"choices":[{"delta":{"content":"[\"A\"]"}}]}""",
                "",
                "data: [DONE]",
            ),
        )
        assertEquals("[\"A\"]", content)
    }

    @Test
    fun `an empty stream returns nothing`() {
        assertEquals("", ChatStream.read(lines("data: [DONE]", "")))
    }
}
