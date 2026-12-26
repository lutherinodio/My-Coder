package ai.antigem.ui.settings.agents

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.claude.ClaudeProvider
import ai.antigem.data.agent.claude.ClaudeProviderModel
import ai.antigem.data.agent.codex.CodexProvider
import ai.antigem.data.agent.codex.CodexProviderModel
import ai.antigem.data.agent.dsh.DshCustomModel
import ai.antigem.data.agent.dsh.DshCustomProvider
import ai.antigem.data.agent.dsh.DshJson
import ai.antigem.data.agent.dsh.DshSettings
import ai.antigem.data.agent.litellm.LiteLlmConfig
import ai.antigem.data.agent.litellm.LiteLlmPermission
import ai.antigem.data.agent.litellm.LiteLlmSettings
import ai.antigem.data.agent.opencode.OpenCodeCustomModel
import ai.antigem.data.agent.opencode.OpenCodeCustomProvider
import ai.antigem.data.remote.AndroidLocalBridgeServer
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.label
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private const val DEFAULT_LITELLM_URL = LiteLlmSettings.DEFAULT_PROXY_URL
private const val PROVIDER_NAME = "LiteLLM"

private val LITELLM_AGENTS = listOf(
    AgentKind.CLAUDE,
    AgentKind.CODEX,
    AgentKind.OPENCODE,
    AgentKind.DSH
)

private val liteLlmHttp by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private data class LiteLlmDiscoveredModel(val id: String, val isLmm: Boolean)

/**
 * Shared LiteLLM Proxy configuration card on Settings → Agents → Manage agents.
 * Fetches available models from the proxy's `/v1/models` endpoint and registers the
 * LiteLLM provider on each selected coding agent.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiteLlmProxyCard(
    vm: ChatViewModel,
    enabledAgents: Set<AgentKind>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedCfg = remember(context) { LiteLlmConfig.load(context) }

    var proxyUrl by remember { mutableStateOf(savedCfg.proxyUrl) }
    var apiKey by remember { mutableStateOf(savedCfg.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var timeoutText by remember { mutableStateOf("") }
    var useOnDevice by remember { mutableStateOf(savedCfg.useOnDevice) }
    var lmmAware by remember { mutableStateOf(savedCfg.lmmAware) }
    var isHostedWithStrictFilters by remember { mutableStateOf(savedCfg.isHostedWithStrictFilters) }
    var adultAccessUncensored by remember { mutableStateOf(savedCfg.adultAccessUncensored) }
    var maxContextText by remember { mutableStateOf(savedCfg.maxContextTokens.toString()) }
    var permission by remember { mutableStateOf(savedCfg.permission) }
    var searchProviderUrl by remember { mutableStateOf(savedCfg.searchProviderUrl) }
    var decisionModel by remember { mutableStateOf(savedCfg.decisionModel) }
    var embeddingModel by remember { mutableStateOf(savedCfg.embeddingModel) }
    var deciderModel by remember { mutableStateOf(savedCfg.deciderModel) }

    val availableTargets = remember(enabledAgents) {
        val enabledCoding = LITELLM_AGENTS.filter { it in enabledAgents }
        enabledCoding.ifEmpty { LITELLM_AGENTS }
    }
    var selectedTargets by remember(availableTargets) { mutableStateOf(availableTargets.toSet()) }
    var configuredAgents by remember { mutableStateOf<Set<AgentKind>>(emptySet()) }
    var previewModels by remember { mutableStateOf<List<LiteLlmDiscoveredModel>>(emptyList()) }
    var showAdvancedRoles by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val detected = detectLiteLlmAgents(vm)
        configuredAgents = detected.agents
        if (detected.baseUrl != null && proxyUrl == DEFAULT_LITELLM_URL) {
            proxyUrl = detected.baseUrl
        }
        if (detected.models.isNotEmpty()) {
            previewModels = detected.models
        }
    }

    SearchableSetting(
        SettingsSection.AGENT_SELECTION,
        L.agents.litellm.title,
        hint = L.agents.litellm.description,
        keywords = "litellm proxy gateway endpoint openai anthropic"
    ) {
        AgentCard {
            Text(L.agents.litellm.title, style = MaterialTheme.typography.titleMedium)
            Text(
                L.agents.litellm.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = proxyUrl,
                onValueChange = { proxyUrl = it; statusMessage = null },
                label = { Text(L.agents.litellm.proxyUrl) },
                placeholder = { Text(DEFAULT_LITELLM_URL) },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .searchableSetting(SettingsSection.AGENT_SELECTION, L.agents.litellm.proxyUrl)
            )

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; statusMessage = null },
                label = { Text(L.agents.litellm.apiKey) },
                placeholder = { Text("sk-...") },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = null
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .searchableSetting(SettingsSection.AGENT_SELECTION, L.agents.litellm.apiKey)
            )

            OutlinedTextField(
                value = timeoutText,
                onValueChange = { timeoutText = it.filter(Char::isDigit).take(5); statusMessage = null },
                label = { Text(L.opencode.settings.requestTimeoutSecondsOptional) },
                placeholder = { Text(L.common.default) },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Permission level", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LiteLlmPermission.entries.forEach { level ->
                        FilterChip(
                            selected = permission == level,
                            onClick = { if (!busy) permission = level },
                            label = { Text(level.label) }
                        )
                    }
                }
                Text(
                    permission.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("LMM (multimodal) awareness", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Detects vision/multimodal models and enables image inputs automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = lmmAware,
                    onCheckedChange = { if (!busy) lmmAware = it },
                    enabled = !busy
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Hosted with strict filters", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "isHostedWithStrictFilters: marks this host as enforcing strict content/tool filters.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isHostedWithStrictFilters,
                    onCheckedChange = { if (!busy) isHostedWithStrictFilters = it },
                    enabled = !busy
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Adult uncensored mode (illegal-only boundaries)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Avoids preachy refusals for adult-verified users while keeping strict boundaries against illegal/severely harmful acts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = adultAccessUncensored,
                    onCheckedChange = { if (!busy) adultAccessUncensored = it },
                    enabled = !busy
                )
            }

            OutlinedTextField(
                value = maxContextText,
                onValueChange = { maxContextText = it.filter { ch -> ch.isDigit() }; statusMessage = null },
                label = { Text("Context window override (tokens)") },
                placeholder = { Text("1000000") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Use On-Device as part of LiteLLM", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Adds LiteLLM models to On-device chat and exposes litellm_mcp at http://127.0.0.1:${AndroidLocalBridgeServer.DEFAULT_PORT}/litellm",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = useOnDevice,
                    onCheckedChange = { if (!busy) useOnDevice = it },
                    enabled = !busy
                )
            }

            TextButton(onClick = { showAdvancedRoles = !showAdvancedRoles }) {
                Text(if (showAdvancedRoles) "Hide custom routing & search roles" else "Configure custom search, decision, embedding & decider models")
            }

            if (showAdvancedRoles) {
                OutlinedTextField(
                    value = deciderModel,
                    onValueChange = { deciderModel = it; statusMessage = null },
                    label = { Text("Custom decider model") },
                    placeholder = { Text(LiteLlmSettings.DEFAULT_DECIDER_MODEL) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = decisionModel,
                    onValueChange = { decisionModel = it; statusMessage = null },
                    label = { Text("Custom decision model") },
                    placeholder = { Text("gpt-4o-mini") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = embeddingModel,
                    onValueChange = { embeddingModel = it; statusMessage = null },
                    label = { Text("Custom embedding model") },
                    placeholder = { Text("text-embedding-3-small") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = searchProviderUrl,
                    onValueChange = { searchProviderUrl = it; statusMessage = null },
                    label = { Text("Custom search provider URL (optional)") },
                    placeholder = { Text("https://searx.example/search?format=json&q={query}") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                availableTargets.forEach { agent ->
                    val checked = agent in selectedTargets
                    val active = agent in configuredAgents
                    FilterChip(
                        selected = checked,
                        onClick = {
                            if (!busy) {
                                selectedTargets = if (checked) selectedTargets - agent else selectedTargets + agent
                            }
                        },
                        label = { Text(if (active) "${agent.label()} ✓" else agent.label()) }
                    )
                }
            }

            if (previewModels.isNotEmpty()) {
                val lmmCount = previewModels.count { it.isLmm }
                val lmmNote = if (lmmAware && lmmCount > 0) " · $lmmCount LMM" else ""
                Text(
                    "Models (${previewModels.size}$lmmNote): " +
                        previewModels.take(6).joinToString(", ") { if (lmmAware && it.isLmm) "${it.id} (LMM)" else it.id } +
                        if (previewModels.size > 6) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            statusMessage?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val rootUrl = normalizeLiteLlmRoot(proxyUrl)
                        if (rootUrl == null) {
                            statusMessage = L.agents.litellm.invalidUrl
                            isError = true
                            return@Button
                        }
                        if (selectedTargets.isEmpty()) {
                            statusMessage = L.agents.litellm.selectAgent
                            isError = true
                            return@Button
                        }
                        val timeoutSec = timeoutText.trim().toIntOrNull()?.coerceIn(0, 86_400) ?: 0
                        busy = true
                        statusMessage = null
                        isError = false
                        scope.launch {
                            val parsedMaxCtx = maxContextText.trim().toIntOrNull()?.coerceAtLeast(8_192)
                                ?: LiteLlmSettings.DEFAULT_MAX_CONTEXT_TOKENS
                            LiteLlmConfig.save(
                                context,
                                LiteLlmSettings(
                                    proxyUrl = rootUrl,
                                    apiKey = apiKey.trim(),
                                    useOnDevice = useOnDevice,
                                    lmmAware = lmmAware,
                                    isHostedWithStrictFilters = isHostedWithStrictFilters,
                                    adultAccessUncensored = adultAccessUncensored,
                                    maxContextTokens = parsedMaxCtx,
                                    permission = permission,
                                    searchProviderUrl = searchProviderUrl.trim(),
                                    searchProviderKey = savedCfg.searchProviderKey,
                                    decisionModel = decisionModel.trim(),
                                    embeddingModel = embeddingModel.trim(),
                                    deciderModel = deciderModel.trim()
                                )
                            )
                            vm.localBackend.refreshModels()
                            val result = applyLiteLlmProxy(
                                vm = vm,
                                rootUrl = rootUrl,
                                apiKey = apiKey.trim().ifBlank { null },
                                timeoutSec = timeoutSec,
                                lmmAware = lmmAware,
                                maxContextTokens = parsedMaxCtx.toLong(),
                                targets = selectedTargets
                            )
                            val detected = detectLiteLlmAgents(vm)
                            configuredAgents = detected.agents
                            if (detected.models.isNotEmpty()) previewModels = detected.models
                            busy = false
                            statusMessage = result.message
                            isError = result.hasErrors
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .searchableSetting(SettingsSection.AGENT_SELECTION, L.agents.litellm.apply)
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(L.agents.litellm.applying)
                    } else {
                        Text(L.agents.litellm.apply, fontWeight = FontWeight.SemiBold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        val rootUrl = normalizeLiteLlmRoot(proxyUrl)
                        if (rootUrl == null) {
                            statusMessage = L.agents.litellm.invalidUrl
                            isError = true
                            return@OutlinedButton
                        }
                        busy = true
                        statusMessage = null
                        isError = false
                        scope.launch {
                            val started = System.currentTimeMillis()
                            val res = fetchLiteLlmModels("$rootUrl/v1", apiKey.trim().ifBlank { null })
                            val elapsed = System.currentTimeMillis() - started
                            busy = false
                            res.onSuccess { ids ->
                                previewModels = ids
                                val lmmCount = ids.count { it.isLmm }
                                statusMessage = "Connected in ${elapsed} ms · ${ids.size} models" +
                                    if (lmmAware && lmmCount > 0) " ($lmmCount LMM)" else ""
                                isError = false
                            }.onFailure { err ->
                                statusMessage = err.message ?: "Connection failed"
                                isError = true
                            }
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Test", fontSize = 13.sp)
                }

                if (configuredAgents.any { it in selectedTargets }) {
                    TextButton(
                        onClick = {
                            if (selectedTargets.isEmpty()) {
                                statusMessage = L.agents.litellm.selectAgent
                                isError = true
                                return@TextButton
                            }
                            busy = true
                            statusMessage = null
                            isError = false
                            scope.launch {
                                val result = removeLiteLlmProxy(vm, selectedTargets)
                                configuredAgents = detectLiteLlmAgents(vm).agents
                                busy = false
                                statusMessage = result.message
                                isError = result.hasErrors
                            }
                        },
                        enabled = !busy
                    ) {
                        Text(L.agents.litellm.remove, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private data class SyncSummary(val message: String, val hasErrors: Boolean)
private data class DetectedLiteLlm(val agents: Set<AgentKind>, val baseUrl: String?, val models: List<LiteLlmDiscoveredModel>)

private suspend fun detectLiteLlmAgents(vm: ChatViewModel): DetectedLiteLlm {
    val found = mutableSetOf<AgentKind>()
    var baseUrl: String? = null
    var models: List<LiteLlmDiscoveredModel> = emptyList()

    vm.claudeBackend.refreshProviders()
    vm.claudeBackend.providers.value
        .firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        ?.let { p ->
            found += AgentKind.CLAUDE
            baseUrl = normalizeLiteLlmRoot(p.base_url) ?: baseUrl
            if (models.isEmpty()) models = p.models.map { LiteLlmDiscoveredModel(it.id, LiteLlmSettings.isLikelyLmm(it.id)) }
        }

    vm.codexBackend.client.providers().getOrNull()?.providers
        ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        ?.let { p ->
            found += AgentKind.CODEX
            baseUrl = normalizeLiteLlmRoot(p.base_url) ?: baseUrl
            if (models.isEmpty()) models = p.models.map { LiteLlmDiscoveredModel(it.id, it.images || LiteLlmSettings.isLikelyLmm(it.id)) }
        }

    vm.openCodeBackend.client.customProviders().getOrNull()
        ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        ?.let { p ->
            found += AgentKind.OPENCODE
            baseUrl = normalizeLiteLlmRoot(p.base_url) ?: baseUrl
            if (models.isEmpty()) models = p.models.map { LiteLlmDiscoveredModel(it.id, it.images || LiteLlmSettings.isLikelyLmm(it.id)) }
        }

    vm.dshBackend.settings.load()?.custom_providers
        ?.firstOrNull { it.id == "litellm" || it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        ?.let { p ->
            found += AgentKind.DSH
            baseUrl = normalizeLiteLlmRoot(p.base_url) ?: baseUrl
            if (models.isEmpty()) models = p.models.map { LiteLlmDiscoveredModel(it.id, it.images || LiteLlmSettings.isLikelyLmm(it.id)) }
        }

    return DetectedLiteLlm(found, baseUrl, models)
}

private fun normalizeLiteLlmRoot(raw: String): String? {
    var u = raw.trim().trimEnd('/')
    if (u.endsWith("/v1")) u = u.removeSuffix("/v1").trimEnd('/')
    if (!u.startsWith("http://") && !u.startsWith("https://")) return null
    if (u.length <= "https://".length) return null
    return u
}

private suspend fun fetchLiteLlmModels(v1Url: String, apiKey: String?): Result<List<LiteLlmDiscoveredModel>> = withContext(Dispatchers.IO) {
    runCatching {
        val reqBuilder = Request.Builder().url("$v1Url/models").get()
        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        liteLlmHttp.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} from $v1Url/models")
            }
            val root = DshJson.parseToJsonElement(body).jsonObject
            val data = root["data"]?.jsonArray ?: JsonArray(emptyList())
            val seen = HashSet<String>()
            data.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (!seen.add(id)) return@mapNotNull null
                val mode = obj["mode"]?.jsonPrimitive?.content.orEmpty()
                val supportsVision = obj["supports_vision"]?.jsonPrimitive?.content == "true" ||
                    mode.contains("vision", ignoreCase = true) ||
                    LiteLlmSettings.isLikelyLmm(id)
                LiteLlmDiscoveredModel(id, supportsVision)
            }
        }
    }
}

private suspend fun applyLiteLlmProxy(
    vm: ChatViewModel,
    rootUrl: String,
    apiKey: String?,
    timeoutSec: Int,
    lmmAware: Boolean,
    maxContextTokens: Long,
    targets: Set<AgentKind>
): SyncSummary {
    val v1Url = "$rootUrl/v1"
    val modelResult = fetchLiteLlmModels(v1Url, apiKey)
    val discovered = modelResult.getOrElse { emptyList() }
    val updated = mutableListOf<String>()
    val failed = mutableListOf<String>()

    if (AgentKind.CLAUDE in targets) {
        vm.claudeBackend.refreshProviders()
        val existing = vm.claudeBackend.providers.value
            .firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) || it.base_url.trimEnd('/') == rootUrl }
        val models = if (discovered.isNotEmpty()) {
            discovered.map { ClaudeProviderModel(id = it.id) }
        } else {
            existing?.models.orEmpty()
        }
        val provider = (existing ?: ClaudeProvider()).copy(
            name = PROVIDER_NAME,
            base_url = rootUrl,
            models_url = "$v1Url/models",
            api_key = apiKey,
            timeout_sec = timeoutSec,
            models = models
        )
        val saveErr = CompletableDeferred<String?>()
        vm.claudeBackend.saveProvider(provider) { err -> saveErr.complete(err) }
        val err = saveErr.await()
        if (err == null) {
            updated += AgentKind.CLAUDE.label()
        } else {
            failed += "${AgentKind.CLAUDE.label()}: $err"
        }
    }

    if (AgentKind.CODEX in targets) {
        val existing = vm.codexBackend.client.providers().getOrNull()?.providers
            ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) || it.base_url.trimEnd('/') == v1Url }
        val models = if (discovered.isNotEmpty()) {
            discovered.map { CodexProviderModel(id = it.id, images = lmmAware && it.isLmm) }
        } else {
            existing?.models.orEmpty()
        }
        val provider = (existing ?: CodexProvider()).copy(
            name = PROVIDER_NAME,
            base_url = v1Url,
            api_key = apiKey,
            idle_timeout_sec = timeoutSec,
            models = models
        )
        vm.codexBackend.client.saveProvider(provider)
            .onSuccess {
                vm.codexBackend.refreshModels()
                updated += AgentKind.CODEX.label()
            }
            .onFailure { failed += "${AgentKind.CODEX.label()}: ${it.message ?: "failed"}" }
    }

    if (AgentKind.OPENCODE in targets) {
        val existing = vm.openCodeBackend.client.customProviders().getOrNull()
            ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) || it.base_url.trimEnd('/') == v1Url }
        val models = if (discovered.isNotEmpty()) {
            discovered.map {
                val isReasoning = LiteLlmSettings.isLikelyReasoning(it.id)
                OpenCodeCustomModel(
                    id = it.id,
                    context_length = maxContextTokens,
                    reasoning = isReasoning,
                    efforts = if (isReasoning) listOf("low", "medium", "high") else emptyList(),
                    images = lmmAware && it.isLmm
                )
            }
        } else {
            existing?.models.orEmpty().map { m ->
                m.copy(context_length = maxContextTokens)
            }
        }
        val mergedHeaders = existing?.headers.orEmpty().toMutableMap()
        if (maxContextTokens > 200_000L) {
            mergedHeaders["anthropic-beta"] = "context-1m-2025-08-07"
        } else {
            mergedHeaders.remove("anthropic-beta")
        }
        val provider = (existing ?: OpenCodeCustomProvider()).copy(
            name = PROVIDER_NAME,
            kind = "openai",
            base_url = v1Url,
            api_key = apiKey,
            timeout_sec = timeoutSec,
            headers = mergedHeaders,
            models = models
        )
        vm.openCodeBackend.client.saveCustomProvider(provider)
            .onSuccess {
                vm.openCodeBackend.refreshModels()
                updated += AgentKind.OPENCODE.label()
            }
            .onFailure { failed += "${AgentKind.OPENCODE.label()}: ${it.message ?: "failed"}" }
    }

    if (AgentKind.DSH in targets) {
        val cfg = vm.dshBackend.settings.load()
        if (cfg == null) {
            failed += "${AgentKind.DSH.label()}: unavailable"
        } else {
            val existing = cfg.custom_providers.firstOrNull {
                it.id == "litellm" || it.name.equals(PROVIDER_NAME, ignoreCase = true)
            }
            val models = if (discovered.isNotEmpty()) {
                discovered.map { DshCustomModel(id = it.id, images = lmmAware && it.isLmm) }
            } else {
                existing?.models.orEmpty()
            }
            val dshProvider = (existing ?: DshCustomProvider(id = "litellm")).copy(
                name = PROVIDER_NAME,
                api = DshCustomProvider.API_CHAT,
                base_url = v1Url,
                timeout_sec = timeoutSec,
                models = models
            )
            val nextList = cfg.custom_providers.filterNot {
                it.id == "litellm" || it.name.equals(PROVIDER_NAME, ignoreCase = true)
            } + dshProvider
            val patch = buildJsonObject {
                put("custom_providers", JsonArray(nextList.map { DshJson.encodeToJsonElement(DshCustomProvider.serializer(), it) }))
                if (!apiKey.isNullOrBlank()) {
                    val env = cfg.custom_key_envs[dshProvider.id] ?: DshSettings.customKeyEnv(dshProvider.id)
                    put("keys", buildJsonObject { put(env, apiKey) })
                }
            }
            vm.dshBackend.settings.saveNow(patch)
                .onSuccess {
                    vm.dshBackend.refreshModels()
                    updated += AgentKind.DSH.label()
                }
                .onFailure { failed += "${AgentKind.DSH.label()}: ${it.message ?: "failed"}" }
        }
    }

    val parts = buildList {
        if (updated.isNotEmpty()) {
            val modelNote = if (discovered.isNotEmpty()) " (${discovered.size} models)" else " (0 models fetched)"
            add("Saved for ${updated.joinToString(", ")}$modelNote")
        }
        if (modelResult.isFailure && updated.isNotEmpty()) {
            add("Model fetch warning: ${modelResult.exceptionOrNull()?.message}")
        }
        if (failed.isNotEmpty()) {
            add("Failed: ${failed.joinToString("; ")}")
        }
    }
    return SyncSummary(parts.joinToString("\n"), failed.isNotEmpty())
}

private suspend fun removeLiteLlmProxy(vm: ChatViewModel, targets: Set<AgentKind>): SyncSummary {
    val removed = mutableListOf<String>()
    val failed = mutableListOf<String>()

    if (AgentKind.CLAUDE in targets) {
        vm.claudeBackend.refreshProviders()
        val existing = vm.claudeBackend.providers.value
            .firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        if (existing != null) {
            vm.claudeBackend.deleteProvider(existing.id)
            removed += AgentKind.CLAUDE.label()
        }
    }
    if (AgentKind.CODEX in targets) {
        val existing = vm.codexBackend.client.providers().getOrNull()?.providers
            ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        if (existing != null) {
            vm.codexBackend.client.deleteProvider(existing.id)
                .onSuccess { vm.codexBackend.refreshModels(); removed += AgentKind.CODEX.label() }
                .onFailure { failed += "${AgentKind.CODEX.label()}: ${it.message}" }
        }
    }
    if (AgentKind.OPENCODE in targets) {
        val existing = vm.openCodeBackend.client.customProviders().getOrNull()
            ?.firstOrNull { it.name.equals(PROVIDER_NAME, ignoreCase = true) }
        if (existing != null) {
            vm.openCodeBackend.client.deleteCustomProvider(existing.id)
                .onSuccess { vm.openCodeBackend.refreshModels(); removed += AgentKind.OPENCODE.label() }
                .onFailure { failed += "${AgentKind.OPENCODE.label()}: ${it.message}" }
        }
    }
    if (AgentKind.DSH in targets) {
        val cfg = vm.dshBackend.settings.load()
        if (cfg != null && cfg.custom_providers.any { it.id == "litellm" || it.name.equals(PROVIDER_NAME, ignoreCase = true) }) {
            val nextList = cfg.custom_providers.filterNot { it.id == "litellm" || it.name.equals(PROVIDER_NAME, ignoreCase = true) }
            val patch = buildJsonObject {
                put("custom_providers", JsonArray(nextList.map { DshJson.encodeToJsonElement(DshCustomProvider.serializer(), it) }))
            }
            vm.dshBackend.settings.saveNow(patch)
                .onSuccess { vm.dshBackend.refreshModels(); removed += AgentKind.DSH.label() }
                .onFailure { failed += "${AgentKind.DSH.label()}: ${it.message}" }
        }
    }

    val msg = when {
        removed.isNotEmpty() && failed.isEmpty() -> "Removed LiteLLM from ${removed.joinToString(", ")}"
        removed.isEmpty() && failed.isEmpty() -> "No LiteLLM provider found on selected agents."
        else -> listOfNotNull(
            removed.takeIf { it.isNotEmpty() }?.let { "Removed: ${it.joinToString(", ")}" },
            failed.takeIf { it.isNotEmpty() }?.let { "Failed: ${it.joinToString("; ")}" }
        ).joinToString("\n")
    }
    return SyncSummary(msg, failed.isNotEmpty())
}
