package ai.antigem.ui.settings

import ai.antigem.data.github.GitHubManager
import ai.antigem.data.github.GitHubManager.Login
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsGap
import ai.antigem.ui.settings.components.SettingsList
import ai.antigem.ui.settings.components.settingsCardColor
import ai.antigem.ui.settings.components.settingsFocusRing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/**
 * Settings → Account: the signed-in GitHub profile is the app's identity (name, handle, avatar).
 * Sign-in and repository management stay in Settings → Connections → GitHub; this screen is the profile view.
 */
@Composable
internal fun AccountScreen(section: SettingsSection, open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    val state by GitHubManager.state.collectAsState()
    val ready = LocalSettingsReady.current
    var initialized by rememberSaveable { mutableStateOf(false) }
    if (ready) LaunchedEffect(Unit) {
        GitHubManager.init(context)
        if (!initialized && !state.refreshing && !state.installing && state.login is Login.Idle) GitHubManager.refresh()
        else if (!state.refreshing && !state.installing && state.login is Login.Idle) GitHubManager.refreshIfStale()
        initialized = true
    }
    val account = state.account
    val fill = settingsCardColor()
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    SettingsList {
        item("account:profile") {
            SettingsCardRow(0, 1, fill) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (account?.avatarUrl != null) {
                        AsyncImage(
                            model = account.avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp).clip(CircleShape).background(muted.copy(alpha = 0.12f))
                        )
                    } else {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.AccountCircle, null, tint = primary, modifier = Modifier.size(32.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = account?.name ?: account?.login ?: L.settings.account.signedOut,
                            fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = onSurface,
                            maxLines = 1
                        )
                        if (account != null) {
                            Text(
                                text = "@${account.login}",
                                fontSize = 13.sp, color = muted, maxLines = 1
                            )
                        }
                        if (!account?.bio.isNullOrBlank()) {
                            Text(
                                text = account.bio,
                                fontSize = 12.sp, color = muted, maxLines = 2,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
                if (account == null) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { GitHubManager.refresh() },
                            enabled = !state.refreshing && !state.installing,
                            modifier = Modifier.settingsFocusRing()
                        ) {
                            Text(if (state.refreshing || state.installing) L.settings.account.connecting else L.settings.account.signIn)
                        }
                    }
                }
            }
            Spacer(Modifier.height(SettingsGap))
        }
        val rows = listOf(
            SettingsRowItem(Icons.Outlined.AccountCircle, primary, L.settings.connections.account, id = "account:github") { open(SettingsSection.GITHUB_ACCOUNT) },
            SettingsRowItem(Icons.Outlined.Badge, primary, L.settings.connections.identity, id = "account:identity") { open(SettingsSection.GITHUB_IDENTITY) },
            SettingsRowItem(Icons.Outlined.Folder, primary, L.settings.connections.repos, id = "account:repos") { open(SettingsSection.GITHUB_REPOS) },
        )
        navigationGroup("account", rows, fill)
    }
}
