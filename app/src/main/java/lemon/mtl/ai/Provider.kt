package lemon.mtl.ai

/**
 * The services Lemon MTL can translate with.
 *
 * OpenAI-compatible providers all share [ChatTranslator]: only the base URL,
 * the key and the model differ. Gemini keeps its native client, DeepL has its
 * own endpoint, and "Custom" lets the user point at any OpenAI-compatible
 * server (Ollama, LM Studio, a self-hosted gateway).
 */
enum class Provider(
    val id: String,
    val label: String,
    val kind: Kind,
    val baseUrl: String,
    val defaultModel: String,
    val keyHint: String = "",
) {
    GEMINI(
        "gemini", "Google Gemini", Kind.GEMINI,
        "https://generativelanguage.googleapis.com/v1beta", "gemini-3.5-flash-lite", "AIza…",
    ),
    OPENAI("openai", "OpenAI", Kind.OPENAI, "https://api.openai.com/v1", "gpt-6-luna", "sk-…"),
    DEEPSEEK("deepseek", "DeepSeek", Kind.OPENAI, "https://api.deepseek.com/v1", "deepseek-flash", "sk-…"),
    OPENROUTER(
        "openrouter", "OpenRouter", Kind.OPENAI, "https://openrouter.ai/api/v1",
        "deepseek/deepseek-v4.1-flash-1214", "sk-or-…",
    ),
    GROQ(
        "groq", "Groq", Kind.OPENAI, "https://api.groq.com/openai/v1",
        "openai/gpt-oss-120b", "gsk_…",
    ),
    MISTRAL("mistral", "Mistral AI", Kind.OPENAI, "https://api.mistral.ai/v1", "mistral-5-nano", "…"),
    XAI("xai", "xAI (Grok)", Kind.OPENAI, "https://api.x.ai/v1", "grok-4.7", "xai-…"),
    TOGETHER(
        "together", "Together AI", Kind.OPENAI, "https://api.together.xyz/v1",
        "deepseek-ai/DeepSeek-V4.1-Flash-1214", "…",
    ),
    OPENCODE_GO(
        "opencode-go", "OpenCode Go", Kind.OPENAI, "https://opencode.ai/zen/go/v1",
        "deepseek-v4.1-flash", "oc_sk_…",
    ),
    OPENKODO(
        "openkodo", "OpenKodo", Kind.OPENAI, "https://api.openkodo.ai/v1",
        "deepseek-v4.1-flash-1214", "ok_live_…",
    ),
    VERCEL(
        "vercel", "Vercel AI Gateway", Kind.OPENAI, "https://ai-gateway.vercel.sh/v1",
        "deepseek/deepseek-v4.1-flash-1214", "vck_…",
    ),
    DEEPL("deepl", "DeepL", Kind.DEEPL, "https://api-free.deepl.com/v2", "", "…:fx"),
    CUSTOM("custom", "Custom endpoint", Kind.OPENAI, "", "", ""),
    ;

    enum class Kind { GEMINI, OPENAI, DEEPL }

    /** DeepL takes no model; everything else does. */
    val needsModel: Boolean get() = kind != Kind.DEEPL

    val needsBaseUrl: Boolean get() = this == CUSTOM

    companion object {
        /** The provider a fresh install starts on and an unknown id resolves to (1.555). */
        val DEFAULT: Provider = DEEPSEEK

        fun from(id: String): Provider = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * A pasted credential as it should be used: no line breaks or other control
 * characters and no outer space. A key copied from a console often carries a
 * `\r` or a newline where the page wrapped, and an HTTP header rejects it with
 * "Unexpected char 0x0d in header value" before the request is even sent.
 */
fun String.cleanCredential(): String = filterNot { it.isISOControl() }.trim()
