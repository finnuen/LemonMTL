package lemon.mtl.domain

/**
 * The whitespace-separated words in [text], which is what the profiles window
 * shows under a profile's name (1.247).
 *
 * Punctuation stays attached, so `"hello, world."` is two words, and a run of
 * whitespace counts once. Text written without spaces is one word, which is the
 * honest count for a paragraph of Japanese or Chinese.
 */
fun wordCount(text: String): Int {
    var count = 0
    var inWord = false
    for (ch in text) {
        if (ch.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            count++
            inWord = true
        }
    }
    return count
}
