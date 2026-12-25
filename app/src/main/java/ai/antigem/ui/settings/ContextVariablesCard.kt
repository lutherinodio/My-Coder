package ai.antigem.ui.settings

import ai.antigem.data.context.PromptVariables
import ai.antigem.i18n.L
import ai.antigem.ui.settings.agents.rememberEditorClose
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsGroupLabel
import ai.antigem.ui.settings.components.SettingsRule
import ai.antigem.ui.settings.components.SettingsSwitch
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun ContextVariablesCard() {
    val config by PromptVariables.config.collectAsState()
    var editing by remember { mutableStateOf<PromptVariables.Variable?>(null) }
    val canAdd = config.variables.size < PromptVariables.MAX_VARIABLES

    SettingsCardRow {
        SearchableSetting(SettingsSection.GLOBAL_CONTEXT, L.settings.contextVariables.title, keywords = "placeholders") {
            SettingsGroupLabel(L.settings.contextVariables.title)
        }
        SearchableSetting(
            SettingsSection.GLOBAL_CONTEXT, L.settings.contextVariables.enable,
            hint = L.settings.contextVariables.enableHint, keywords = "injection substitution templates"
        ) {
            SettingsSwitch(
                L.settings.contextVariables.enable, config.enabled, PromptVariables::setEnabled,
                hint = L.settings.contextVariables.enableHint
            )
        }
        SettingsRule()
        SearchableSetting(
            SettingsSection.GLOBAL_CONTEXT, L.settings.contextVariables.builtIn,
            hint = L.settings.contextVariables.builtInHint, keywords = "sent_date sent_time timezone lang"
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(L.settings.contextVariables.builtIn, style = MaterialTheme.typography.titleSmall)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (name in PromptVariables.builtInNames) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ) {
                            SelectionContainer {
                                Text(
                                    "{{$name}}",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
                Text(L.settings.contextVariables.builtInHint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (config.variables.isNotEmpty()) {
            SettingsRule()
            SearchableSetting(SettingsSection.GLOBAL_CONTEXT, L.settings.contextVariables.custom) {
                SettingsGroupLabel(L.settings.contextVariables.custom)
            }
        }
        for (variable in config.variables.values) {
            SettingsRule()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = variable }
                    .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "{{${variable.name}}}",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        variable.value,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        if (variable.script) L.settings.contextVariables.script else L.settings.contextVariables.text,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SettingsRule()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            TextButton(
                enabled = canAdd,
                modifier = Modifier.searchableSetting(SettingsSection.GLOBAL_CONTEXT, L.settings.contextVariables.add, keywords = "custom text bash script"),
                onClick = { editing = PromptVariables.Variable("", "") }
            ) { Text(L.settings.contextVariables.add) }
            if (!canAdd) Text(L.settings.contextVariables.limitReached, style = MaterialTheme.typography.bodySmall)
        }
    }

    editing?.let { initial ->
        val previous = initial.name.ifEmpty { null }
        VariableEditor(
            initial, config,
            onSave = {
                PromptVariables.save(previous, it)
                editing = null
            },
            onDelete = previous?.let { name ->
                {
                    PromptVariables.delete(name)
                    editing = null
                }
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
internal fun VariableEditor(
    initial: PromptVariables.Variable,
    config: PromptVariables.Config,
    onSave: (PromptVariables.Variable) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
    insertAfterSave: Boolean = false
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var text by remember(initial) { mutableStateOf(if (initial.script) "" else initial.value) }
    var path by remember(initial) { mutableStateOf(if (initial.script) initial.value else "") }
    var script by remember(initial) { mutableStateOf(initial.script) }
    var deleting by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var previewFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val nameAvailable = PromptVariables.validName(name) && (name == initial.name || name !in config.variables)
    val value = if (script) path.trim() else text
    val draft = PromptVariables.Variable(name, value, script)
    val close = rememberEditorClose(draft != initial, false, onDismiss)
    val validPath = path.isNotBlank() && !path.trim().startsWith('/') && '\u0000' !in path

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (onDelete == null) L.settings.contextVariables.add else L.settings.contextVariables.edit) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (insertAfterSave) Text(L.settings.contextVariables.sharedHint,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(L.settings.contextVariables.name) },
                    isError = name.isNotEmpty() && !nameAvailable,
                    supportingText = {
                        Text(if (name.isNotEmpty() && !nameAvailable) L.settings.contextVariables.nameUnavailable
                            else L.settings.contextVariables.nameHint)
                    },
                    singleLine = true
                )
                if (nameAvailable) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    ) {
                        SelectionContainer {
                            Text(
                                "{{$name}}",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(L.settings.contextVariables.source, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (useScript in listOf(false, true)) {
                            FilterChip(
                                selected = script == useScript,
                                onClick = { if (!previewing) script = useScript },
                                enabled = !previewing,
                                label = {
                                    Text(if (useScript) L.settings.contextVariables.script else L.settings.contextVariables.text)
                                }
                            )
                        }
                    }
                }
                if (script) {
                    OutlinedTextField(
                        value = path,
                        onValueChange = {
                            path = it.take(PromptVariables.MAX_VALUE_LENGTH)
                            preview = null
                            previewFailed = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(L.settings.contextVariables.scriptPath) },
                        supportingText = { Text(L.settings.contextVariables.scriptPathHint) },
                        singleLine = true,
                        enabled = !previewing
                    )
                    TextButton(
                        enabled = config.enabled && validPath && !previewing,
                        onClick = {
                            previewing = true
                            previewFailed = false
                            preview = null
                            scope.launch {
                                preview = PromptVariables.previewScript(value)
                                previewFailed = preview == null
                                previewing = false
                            }
                        }
                    ) {
                        if (previewing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(L.settings.contextVariables.runPreview)
                    }
                    if (previewFailed) Text(L.settings.contextVariables.previewFailed, color = MaterialTheme.colorScheme.error)
                    preview?.let { result ->
                        Text(L.settings.alpha.preview, style = MaterialTheme.typography.titleSmall)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            SelectionContainer {
                                Text(
                                    result,
                                    modifier = Modifier.padding(10.dp),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it.take(PromptVariables.MAX_VALUE_LENGTH) },
                        label = { Text(L.settings.contextVariables.text) }, modifier = Modifier.fillMaxWidth(), maxLines = 5
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draft) }, enabled = nameAvailable && value.isNotBlank() && (!script || validPath) && !previewing) {
                Text(if (insertAfterSave) L.settings.contextVariables.saveInsert else L.common.save)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = { deleting = true }, enabled = !previewing) {
                    Text(L.common.delete, color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = close) { Text(L.common.cancel) }
            }
        }
    )

    if (deleting && onDelete != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(L.settings.language.deleteTitle(initial.name)) },
            text = { Text(L.settings.contextVariables.deleteHint) },
            confirmButton = {
                TextButton(onClick = onDelete) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(L.common.cancel) } }
        )
    }
}
