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
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    // semantic, theme-driven color coding: every hue comes from the user's theme or the app's named
    // colors, so a custom theme recolors the whole list (no hardcoded rainbow)
    val identity = scheme.primary
    val look = scheme.tertiary
    val alerts = ai.antigem.theme.AppColors.warning
    val language = ai.antigem.theme.AppColors.info
    val agentHue = scheme.secondary
    val myAgent = ai.antigem.ui.jarvis.Cyan
    val teams = ai.antigem.ui.teams.TeamsAccent
    val terminal = ai.antigem.theme.AppColors.success
    val connect = scheme.secondary
    val device = ai.antigem.theme.AppColors.info
    val extensions = scheme.tertiary
    val recovery = ai.antigem.theme.AppColors.danger
    val devHue = ai.antigem.theme.AppColors.danger
    val icons = SettingsHomeIcons
    fun row(section: SettingsSection, icon: ImageVector, tint: Color, title: String = section.title) =
        SettingsRowItem(icon, tint, title, id = section.name) { open(section) }
    val personal = listOf(
        row(ACCOUNT, Icons.Outlined.AccountCircle, identity),
        row(APPEARANCE, icons.Appearance, look),
        row(CHAT_NAVIGATION, icons.Chat, accent),
        row(NOTIFICATIONS, icons.Alerts, alerts, L.settings.home.notifications),
        row(LANGUAGE, icons.Language, language, L.settings.home.language),
        row(HOME_SCREEN, icons.Home, look)
    )
    val ai = listOf(
        row(AGENTS, icons.Agents, agentHue),
        row(JARVIS, icons.Voice, myAgent),
        row(TEAMS, icons.Teams, teams)
    )
    val workspace = listOf(
        row(TERMINAL, icons.Terminal, terminal),
        row(CONNECTIONS, icons.Connections, connect),
        row(DEVICE_TOOLS, icons.Device, device),
        row(EXTENSIONS, icons.Extensions, extensions)
    )
    val app = buildList {
        add(row(DATA_RECOVERY, icons.Recovery, recovery))
        add(row(ABOUT_HELP, icons.Info, language))
        if (access.allows(DEVELOPER)) add(row(DEVELOPER, icons.Developer, devHue))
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
