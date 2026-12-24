package ai.antigem.data.jarvis

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Scheduled tasks for My Agent: the agent (or the user) registers work that should happen on a cadence —
 * "check the build every 30 minutes", "review my inbox daily at 08:00" — and the app delivers it as news
 * through [JarvisEvents] when it is due, so the agent acts by itself and reports back. Persistence is a
 * SharedPreferences JSON array; a loop fires due tasks roughly every 30 seconds while the agent is on.
 *
 * Delivery reuses the whole news machinery (batching, the wait guard, voice flush), so a due task arrives
 * exactly like a finished sub-agent task: the agent does what the prompt says, then ends its turn.
 */
object JarvisSchedule {
    private const val TAG = "JarvisSchedule"
    private const val MIN_EVERY_MINUTES = 5L

    data class Task(
        val id: String,
        val title: String,
        /** What the agent should do when the task is due; delivered verbatim as the event body. */
        val prompt: String,
        /** "every" (recurring) or "daily" (a fixed time of day). */
        val kind: String,
        val everyMinutes: Long = 0,
        /** "HH:MM" for daily tasks, else "". */
        val atTime: String = "",
        val enabled: Boolean = true,
        val lastRunAt: Long = 0,
        val createdAt: Long = System.currentTimeMillis()
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("id", id).put("title", title).put("prompt", prompt).put("kind", kind)
            .put("everyMinutes", everyMinutes).put("atTime", atTime)
            .put("enabled", enabled).put("lastRunAt", lastRunAt).put("createdAt", createdAt)
    }

    private var sp: SharedPreferences? = null
    private var started = false
    private val tasks = linkedMapOf<String, Task>()

    fun start(scope: CoroutineScope, context: Context) {
        if (started) return
        started = true
        sp = context.applicationContext.getSharedPreferences("jarvis_schedule", Context.MODE_PRIVATE)
        load()
        scope.launch {
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                delay(30_000)
                try {
                    if (JarvisController.isAttached && JarvisPreferences.enabled.value) fireDue()
                } catch (e: Exception) {
                    Log.w(TAG, "tick: ${e.message}")
                }
            }
        }
    }

    // ------------------------------------------------------------------ CRUD (the agent's tools and the settings use these)

    @Synchronized
    fun create(title: String, prompt: String, everyMinutes: Long, atTime: String): Task {
        val t = Task(
            id = "sch_" + System.currentTimeMillis().toString(36),
            title = title.trim().ifBlank { "Scheduled task" },
            prompt = prompt.trim(),
            kind = if (atTime.isNotBlank()) "daily" else "every",
            everyMinutes = everyMinutes.coerceAtLeast(MIN_EVERY_MINUTES),
            atTime = atTime.trim()
        )
        tasks[t.id] = t
        save()
        return t
    }

    @Synchronized
    fun list(): List<Task> = tasks.values.sortedBy { it.createdAt }

    @Synchronized
    fun find(id: String): Task? = tasks[id]

    @Synchronized
    fun remove(id: String): Boolean = tasks.remove(id) != null

    @Synchronized
    fun setEnabled(id: String, on: Boolean) {
        val t = tasks[id] ?: return
        tasks[id] = t.copy(enabled = on, lastRunAt = 0)
        save()
    }

    // ------------------------------------------------------------------ firing

    /** When [t] should next fire: 0 means right away (a new task is due at once). */
    private fun nextRunAt(t: Task, now: Long): Long = when (t.kind) {
        "daily" -> nextDailyRun(t.atTime, if (t.lastRunAt > 0) t.lastRunAt else t.createdAt, now)
        else -> if (t.lastRunAt > 0) t.lastRunAt + t.everyMinutes * 60_000 else 0
    }

    private fun fireDue() {
        val now = System.currentTimeMillis()
        val owner = MyAgentWatch.newsOwner() ?: return
        val due = tasks.values.filter { it.enabled && now >= nextRunAt(it, now) }
        for (t in due) {
            // mark first: a slow send must not double-fire on the next tick
            tasks[t.id] = t.copy(lastRunAt = now)
            save()
            JarvisEvents.post(owner, JarvisEvents.Event(
                kind = "schedule_due", taskId = t.id, title = t.title,
                body = "Scheduled task \"${t.title}\": ${t.prompt}"
            ))
            Log.i(TAG, "fired \"${t.title}\" to $owner")
        }
    }

    /** The next wall-clock occurrence of "HH:MM" that is at least a minute after [after] (always in the future). */
    private fun nextDailyRun(atTime: String, after: Long, now: Long): Long {
        val parts = atTime.split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return 0
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return 0
        if (h !in 0..23 || m !in 0..59) return 0
        val cal = java.util.Calendar.getInstance().apply {
            timeInMillis = after + 60_000
            set(java.util.Calendar.HOUR_OF_DAY, h)
            set(java.util.Calendar.MINUTE, m)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    // ------------------------------------------------------------------ persistence

    @Synchronized
    private fun load() {
        val raw = sp?.getString("all", null) ?: return
        runCatching {
            JSONArray(raw).let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val t = Task(
                        id = o.getString("id"), title = o.optString("title"), prompt = o.optString("prompt"),
                        kind = o.optString("kind", "every"), everyMinutes = o.optLong("everyMinutes", 30),
                        atTime = o.optString("atTime"), enabled = o.optBoolean("enabled", true),
                        lastRunAt = o.optLong("lastRunAt", 0), createdAt = o.optLong("createdAt", 0)
                    )
                    tasks[t.id] = t
                }
            }
        }.onFailure { Log.w(TAG, "load: ${it.message}") }
    }

    @Synchronized
    private fun save() {
        val arr = JSONArray().apply { tasks.values.forEach { put(it.toJson()) } }
        sp?.edit()?.putString("all", arr.toString())?.apply()
    }
}
