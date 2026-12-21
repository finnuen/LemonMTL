package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSourcesTest {

    @Test
    fun `primary comes first and fallbacks keep their manifest order`() {
        val urls = ModelSources.resolve(
            sharedBase = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/",
            file = "charspot_nano.onnx",
            primary = ModelSources.Source(),
            fallbacks = listOf(
                ModelSources.Source(
                    repo = "muscgab/manga-ocr-charspot-nano",
                    path = "model.onnx",
                ),
                ModelSources.Source(
                    base = "https://modelscope.cn/models/example/repo/resolve/master/",
                    path = "nested/model.onnx",
                ),
            ),
        )
        assertEquals(
            listOf(
                "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/charspot_nano.onnx",
                "https://huggingface.co/muscgab/manga-ocr-charspot-nano/resolve/main/model.onnx",
                "https://modelscope.cn/models/example/repo/resolve/master/nested/model.onnx",
            ),
            urls,
        )
    }

    @Test
    fun `json files carry download true on every source`() {
        val urls = ModelSources.resolve(
            sharedBase = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/",
            file = "charspot_small_vocab.json",
            primary = ModelSources.Source(),
            fallbacks = listOf(
                ModelSources.Source(
                    repo = "muscgab/manga-ocr-charspot-small",
                    path = "vocab.json",
                ),
            ),
        )
        assertEquals(
            listOf(
                "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/charspot_small_vocab.json?download=true",
                "https://huggingface.co/muscgab/manga-ocr-charspot-small/resolve/main/vocab.json?download=true",
            ),
            urls,
        )
    }

    @Test
    fun `path segments are encoded and spaces do not become plus signs`() {
        val urls = ModelSources.resolve(
            sharedBase = "https://example.test/base/",
            file = "model file.bin",
            primary = ModelSources.Source(),
            fallbacks = emptyList(),
        )
        assertEquals(listOf("https://example.test/base/model%20file.bin"), urls)
    }

    @Test
    fun `identical candidate URLs are tried once`() {
        val shared = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/"
        val urls = ModelSources.resolve(
            sharedBase = shared,
            file = "same.onnx",
            primary = ModelSources.Source(),
            fallbacks = listOf(ModelSources.Source(), ModelSources.Source()),
        )
        assertEquals(listOf("${shared}same.onnx"), urls)
    }

    @Test
    fun `a source with no base resolves to nothing`() {
        val urls = ModelSources.resolve(
            sharedBase = "",
            file = "model.onnx",
            primary = ModelSources.Source(),
            fallbacks = listOf(ModelSources.Source()),
        )
        assertTrue(urls.isEmpty())
    }
}
