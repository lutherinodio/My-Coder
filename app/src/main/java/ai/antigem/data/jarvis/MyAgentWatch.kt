package ai.antigem.data.jarvis

import ai.antigem.data.agent.RunningCommand
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalInstallerState
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The app tells My Agent about work it can see without being asked (this is what makes it autonomous rather
 * than a butler you have to talk to): a long command in the chat the user is watching settles, and the Linux
 * environment install finishes or fails. The news goes through [JarvisEvents], so the agent decides by itself
 * whether to report, follow up or stay quiet. Only commands that ran a while become news — a quick `ls` is not.
 *
 * Where the news goes: the voice chat while the voice side is on, otherwise the most recently used My Agent
 * text chat; with the agent off or no chat at all, nothing is posted.
 */
object MyAgentWatch {
    /** A command must have run at least this long to become news. */
    private const val MIN_RUN_MS = 45_000L

    private var tracked = Tracked("", emptyMap())

    /** What was running in the visible chat the last time the list changed: id → (command, last seen at). */
    private data class Tracked(val chatId: String, val commands: Map<String, Pair<RunningCommand, Long>>)

    fun start(scope: CoroutineScope, vm: ChatViewModel) {
        scope.launch {
            vm.runningCommands.collect { list ->
                runCatching {
                    val chatId = vm.currentConversation.value?.id.orEmpty()
                    val now = System.currentTimeMillis()
                    if (chatId != tracked.chatId) {
                        tracked = Tracked(chatId, list.associate { it.id to (it to now) })
                        return@collect
                    }
                    val seen = list.associate { it.id to (it to (tracked.commands[it.id]?.second ?: now)) }
                    tracked.commands.forEach { (id, old) ->
                        if (id in seen) return@forEach
                        val (cmd, lastSeen) = old
                        if (lastSeen - cmd.startedAtMs < MIN_RUN_MS) return@forEach
                        val owner = owner() ?: return@collect
                        val mins = (lastSeen - cmd.startedAtMs) / 60_000
                        JarvisEvents.post(owner, JarvisEvents.Event(
                            kind = "app_command_done", taskId = cmd.conversationId,
                            title = cmd.command.take(120), agent = cmd.agent.name,
                            body = "The command `${cmd.command.take(200)}` (${cmd.agent}) stopped running after about " +
                                "$mins minute(s) — it finished, failed or was stopped; the chat shows its output."
                        ))
                    }
                    tracked = Tracked(chatId, seen)
                }
            }
        }
        scope.launch {
            var last: LocalInstallerState? = null
            LocalEnvironmentManager.installerState.collect { st ->
                runCatching {
                    val prev = last
                    last = st
                    val owner = owner() ?: return@collect
                    when {
                        st is LocalInstallerState.Success && prev !is LocalInstallerState.Success ->
                            JarvisEvents.post(owner, JarvisEvents.Event(
                                kind = "app_install_done", title = "Linux environment",
                                body = st.message.take(300)))
                        st is LocalInstallerState.Error && prev !is LocalInstallerState.Error ->
                            JarvisEvents.post(owner, JarvisEvents.Event(
                                kind = "app_install_failed", title = "Linux environment",
                                body = st.errorMessage.take(300)))
                    }
                }
            }
        }
    }

    private fun owner(): String? = newsOwner()

    /** Who receives the app's own news: the voice chat while voice is on, else the most recently used My Agent chat. */
    internal fun newsOwner(): String? {
        if (!JarvisPreferences.enabled.value) return null
        if (JarvisPreferences.voiceAssistant.value && JarvisPreferences.agentKind != null) return JarvisManagers.VOICE
        // chat only: the most recently used My Agent text chat receives the news
        return JarvisManagers.textKeys().maxByOrNull { JarvisManagers.of(it).lastSentAt }
    }
}
