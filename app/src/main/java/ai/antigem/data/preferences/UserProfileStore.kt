package ai.antigem.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserProfile(
    val displayName: String = "",
    val role: String = "",
    val goals: String = "",
    val auditedAt: Long = 0L
) {
    val isValid: Boolean get() = displayName.trim().isNotEmpty() && auditedAt > 0L

    fun toPromptSummary(): String = buildString {
        append("User Profile (audited): Name=").append(displayName.trim())
        if (role.isNotBlank()) append(" | Role=").append(role.trim())
        if (goals.isNotBlank()) append(" | Goals=").append(goals.trim())
    }
}

object UserProfileStore {
    private const val PREFS = "antigem_user_profile"
    private const val KEY_NAME = "display_name"
    private const val KEY_ROLE = "role"
    private const val KEY_GOALS = "goals"
    private const val KEY_AUDITED_AT = "audited_at"

    private val _profile = MutableStateFlow(UserProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    @Volatile private var loaded = false

    fun load(context: Context): UserProfile {
        if (loaded) return _profile.value
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val p = UserProfile(
            displayName = sp.getString(KEY_NAME, "") ?: "",
            role = sp.getString(KEY_ROLE, "") ?: "",
            goals = sp.getString(KEY_GOALS, "") ?: "",
            auditedAt = sp.getLong(KEY_AUDITED_AT, 0L)
        )
        _profile.value = p
        loaded = true
        return p
    }

    fun hasValidProfile(context: Context): Boolean = load(context).isValid

    fun saveAndAudit(context: Context, displayName: String, role: String, goals: String): UserProfile {
        val next = UserProfile(
            displayName = displayName.trim(),
            role = role.trim(),
            goals = goals.trim(),
            auditedAt = System.currentTimeMillis()
        )
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NAME, next.displayName)
            .putString(KEY_ROLE, next.role)
            .putString(KEY_GOALS, next.goals)
            .putLong(KEY_AUDITED_AT, next.auditedAt)
            .apply()
        _profile.value = next
        loaded = true
        return next
    }
}
