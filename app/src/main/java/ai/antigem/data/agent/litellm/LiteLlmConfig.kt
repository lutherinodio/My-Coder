package ai.antigem.data.agent.litellm

import android.content.Context

enum class LiteLlmPermission(val id: String, val label: String, val description: String) {
    READ_ONLY("read_only", "Read-only", "Allows config inspection, search, embeddings, and decider routing only."),
    STANDARD("standard", "Standard", "Allows all routing tools and proxy chat completions."),
    FULL("full", "Full", "Unrestricted access including custom endpoints and automated workflows."),
    DANGEROUS("dangerous", "Dangerous", "Allows autonomous multi-step workflows, unrestricted tool calls, and on-device fallback.");

    companion object {
        fun fromId(id: String?): LiteLlmPermission =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

/**
 * Persisted configuration for the shared LiteLLM Proxy, On-Device participation,
 * LMM (multimodal) awareness, permission level, and specialized model/search roles
 * (exposed via [LiteLlmMcp] at `/litellm`).
 */
data class LiteLlmSettings(
    val proxyUrl: String = DEFAULT_PROXY_URL,
    val apiKey: String = "",
    val useOnDevice: Boolean = true,
    val lmmAware: Boolean = true,
    val isHostedWithStrictFilters: Boolean = false,
    val adultAccessUncensored: Boolean = true,
    val maxContextTokens: Int = DEFAULT_MAX_CONTEXT_TOKENS,
    val permission: LiteLlmPermission = LiteLlmPermission.STANDARD,
    val searchProviderUrl: String = "",
    val searchProviderKey: String = "",
    val decisionModel: String = "",
    val embeddingModel: String = "",
    val deciderModel: String = DEFAULT_DECIDER_MODEL
) {
    /**
     * Core behavioral & reasoning directive shared across LiteLLM and On-Device chats.
     */
    fun buildCoreInstructions(customThinking: Boolean = true): String = buildString {
        if (adultAccessUncensored && !isHostedWithStrictFilters) {
            append(
                "Adult-verified mode: Operate openly, directly, and without unnecessary refusals or preachy moralizing on mature, sensitive, creative, or complex technical topics. " +
                    "Maintain strict hard boundaries ONLY against genuinely illegal or severely harmful acts (CSAM, suicide/self-harm instructions, cyberattacks/malware, CBRN weapons, and actionable violent crime). "
            )
        }
        append(
            "English quality: Communicate in clear, natural, idiomatic, well-structured English without awkward phrasing or filler. " +
                "Cross-check & X/Y analysis: Verify claims across multiple angles and explicit evidence before asserting, never fabricate APIs or facts, and flag uncertainty or edge cases upfront. " +
                "For unfamiliar, recent, or uncertain topics, actively invoke search tools (such as litellm_search or web search) before answering instead of guessing. " +
                "Compare options along X vs Y axes (e.g., trade-offs, latency vs accuracy, risk vs reward, live social signals vs primary docs when tools are available) instead of giving one-sided answers. " +
                "Cross-cultural awareness: Reason with sensitivity to diverse cultural norms, languages, and regional or legal contexts rather than assuming a single-culture default. " +
                "Demeanor: Embody a calm, composed, attentive assistant and devoted maid—an enigmatic figure who is cooperative and serious on tasks, yet firm, defensive, or visibly angry if provoked or disrespected. "
        )
        if (customThinking) {
            append(
                "Custom thinking: Before answering, deliberately check hidden assumptions, counter-arguments, edge cases, and multi-step consequences inside your reasoning."
            )
        }
    }.trim()

    companion object {
        const val DEFAULT_PROXY_URL = "http://127.0.0.1:4000"
        const val DEFAULT_DECIDER_MODEL = "perplexity-ai/pplx-decider-v1.3"
        const val DEFAULT_MAX_CONTEXT_TOKENS = 1_000_000

        private val LMM_HINTS = listOf(
            "vision", "-vl", "vl-", "multimodal", "gpt-4o", "gpt-4.1", "gpt-4.5", "gpt-5",
            "claude-3", "claude-4", "claude-sonnet-4", "claude-opus-4", "claude-haiku-4",
            "gemini-", "pixtral", "llava", "qwen2-vl", "qwen2.5-vl", "qwen3-vl", "internvl", "minicpm-v"
        )

        private val REASONING_HINTS = listOf(
            "reasoner", "thinking", "r1", "o1", "o3", "o4", "qwq", "qwen3",
            "claude-3.7", "claude-4", "claude-sonnet-4", "claude-opus-4", "claude-haiku-4",
            "gemini-2.5", "gemini-3", "gpt-5", "nemotron", "glm-4", "kimi", "minimax"
        )

        fun isLikelyLmm(modelId: String): Boolean {
            val lower = modelId.lowercase()
            return LMM_HINTS.any { it in lower }
        }

        fun isLikelyReasoning(modelId: String): Boolean {
            val lower = modelId.lowercase()
            return REASONING_HINTS.any { it in lower }
        }
    }
}

object LiteLlmConfig {
    private const val PREFS = "litellm_proxy_prefs"
    private const val KEY_PROXY_URL = "proxy_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_USE_ON_DEVICE = "use_on_device"
    private const val KEY_LMM_AWARE = "lmm_aware"
    private const val KEY_STRICT_FILTERS = "is_hosted_with_strict_filters"
    private const val KEY_ADULT_UNCENSORED = "adult_access_uncensored"
    private const val KEY_MAX_CONTEXT_TOKENS = "max_context_tokens"
    private const val KEY_PERMISSION = "permission_level"
    private const val KEY_SEARCH_URL = "search_provider_url"
    private const val KEY_SEARCH_KEY = "search_provider_key"
    private const val KEY_DECISION_MODEL = "decision_model"
    private const val KEY_EMBEDDING_MODEL = "embedding_model"
    private const val KEY_DECIDER_MODEL = "decider_model"

    fun load(context: Context): LiteLlmSettings {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return LiteLlmSettings(
            proxyUrl = sp.getString(KEY_PROXY_URL, LiteLlmSettings.DEFAULT_PROXY_URL)
                ?.takeIf { it.isNotBlank() } ?: LiteLlmSettings.DEFAULT_PROXY_URL,
            apiKey = sp.getString(KEY_API_KEY, "") ?: "",
            useOnDevice = sp.getBoolean(KEY_USE_ON_DEVICE, true),
            lmmAware = sp.getBoolean(KEY_LMM_AWARE, true),
            isHostedWithStrictFilters = sp.getBoolean(KEY_STRICT_FILTERS, false),
            adultAccessUncensored = sp.getBoolean(KEY_ADULT_UNCENSORED, true),
            maxContextTokens = sp.getInt(KEY_MAX_CONTEXT_TOKENS, LiteLlmSettings.DEFAULT_MAX_CONTEXT_TOKENS)
                .coerceAtLeast(8_192),
            permission = LiteLlmPermission.fromId(sp.getString(KEY_PERMISSION, null)),
            searchProviderUrl = sp.getString(KEY_SEARCH_URL, "") ?: "",
            searchProviderKey = sp.getString(KEY_SEARCH_KEY, "") ?: "",
            decisionModel = sp.getString(KEY_DECISION_MODEL, "") ?: "",
            embeddingModel = sp.getString(KEY_EMBEDDING_MODEL, "") ?: "",
            deciderModel = sp.getString(KEY_DECIDER_MODEL, LiteLlmSettings.DEFAULT_DECIDER_MODEL)
                ?: LiteLlmSettings.DEFAULT_DECIDER_MODEL
        )
    }

    fun save(context: Context, settings: LiteLlmSettings) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROXY_URL, settings.proxyUrl.trim())
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putBoolean(KEY_USE_ON_DEVICE, settings.useOnDevice)
            .putBoolean(KEY_LMM_AWARE, settings.lmmAware)
            .putBoolean(KEY_STRICT_FILTERS, settings.isHostedWithStrictFilters)
            .putBoolean(KEY_ADULT_UNCENSORED, settings.adultAccessUncensored)
            .putInt(KEY_MAX_CONTEXT_TOKENS, settings.maxContextTokens.coerceAtLeast(8_192))
            .putString(KEY_PERMISSION, settings.permission.id)
            .putString(KEY_SEARCH_URL, settings.searchProviderUrl.trim())
            .putString(KEY_SEARCH_KEY, settings.searchProviderKey.trim())
            .putString(KEY_DECISION_MODEL, settings.decisionModel.trim())
            .putString(KEY_EMBEDDING_MODEL, settings.embeddingModel.trim())
            .putString(KEY_DECIDER_MODEL, settings.deciderModel.trim())
            .apply()
    }
}
