// Adapted from Mangi-11/Eta 0fbbd4b, screens/settings/SettingsScreen.kt, GPL-3.0.
package ai.antigem.ui.settings.home

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsRowItem
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.SettingsGap
import ai.antigem.ui.settings.components.SettingsList
import ai.antigem.ui.settings.navigation.SettingsAvailability
import ai.antigem.ui.settings.navigationGroup
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** No runtime, account or package reads in the drawer's preparation slot. */
@Composable
internal fun SettingsHome(access: SettingsAvailability, open: (SettingsSection) -> Unit) {
    val card = ai.antigem.ui.settings.components.settingsCardColor()
    val accent = MaterialTheme.colorScheme.primary
    val icons = SettingsHomeIcons
    fun row(section: SettingsSection, icon: ImageVector, tint: Color, title: String = section.title) =
        SettingsRowItem(icon, tint, title, id = section.name) { open(section) }
    val personal = listOf(
        row(ACCOUNT, Icons.Outlined.AccountCircle, MaterialTheme.colorScheme.primary),
        row(APPEARANCE, icons.Appearance, accent),
        row(CHAT_NAVIGATION, icons.Chat, accent),
        row(NOTIFICATIONS, icons.Alerts, accent, L.settings.home.notifications),
        row(LANGUAGE, icons.Language, accent, L.settings.home.language),
        row(HOME_SCREEN, icons.Home, accent)
    )
    val ai = listOf(
        row(AGENTS, icons.Agents, accent),
        row(JARVIS, icons.Voice, accent),
        row(TEAMS, icons.Teams, accent)
    )
    val workspace = listOf(
        row(TERMINAL, icons.Terminal, accent),
        row(CONNECTIONS, icons.Connections, accent),
        row(DEVICE_TOOLS, icons.Device, accent),
        row(EXTENSIONS, icons.Extensions, accent)
    )
    val app = buildList {
        add(row(DATA_RECOVERY, icons.Recovery, accent))
        add(row(ABOUT_HELP, icons.Info, accent))
        if (access.allows(DEVELOPER)) add(row(DEVELOPER, icons.Developer, accent))
    }
    SettingsList {
        item("nav:personal:THEMES", "theme") {
            ThemeCard(accent) { open(THEMES) }
            Spacer(Modifier.height(SettingsGap))
        }
        navigationGroup("personal", personal, card)
        navigationGroup("ai", ai, card)
        navigationGroup("workspace", workspace, card)
        navigationGroup("app", app, card)
    }
}

/** Search results keep the extra context omitted from the main list. */
internal val SettingsSection.homeSummary: String
    get() = when (this) {
        SettingsSection.APPEARANCE -> L.settings.home.appearanceHint
        SettingsSection.AGENTS -> L.settings.home.agentsHint
        SettingsSection.LANGUAGE -> L.settings.home.languageHint
        SettingsSection.JARVIS -> L.settings.home.jarvisHint
        SettingsSection.TEAMS -> L.settings.home.teamsHint
        SettingsSection.TERMINAL -> L.settings.home.terminalHint
        SettingsSection.DEVELOPER -> L.settings.home.developerHint
        SettingsSection.HOME_SCREEN -> L.settings.home.homeHint
        else -> subtitle
    }

/** One theme-driven accent with subtle strength steps: no rainbow of hardcoded colors across settings. */
@Composable
internal fun homeAccents(): List<Color> {
    val accent = MaterialTheme.colorScheme.primary
    return listOf(accent, accent.copy(alpha = .86f), accent.copy(alpha = .72f), accent.copy(alpha = .58f), accent.copy(alpha = .44f))
}
