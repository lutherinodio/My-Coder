package ai.antigem.data.agent.litellm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

/**
 * Safe built-in scientific calculator for AI agents (no shell or script eval).
 * Supports +, -, *, /, %, ^, parentheses, pi, e, and common functions
 * (sqrt, abs, sin, cos, tan, log, ln, round, floor, ceil).
 */
object AgentCalculator {
    fun evaluate(expression: String): Double {
        val src = expression.trim()
        require(src.isNotEmpty()) { "Expression is empty" }
        val parser = Parser(src)
        val value = parser.parseExpression()
        parser.skipWhitespace()
        require(parser.pos == src.length) { "Unexpected character '${src[parser.pos]}' at position ${parser.pos}" }
        require(value.isFinite()) { "Result is not finite" }
        return value
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipWhitespace()
            if (pos < s.length && s[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> {
                        val d = parsePower()
                        require(d != 0.0) { "Division by zero" }
                        x / d
                    }
                    eat('%') -> {
                        val d = parsePower()
                        require(d != 0.0) { "Modulo by zero" }
                        x % d
                    }
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (eat('^')) base.pow(parsePower()) else base
        }

        private fun parseUnary(): Double = when {
            eat('+') -> parseUnary()
            eat('-') -> -parseUnary()
            else -> parsePrimary()
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (eat('(')) {
                val v = parseExpression()
                require(eat(')')) { "Missing closing ')'" }
                return v
            }
            val start = pos
            if (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                    pos++
                    if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                    while (pos < s.length && s[pos].isDigit()) pos++
                }
                return s.substring(start, pos).toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid number: ${s.substring(start, pos)}")
            }
            if (pos < s.length && s[pos].isLetter()) {
                while (pos < s.length && (s[pos].isLetterOrDigit() || s[pos] == '_')) pos++
                val name = s.substring(start, pos).lowercase()
                if (eat('(')) {
                    val arg = parseExpression()
                    require(eat(')')) { "Missing ')' after $name(" }
                    return when (name) {
                        "sqrt" -> { require(arg >= 0.0) { "sqrt of negative number" }; sqrt(arg) }
                        "abs" -> abs(arg)
                        "sin" -> sin(arg)
                        "cos" -> cos(arg)
                        "tan" -> tan(arg)
                        "log", "log10" -> { require(arg > 0.0) { "log of non-positive number" }; log10(arg) }
                        "ln" -> { require(arg > 0.0) { "ln of non-positive number" }; ln(arg) }
                        "round" -> round(arg)
                        "floor" -> floor(arg)
                        "ceil" -> ceil(arg)
                        else -> throw IllegalArgumentException("Unknown function: $name")
                    }
                }
                return when (name) {
                    "pi" -> PI
                    "e" -> E
                    else -> throw IllegalArgumentException("Unknown identifier: $name")
                }
            }
            throw IllegalArgumentException("Unexpected token at position $pos")
        }
    }
}

/** Local built-in calendar store for AI agents. */
object AgentCalendarStore {
    private const val PREFS = "agent_calendar_prefs"
    private const val KEY_EVENTS = "events"

    fun list(context: Context, dateFilter: String? = null): JSONArray {
        val all = load(context)
        val filter = dateFilter?.trim().orEmpty()
        val out = JSONArray()
        for (i in 0 until all.length()) {
            val ev = all.optJSONObject(i) ?: continue
            if (filter.isEmpty() || ev.optString("date") == filter) {
                out.put(ev)
            }
        }
        return out
    }

    fun add(context: Context, title: String, date: String, time: String, notes: String): JSONObject {
        val all = load(context)
        val ev = JSONObject().apply {
            put("id", UUID.randomUUID().toString().take(8))
            put("title", title.trim())
            put("date", date.trim())
            put("time", time.trim())
            put("notes", notes.trim())
            put("created_at", System.currentTimeMillis())
        }
        all.put(ev)
        save(context, all)
        return ev
    }

    fun delete(context: Context, id: String): Boolean {
        val all = load(context)
        val next = JSONArray()
        var removed = false
        for (i in 0 until all.length()) {
            val ev = all.optJSONObject(i) ?: continue
            if (ev.optString("id") == id) removed = true else next.put(ev)
        }
        if (removed) save(context, next)
        return removed
    }

    private fun load(context: Context): JSONArray {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_EVENTS, "[]") ?: "[]"
        return runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
    }

    private fun save(context: Context, events: JSONArray) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_EVENTS, events.toString()).apply()
    }
}

/** Local maturity & milestone tracker so AI agents can record lessons and advance maturity. */
object AgentMaturityStore {
    private const val PREFS = "agent_maturity_prefs"
    private const val KEY_SCORE = "score"
    private const val KEY_MILESTONES = "milestones"

    private fun tierFor(score: Int): String = when {
        score >= 100 -> "Mature"
        score >= 60 -> "Autonomous"
        score >= 30 -> "Proficient"
        score >= 10 -> "Developing"
        else -> "Novice"
    }

    fun get(context: Context): JSONObject {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val score = sp.getInt(KEY_SCORE, 0)
        val milestones = runCatching { JSONArray(sp.getString(KEY_MILESTONES, "[]") ?: "[]") }.getOrElse { JSONArray() }
        return JSONObject().apply {
            put("score", score)
            put("level", tierFor(score))
            put("milestone_count", milestones.length())
            put("milestones", milestones)
        }
    }

    fun record(context: Context, title: String, category: String, lesson: String, delta: Int): JSONObject {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val nextScore = (sp.getInt(KEY_SCORE, 0) + delta.coerceIn(1, 25)).coerceAtLeast(0)
        val milestones = runCatching { JSONArray(sp.getString(KEY_MILESTONES, "[]") ?: "[]") }.getOrElse { JSONArray() }
        val entry = JSONObject().apply {
            put("id", UUID.randomUUID().toString().take(8))
            put("title", title.trim())
            put("category", category.trim().ifBlank { "general" })
            put("lesson", lesson.trim())
            put("delta", delta.coerceIn(1, 25))
            put("recorded_at", System.currentTimeMillis())
        }
        milestones.put(entry)
        // Keep the latest 100 milestones to bound internal storage.
        val trimmed = JSONArray()
        val start = (milestones.length() - 100).coerceAtLeast(0)
        for (i in start until milestones.length()) {
            trimmed.put(milestones.get(i))
        }
        sp.edit()
            .putInt(KEY_SCORE, nextScore)
            .putString(KEY_MILESTONES, trimmed.toString())
            .apply()
        return JSONObject().apply {
            put("score", nextScore)
            put("level", tierFor(nextScore))
            put("recorded", entry)
        }
    }
}
