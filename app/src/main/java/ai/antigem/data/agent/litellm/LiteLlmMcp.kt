package ai.antigem.data.agent.litellm

import ai.antigem.data.web.WebSearchManager
import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Built-in MCP server (`litellm_mcp` at `/litellm`) exposing LiteLLM Proxy routing,
 * On-Device participation, custom search provider, decision model, embedding model,
 * and decider model (e.g. `perplexity-ai/pplx-decider-v1.3`).
 */
object LiteLlmMcp {
    const val INSTRUCTIONS =
        "LiteLLM, workflow & built-in agent tools MCP. Use litellm_get_config, litellm_decide, litellm_embed, " +
            "litellm_search, litellm_chat, litellm_calculate, litellm_calendar_* (list/add/delete), " +
            "litellm_maturity_* (get/record), and litellm_workflow_run (automated multi-step workflows)."

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun tools(): JSONArray = JSONArray().apply {
        put(tool("litellm_get_config", "Get configured LiteLLM proxy URL, On-Device status, custom search provider, decision, embedding, and decider models.", JSONObject()))
        put(tool(
            "litellm_decide",
            "Run the configured decider/decision model (e.g. perplexity-ai/pplx-decider-v1.3) to classify or route a query.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("prompt", JSONObject().put("type", "string").put("description", "Query or decision prompt"))
                    put("role", JSONObject().put("type", "string").put("description", "decider (default) or decision"))
                    put("model", JSONObject().put("type", "string").put("description", "Optional model override"))
                })
                put("required", JSONArray().put("prompt"))
            }
        ))
        put(tool(
            "litellm_embed",
            "Generate embeddings using the configured LiteLLM custom embedding model.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("input", JSONObject().put("type", "string").put("description", "Text to embed"))
                    put("model", JSONObject().put("type", "string").put("description", "Optional embedding model override"))
                })
                put("required", JSONArray().put("input"))
            }
        ))
        put(tool(
            "litellm_search",
            "Search using the configured custom search provider URL, falling back to native DuckDuckGo search.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("query", JSONObject().put("type", "string").put("description", "Search query"))
                    put("max_results", JSONObject().put("type", "integer").put("description", "Maximum results (default 5)"))
                })
                put("required", JSONArray().put("query"))
            }
        ))
        put(tool(
            "litellm_chat",
            "Send a chat completion request through the LiteLLM proxy.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("prompt", JSONObject().put("type", "string").put("description", "User prompt"))
                    put("model", JSONObject().put("type", "string").put("description", "Model ID on LiteLLM proxy"))
                    put("system", JSONObject().put("type", "string").put("description", "Optional system instruction"))
                })
                put("required", JSONArray().put("prompt"))
            }
        ))
        put(tool(
            "litellm_calculate",
            "Evaluate arithmetic and scientific math expressions safely using the built-in calculator.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("expression", JSONObject().put("type", "string").put("description", "Math expression, e.g. (12.5 * 4) + sqrt(81)"))
                })
                put("required", JSONArray().put("expression"))
            }
        ))
        put(tool(
            "litellm_calendar_list",
            "List built-in calendar events, optionally filtered by date (YYYY-MM-DD).",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("date", JSONObject().put("type", "string").put("description", "Optional date filter YYYY-MM-DD"))
                })
            }
        ))
        put(tool(
            "litellm_calendar_add",
            "Add an event to the built-in agent calendar.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("title", JSONObject().put("type", "string"))
                    put("date", JSONObject().put("type", "string").put("description", "YYYY-MM-DD"))
                    put("time", JSONObject().put("type", "string").put("description", "HH:MM (optional)"))
                    put("notes", JSONObject().put("type", "string"))
                })
                put("required", JSONArray().put("title").put("date"))
            }
        ))
        put(tool(
            "litellm_calendar_delete",
            "Delete a built-in calendar event by id.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("id", JSONObject().put("type", "string"))
                })
                put("required", JSONArray().put("id"))
            }
        ))
        put(tool(
            "litellm_maturity_get",
            "Read the agent's current maturity score, tier, and recorded milestones.",
            JSONObject()
        ))
        put(tool(
            "litellm_maturity_record",
            "Record a new maturity milestone or lesson learned to advance agent maturity.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("title", JSONObject().put("type", "string"))
                    put("category", JSONObject().put("type", "string"))
                    put("lesson", JSONObject().put("type", "string"))
                    put("delta", JSONObject().put("type", "integer").put("description", "Maturity points (1..25, default 5)"))
                })
                put("required", JSONArray().put("title").put("lesson"))
            }
        ))
        put(tool(
            "litellm_workflow_run",
            "Run an automated multi-step workflow chaining litellm_* tool calls. Requires Full or Dangerous permission.",
            JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("steps", JSONArray().let {
                        JSONObject().put("type", "array").put("description", "Array of {tool, args} steps; {{prev}} substitutes the previous step output")
                    })
                })
                put("required", JSONArray().put("steps"))
            }
        ))
    }

    suspend fun call(context: Context, name: String, args: JSONObject): JSONObject {
        val cfg = LiteLlmConfig.load(context)
        val (text, isError) = execute(context, cfg, name, args)
        return JSONObject().apply {
            put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
            if (isError) put("isError", true)
        }
    }

    private suspend fun execute(context: Context, cfg: LiteLlmSettings, name: String, args: JSONObject): Pair<String, Boolean> {
        return when (name) {
            "litellm_get_config" -> JSONObject().apply {
                put("proxy_url", cfg.proxyUrl)
                put("use_on_device", cfg.useOnDevice)
                put("lmm_aware", cfg.lmmAware)
                put("isHostedWithStrictFilters", cfg.isHostedWithStrictFilters)
                put("adult_access_uncensored", cfg.adultAccessUncensored)
                put("max_context_tokens", cfg.maxContextTokens)
                put("permission_level", cfg.permission.id)
                put("search_provider_url", cfg.searchProviderUrl)
                put("decision_model", cfg.decisionModel)
                put("embedding_model", cfg.embeddingModel)
                put("decider_model", cfg.deciderModel)
            }.toString(2) to false

            "litellm_decide" -> {
                val prompt = args.optString("prompt").trim()
                if (prompt.isEmpty()) return errorJson("prompt is required") to true
                val role = args.optString("role", "decider").lowercase()
                val model = args.optString("model").trim().ifBlank {
                    if (role == "decision" && cfg.decisionModel.isNotBlank()) cfg.decisionModel
                    else cfg.deciderModel.ifBlank { cfg.decisionModel }
                }
                if (model.isBlank()) return errorJson("No decider or decision model configured in Manage agents -> LiteLLM Proxy") to true
                val out = chatCompletion(cfg, model, null, prompt)
                out to out.startsWith("{\"error\"")
            }

            "litellm_embed" -> {
                val input = args.optString("input")
                if (input.isBlank()) return errorJson("input is required") to true
                val model = args.optString("model").trim().ifBlank { cfg.embeddingModel }
                if (model.isBlank()) return errorJson("No embedding model configured in Manage agents -> LiteLLM Proxy") to true
                val out = embeddings(cfg, model, input)
                out to out.startsWith("{\"error\"")
            }

            "litellm_search" -> {
                val query = args.optString("query").trim()
                if (query.isEmpty()) return errorJson("query is required") to true
                val max = args.optInt("max_results", 5).coerceIn(1, 20)
                val out = search(cfg, query, max)
                out to out.startsWith("{\"error\"")
            }

            "litellm_chat" -> {
                if (cfg.permission == LiteLlmPermission.READ_ONLY) {
                    return errorJson("Permission denied: LiteLLM permission level is set to Read-only") to true
                }
                val prompt = args.optString("prompt").trim()
                if (prompt.isEmpty()) return errorJson("prompt is required") to true
                val model = args.optString("model").trim().ifBlank { cfg.decisionModel.ifBlank { cfg.deciderModel } }
                if (model.isBlank()) return errorJson("model is required") to true
                val callerSystem = args.optString("system").trim().ifBlank { null }
                val core = cfg.buildCoreInstructions()
                val system = when {
                    callerSystem != null && core.isNotBlank() -> "$callerSystem\n\n$core"
                    callerSystem != null -> callerSystem
                    core.isNotBlank() -> core
                    else -> null
                }
                val out = chatCompletion(cfg, model, system, prompt)
                out to out.startsWith("{\"error\"")
            }

            "litellm_calculate" -> {
                val expr = args.optString("expression").trim()
                if (expr.isEmpty()) return errorJson("expression is required") to true
                runCatching { AgentCalculator.evaluate(expr) }.fold(
                    onSuccess = { v ->
                        JSONObject().apply {
                            put("expression", expr)
                            put("result", v)
                        }.toString() to false
                    },
                    onFailure = { err -> errorJson(err.message ?: "Calculation failed") to true }
                )
            }

            "litellm_calendar_list" -> {
                val date = args.optString("date").trim().ifBlank { null }
                JSONObject().put("events", AgentCalendarStore.list(context, date)).toString(2) to false
            }

            "litellm_calendar_add" -> {
                if (cfg.permission == LiteLlmPermission.READ_ONLY) {
                    return errorJson("Permission denied: calendar_add requires Standard, Full, or Dangerous permission") to true
                }
                val title = args.optString("title").trim()
                val date = args.optString("date").trim()
                if (title.isEmpty() || date.isEmpty()) return errorJson("title and date are required") to true
                AgentCalendarStore.add(context, title, date, args.optString("time"), args.optString("notes")).toString(2) to false
            }

            "litellm_calendar_delete" -> {
                if (cfg.permission == LiteLlmPermission.READ_ONLY) {
                    return errorJson("Permission denied: calendar_delete requires Standard, Full, or Dangerous permission") to true
                }
                val id = args.optString("id").trim()
                if (id.isEmpty()) return errorJson("id is required") to true
                JSONObject().put("deleted", AgentCalendarStore.delete(context, id)).toString() to false
            }

            "litellm_maturity_get" -> AgentMaturityStore.get(context).toString(2) to false

            "litellm_maturity_record" -> {
                if (cfg.permission == LiteLlmPermission.READ_ONLY) {
                    return errorJson("Permission denied: maturity_record requires Standard, Full, or Dangerous permission") to true
                }
                val title = args.optString("title").trim()
                val lesson = args.optString("lesson").trim()
                if (title.isEmpty() || lesson.isEmpty()) return errorJson("title and lesson are required") to true
                val category = args.optString("category", "general")
                val delta = args.optInt("delta", 5)
                AgentMaturityStore.record(context, title, category, lesson, delta).toString(2) to false
            }

            "litellm_workflow_run" -> {
                if (cfg.permission != LiteLlmPermission.FULL && cfg.permission != LiteLlmPermission.DANGEROUS) {
                    return errorJson("Permission denied: automated workflows require Full or Dangerous permission") to true
                }
                val steps = args.optJSONArray("steps") ?: return errorJson("steps array is required") to true
                val maxSteps = if (cfg.permission == LiteLlmPermission.DANGEROUS) 20 else 8
                val results = JSONArray()
                var prev = ""
                val count = minOf(steps.length(), maxSteps)
                for (i in 0 until count) {
                    val stepObj = steps.optJSONObject(i) ?: continue
                    val stepTool = stepObj.optString("tool").trim()
                    if (stepTool.isEmpty() || stepTool == "litellm_workflow_run") continue
                    val rawArgs = stepObj.optJSONObject("args") ?: JSONObject()
                    val resolvedArgs = JSONObject(rawArgs.toString().replace("{{prev}}", JSONObject.quote(prev).removeSurrounding("\"")))
                    val (out, _) = execute(context, cfg, stepTool, resolvedArgs)
                    prev = out
                    results.put(JSONObject().put("step", i).put("tool", stepTool).put("output", out))
                }
                JSONObject().put("steps_executed", results.length()).put("results", results).toString(2) to false
            }

            else -> errorJson("Unknown tool: $name") to true
        }
    }

    fun fetchModelIds(cfg: LiteLlmSettings): Result<List<String>> = runCatching {
        val base = cfg.proxyUrl.trim().trimEnd('/').removeSuffix("/v1")
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            error("Invalid LiteLLM proxy URL")
        }
        val reqBuilder = Request.Builder().url("$base/v1/models").get()
        if (cfg.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}: $body")
            val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until data.length()) {
                    val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                    if (id.isNotEmpty()) add(id)
                }
            }.distinct()
        }
    }

    fun streamChatCompletion(
        cfg: LiteLlmSettings,
        model: String,
        messages: JSONArray,
        temperature: Double? = null,
        topP: Double? = null,
        maxTokens: Int? = null,
        activeCallRef: java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>? = null,
        onDelta: (content: String?, reasoning: String?) -> Unit
    ): Result<Pair<Int, Int>> = runCatching {
        val base = cfg.proxyUrl.trim().trimEnd('/').removeSuffix("/v1")
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("stream", true)
            if (temperature != null) put("temperature", temperature)
            if (topP != null) put("top_p", topP)
            if (maxTokens != null && maxTokens > 0) put("max_tokens", maxTokens)
        }
        val reqBuilder = Request.Builder()
            .url("$base/v1/chat/completions")
            .post(payload.toString().toRequestBody(JSON_TYPE))
        if (cfg.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        if (cfg.maxContextTokens > 200_000 && "claude" in model.lowercase()) {
            reqBuilder.header("anthropic-beta", "context-1m-2025-08-07")
        }
        var promptTokens = 0
        var completionTokens = 0
        val call = http.newCall(reqBuilder.build())
        activeCallRef?.set(call)
        try {
            call.execute().use { resp ->
                val body = resp.body ?: error("Empty response body")
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.string()}")
                body.source().use { source ->
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") continue
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val usage = obj.optJSONObject("usage")
                        if (usage != null) {
                            promptTokens = usage.optInt("prompt_tokens", promptTokens)
                            completionTokens = usage.optInt("completion_tokens", completionTokens)
                        }
                        val delta = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                        val content = delta.optString("content", "").takeIf { it.isNotEmpty() }
                        val reasoning = (delta.optString("reasoning_content", "").ifEmpty { delta.optString("reasoning", "") })
                            .takeIf { it.isNotEmpty() }
                        if (content != null || reasoning != null) onDelta(content, reasoning)
                    }
                }
            }
        } finally {
            activeCallRef?.compareAndSet(call, null)
        }
        promptTokens to completionTokens
    }

    private fun chatCompletion(cfg: LiteLlmSettings, model: String, system: String?, prompt: String): String = try {
        val base = cfg.proxyUrl.trim().trimEnd('/').removeSuffix("/v1")
        val messages = JSONArray().apply {
            if (!system.isNullOrBlank()) {
                put(JSONObject().put("role", "system").put("content", system))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
        }
        val reqBuilder = Request.Builder()
            .url("$base/v1/chat/completions")
            .post(payload.toString().toRequestBody(JSON_TYPE))
        if (cfg.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        if (cfg.maxContextTokens > 200_000 && "claude" in model.lowercase()) {
            reqBuilder.header("anthropic-beta", "context-1m-2025-08-07")
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) errorJson("HTTP ${resp.code}: $body") else body
        }
    } catch (e: Exception) {
        errorJson(e.message ?: "LiteLLM request failed")
    }

    private fun embeddings(cfg: LiteLlmSettings, model: String, input: String): String {
        val base = cfg.proxyUrl.trim().trimEnd('/').removeSuffix("/v1")
        val payload = JSONObject().apply {
            put("model", model)
            put("input", input)
        }
        val reqBuilder = Request.Builder()
            .url("$base/v1/embeddings")
            .post(payload.toString().toRequestBody(JSON_TYPE))
        if (cfg.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        return http.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) errorJson("HTTP ${resp.code}: $body") else body
        }
    }

    private suspend fun search(cfg: LiteLlmSettings, query: String, maxResults: Int): String {
        val customUrl = cfg.searchProviderUrl.trim()
        if (customUrl.startsWith("http://") || customUrl.startsWith("https://")) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val targetUrl = if ("{query}" in customUrl) customUrl.replace("{query}", encoded)
            else if (customUrl.contains("?")) "$customUrl&q=$encoded"
            else "$customUrl?q=$encoded"
            val reqBuilder = Request.Builder().url(targetUrl).get()
            if (cfg.searchProviderKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${cfg.searchProviderKey}")
            }
            return http.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) errorJson("Custom search HTTP ${resp.code}: $body") else body
            }
        }
        val res = WebSearchManager.search(query, maxResults)
        return res.fold(
            onSuccess = { list ->
                val arr = JSONArray()
                list.forEach { r ->
                    arr.put(JSONObject().put("title", r.title).put("url", r.url).put("snippet", r.snippet))
                }
                JSONObject().put("results", arr).toString(2)
            },
            onFailure = { err -> errorJson(err.message ?: "Search failed") }
        )
    }

    private fun tool(name: String, description: String, schema: JSONObject) = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("inputSchema", if (schema.length() == 0) JSONObject().put("type", "object").put("properties", JSONObject()) else schema)
    }

    private fun errorJson(msg: String) = JSONObject().put("error", msg).toString()
}
