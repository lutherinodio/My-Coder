package ai.antigem.ui.components

import ai.antigem.data.agent.litellm.LiteLlmMcp
import ai.antigem.domain.model.AiModel
import ai.antigem.theme.ClaudeTerracotta
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.random.Random

private enum class ExamPhase { SETUP, ACTIVE, FINISHED }

private data class ExamQuestion(val category: String, val prompt: String)

private data class ExamGrade(val passed: Boolean, val score: Int, val feedback: String)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun generateUnpredictableExam(count: Int = 5): List<ExamQuestion> {
    val r = Random(System.nanoTime())
    val deposit = listOf(1200, 1850, 2400, 3100).random(r)
    val daysLate = listOf(22, 35, 45, 52).random(r)
    val apr = listOf(22, 26, 29, 31).random(r)
    val matchPct = listOf(3, 4, 5, 6).random(r)
    val erBill = listOf(1800, 2750, 4200, 5600).random(r)
    val deductible = listOf(1000, 1500, 2500).random(r)
    val severanceWeeks = listOf(4, 6, 8, 12).random(r)
    val nonCompeteMonths = listOf(6, 12, 18).random(r)
    val cosignAmount = listOf(8500, 14000, 22000).random(r)
    val taxOwed = listOf(1900, 3400, 4800).random(r)

    val bank = listOf(
        ExamQuestion(
            "Tenant & Lease Law",
            "Your landlord withholds \$$deposit of your security deposit $daysLate days after move-out, claiming 'normal paint wear' and providing no itemized receipt. What are the exact first 3 steps you take and what trap must you avoid?"
        ),
        ExamQuestion(
            "Debt vs. Employer Match",
            "You have \$$cosignAmount on a credit card at $apr% APR, only 1 month of rent in cash, and your employer offers a 100% 401(k) match up to $matchPct%. How do you allocate your next paycheck and why?"
        ),
        ExamQuestion(
            "Medical Billing & Insurance",
            "An in-network ER visit triggers a \$$erBill bill with an out-of-network radiologist line item, while your remaining deductible is \$$deductible. What do you check on the EOB before paying a single dollar?"
        ),
        ExamQuestion(
            "Employment & Severance",
            "You are offered $severanceWeeks weeks of severance conditioned on signing a $nonCompeteMonths-month non-compete and a broad release within 5 days. What leverage, statutory protections, and red flags apply?"
        ),
        ExamQuestion(
            "Co-Signing & Credit Risk",
            "A close family member asks you to co-sign a \$$cosignAmount auto loan promising 'I'll refinance in 6 months.' Explain the concrete legal, credit-utilization, and collection risks if they miss two payments."
        ),
        ExamQuestion(
            "Taxes & Underwithholding",
            "You discover in March that freelance side income left you owing \$$taxOwed with no quarterly estimated payments made. You cannot pay in full by April 15. What is the worst mistake vs. the optimal filing strategy?"
        ),
        ExamQuestion(
            "Emergency Triage & Boundaries",
            "A neighbor's pipe bursts into your ceiling while they are out of town and unreachable, and your landlord's emergency line goes to voicemail. What immediate documentation and mitigation steps protect you from liability?"
        ),
        ExamQuestion(
            "Insurance Subrogation",
            "Another driver rear-ends your car (clearly at fault), but their insurer offers a fast \$$deposit cash settlement today before your neck stiffness is evaluated. Why is signing now dangerous and how should you proceed?"
        )
    )
    return bank.shuffled(r).take(count)
}

/**
 * Exam Mode:
 * - Disables global instructions while active.
 * - Requires user to select an AI model AND state a reason for choosing it.
 * - Enables FLAG_SECURE (anti-screenshot & anti-screen-recording).
 * - Restarts the exam with fresh unpredictable questions if the user switches away from the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamModeDialog(
    availableModels: List<AiModel>,
    initialModelId: String,
    onExamActiveChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(ExamPhase.SETUP) }
    var selectedModelId by remember(availableModels, initialModelId) {
        mutableStateOf(
            initialModelId.takeIf { it.isNotBlank() }
                ?: availableModels.firstOrNull()?.id
                ?: ""
        )
    }
    var modelDropdownOpen by remember { mutableStateOf(false) }
    var modelReason by remember { mutableStateOf("") }

    var questions by remember { mutableStateOf(generateUnpredictableExam()) }
    var index by remember { mutableIntStateOf(0) }
    var answerText by remember { mutableStateOf("") }
    var grading by remember { mutableStateOf(false) }
    var lastGrade by remember { mutableStateOf<ExamGrade?>(null) }
    var totalScore by remember { mutableIntStateOf(0) }
    var passedCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cheatRestartNotice by remember { mutableStateOf<String?>(null) }

    // Anti-screenshot & anti-recording while Exam Mode is open, and disable global instructions.
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onExamActiveChanged(true)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onExamActiveChanged(false)
        }
    }

    // Anti-cheat: if user swipes to another app during an active exam, immediately restart.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && phase == ExamPhase.ACTIVE) {
                questions = generateUnpredictableExam()
                index = 0
                answerText = ""
                lastGrade = null
                totalScore = 0
                passedCount = 0
                grading = false
                errorMsg = null
                cheatRestartNotice = "App switch detected — exam restarted with unpredictable questions."
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Dialog(
        onDismissRequest = { if (!grading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Quiz, null, tint = ClaudeTerracotta)
                        Text("Adult Lifehood Exam", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onDismiss, enabled = !grading) { Text("Close") }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Security, null, modifier = Modifier.size(18.dp))
                        Text(
                            "Global instructions disabled · Screen capture blocked · Switching apps restarts exam",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                cheatRestartNotice?.let { notice ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            notice,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }

                when (phase) {
                    ExamPhase.SETUP -> {
                        Text(
                            "Choose any AI engine/model to grade your exam and explain why you chose it.",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        if (availableModels.isNotEmpty()) {
                            ExposedDropdownMenuBox(
                                expanded = modelDropdownOpen,
                                onExpandedChange = { modelDropdownOpen = !modelDropdownOpen }
                            ) {
                                OutlinedTextField(
                                    value = availableModels.firstOrNull { it.id == selectedModelId }?.displayName ?: selectedModelId,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Grader AI model") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelDropdownOpen) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                )
                                ExposedDropdownMenu(
                                    expanded = modelDropdownOpen,
                                    onDismissRequest = { modelDropdownOpen = false }
                                ) {
                                    availableModels.take(30).forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.displayName.ifBlank { m.id }) },
                                            onClick = {
                                                selectedModelId = m.id
                                                modelDropdownOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = selectedModelId,
                                onValueChange = { selectedModelId = it },
                                label = { Text("Grader AI model ID") },
                                placeholder = { Text("e.g. gpt-4o") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = modelReason,
                            onValueChange = { modelReason = it },
                            label = { Text("Reason for selecting this model (required)") },
                            placeholder = { Text("Why is this model suited to judge adult-lifehood scenarios?") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                questions = generateUnpredictableExam()
                                index = 0
                                totalScore = 0
                                passedCount = 0
                                answerText = ""
                                lastGrade = null
                                errorMsg = null
                                cheatRestartNotice = null
                                phase = ExamPhase.ACTIVE
                            },
                            enabled = selectedModelId.isNotBlank() && modelReason.trim().length >= 10,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start Locked Exam")
                        }
                    }

                    ExamPhase.ACTIVE -> {
                        val q = questions[index]
                        Text(
                            "Question ${index + 1} of ${questions.size} · ${q.category}",
                            style = MaterialTheme.typography.labelLarge,
                            color = ClaudeTerracotta
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ) {
                            Text(
                                q.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.fillMaxWidth().padding(14.dp)
                            )
                        }

                        OutlinedTextField(
                            value = answerText,
                            onValueChange = { answerText = it },
                            label = { Text("Your answer") },
                            minLines = 4,
                            maxLines = 10,
                            enabled = !grading && lastGrade == null,
                            modifier = Modifier.fillMaxWidth()
                        )

                        errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                        lastGrade?.let { g ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (g.passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "${if (g.passed) "PASS" else "FAIL"} · Score: ${g.score}/100",
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(g.feedback, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Button(
                                onClick = {
                                    if (index + 1 < questions.size) {
                                        index++
                                        answerText = ""
                                        lastGrade = null
                                        errorMsg = null
                                    } else {
                                        phase = ExamPhase.FINISHED
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (index + 1 < questions.size) "Next Question" else "View Final Result")
                            }
                        } ?: Button(
                            onClick = {
                                grading = true
                                errorMsg = null
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        gradeWithAiEngine(context, selectedModelId.trim(), modelReason.trim(), q, answerText.trim())
                                    }
                                    grading = false
                                    res.onSuccess { g ->
                                        lastGrade = g
                                        totalScore += g.score
                                        if (g.passed) passedCount++
                                    }.onFailure { err ->
                                        errorMsg = err.message ?: "Grading failed"
                                    }
                                }
                            },
                            enabled = !grading && answerText.trim().length >= 15,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (grading) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Checking with $selectedModelId…")
                            } else {
                                Text("Submit Answer")
                            }
                        }
                    }

                    ExamPhase.FINISHED -> {
                        val avg = if (questions.isNotEmpty()) totalScore / questions.size else 0
                        Text("Exam Complete", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Passed: $passedCount / ${questions.size} · Average Score: $avg / 100", style = MaterialTheme.typography.bodyLarge)
                        Text("Grader model: $selectedModelId\nReason: ${modelReason.trim()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(
                            onClick = { phase = ExamPhase.SETUP },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Run Another Exam") }
                    }
                }
            }
        }
    }
}

private suspend fun gradeWithAiEngine(
    context: Context,
    modelId: String,
    modelReason: String,
    question: ExamQuestion,
    userAnswer: String
): Result<ExamGrade> = runCatching {
    val systemPrompt =
        "You are an impartial adult-lifehood exam grader. No global instructions apply. " +
            "The user selected model '$modelId' for this reason: '$modelReason'. " +
            "Evaluate the user's answer strictly for real-world accuracy, legal/financial traps, and completeness. " +
            "Reply ONLY with valid JSON: {\"passed\": true|false, \"score\": 0-100, \"feedback\": \"concise explanation\"}."
    val prompt = "Category: ${question.category}\nQuestion: ${question.prompt}\n\nUser Answer:\n$userAnswer"
    val args = JSONObject().apply {
        put("model", modelId)
        put("system", systemPrompt)
        put("prompt", prompt)
    }
    val mcpOut = LiteLlmMcp.call(context, "litellm_chat", args)
    val text = mcpOut.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
    if (mcpOut.optBoolean("isError", false)) {
        error(runCatching { JSONObject(text).optString("error") }.getOrNull()?.ifBlank { text } ?: text)
    }
    val completionJson = JSONObject(text)
    val content = completionJson.optJSONArray("choices")
        ?.optJSONObject(0)
        ?.optJSONObject("message")
        ?.optString("content")
        .orEmpty()
        .trim()
    val cleanJson = content.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val parsed = JSONObject(cleanJson)
    ExamGrade(
        passed = parsed.optBoolean("passed", false),
        score = parsed.optInt("score", 0).coerceIn(0, 100),
        feedback = parsed.optString("feedback", content).ifBlank { "Graded." }
    )
}
